package dev.selfhost.drive;

import com.google.gson.JsonParser;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.Map;
import java.util.Random;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

/** Talks to a local server that behaves like Drive's resumable upload protocol, failures included. */
class DriveClientTest {
	@TempDir
	Path temp;
	HttpServer server;
	String base;
	DriveClient drive;
	final ByteArrayOutputStream received = new ByteArrayOutputStream();
	final AtomicInteger puts = new AtomicInteger();
	boolean corrupt;

	@BeforeEach
	void setUp() throws IOException {
		server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
		base = "http://127.0.0.1:" + server.getAddress().getPort();
		GoogleAuth auth = new GoogleAuth(null, "", "", "") {
			@Override
			public String accessToken() {
				return "test";
			}
		};
		drive = new DriveClient(HttpClient.newHttpClient(), auth, base + "/api", base + "/up");
		server.createContext("/up/files", x -> {
			x.getResponseHeaders().add("Location", base + "/session");
			reply(x, 200, "");
		});
		server.createContext("/session", this::session);
		server.start();
	}

	@AfterEach
	void tearDown() {
		server.stop(0);
	}

	private void session(HttpExchange x) throws IOException {
		byte[] body = x.getRequestBody().readAllBytes();
		String range = x.getRequestHeaders().getFirst("Content-Range");
		long total = Long.parseLong(range.substring(range.indexOf('/') + 1));
		if (!range.startsWith("bytes */")) {
			assertEquals(received.size(), Long.parseLong(range.substring(6, range.indexOf('-'))), "chunk starts where the server stopped");
			if (puts.incrementAndGet() == 2) {
				received.write(body, 0, 1 << 20); // connection trouble: only part of the chunk was stored
				reply(x, 503, "");
				return;
			}
			received.write(body);
		}
		if (received.size() == total) {
			reply(x, 200, file(corrupt ? "0".repeat(32) : md5(received.toByteArray()), total));
		} else {
			x.getResponseHeaders().add("Range", "bytes=0-" + (received.size() - 1));
			reply(x, 308, "");
		}
	}

	private static String file(String md5, long size) {
		return "{\"id\":\"f1\",\"name\":\"n\",\"createdTime\":\"2026-12-26T12:00:00.000Z\",\"modifiedTime\":\"2026-12-26T12:00:00.000Z\","
				+ "\"size\":\"" + size + "\",\"md5Checksum\":\"" + md5 + "\",\"ownedByMe\":true,\"properties\":{\"gen\":\"4\"}}";
	}

	private static String md5(byte[] data) {
		try {
			return HexFormat.of().formatHex(MessageDigest.getInstance("MD5").digest(data));
		} catch (Exception e) {
			throw new IllegalStateException(e);
		}
	}

	private static void reply(HttpExchange x, int status, String body) throws IOException {
		byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
		x.sendResponseHeaders(status, bytes.length == 0 ? -1 : bytes.length);
		x.getResponseBody().write(bytes);
		x.close();
	}

	private Path world(int size) throws IOException {
		byte[] data = new byte[size];
		new Random(1).nextBytes(data);
		return Files.write(temp.resolve("world.zip"), data);
	}

	@Test
	void resumesUploadAfterFailure() throws Exception {
		Path world = world(20 * 1024 * 1024 + 123);
		RemoteFile file = drive.upload("folder", "n", world, Map.of(), f -> { });
		assertArrayEquals(Files.readAllBytes(world), received.toByteArray());
		assertEquals("4", file.prop("gen"));
	}

	@Test
	void corruptedUploadIsRejectedAndRemoved() throws Exception {
		corrupt = true;
		AtomicInteger deletes = new AtomicInteger();
		server.createContext("/api/files/f1", x -> {
			if (x.getRequestMethod().equals("DELETE")) {
				deletes.incrementAndGet();
			}
			reply(x, 204, "");
		});
		Path world = world(1000);
		assertThrows(IOException.class, () -> drive.upload("folder", "n", world, Map.of(), f -> { }));
		assertEquals(1, deletes.get());
	}

	@Test
	void updateSendsPatchWithProperties() throws Exception {
		server.createContext("/api/files/f1", x -> {
			assertEquals("PATCH", x.getRequestMethod());
			assertEquals("closed", JsonParser.parseString(new String(x.getRequestBody().readAllBytes(), StandardCharsets.UTF_8))
					.getAsJsonObject().getAsJsonObject("properties").get("state").getAsString());
			reply(x, 200, file("", 0));
		});
		assertEquals("f1", drive.updateProperties("f1", Map.of("state", "closed")).id());
	}

	@Test
	void oldWorldFolderIsMovedAndRenamedOnlyByItsOwner() throws Exception {
		AtomicInteger patches = new AtomicInteger();
		server.createContext("/api/files", x -> reply(x, 200, "{\"files\":[{\"id\":\"main\"}]}"));
		server.createContext("/api/files/mine", x -> {
			if (x.getRequestMethod().equals("PATCH")) {
				patches.incrementAndGet();
				assertEquals("fields=id&addParents=main&removeParents=root", x.getRequestURI().getQuery());
				assertEquals("{\"name\":\"abc\"}", new String(x.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
			}
			reply(x, 200, "{\"id\":\"mine\",\"name\":\"Minecraft - Vila\",\"parents\":[\"root\"],\"ownedByMe\":true}");
		});
		server.createContext("/api/files/theirs", x -> {
			assertEquals("GET", x.getRequestMethod());
			reply(x, 200, "{\"name\":\"Minecraft - Vila\",\"ownedByMe\":false}");
		});
		drive.placeWorldFolder("mine", "abc");
		drive.placeWorldFolder("theirs", "abc");
		assertEquals(1, patches.get());
	}

	@Test
	void followsPagesWhenListing() throws Exception {
		server.createContext("/api/files", x -> {
			boolean second = x.getRequestURI().getRawQuery().contains("pageToken=abc");
			reply(x, 200, "{" + (second ? "" : "\"nextPageToken\":\"abc\",") + "\"files\":[" + file("", 1) + "]}");
		});
		assertEquals(2, drive.list("folder").size());
	}

	@Test
	void loginIgnoresForeignRequests() {
		HttpClient http = HttpClient.newHttpClient();
		IOException error = assertThrows(IOException.class, () -> GoogleAuth.login(http, "id", "secret", uri -> {
			Map<String, String> query = GoogleAuth.parseRequest("GET " + uri.getRawPath() + "?" + uri.getRawQuery() + " HTTP/1.1");
			assertEquals("S256", query.get("code_challenge_method"));
			String back = query.get("redirect_uri");
			Thread.startVirtualThread(() -> {
				try {
					HttpResponse<String> forged = http.send(HttpRequest.newBuilder(URI.create(back + "/?code=x&state=wrong")).build(),
							HttpResponse.BodyHandlers.ofString());
					assertEquals(404, forged.statusCode());
					http.send(HttpRequest.newBuilder(URI.create(back + "/?error=access_denied&state=" + query.get("state"))).build(),
							HttpResponse.BodyHandlers.ofString());
				} catch (Exception e) {
					throw new IllegalStateException(e);
				}
			});
		}));
		assertEquals("selfhostworlds.login.denied", error.getMessage());
	}
}
