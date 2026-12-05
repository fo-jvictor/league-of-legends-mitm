package org.example.ui;

import java.awt.Color;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Auto-triage markers for a request: highlights what is likely interesting during analysis
 * (auth material, cookies, tokens, object IDs) so you don't have to read every request.
 */
public final class RequestFlags {

    public static final int AUTH = 1;   // Authorization / Cookie sent by the client
    public static final int COOKIE = 2; // Set-Cookie in the response
    public static final int TOKEN = 4;  // token-looking material in url/body
    public static final int ID = 8;     // object id (UUID / long number / known id key)

    private static final Pattern UUID =
            Pattern.compile("[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}");
    private static final Pattern JWT = Pattern.compile("eyJ[A-Za-z0-9_-]{10,}");
    private static final Pattern TOKEN_KEY = Pattern.compile(
            "(access_token|id_token|refresh_token|id[-_]?token|\"token\"|session[_-]?id|bearer\\s)",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern ID_KEY = Pattern.compile(
            "(puuid|summoner[_-]?id|account[_-]?id|user[_-]?id|player[_-]?id)", Pattern.CASE_INSENSITIVE);
    private static final Pattern LONG_NUMBER = Pattern.compile("\\d{6,}");

    public record Marker(char letter, Color color, String description) {
    }

    private RequestFlags() {
    }

    public static int compute(RequestLog log) {
        int flags = 0;

        if (hasHeader(log.getRequestHeaders(), "authorization", "cookie", "x-riot-token")) {
            flags |= AUTH;
        }
        if (hasHeader(log.getResponseHeaders(), "set-cookie", "set-cookie2")) {
            flags |= COOKIE;
        }

        String url = log.getUrl();
        String reqBody = log.getRequestBody();
        String resBody = log.getResponseBody();

        if (JWT.matcher(url).find() || JWT.matcher(reqBody).find() || JWT.matcher(resBody).find()
                || TOKEN_KEY.matcher(url).find() || TOKEN_KEY.matcher(reqBody).find() || TOKEN_KEY.matcher(resBody).find()) {
            flags |= TOKEN;
        }

        String path = log.getPath();
        if (UUID.matcher(url).find() || UUID.matcher(reqBody).find() || UUID.matcher(resBody).find()
                || ID_KEY.matcher(path).find() || ID_KEY.matcher(reqBody).find()
                || LONG_NUMBER.matcher(path).find()) {
            flags |= ID;
        }

        return flags;
    }

    /** Ordered markers for the flags present (for the table cell and its tooltip). */
    public static List<Marker> markers(int flags) {
        List<Marker> list = new ArrayList<>(4);
        if ((flags & AUTH) != 0) list.add(new Marker('A', Theme.ORANGE, "Auth sent (Authorization / Cookie)"));
        if ((flags & COOKIE) != 0) list.add(new Marker('C', Theme.GREEN, "Set-Cookie in response"));
        if ((flags & TOKEN) != 0) list.add(new Marker('T', Theme.RED, "Token-like material in URL or body"));
        if ((flags & ID) != 0) list.add(new Marker('#', Theme.ACCENT, "Object id (UUID / number / id key)"));
        return list;
    }

    /** Colored letters for the flags as a Swing HTML snippet (fixed, safe content). Empty if no flags. */
    public static String html(int flags) {
        List<Marker> markers = markers(flags);
        if (markers.isEmpty()) {
            return "";
        }
        StringBuilder sb = new StringBuilder("<html>");
        for (int i = 0; i < markers.size(); i++) {
            Marker m = markers.get(i);
            if (i > 0) sb.append("&nbsp;");
            sb.append("<b><font color='").append(Theme.hex(m.color())).append("'>")
                    .append(m.letter()).append("</font></b>");
        }
        return sb.append("</html>").toString();
    }

    /** Multi-line description of the flags for a tooltip, or null if no flags. */
    public static String tooltip(int flags) {
        List<Marker> markers = markers(flags);
        if (markers.isEmpty()) {
            return null;
        }
        StringBuilder sb = new StringBuilder("<html>");
        for (Marker m : markers) {
            sb.append("<b>").append(m.letter()).append("</b> ").append(m.description()).append("<br>");
        }
        return sb.append("</html>").toString();
    }

    public static int fromName(String name) {
        return switch (name.toLowerCase()) {
            case "auth" -> AUTH;
            case "cookie" -> COOKIE;
            case "token" -> TOKEN;
            case "id" -> ID;
            default -> 0;
        };
    }

    private static boolean hasHeader(Map<String, List<String>> headers, String... names) {
        if (headers == null || headers.isEmpty()) return false;
        for (String key : headers.keySet()) {
            if (key == null) continue;
            String lower = key.toLowerCase();
            for (String name : names) {
                if (lower.equals(name)) return true;
            }
        }
        return false;
    }
}
