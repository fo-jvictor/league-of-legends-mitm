package org.example.ui;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;
import java.util.regex.Pattern;

/**
 * Parses the filter box. Space-separated terms, all must match:
 * <pre>
 *   host:auth      host contains "auth"
 *   path:/token    path contains "/token"
 *   method:post    method equals POST
 *   status:4       status starts with 4 (status:pending for requests without response)
 *   anything else  searched (case-insensitive) in URL, headers and bodies
 *   -term          negates a term, e.g. -host:riotcdn
 * </pre>
 */
public final class RequestFilter {

    public static final String HELP = "<html>Space-separated terms, all must match:<br>"
            + "<b>host:</b>auth &nbsp; <b>path:</b>/token &nbsp; <b>method:</b>post &nbsp; "
            + "<b>status:</b>4 &nbsp; <b>status:</b>pending<br>"
            + "<b>flag:</b>auth | cookie | token | id | any | none<br>"
            + "free text searches URL, headers and bodies<br>"
            + "prefix with <b>-</b> to exclude, e.g. <b>-host:</b>riotcdn</html>";

    private RequestFilter() {
    }

    public static Predicate<RequestLog> parse(String query) {
        List<Predicate<RequestLog>> terms = new ArrayList<>();
        for (String raw : query.trim().split("\\s+")) {
            if (raw.isEmpty()) continue;

            boolean negate = raw.startsWith("-") && raw.length() > 1;
            String term = negate ? raw.substring(1) : raw;
            Predicate<RequestLog> predicate = parseTerm(term);
            terms.add(negate ? predicate.negate() : predicate);
        }
        return log -> {
            for (Predicate<RequestLog> term : terms) {
                if (!term.test(log)) return false;
            }
            return true;
        };
    }

    private static Predicate<RequestLog> parseTerm(String term) {
        int colon = term.indexOf(':');
        if (colon > 0) {
            String key = term.substring(0, colon).toLowerCase();
            String value = term.substring(colon + 1);
            Pattern p = literal(value);
            switch (key) {
                case "host":
                    return log -> p.matcher(log.getHost()).find();
                case "path":
                    return log -> p.matcher(log.getPath()).find();
                case "url":
                    return log -> p.matcher(log.getUrl()).find();
                case "method":
                    return log -> log.getMethod().equalsIgnoreCase(value);
                case "status":
                    if (value.equalsIgnoreCase("pending")) {
                        return log -> log.getStatusCode() == -1;
                    }
                    return log -> log.getStatusCode() != -1 && String.valueOf(log.getStatusCode()).startsWith(value);
                case "flag":
                    if (value.equalsIgnoreCase("any") || value.equalsIgnoreCase("yes")) {
                        return log -> log.getFlags() != 0;
                    }
                    if (value.equalsIgnoreCase("none") || value.equalsIgnoreCase("no")) {
                        return log -> log.getFlags() == 0;
                    }
                    int bit = RequestFlags.fromName(value);
                    return bit == 0 ? (log -> false) : (log -> (log.getFlags() & bit) != 0);
                default:
                    break; // Not a known key: treat "a:b" as free text (e.g. part of a URL)
            }
        }
        Pattern p = literal(term);
        return log -> p.matcher(log.getUrl()).find()
                || p.matcher(log.getMethod()).find()
                || headersMatch(log.getRequestHeaders(), p)
                || headersMatch(log.getResponseHeaders(), p)
                || p.matcher(log.getRequestBody()).find()
                || p.matcher(log.getResponseBody()).find();
    }

    private static boolean headersMatch(Map<String, List<String>> headers, Pattern p) {
        for (Map.Entry<String, List<String>> e : headers.entrySet()) {
            if (e.getKey() != null && p.matcher(e.getKey()).find()) return true;
            for (String v : e.getValue()) {
                if (v != null && p.matcher(v).find()) return true;
            }
        }
        return false;
    }

    /** Case-insensitive literal search without copying the text to lowercase. */
    private static Pattern literal(String text) {
        return Pattern.compile(Pattern.quote(text), Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    }
}
