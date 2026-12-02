package org.example.ui;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.zip.GZIPInputStream;

/**
 * Sends a single hand-edited request for the Repeater. Unlike the proxies it does NOT follow
 * redirects (seeing the 3xx itself matters when testing) and reports which headers it had to drop.
 */
public final class HttpSender {

    /** Headers java.net.http.HttpClient refuses to let callers set; "accept-encoding" we set ourselves. */
    private static final Set<String> RESTRICTED = Set.of(
            "connection", "content-length", "expect", "host", "upgrade",
            "keep-alive", "transfer-encoding", "proxy-connection", "te", "trailer", "accept-encoding");

    private final HttpClient client = HttpClient.newBuilder()
            .version(HttpClient.Version.HTTP_1_1)
            .followRedirects(HttpClient.Redirect.NEVER)
            .connectTimeout(Duration.ofSeconds(15))
            .build();

    public record Response(int status, Map<String, List<String>> headers, byte[] body,
                           long durationMs, List<String> skippedHeaders) {
    }

    public Response send(String method, String url, String headersText, String body)
            throws IOException, InterruptedException {

        String verb = method.trim().toUpperCase();
        byte[] bodyBytes = body == null ? new byte[0] : body.getBytes(StandardCharsets.UTF_8);
        boolean bodyAllowed = !(verb.equals("GET") || verb.equals("HEAD"));
        HttpRequest.BodyPublisher publisher = (bodyBytes.length > 0 && bodyAllowed)
                ? HttpRequest.BodyPublishers.ofByteArray(bodyBytes)
                : HttpRequest.BodyPublishers.noBody();

        HttpRequest.Builder builder = HttpRequest.newBuilder()
                .uri(URI.create(url.trim()))
                .timeout(Duration.ofSeconds(30))
                .method(verb, publisher)
                .header("Accept-Encoding", "gzip");

        List<String> skipped = new ArrayList<>();
        for (String rawLine : headersText.split("\n")) {
            String line = rawLine.strip();
            if (line.isEmpty() || line.startsWith("#")) continue;
            int colon = line.indexOf(':');
            if (colon <= 0) continue;
            String name = line.substring(0, colon).strip();
            String value = line.substring(colon + 1).strip();
            if (name.isEmpty() || name.startsWith(":")) continue;
            if (RESTRICTED.contains(name.toLowerCase())) {
                skipped.add(name);
                continue;
            }
            try {
                builder.header(name, value);
            } catch (IllegalArgumentException e) {
                skipped.add(name);
            }
        }

        long start = System.currentTimeMillis();
        HttpResponse<byte[]> response = client.send(builder.build(), HttpResponse.BodyHandlers.ofByteArray());
        long duration = System.currentTimeMillis() - start;

        byte[] responseBody = response.body();
        if (response.headers().firstValue("Content-Encoding").orElse("").equalsIgnoreCase("gzip")
                && responseBody.length > 0) {
            try (GZIPInputStream gis = new GZIPInputStream(new ByteArrayInputStream(responseBody))) {
                responseBody = gis.readAllBytes();
            } catch (IOException ignored) {
                // Leave the body as-is if it isn't valid gzip.
            }
        }

        return new Response(response.statusCode(), response.headers().map(), responseBody, duration, skipped);
    }

    /** Turns a captured header map into editable "Key: Value" lines, skipping pseudo/stale headers. */
    public static String headersToText(Map<String, List<String>> headers) {
        StringBuilder sb = new StringBuilder();
        if (headers == null) return "";
        headers.forEach((key, values) -> {
            if (key == null || key.startsWith(":")) return;
            if (key.equalsIgnoreCase("content-length")) return; // recomputed on send
            for (String value : values) {
                sb.append(key).append(": ").append(value).append('\n');
            }
        });
        return sb.toString();
    }
}
