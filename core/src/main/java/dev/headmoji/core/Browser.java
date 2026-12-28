package dev.headmoji.core;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * Packs that can be installed: those in the jar, plus those of the index in the config.
 * An index is a JSON file, {"packs": [{"id", "name", "description", "version", "emojis", "icon", "file"}]}, with file relative to it.
 */
final class Browser {
	private static final int MAX_BYTES = 1 << 20;

	/** @param source where the file is; null: in the jar */
	record Entry(String id, String name, String description, int version, int emojis, @Nullable String icon, String file, @Nullable URI source) {
	}

	private final String agent;

	Browser(String version) {
		agent = "Headmoji/" + version;
	}

	/** The packs in the jar. */
	List<Entry> bundled() throws IOException {
		return parse(resource("index.json"), null);
	}

	List<Entry> remote(String index) throws IOException {
		URI uri;
		try {
			uri = URI.create(index);
		} catch (IllegalArgumentException e) {
			throw new IOException("not a URL: " + index, e);
		}
		return parse(download(uri), uri);
	}

	Pack fetch(Entry entry, List<String> problems) throws IOException {
		return Pack.read(entry.id(), entry.source() == null ? resource(entry.file()) : download(entry.source()), problems);
	}

	private static List<Entry> parse(String json, @Nullable URI index) throws IOException {
		List<Entry> entries = new ArrayList<>();
		try {
			JsonArray packs = JsonParser.parseString(json).getAsJsonObject().getAsJsonArray("packs");
			for (JsonElement element : packs) {
				JsonObject o = element.getAsJsonObject();
				String id = o.get("id").getAsString();
				if (!Pack.ID.matcher(id).matches()) continue;
				String file = o.has("file") ? o.get("file").getAsString() : id + ".yml";
				entries.add(new Entry(id, o.has("name") ? o.get("name").getAsString() : id, o.has("description") ? o.get("description").getAsString() : "",
						o.has("version") ? o.get("version").getAsInt() : 1, o.has("emojis") ? o.get("emojis").getAsInt() : 0,
						o.has("icon") ? o.get("icon").getAsString() : null, file, index == null ? null : index.resolve(file)));
			}
		} catch (RuntimeException e) {
			throw new IOException("not a pack index: " + e.getMessage(), e);
		}
		return entries;
	}

	private static String resource(String name) throws IOException {
		try (InputStream in = Browser.class.getResourceAsStream("/packs/" + name)) {
			if (in == null) throw new IOException("no such file: " + name);
			return new String(in.readAllBytes(), StandardCharsets.UTF_8);
		}
	}

	private String download(URI uri) throws IOException {
		if (!"https".equals(uri.getScheme()) && !"http".equals(uri.getScheme())) throw new IOException("not a web address: " + uri);
		try (HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).followRedirects(HttpClient.Redirect.NORMAL).build()) {
			HttpRequest request = HttpRequest.newBuilder(uri).timeout(Duration.ofSeconds(20)).header("User-Agent", agent).build();
			HttpResponse<InputStream> response = client.send(request, HttpResponse.BodyHandlers.ofInputStream());
			try (InputStream in = response.body()) {
				if (response.statusCode() != 200) throw new IOException("HTTP " + response.statusCode() + " from " + uri);
				byte[] bytes = in.readNBytes(MAX_BYTES + 1);
				if (bytes.length > MAX_BYTES) throw new IOException("larger than 1 MB: " + uri);
				return new String(bytes, StandardCharsets.UTF_8);
			}
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			throw new IOException("interrupted", e);
		} catch (IllegalArgumentException e) {
			throw new IOException("not a web address: " + uri, e);
		}
	}
}
