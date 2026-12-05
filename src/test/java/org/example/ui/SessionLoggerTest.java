package org.example.ui;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class SessionLoggerTest {

    @Test
    void lineMirrorsTheTableColumns() {
        RequestLog log = new RequestLog("OUT", "POST", "https://auth.riotgames.com/api/v1/authorization");
        log.setRequestHeaders(java.util.Map.of("Authorization", java.util.List.of("Bearer x")));
        log.setResponseBody("{\"access_token\":\"eyJabcdefghij\"}");
        log.setStatusCode(200);

        String line = SessionLogger.formatLine(log);

        assertTrue(line.contains("POST"), line);
        assertTrue(line.contains("200"), line);
        assertTrue(line.contains("auth.riotgames.com"), line);
        assertTrue(line.contains("/api/v1/authorization"), line);
        // flags: A (auth header sent) and T (token in body) should show
        assertTrue(line.contains("A"), line);
        assertTrue(line.contains("T"), line);
    }

    @Test
    void pendingShowsNoStatusNoFlags() {
        RequestLog log = new RequestLog("OUT", "GET", "https://x.pvp.net/plain");
        String line = SessionLogger.formatLine(log);

        assertTrue(line.contains("GET"), line);
        assertTrue(line.contains("..."), line); // pending marker
        assertFalse(line.contains("["), line);  // no flags bracket
    }
}
