package dev.selfhost.drive;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.RandomAccessFile;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.time.Instant;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.function.DoubleConsumer;

/** Minimal Google Drive v3 REST client. */
public final class DriveClient implements RemoteStore {
	private static final String FIELDS = "id,name,createdTime,modifiedTime,size,md5Checksum,ownedByMe,properties";
	private static final int CHUNK = 8 * 1024 * 1024; // must be a multiple of 256 KiB
	private static final int ATTEMPTS = 5;
	private static final String MAIN_FOLDER = "Self-Host Worlds";

	private final HttpClient http;
	private final GoogleAuth auth;
	private final String api;
	private final String uploadApi;
	private volatile Duration clockOffset = Duration.ZERO;

	public DriveClient(HttpClient http, GoogleAuth auth) {
		this(http, auth, "https://www.googleapis.com/drive/v3", "https://www.googleapis.com/upload/drive/v3");
	}

	DriveClient(HttpClient http, GoogleAuth auth, String api, String uploadApi) {
		this.http = http;
		this.auth = auth;
		this.api = api;
		this.uploadApi = uploadApi;
	}

	/** Client for a local stand-in of Drive that needs no sign-in. */
	public static DriveClient forTesting(HttpClient http, String base) {
		return new DriveClient(http, new GoogleAuth(http, "", "", "") {
			@Override
			public synchronized String accessToken() {
				return "test";
			}
		}, base + "/api", base + "/up");
	}

	@Override
	public Instant serverTime() {
		return Instant.now().plus(clockOffset);
	}

	@Override
	public String createFolder(String parentId, String name, Map<String, String> properties) throws IOException, InterruptedException {
		JsonObject meta = metadata(parentId, name, properties);
		meta.addProperty("mimeType", "application/vnd.google-apps.folder");
		return json(request(api + "/files?fields=id").POST(body(meta))).get("id").getAsString();
	}

	/** E-mail of the signed-in account. */
	public String email() throws IOException, InterruptedException {
		return json(request(api + "/about?fields=user(emailAddress)").GET()).getAsJsonObject("user").get("emailAddress").getAsString();
	}

	/** The private folder that holds every world this account shares, created on first use. */
	public String mainFolder() throws IOException, InterruptedException {
		JsonArray found = json(request(api + "/files?" + GoogleAuth.form(Map.of(
				"q", "properties has { key='shw' and value='main' } and 'me' in owners and trashed = false",
				"orderBy", "createdTime",
				"fields", "files(id)"))).GET()).getAsJsonArray("files");
		return found.isEmpty() ? createFolder(null, MAIN_FOLDER, Map.of("shw", "main"))
				: found.get(0).getAsJsonObject().get("id").getAsString();
	}

	@Override
	public void move(String fileId, String fromFolderId, String toFolderId) throws IOException, InterruptedException {
		json(request(api + "/files/" + fileId + "?fields=id&addParents=" + toFolderId + "&removeParents=" + fromFolderId)
				.method("PATCH", body(new JsonObject())));
	}

	@Override
	public void writeJson(String fileId, String json) throws IOException, InterruptedException {
		json(request(uploadApi + "/files/" + fileId + "?uploadType=media&fields=id")
				.method("PATCH", HttpRequest.BodyPublishers.ofString(json)));
	}

	@Override
	public void placeWorldFolder(String folderId, String name) throws IOException, InterruptedException {
		JsonObject folder = json(request(api + "/files/" + folderId + "?fields=name,parents,ownedByMe").GET());
		if (!folder.get("ownedByMe").getAsBoolean()) {
			return;
		}
		String main = mainFolder();
		List<String> parents = new ArrayList<>();
		if (folder.has("parents")) {
			folder.getAsJsonArray("parents").forEach(p -> parents.add(p.getAsString()));
		}
		String query = "?fields=id";
		if (!parents.contains(main)) {
			query += "&addParents=" + main + (parents.isEmpty() ? "" : "&removeParents=" + String.join(",", parents));
		}
		JsonObject rename = new JsonObject();
		rename.addProperty("name", name);
		json(request(api + "/files/" + folderId + query).method("PATCH", body(rename)));
	}

	/** Gives a friend's Google account write access to the world folder. */
	public void share(String folderId, String email) throws IOException, InterruptedException {
		JsonObject permission = new JsonObject();
		permission.addProperty("type", "user");
		permission.addProperty("role", "writer");
		permission.addProperty("emailAddress", email);
		json(request(api + "/files/" + folderId + "/permissions?sendNotificationEmail=false&fields=id").POST(body(permission)));
	}

	@Override
	public List<RemoteFile> list(String folderId) throws IOException, InterruptedException {
		List<RemoteFile> files = new ArrayList<>();
		String page = null;
		do {
			Map<String, String> query = new HashMap<>(Map.of(
					"q", "'" + folderId + "' in parents and trashed = false",
					"fields", "nextPageToken,files(" + FIELDS + ")",
					"pageSize", "200"));
			if (page != null) {
				query.put("pageToken", page);
			}
			JsonObject json = json(request(api + "/files?" + GoogleAuth.form(query)).GET());
			for (JsonElement file : json.getAsJsonArray("files")) {
				files.add(parse(file.getAsJsonObject()));
			}
			page = json.has("nextPageToken") ? json.get("nextPageToken").getAsString() : null;
		} while (page != null);
		return files;
	}

	@Override
	public RemoteFile createEmpty(String folderId, String name, Map<String, String> properties) throws IOException, InterruptedException {
		return parse(json(request(api + "/files?fields=" + FIELDS).POST(body(metadata(folderId, name, properties)))));
	}

	@Override
	public RemoteFile updateProperties(String fileId, Map<String, String> properties) throws IOException, InterruptedException {
		return parse(json(request(api + "/files/" + fileId + "?fields=" + FIELDS)
				.method("PATCH", body(metadata(null, null, properties)))));
	}

	@Override
	public void delete(String fileId) throws IOException, InterruptedException {
		try {
			send(request(api + "/files/" + fileId).DELETE(), HttpResponse.BodyHandlers.ofString());
		} catch (DriveException e) {
			if (e.status() != 404) {
				throw e;
			}
		}
	}

	@Override
	public RemoteFile upload(String folderId, String name, Path source, Map<String, String> properties, DoubleConsumer progress)
			throws IOException, InterruptedException {
		long size = Files.size(source);
		HttpResponse<String> start = send(request(uploadApi + "/files?uploadType=resumable&fields=" + FIELDS)
				.header("X-Upload-Content-Length", Long.toString(size))
				.header("X-Upload-Content-Type", "application/zip")
				.POST(body(metadata(folderId, name, properties))), HttpResponse.BodyHandlers.ofString());
		URI session = URI.create(start.headers().firstValue("Location")
				.orElseThrow(() -> new IOException("O Google não iniciou o envio do mundo.")));

		try (RandomAccessFile file = new RandomAccessFile(source.toFile(), "r")) {
			long offset = 0;
			int failures = 0;
			boolean askOffset = false;

			while (true) {
				HttpRequest.Builder request = HttpRequest.newBuilder(session).timeout(Duration.ofMinutes(5));
				if (askOffset) {
					request.header("Content-Range", "bytes */" + size).PUT(HttpRequest.BodyPublishers.noBody());
				} else {
					byte[] chunk = new byte[(int) Math.min(CHUNK, size - offset)];
					file.seek(offset);
					file.readFully(chunk);
					request.header("Content-Range", "bytes " + offset + "-" + (offset + chunk.length - 1) + "/" + size)
							.PUT(HttpRequest.BodyPublishers.ofByteArray(chunk));
				}

				HttpResponse<String> response;
				try {
					response = http.send(request.build(), HttpResponse.BodyHandlers.ofString());
				} catch (IOException e) {
					if (++failures >= ATTEMPTS) {
						throw e;
					}
					backoff(failures);
					askOffset = true;
					continue;
				}

				int status = response.statusCode();
				if (status == 200 || status == 201) {
					RemoteFile uploaded = parse(JsonParser.parseString(response.body()).getAsJsonObject());
					if (!uploaded.md5().isEmpty() && !uploaded.md5().equals(md5(source))) {
						delete(uploaded.id());
						throw new IOException("O mundo chegou corrompido ao Drive. Tente enviar de novo.");
					}
					progress.accept(1);
					return uploaded;
				} else if (status == 308) {
					// "Range: bytes=0-N" says how much Google has stored so far; absent means nothing.
					long stored = response.headers().firstValue("Range")
							.map(r -> Long.parseLong(r.substring(r.lastIndexOf('-') + 1)) + 1).orElse(0L);
					if (stored > offset) {
						failures = 0;
					} else if (!askOffset && ++failures >= ATTEMPTS) {
						throw new IOException("O envio do mundo não avança. Tente de novo.");
					}
					offset = stored;
					askOffset = false;
					progress.accept((double) offset / size);
				} else if ((status >= 500 || status == 429) && ++failures < ATTEMPTS) {
					backoff(failures);
					askOffset = true;
				} else {
					throw error(status, response.body());
				}
			}
		}
	}

	@Override
	public void download(RemoteFile remote, Path target, DoubleConsumer progress) throws IOException, InterruptedException {
		for (int attempt = 1; ; attempt++) {
			try {
				HttpResponse<InputStream> response = send(request(api + "/files/" + remote.id() + "?alt=media")
						.timeout(Duration.ofMinutes(5)), HttpResponse.BodyHandlers.ofInputStream());
				try (InputStream in = response.body(); OutputStream out = Files.newOutputStream(target)) {
					byte[] buffer = new byte[1 << 16];
					long done = 0;
					int read;
					while ((read = in.read(buffer)) != -1) {
						if (Thread.interrupted()) {
							throw new InterruptedException();
						}
						out.write(buffer, 0, read);
						done += read;
						progress.accept(remote.size() > 0 ? (double) done / remote.size() : 0);
					}
				}
				if (!remote.md5().isEmpty() && !remote.md5().equals(md5(target))) {
					throw new IOException("O mundo baixado veio corrompido.");
				}
				return;
			} catch (DriveException e) {
				throw e;
			} catch (IOException e) {
				if (attempt >= 3) {
					throw e;
				}
				backoff(attempt);
			}
		}
	}

	private HttpRequest.Builder request(String url) {
		return HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(30));
	}

	private static HttpRequest.BodyPublisher body(JsonObject json) {
		return HttpRequest.BodyPublishers.ofString(json.toString());
	}

	private JsonObject json(HttpRequest.Builder request) throws IOException, InterruptedException {
		return JsonParser.parseString(send(request, HttpResponse.BodyHandlers.ofString()).body()).getAsJsonObject();
	}

	private <T> HttpResponse<T> send(HttpRequest.Builder request, HttpResponse.BodyHandler<T> handler)
			throws IOException, InterruptedException {
		for (int attempt = 1; ; attempt++) {
			HttpResponse<T> response = http.send(request.copy()
					.header("Authorization", "Bearer " + auth.accessToken())
					.header("Content-Type", "application/json; charset=UTF-8").build(), handler);
			response.headers().firstValue("Date").ifPresent(date -> clockOffset = Duration.between(Instant.now(),
					ZonedDateTime.parse(date, DateTimeFormatter.RFC_1123_DATE_TIME).toInstant()));

			int status = response.statusCode();
			if (status / 100 == 2) {
				return response;
			}
			String body = response.body() instanceof InputStream in ? readAndClose(in) : String.valueOf(response.body());
			boolean retry = status >= 500 || status == 429 || status == 401 && attempt == 1
					|| status == 403 && body.contains("ateLimitExceeded");
			if (!retry || attempt >= ATTEMPTS) {
				throw error(status, body);
			}
			if (status == 401) {
				auth.invalidate();
			} else {
				backoff(attempt);
			}
		}
	}

	private static String readAndClose(InputStream in) throws IOException {
		try (in) {
			return new String(in.readNBytes(1 << 16), java.nio.charset.StandardCharsets.UTF_8);
		}
	}

	private static void backoff(int attempt) throws InterruptedException {
		Thread.sleep(1000L << Math.min(attempt - 1, 4));
	}

	private static DriveException error(int status, String body) {
		String message;
		if (body.contains("storageQuotaExceeded")) {
			message = "Seu Google Drive está cheio. Libere espaço e tente de novo.";
		} else if (body.contains("accessNotConfigured") || body.contains("SERVICE_DISABLED")) {
			message = "A Google Drive API não está ativada no projeto do Google Cloud.";
		} else if (status == 401) {
			message = "Seu login do Google expirou. Clique em \"Conta Google\" e entre de novo.";
		} else if (status == 403 || status == 404) {
			message = "Sua conta Google não tem acesso a este mundo. Peça ao dono para convidar o seu e-mail.";
		} else {
			message = "O Google Drive respondeu com erro " + status + ".";
		}
		return new DriveException(status, message);
	}

	private static JsonObject metadata(String folderId, String name, Map<String, String> properties) {
		JsonObject meta = new JsonObject();
		if (name != null) {
			meta.addProperty("name", name);
		}
		if (folderId != null) {
			JsonArray parents = new JsonArray();
			parents.add(folderId);
			meta.add("parents", parents);
			meta.addProperty("mimeType", "application/octet-stream");
		}
		JsonObject props = new JsonObject();
		properties.forEach(props::addProperty);
		meta.add("properties", props);
		return meta;
	}

	private static RemoteFile parse(JsonObject json) {
		Map<String, String> properties = new HashMap<>();
		if (json.has("properties")) {
			json.getAsJsonObject("properties").entrySet().forEach(e -> properties.put(e.getKey(), e.getValue().getAsString()));
		}
		return new RemoteFile(json.get("id").getAsString(), json.get("name").getAsString(),
				Instant.parse(json.get("createdTime").getAsString()), Instant.parse(json.get("modifiedTime").getAsString()),
				json.has("size") ? json.get("size").getAsLong() : 0,
				json.has("md5Checksum") ? json.get("md5Checksum").getAsString() : "",
				json.has("ownedByMe") && json.get("ownedByMe").getAsBoolean(), properties);
	}

	private static String md5(Path file) throws IOException {
		try (InputStream in = Files.newInputStream(file)) {
			MessageDigest digest = MessageDigest.getInstance("MD5");
			byte[] buffer = new byte[1 << 16];
			int read;
			while ((read = in.read(buffer)) != -1) {
				digest.update(buffer, 0, read);
			}
			return HexFormat.of().formatHex(digest.digest());
		} catch (NoSuchAlgorithmException e) {
			throw new IllegalStateException(e);
		}
	}
}
