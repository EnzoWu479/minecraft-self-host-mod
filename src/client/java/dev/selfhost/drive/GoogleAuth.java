package dev.selfhost.drive;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.net.URI;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Consumer;
import java.util.stream.Collectors;

/** OAuth for desktop apps: the player signs in on their own browser and Google redirects to a local port. */
public class GoogleAuth {
	// Full Drive access is required: narrower scopes cannot see files that friends uploaded to the shared folder.
	private static final String SCOPE = "https://www.googleapis.com/auth/drive";
	private static final String AUTH_URL = "https://accounts.google.com/o/oauth2/v2/auth";
	private static final String TOKEN_URL = "https://oauth2.googleapis.com/token";
	private static final Duration LOGIN_TIMEOUT = Duration.ofMinutes(5);

	private final HttpClient http;
	private final String clientId;
	private final String clientSecret;
	private final String refreshToken;
	private String accessToken;
	private Instant expires = Instant.EPOCH;

	public GoogleAuth(HttpClient http, String clientId, String clientSecret, String refreshToken) {
		this.http = http;
		this.clientId = clientId;
		this.clientSecret = clientSecret;
		this.refreshToken = refreshToken;
	}

	public synchronized String accessToken() throws IOException, InterruptedException {
		if (accessToken == null || Instant.now().isAfter(expires)) {
			JsonObject json = token(http, Map.of(
					"client_id", clientId,
					"client_secret", clientSecret,
					"refresh_token", refreshToken,
					"grant_type", "refresh_token"));
			accessToken = json.get("access_token").getAsString();
			expires = Instant.now().plusSeconds(Math.max(30, json.get("expires_in").getAsLong() - 120));
		}
		return accessToken;
	}

	synchronized void invalidate() {
		accessToken = null;
	}

	/** Runs the whole browser sign-in and returns a refresh token. Interrupt the thread to cancel. */
	public static String login(HttpClient http, String clientId, String clientSecret, Consumer<URI> openBrowser)
			throws IOException, InterruptedException {
		String verifier = random(48);
		String state = random(24);

		try (ServerSocket server = new ServerSocket(0, 5, InetAddress.getByName("127.0.0.1"))) {
			server.setSoTimeout(500);
			String redirect = "http://127.0.0.1:" + server.getLocalPort();
			openBrowser.accept(URI.create(AUTH_URL + "?" + form(Map.of(
					"client_id", clientId,
					"redirect_uri", redirect,
					"response_type", "code",
					"scope", SCOPE,
					"access_type", "offline",
					"prompt", "consent",
					"state", state,
					"code_challenge", challenge(verifier),
					"code_challenge_method", "S256"))));

			String code = waitForCode(server, state);
			JsonObject json = token(http, Map.of(
					"client_id", clientId,
					"client_secret", clientSecret,
					"code", code,
					"code_verifier", verifier,
					"redirect_uri", redirect,
					"grant_type", "authorization_code"));

			if (!json.has("scope") || !(" " + json.get("scope").getAsString() + " ").contains(" " + SCOPE + " ")) {
				throw new IOException("O acesso ao Google Drive não foi marcado na tela de permissão. Entre de novo e marque a caixa.");
			}
			if (!json.has("refresh_token")) {
				throw new IOException("O Google não devolveu um login permanente. Tente entrar de novo.");
			}
			return json.get("refresh_token").getAsString();
		}
	}

	private static String waitForCode(ServerSocket server, String state) throws IOException, InterruptedException {
		Instant deadline = Instant.now().plus(LOGIN_TIMEOUT);

		while (Instant.now().isBefore(deadline)) {
			if (Thread.interrupted()) {
				throw new InterruptedException();
			}
			try (Socket socket = server.accept()) {
				socket.setSoTimeout(3000);
				Map<String, String> query = parseRequest(readLine(socket));

				// Browsers also ask for things like /favicon.ico; only our own redirect carries the state.
				if (!state.equals(query.get("state"))) {
					reply(socket, "404 Not Found", "");
					continue;
				}
				if (query.containsKey("code")) {
					reply(socket, "200 OK", "Pronto! Pode fechar esta aba e voltar ao Minecraft.");
					return query.get("code");
				}
				reply(socket, "200 OK", "Login cancelado. Pode voltar ao Minecraft.");
				throw new LoginDeniedException();
			} catch (LoginDeniedException e) {
				throw new IOException("O login foi recusado na página do Google.");
			} catch (SocketTimeoutException ignored) {
				// Lets the loop notice cancellation and the deadline.
			} catch (java.net.SocketException ignored) {
				// The browser dropped a speculative connection.
			}
		}
		throw new IOException("O login demorou demais. Tente de novo.");
	}

	private static final class LoginDeniedException extends IOException {
	}

	private static String readLine(Socket socket) throws IOException {
		StringBuilder line = new StringBuilder();
		int c;
		while ((c = socket.getInputStream().read()) != -1 && c != '\n' && line.length() < 8192) {
			line.append((char) c);
		}
		return line.toString().trim();
	}

	static Map<String, String> parseRequest(String requestLine) {
		Map<String, String> query = new HashMap<>();
		String[] parts = requestLine.split(" ");
		int mark = parts.length < 2 ? -1 : parts[1].indexOf('?');
		if (mark >= 0) {
			for (String pair : parts[1].substring(mark + 1).split("&")) {
				int eq = pair.indexOf('=');
				if (eq > 0) {
					query.put(pair.substring(0, eq), URLDecoder.decode(pair.substring(eq + 1), StandardCharsets.UTF_8));
				}
			}
		}
		return query;
	}

	private static void reply(Socket socket, String status, String text) throws IOException {
		byte[] body = ("<!doctype html><meta charset=utf-8><title>Self-Host Worlds</title><body style='font:20px sans-serif;margin:3em'>"
				+ text).getBytes(StandardCharsets.UTF_8);
		socket.getOutputStream().write(("HTTP/1.1 " + status + "\r\nContent-Type: text/html; charset=utf-8\r\nContent-Length: "
				+ body.length + "\r\nConnection: close\r\n\r\n").getBytes(StandardCharsets.US_ASCII));
		socket.getOutputStream().write(body);
		socket.getOutputStream().flush();
	}

	private static JsonObject token(HttpClient http, Map<String, String> params) throws IOException, InterruptedException {
		HttpResponse<String> response = http.send(HttpRequest.newBuilder(URI.create(TOKEN_URL))
				.timeout(Duration.ofSeconds(30))
				.header("Content-Type", "application/x-www-form-urlencoded")
				.POST(HttpRequest.BodyPublishers.ofString(form(params))).build(), HttpResponse.BodyHandlers.ofString());

		if (response.statusCode() != 200) {
			if (response.body().contains("invalid_grant")) {
				throw new DriveException(401, "Seu login do Google expirou. Clique em \"Conta Google\" e entre de novo.");
			}
			if (response.body().contains("invalid_client")) {
				throw new DriveException(response.statusCode(), "O Google não reconheceu a credencial (ID ou chave secreta do cliente).");
			}
			throw new DriveException(response.statusCode(), "Falha no login do Google (erro " + response.statusCode() + ").");
		}
		return JsonParser.parseString(response.body()).getAsJsonObject();
	}

	static String form(Map<String, String> params) {
		return params.entrySet().stream()
				.map(e -> e.getKey() + "=" + URLEncoder.encode(e.getValue(), StandardCharsets.UTF_8))
				.collect(Collectors.joining("&"));
	}

	private static String random(int bytes) {
		byte[] data = new byte[bytes];
		new SecureRandom().nextBytes(data);
		return Base64.getUrlEncoder().withoutPadding().encodeToString(data);
	}

	private static String challenge(String verifier) {
		try {
			return Base64.getUrlEncoder().withoutPadding().encodeToString(
					MessageDigest.getInstance("SHA-256").digest(verifier.getBytes(StandardCharsets.US_ASCII)));
		} catch (NoSuchAlgorithmException e) {
			throw new IllegalStateException(e);
		}
	}
}
