package org.example.ui;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Base64;
import java.util.List;
import java.util.Map;

/**
 * Exports captured requests as an <a href="http://www.softwareishard.com/blog/har-12-spec/">HAR 1.2</a>
 * file — the standard HTTP archive that Burp, Chrome DevTools and Fiddler can re-import. Carries full
 * fidelity (request/response headers + bodies), so it doubles as a full capture for later analysis.
 *
 * <p>Binary response bodies (protobuf, compressed, telemetry) are stored base64-encoded
 * ({@code content.encoding = "base64"}) so nothing is lost.
 */
public final class HarExporter {

    private static final DateTimeFormatter ISO = DateTimeFormatter.ISO_OFFSET_DATE_TIME;

    private HarExporter() {
    }

    public static void export(File file, List<RequestLog> logs) throws IOException {
        JSONArray entries = new JSONArray();
        for (RequestLog log : logs) {
            entries.put(entry(log));
        }

        JSONObject logObj = new JSONObject();
        logObj.put("version", "1.2");
        logObj.put("creator", new JSONObject()
                .put("name", "league-of-legends-mitm")
                .put("version", "1.0"));
        logObj.put("entries", entries);

        JSONObject har = new JSONObject();
        har.put("log", logObj);

        Files.writeString(file.toPath(), har.toString(2), StandardCharsets.UTF_8);
    }

    private static JSONObject entry(RequestLog log) {
        long dur = log.getDurationMs();
        long time = dur < 0 ? 0 : dur;

        JSONObject entry = new JSONObject();
        entry.put("startedDateTime",
                ISO.format(Instant.ofEpochMilli(log.getTimestamp()).atZone(ZoneId.systemDefault())));
        entry.put("time", time);
        entry.put("request", request(log));
        entry.put("response", response(log));
        entry.put("cache", new JSONObject());
        entry.put("timings", new JSONObject()
                .put("send", 0)
                .put("wait", time)
                .put("receive", 0));
        return entry;
    }

    private static JSONObject request(RequestLog log) {
        JSONObject req = new JSONObject();
        req.put("method", log.getMethod());
        req.put("url", log.getUrl());
        req.put("httpVersion", "HTTP/1.1");
        req.put("headers", headers(log.getRequestHeaders()));
        req.put("queryString", new JSONArray());
        req.put("cookies", new JSONArray());
        req.put("headersSize", -1);

        byte[] bytes = log.getRequestBodyBytes();
        String body = log.getRequestBody();
        long bodySize = bytes != null ? bytes.length
                : (body != null ? body.getBytes(StandardCharsets.UTF_8).length : 0);
        req.put("bodySize", bodySize);

        if (body != null && !body.isEmpty()) {
            JSONObject post = new JSONObject();
            post.put("mimeType", mime(log.getRequestHeaders(), "application/octet-stream"));
            post.put("text", body);
            req.put("postData", post);
        }
        return req;
    }

    private static JSONObject response(RequestLog log) {
        int status = log.getStatusCode();
        long size = log.getResponseSize();
        if (size < 0) {
            size = 0;
        }

        JSONObject res = new JSONObject();
        res.put("status", status == -1 ? 0 : status);
        res.put("statusText", "");
        res.put("httpVersion", "HTTP/1.1");
        res.put("headers", headers(log.getResponseHeaders()));
        res.put("cookies", new JSONArray());
        res.put("redirectURL", "");
        res.put("headersSize", -1);
        res.put("bodySize", size);

        JSONObject content = new JSONObject();
        content.put("size", size);
        content.put("mimeType", mime(log.getResponseHeaders(), "application/octet-stream"));
        byte[] bytes = log.getResponseBodyBytes();
        if (bytes != null && bytes.length > 0 && BodyDecoder.isBinary(bytes)) {
            content.put("encoding", "base64");
            content.put("text", Base64.getEncoder().encodeToString(bytes));
        } else {
            String body = log.getResponseBody();
            content.put("text", body == null ? "" : body);
        }
        res.put("content", content);
        return res;
    }

    private static JSONArray headers(Map<String, List<String>> map) {
        JSONArray arr = new JSONArray();
        if (map != null) {
            for (Map.Entry<String, List<String>> e : map.entrySet()) {
                if (e.getKey() == null) {
                    continue;
                }
                for (String value : e.getValue()) {
                    arr.put(new JSONObject()
                            .put("name", e.getKey())
                            .put("value", value == null ? "" : value));
                }
            }
        }
        return arr;
    }

    private static String mime(Map<String, List<String>> headers, String fallback) {
        if (headers != null) {
            for (Map.Entry<String, List<String>> e : headers.entrySet()) {
                if (e.getKey() != null && e.getKey().equalsIgnoreCase("content-type")
                        && !e.getValue().isEmpty()) {
                    return e.getValue().get(0);
                }
            }
        }
        return fallback;
    }
}
