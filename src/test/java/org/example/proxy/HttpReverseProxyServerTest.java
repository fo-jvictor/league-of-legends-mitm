package org.example.proxy;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * {@code cleanSetCookieHeader} must drop only Domain= and Secure so the local client keeps cookies
 * for 127.0.0.1 — stripping too much (or too little) breaks the authenticated session.
 */
class HttpReverseProxyServerTest {

    @Test
    void stripsDomainAndSecureKeepsTheRest() {
        assertEquals("ssid=abc; Path=/; HttpOnly",
                HttpReverseProxyServer.cleanSetCookieHeader(
                        "ssid=abc; Domain=riotgames.com; Path=/; Secure; HttpOnly"));
    }

    @Test
    void keepsCookieUntouchedWhenNoDomainOrSecure() {
        assertEquals("id=1; Path=/; HttpOnly",
                HttpReverseProxyServer.cleanSetCookieHeader("id=1; Path=/; HttpOnly"));
    }

    @Test
    void directiveMatchingIsCaseInsensitive() {
        assertEquals("id=1",
                HttpReverseProxyServer.cleanSetCookieHeader("id=1; domain=x.riotgames.com; SECURE"));
    }

    @Test
    void doesNotStripValuesThatMerelyContainSecure() {
        // "Secure" is removed only as a standalone attribute, never as part of a value.
        assertEquals("token=secure-value; Path=/",
                HttpReverseProxyServer.cleanSetCookieHeader("token=secure-value; Path=/"));
    }
}
