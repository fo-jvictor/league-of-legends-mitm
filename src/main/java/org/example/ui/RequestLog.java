package org.example.ui;

import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;

/**
 * One intercepted HTTP request. Written by proxy threads, read by the Swing thread,
 * so the mutable fields are volatile.
 */
public class RequestLog {

    private static final AtomicLong SEQUENCE = new AtomicLong();

    private final long sequence;
    private final String id;
    private final long timestamp;
    private final String direction; // "IN" or "OUT"
    private final String method;
    private final String url;
    private final String host;
    private final String path;

    private volatile int statusCode = -1; // -1 indicates pending/loading
    private volatile long responseTimestamp = -1;
    private volatile Map<String, List<String>> requestHeaders = Collections.emptyMap();
    private volatile String requestBody = "";
    private volatile Map<String, List<String>> responseHeaders = Collections.emptyMap();
    private volatile String responseBody = "";
    private volatile long responseSize = -1;

    // Raw bytes as captured, so binary bodies (protobuf, compressed, telemetry) can be decoded
    // faithfully. null when the body came in as plain text (e.g. an error message). The String
    // fields above stay as a best-effort UTF-8 view for search/filter/text display.
    private volatile byte[] requestBodyBytes;
    private volatile byte[] responseBodyBytes;

    // Pretty-printed bodies, computed once on demand by the UI (null = not computed yet).
    private volatile String formattedRequestBody;
    private volatile String formattedResponseBody;

    // Auto-triage flags, computed lazily (-1 = not computed yet); reset when the response changes.
    private volatile int flags = -1;

    // True when a Match & Replace rule rewrote this request and/or its response.
    private volatile boolean matchReplaceApplied = false;

    public RequestLog(String direction, String method, String url) {
        this.sequence = SEQUENCE.incrementAndGet();
        this.id = UUID.randomUUID().toString();
        this.timestamp = System.currentTimeMillis();
        this.direction = direction;
        this.method = method;
        this.url = url;

        // Split manually instead of URI.create: Riot URLs may contain characters URI rejects (e.g. '<', '|').
        String rest = url;
        int scheme = rest.indexOf("://");
        if (scheme != -1) {
            rest = rest.substring(scheme + 3);
        }
        int pathStart = indexOfAny(rest, "/?#");
        this.host = pathStart == -1 ? rest : rest.substring(0, pathStart);
        String parsedPath = pathStart == -1 ? "/" : rest.substring(pathStart);
        this.path = parsedPath.startsWith("/") ? parsedPath : "/" + parsedPath;
    }

    private static int indexOfAny(String s, String chars) {
        for (int i = 0; i < s.length(); i++) {
            if (chars.indexOf(s.charAt(i)) != -1) return i;
        }
        return -1;
    }

    public long getSequence() {
        return sequence;
    }

    public String getId() {
        return id;
    }

    public long getTimestamp() {
        return timestamp;
    }

    public String getDirection() {
        return direction;
    }

    public String getMethod() {
        return method;
    }

    public String getUrl() {
        return url;
    }

    public String getHost() {
        return host;
    }

    public String getPath() {
        return path;
    }

    public int getStatusCode() {
        return statusCode;
    }

    /** Also records when the response arrived (used for the duration). */
    public void setStatusCode(int statusCode) {
        this.statusCode = statusCode;
        if (responseTimestamp == -1) {
            responseTimestamp = System.currentTimeMillis();
        }
    }

    /** Milliseconds between request and response, or -1 while pending. */
    public long getDurationMs() {
        long end = responseTimestamp;
        return end == -1 ? -1 : end - timestamp;
    }

    public Map<String, List<String>> getRequestHeaders() {
        return requestHeaders;
    }

    public void setRequestHeaders(Map<String, List<String>> requestHeaders) {
        this.requestHeaders = requestHeaders != null ? requestHeaders : Collections.emptyMap();
    }

    public String getRequestBody() {
        return requestBody;
    }

    public void setRequestBody(String requestBody) {
        this.requestBody = requestBody != null ? requestBody : "";
        this.requestBodyBytes = null;
        this.formattedRequestBody = null;
    }

    /** Stores the request body as raw bytes; the String view is derived (best-effort UTF-8). */
    public void setRequestBodyBytes(byte[] bytes) {
        this.requestBodyBytes = bytes;
        this.requestBody = bytes != null ? new String(bytes, StandardCharsets.UTF_8) : "";
        this.formattedRequestBody = null;
    }

    public byte[] getRequestBodyBytes() {
        return requestBodyBytes;
    }

    public Map<String, List<String>> getResponseHeaders() {
        return responseHeaders;
    }

    public void setResponseHeaders(Map<String, List<String>> responseHeaders) {
        this.responseHeaders = responseHeaders != null ? responseHeaders : Collections.emptyMap();
        this.flags = -1;
    }

    public String getResponseBody() {
        return responseBody;
    }

    public void setResponseBody(String responseBody) {
        this.responseBody = responseBody != null ? responseBody : "";
        this.responseBodyBytes = null;
        this.responseSize = this.responseBody.getBytes(StandardCharsets.UTF_8).length;
        this.formattedResponseBody = null;
        this.flags = -1;
    }

    /** Stores the response body as raw bytes; the String view is derived (best-effort UTF-8). */
    public void setResponseBodyBytes(byte[] bytes) {
        this.responseBodyBytes = bytes;
        this.responseBody = bytes != null ? new String(bytes, StandardCharsets.UTF_8) : "";
        this.responseSize = bytes != null ? bytes.length : 0;
        this.formattedResponseBody = null;
        this.flags = -1;
    }

    public byte[] getResponseBodyBytes() {
        return responseBodyBytes;
    }

    /** Auto-triage flags ({@link RequestFlags}); computed once and cached. */
    public int getFlags() {
        int f = flags;
        if (f == -1) {
            f = RequestFlags.compute(this);
            flags = f;
        }
        return f;
    }

    public boolean isMatchReplaceApplied() {
        return matchReplaceApplied;
    }

    public void setMatchReplaceApplied(boolean matchReplaceApplied) {
        this.matchReplaceApplied = matchReplaceApplied;
    }

    /** Size in bytes of the (decoded) response body, or -1 if there is no response yet. */
    public long getResponseSize() {
        if (responseSize == -1 && statusCode != -1) {
            return 0;
        }
        return responseSize;
    }

    public String getFormattedRequestBody() {
        return formattedRequestBody;
    }

    public void setFormattedRequestBody(String formatted) {
        this.formattedRequestBody = formatted;
    }

    public String getFormattedResponseBody() {
        return formattedResponseBody;
    }

    public void setFormattedResponseBody(String formatted) {
        this.formattedResponseBody = formatted;
    }
}
