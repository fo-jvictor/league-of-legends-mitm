package org.example.ui;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Base64;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class HarExporterTest {

    @Test
    void exportsEntriesWithRequestAndResponse(@TempDir File dir) throws Exception {
        RequestLog log = new RequestLog("OUT", "POST", "https://auth.riotgames.com/api/v1/authorization");
        log.setRequestHeaders(Map.of("Content-Type", List.of("application/json")));
        log.setRequestBody("{\"type\":\"auth\"}");
        log.setResponseHeaders(Map.of("Content-Type", List.of("application/json")));
        log.setResponseBody("{\"access_token\":\"eyJabc\"}");
        log.setStatusCode(200);

        File out = new File(dir, "cap.har");
        HarExporter.export(out, List.of(log));

        JSONObject har = new JSONObject(Files.readString(out.toPath(), StandardCharsets.UTF_8));
        JSONObject logObj = har.getJSONObject("log");
        assertEquals("1.2", logObj.getString("version"));

        JSONArray entries = logObj.getJSONArray("entries");
        assertEquals(1, entries.length());
        JSONObject entry = entries.getJSONObject(0);

        JSONObject req = entry.getJSONObject("request");
        assertEquals("POST", req.getString("method"));
        assertEquals("https://auth.riotgames.com/api/v1/authorization", req.getString("url"));
        assertEquals("{\"type\":\"auth\"}", req.getJSONObject("postData").getString("text"));

        JSONObject res = entry.getJSONObject("response");
        assertEquals(200, res.getInt("status"));
        assertTrue(res.getJSONObject("content").getString("text").contains("access_token"));
    }

    @Test
    void binaryResponseIsBase64Encoded(@TempDir File dir) throws Exception {
        byte[] binary = {0x1f, (byte) 0x8b, 0x08, 0x00, 0x00, 0x01, 0x02, 0x03, 0x00, 0x00}; // gzip magic + NUL
        RequestLog log = new RequestLog("OUT", "GET", "https://telemetry.x.pvp.net/e");
        log.setResponseBodyBytes(binary);
        log.setStatusCode(200);

        File out = new File(dir, "bin.har");
        HarExporter.export(out, List.of(log));

        JSONObject content = new JSONObject(Files.readString(out.toPath(), StandardCharsets.UTF_8))
                .getJSONObject("log").getJSONArray("entries").getJSONObject(0)
                .getJSONObject("response").getJSONObject("content");

        assertEquals("base64", content.getString("encoding"));
        assertArrayEquals(binary, Base64.getDecoder().decode(content.getString("text")));
    }

    @Test
    void pendingRequestStillExports(@TempDir File dir) throws Exception {
        RequestLog log = new RequestLog("OUT", "GET", "https://x.pvp.net/pending");

        File out = new File(dir, "pending.har");
        HarExporter.export(out, List.of(log));

        JSONObject entry = new JSONObject(Files.readString(out.toPath(), StandardCharsets.UTF_8))
                .getJSONObject("log").getJSONArray("entries").getJSONObject(0);
        assertEquals(0, entry.getJSONObject("response").getInt("status"));
        assertEquals(0, entry.getLong("time"));
    }
}
