package org.example.proxy;

import org.example.lifecycle.ProxyLifecycleManager;

import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Finds http(s) URLs in a text (system.yaml or a clientconfig JSON), starts a local reverse proxy
 * for each host and replaces the URL with the local proxy address.
 */
public final class UrlRewriter {

    private static final Pattern URL_PATTERN = Pattern.compile("https?://(www\\.)?[-a-zA-Z0-9@:%._+~#=]{1,256}");

    /** Hosts (substrings) that are left untouched. */
    private static final List<String> EXCLUDED = List.of(
            "localhost",
            "127.0.0.1",
            "riotcdn",
            "clientconfig.rpg.riotgames.com",
            "youtube.com",
            "%1",
            "shared.",
            "vivox",
            "pbr.leagueoflegends.com",
            "support.riotgames.com",
            "vts.si",
            "lienminh.vnggames.com",
            "legal.kr.riotgames.com",
            "www.riotgames.com",
            "riot.com",
            "login.playersupport.riotgames.com",
            "status.riotgames.com",
            "parents.riotgames.com",
            "recovery.riotgames.com",
            "update-account.riotgames.com"
    );

    private UrlRewriter() {
    }

    public static boolean isExcluded(String url) {
        String lower = url.toLowerCase();
        for (String excluded : EXCLUDED) {
            if (lower.contains(excluded)) {
                return true;
            }
        }
        return false;
    }

    public static String rewriteUrls(String text, String logPrefix) {
        Matcher matcher = URL_PATTERN.matcher(text);
        StringBuilder sb = new StringBuilder();
        while (matcher.find()) {
            String url = matcher.group(0);
            String replacement = url;

            if (!isExcluded(url)) {
                try {
                    int proxyPort = ProxyLifecycleManager.getInstance().getOrCreateProxyPort(url);
                    // The proxy itself logs "Listening on ... -> host" the first time it is created.
                    replacement = "http://127.0.0.1:" + proxyPort;
                } catch (Exception e) {
                    System.err.println(logPrefix + " Failed to create dynamic proxy for URL " + url + ": " + e.getMessage());
                }
            }
            matcher.appendReplacement(sb, Matcher.quoteReplacement(replacement));
        }
        matcher.appendTail(sb);
        return sb.toString();
    }
}
