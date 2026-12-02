package org.example.ui;

import java.util.List;
import java.util.Map;
import java.util.Set;

/** Builds a bash-style curl command (works in Git Bash / WSL; on PowerShell use curl.exe). */
public final class CurlBuilder {

    /** Headers that refer to the local proxy connection rather than the real request. */
    private static final Set<String> SKIPPED = Set.of("host", "content-length", "connection", "accept-encoding");

    private CurlBuilder() {
    }

    public static String toCurl(RequestLog log) {
        StringBuilder sb = new StringBuilder("curl");
        if (!log.getMethod().equalsIgnoreCase("GET")) {
            sb.append(" -X ").append(log.getMethod());
        }
        sb.append(' ').append(quote(log.getUrl()));

        boolean compressed = false;
        for (Map.Entry<String, List<String>> e : log.getRequestHeaders().entrySet()) {
            String key = e.getKey();
            if (key == null) continue;
            if (key.equalsIgnoreCase("accept-encoding")) {
                compressed = true;
            }
            if (SKIPPED.contains(key.toLowerCase())) continue;
            for (String value : e.getValue()) {
                sb.append(" \\\n  -H ").append(quote(key + ": " + value));
            }
        }
        if (compressed) {
            sb.append(" \\\n  --compressed");
        }
        if (!log.getRequestBody().isEmpty()) {
            sb.append(" \\\n  --data-raw ").append(quote(log.getRequestBody()));
        }
        return sb.toString();
    }

    private static String quote(String s) {
        return "'" + s.replace("'", "'\\''") + "'";
    }
}
