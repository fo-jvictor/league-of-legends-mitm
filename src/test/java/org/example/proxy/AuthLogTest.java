package org.example.proxy;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class AuthLogTest {

    private static final String JWT =
            "eyJhbGciOiJSUzI1NiJ9.eyJzdWIiOiJhYmMiLCJpc3MiOiJyaW90In0.c2lnbmF0dXJlX3NlY3JldA";

    @Test
    void disabledByDefault() {
        // No -Dauth.debug set in the test JVM.
        assertFalse(AuthLog.enabled());
    }

    @Test
    void sensitiveHeadersAreRedacted() {
        String out = AuthLog.maskHeader("Authorization", List.of("Bearer " + JWT));
        assertFalse(out.contains(JWT), out);
        assertTrue(out.contains("redacted"), out);

        assertFalse(AuthLog.maskHeader("Cookie", List.of("sid=abc123; csid=xyz")).contains("abc123"));
    }

    @Test
    void nonSensitiveHeadersPassThrough() {
        String out = AuthLog.maskHeader("Content-Type", List.of("application/json"));
        assertTrue(out.contains("application/json"), out);
    }

    @Test
    void bodyJwtsAndSecretsAreMasked() {
        String body = "{\"access_token\":\"" + JWT + "\",\"password\":\"hunter2\",\"region\":\"BR1\"}";
        String out = AuthLog.maskBody(body);

        assertFalse(out.contains(JWT), "JWT leaked: " + out);
        assertFalse(out.contains("hunter2"), "password leaked: " + out);
        assertTrue(out.contains("BR1"), "non-secret field should survive: " + out);
        assertTrue(out.contains("redacted") || out.contains("***"), out);
    }

    @Test
    void bareJwtInFreeTextIsMasked() {
        String out = AuthLog.maskBody("Outgoing Body: Bearer " + JWT + " end");
        assertFalse(out.contains(JWT), out);
        assertTrue(out.startsWith("Outgoing Body: Bearer eyJ"), out); // keeps a short prefix for context
    }
}
