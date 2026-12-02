package org.example.proxy;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Guards the exclusion list: proxying a host that should be left alone (or vice-versa) breaks login. */
class UrlRewriterTest {

    @Test
    void excludesLocalCdnAndStaticRiotPages() {
        assertTrue(UrlRewriter.isExcluded("http://127.0.0.1:21123/config"));
        assertTrue(UrlRewriter.isExcluded("https://localhost/whatever"));
        assertTrue(UrlRewriter.isExcluded("https://riotcdn.net/channels/public/x.png"));
        assertTrue(UrlRewriter.isExcluded("https://clientconfig.rpg.riotgames.com/api/v1/config"));
        assertTrue(UrlRewriter.isExcluded("https://support.riotgames.com/hc/en-us"));
        assertTrue(UrlRewriter.isExcluded("https://status.riotgames.com/"));
        assertTrue(UrlRewriter.isExcluded("https://shared.na.a.pvp.net/x")); // "shared." excluded
    }

    @Test
    void includesRealApiHosts() {
        assertFalse(UrlRewriter.isExcluded("https://auth.riotgames.com/api/v1/authorization"));
        assertFalse(UrlRewriter.isExcluded("https://entitlements.auth.riotgames.com/api/token/v1"));
        assertFalse(UrlRewriter.isExcluded("https://pd.br1.a.pvp.net/account/v1/players"));
    }

    @Test
    void exclusionIsCaseInsensitive() {
        assertTrue(UrlRewriter.isExcluded("HTTPS://RIOTCDN.NET/a"));
    }

    @Test
    void rewriteLeavesOnlyExcludedUrlsUntouched() {
        // Text with excluded URLs only must come back unchanged and must not need the proxy manager.
        String text = "cdn=https://riotcdn.net/x local=http://127.0.0.1/y cfg=https://clientconfig.rpg.riotgames.com/z";
        assertEquals(text, UrlRewriter.rewriteUrls(text, "[test]"));
    }
}
