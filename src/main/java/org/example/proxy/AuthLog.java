package org.example.proxy;

import java.util.List;
import java.util.regex.MatchResult;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Controls the (very verbose) auth-flow debug logging and keeps secrets out of the console.
 *
 * <p>The login/token requests carry passwords, cookies and JWTs. Dumping them verbatim is handy
 * while researching, but a public build must not do it by default. So:
 * <ul>
 *   <li>the dump is <b>OFF by default</b> — enable it with the {@code --debug-auth} CLI flag
 *       (or {@code -Dauth.debug=true});</li>
 *   <li>even when ON, header values and bodies pass through {@link #maskHeader}/{@link #maskBody},
 *       so tokens and passwords are redacted, never printed in full.</li>
 * </ul>
 * The GUI still shows full bodies locally (that's the whole point of the tool); this only guards
 * what gets written to stdout, which can end up in a shared terminal, a screenshot or CI output.
 */
public final class AuthLog {

    private static volatile boolean enabled = Boolean.getBoolean("auth.debug");

    /** JSON fields whose value must never be printed. */
    private static final Pattern SENSITIVE_FIELD = Pattern.compile(
            "(\"(?:password|access_token|id_token|refresh_token|entitlements_token|token|ott|otp|code|username|email)\"\\s*:\\s*\")([^\"]*)(\")",
            Pattern.CASE_INSENSITIVE);

    /** A JWT anywhere in free text (header.payload[.signature]). */
    private static final Pattern JWT = Pattern.compile(
            "eyJ[A-Za-z0-9_-]{5,}\\.[A-Za-z0-9_-]{5,}(?:\\.[A-Za-z0-9_-]+)?");

    private AuthLog() {
    }

    public static boolean enabled() {
        return enabled;
    }

    public static void setEnabled(boolean value) {
        enabled = value;
    }

    private static boolean isSensitiveHeader(String name) {
        if (name == null) return false;
        return switch (name.toLowerCase()) {
            case "authorization", "cookie", "set-cookie", "set-cookie2",
                 "x-riot-token", "x-riot-entitlements-jwt", "x-riot-rso-token" -> true;
            default -> false;
        };
    }

    /** Renders a header's values, redacting them entirely when the header is credential-bearing. */
    public static String maskHeader(String name, List<String> values) {
        if (values == null) return "[]";
        if (!isSensitiveHeader(name)) return values.toString();
        return values.stream()
                .map(v -> v == null ? "null" : "<redacted " + v.length() + " chars>")
                .collect(Collectors.joining(", ", "[", "]"));
    }

    /** Redacts JWTs and sensitive JSON fields anywhere in a body, keeping the surrounding structure. */
    public static String maskBody(String body) {
        if (body == null || body.isEmpty()) return body;
        String out = JWT.matcher(body).replaceAll(m -> java.util.regex.Matcher.quoteReplacement(maskToken(m.group())));
        out = SENSITIVE_FIELD.matcher(out).replaceAll(AuthLog::maskField);
        return out;
    }

    private static String maskField(MatchResult m) {
        return java.util.regex.Matcher.quoteReplacement(m.group(1) + "***" + m.group(3));
    }

    private static String maskToken(String token) {
        int n = token.length();
        String head = token.substring(0, Math.min(10, n));
        return head + "…<" + n + " chars redacted>";
    }
}
