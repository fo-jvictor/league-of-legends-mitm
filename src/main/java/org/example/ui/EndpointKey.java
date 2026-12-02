package org.example.ui;

import java.util.regex.Pattern;

/**
 * Identity of an "endpoint" for deduplication: method + host + normalized path.
 * Variable segments (UUIDs, numbers, long hex tokens) collapse to {@code {id}}, so
 * {@code /players/123/x} and {@code /players/456/x} count as the same endpoint.
 */
public record EndpointKey(String method, String host, String template) {

    private static final Pattern UUID =
            Pattern.compile("[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}");
    private static final Pattern NUMBER = Pattern.compile("\\d+");
    private static final Pattern LONG_HEX = Pattern.compile("[0-9a-fA-F]{16,}");

    public static EndpointKey of(RequestLog log) {
        return new EndpointKey(log.getMethod(), log.getHost(), normalize(log.getPath()));
    }

    /** Drops the query, then replaces variable path segments with {@code {id}}. */
    public static String normalize(String path) {
        String p = path;
        int cut = indexOfAny(p, "?#");
        if (cut != -1) {
            p = p.substring(0, cut);
        }
        StringBuilder sb = new StringBuilder();
        for (String segment : p.split("/")) {
            if (segment.isEmpty()) continue;
            sb.append('/').append(isVariable(segment) ? "{id}" : segment);
        }
        return sb.length() == 0 ? "/" : sb.toString();
    }

    private static boolean isVariable(String segment) {
        return UUID.matcher(segment).matches()
                || NUMBER.matcher(segment).matches()
                || LONG_HEX.matcher(segment).matches();
    }

    /** Static part of the template up to (and including the slash before) the first {@code {id}}. */
    public String staticPrefix() {
        int idx = template.indexOf("/{id}");
        if (idx == -1) return template;
        return idx == 0 ? "/" : template.substring(0, idx + 1);
    }

    private static int indexOfAny(String s, String chars) {
        for (int i = 0; i < s.length(); i++) {
            if (chars.indexOf(s.charAt(i)) != -1) return i;
        }
        return -1;
    }
}
