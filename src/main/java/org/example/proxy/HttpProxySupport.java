package org.example.proxy;

import com.sun.net.httpserver.HttpExchange;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.net.URI;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.Set;
import java.util.zip.GZIPInputStream;

/**
 * Shared request/response plumbing for the HTTP proxies (ConfigProxyServer and HttpReverseProxyServer).
 */
final class HttpProxySupport {

    /**
     * Request headers that must not be copied to the upstream request:
     * - host/content-length/connection/expect/upgrade are restricted by java.net.http.HttpClient
     *   (setting them throws IllegalArgumentException);
     * - the others are hop-by-hop headers;
     * - accept-encoding is replaced with "gzip" because gzip is the only encoding we can decode.
     */
    private static final Set<String> SKIPPED_REQUEST_HEADERS = Set.of(
            "host", "content-length", "connection", "expect", "upgrade",
            "keep-alive", "proxy-connection", "te", "trailer", "transfer-encoding",
            "accept-encoding"
    );

    /** Response headers that no longer apply once we re-send a decoded body with a known length. */
    private static final Set<String> SKIPPED_RESPONSE_HEADERS = Set.of(
            "content-length", "transfer-encoding", "content-encoding", "connection", "keep-alive"
    );

    private HttpProxySupport() {
    }

    static boolean isSkippedRequestHeader(String name) {
        return name == null || SKIPPED_REQUEST_HEADERS.contains(name.toLowerCase());
    }

    static boolean isSkippedResponseHeader(String name) {
        return name == null || name.startsWith(":") || SKIPPED_RESPONSE_HEADERS.contains(name.toLowerCase());
    }

    /** Builds the upstream request, copying the client's headers except the ones listed above. */
    static HttpRequest buildUpstreamRequest(HttpExchange exchange, String targetUrl, byte[] body) {
        String method = exchange.getRequestMethod();
        HttpRequest.BodyPublisher publisher = body.length == 0
                ? HttpRequest.BodyPublishers.noBody()
                : HttpRequest.BodyPublishers.ofByteArray(body);

        HttpRequest.Builder builder = HttpRequest.newBuilder()
                .uri(URI.create(targetUrl))
                .method(method, publisher)
                .header("Accept-Encoding", "gzip");

        exchange.getRequestHeaders().forEach((key, values) -> {
            if (isSkippedRequestHeader(key)) {
                return;
            }
            for (String val : values) {
                builder.header(key, val);
            }
        });
        return builder.build();
    }

    /** Returns the response body with gzip removed (if the server used it). */
    static byte[] decodeBody(HttpResponse<byte[]> response, String logPrefix) {
        byte[] body = response.body();
        String encoding = response.headers().firstValue("Content-Encoding").orElse("");
        if (encoding.equalsIgnoreCase("gzip") && body.length > 0) {
            try (GZIPInputStream gis = new GZIPInputStream(new ByteArrayInputStream(body))) {
                return gis.readAllBytes();
            } catch (IOException e) {
                System.err.println(logPrefix + " Failed to decompress GZIP response: " + e.getMessage());
            }
        }
        return body;
    }

    /**
     * Sends status + body to the client. Uses -1 for "no body" (HEAD, 204, 304, empty body):
     * passing 0 to sendResponseHeaders means "chunked", not "empty".
     */
    static void sendResponse(HttpExchange exchange, int statusCode, byte[] body) throws IOException {
        boolean noBody = body.length == 0
                || exchange.getRequestMethod().equalsIgnoreCase("HEAD")
                || statusCode == 204 || statusCode == 304 || (statusCode >= 100 && statusCode < 200);

        exchange.sendResponseHeaders(statusCode, noBody ? -1 : body.length);
        try (OutputStream os = exchange.getResponseBody()) {
            if (!noBody) {
                os.write(body);
            }
        }
    }

    /** Best-effort 502 reply; headers may already have been sent, in which case we just close. */
    static void sendBadGateway(HttpExchange exchange) {
        try {
            exchange.sendResponseHeaders(502, -1);
        } catch (IOException | IllegalStateException ignored) {
            // Headers were already sent; nothing more we can tell the client.
        } finally {
            exchange.close();
        }
    }
}
