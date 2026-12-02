package org.example.ui;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The filter DSL drives what the operator sees; a regression here hides or misclassifies traffic. */
class RequestFilterTest {

    private static RequestLog log(String method, String url, int status) {
        RequestLog log = new RequestLog("OUT", method, url);
        if (status != -1) {
            log.setStatusCode(status);
        }
        return log;
    }

    @Test
    void hostPathMethodTerms() {
        RequestLog log = log("POST", "https://auth.riotgames.com/api/v1/token", 200);
        assertTrue(RequestFilter.parse("host:auth").test(log));
        assertTrue(RequestFilter.parse("host:riotgames").test(log));
        assertFalse(RequestFilter.parse("host:pvp.net").test(log));
        assertTrue(RequestFilter.parse("path:/token").test(log));
        assertTrue(RequestFilter.parse("method:post").test(log));
        assertFalse(RequestFilter.parse("method:get").test(log));
    }

    @Test
    void statusPrefixAndPending() {
        assertTrue(RequestFilter.parse("status:2").test(log("GET", "https://x.pvp.net/a", 204)));
        assertTrue(RequestFilter.parse("status:40").test(log("GET", "https://x.pvp.net/a", 403)));
        assertFalse(RequestFilter.parse("status:5").test(log("GET", "https://x.pvp.net/a", 200)));
        assertTrue(RequestFilter.parse("status:pending").test(log("GET", "https://x.pvp.net/a", -1)));
        assertFalse(RequestFilter.parse("status:pending").test(log("GET", "https://x.pvp.net/a", 200)));
    }

    @Test
    void freeTextSearchesUrlHeadersAndBodies() {
        RequestLog log = log("POST", "https://auth.riotgames.com/login", 200);
        log.setRequestBody("{\"username\":\"riot\",\"password\":\"x\"}");
        assertTrue(RequestFilter.parse("username").test(log));
        assertTrue(RequestFilter.parse("LOGIN").test(log)); // case-insensitive
        assertFalse(RequestFilter.parse("nonexistent-token").test(log));
    }

    @Test
    void negationAndAndingOfTerms() {
        RequestLog auth = log("GET", "https://auth.riotgames.com/a", 200);
        RequestLog cdn = log("GET", "https://riotcdn.net/a", 200);
        assertTrue(RequestFilter.parse("-host:riotcdn").test(auth));
        assertFalse(RequestFilter.parse("-host:riotcdn").test(cdn));
        // all terms must match
        assertTrue(RequestFilter.parse("host:auth method:get").test(auth));
        assertFalse(RequestFilter.parse("host:auth method:post").test(auth));
    }

    @Test
    void flagTermUsesTriage() {
        RequestLog withAuth = log("GET", "https://auth.riotgames.com/a", 200);
        withAuth.setRequestHeaders(Map.of("Authorization", List.of("Bearer xyz")));
        assertTrue(RequestFilter.parse("flag:auth").test(withAuth));
        assertTrue(RequestFilter.parse("flag:any").test(withAuth));

        RequestLog plain = log("GET", "https://x.pvp.net/ping", 200);
        assertTrue(RequestFilter.parse("flag:none").test(plain));
        assertFalse(RequestFilter.parse("flag:auth").test(plain));
    }

    @Test
    void emptyQueryMatchesEverything() {
        assertTrue(RequestFilter.parse("   ").test(log("GET", "https://x.pvp.net/a", 200)));
    }
}
