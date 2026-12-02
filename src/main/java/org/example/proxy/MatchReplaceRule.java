package org.example.proxy;

import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

/**
 * One Match &amp; Replace rule applied by the proxy in real time (see {@link MatchReplaceEngine}).
 *
 * <p>For URL/body targets, {@code a} is the pattern to find and {@code b} the replacement
 * (regex when {@link #isRegex()}, otherwise literal). For header targets, {@code a} is the header
 * name and {@code b} the new value — an empty {@code b} <b>removes</b> the header.
 *
 * <p>Immutable except for {@code enabled}, so proxy threads can read it while the UI toggles it.
 */
public final class MatchReplaceRule {

    public enum Target {
        REQUEST_URL("Request: URL", false, true),
        REQUEST_HEADER("Request: Header", true, true),
        REQUEST_BODY("Request: Body", false, true),
        RESPONSE_HEADER("Response: Header", true, false),
        RESPONSE_BODY("Response: Body", false, false);

        private final String label;
        private final boolean header;
        private final boolean request;

        Target(String label, boolean header, boolean request) {
            this.label = label;
            this.header = header;
            this.request = request;
        }

        public String label() {
            return label;
        }

        public boolean isHeader() {
            return header;
        }

        public boolean isRequest() {
            return request;
        }

        @Override
        public String toString() {
            return label;
        }
    }

    private final Target target;
    private final String host; // substring filter against the target host; blank = all hosts
    private final String a;    // match pattern (url/body) or header name
    private final String b;    // replacement (url/body) or header value ("" removes a header)
    private final boolean regex;
    private volatile boolean enabled;

    // Lazily compiled pattern for url/body targets (null until needed or if compilation failed).
    private volatile Pattern compiled;
    private volatile boolean compileFailed;

    public MatchReplaceRule(Target target, String host, String a, String b, boolean regex, boolean enabled) {
        this.target = target;
        this.host = host == null ? "" : host.trim();
        this.a = a == null ? "" : a;
        this.b = b == null ? "" : b;
        this.regex = regex;
        this.enabled = enabled;
    }

    public Target getTarget() {
        return target;
    }

    public String getHost() {
        return host;
    }

    public String getA() {
        return a;
    }

    public String getB() {
        return b;
    }

    public boolean isRegex() {
        return regex;
    }

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    /** True if this rule should run for the given target host (blank filter = every host). */
    public boolean matchesHost(String targetHost) {
        if (host.isEmpty()) {
            return true;
        }
        return targetHost != null && targetHost.toLowerCase().contains(host.toLowerCase());
    }

    /** Applies a url/body rule to {@code text}, returning the (possibly unchanged) result. */
    public String applyText(String text) {
        if (text == null || a.isEmpty()) {
            return text;
        }
        Pattern pattern = pattern();
        if (pattern == null) {
            return text;
        }
        try {
            String replacement = regex ? b : Matcher.quoteReplacement(b);
            return pattern.matcher(text).replaceAll(replacement);
        } catch (RuntimeException e) {
            // e.g. an invalid group reference ($9) in a regex replacement — leave the text alone.
            return text;
        }
    }

    private Pattern pattern() {
        if (compileFailed) {
            return null;
        }
        Pattern p = compiled;
        if (p == null) {
            try {
                p = regex ? Pattern.compile(a) : Pattern.compile(Pattern.quote(a));
                compiled = p;
            } catch (PatternSyntaxException e) {
                compileFailed = true;
                return null;
            }
        }
        return p;
    }

    /** Validates a would-be regex rule; returns an error message or null if it compiles. */
    public static String validateRegex(String pattern) {
        try {
            Pattern.compile(pattern);
            return null;
        } catch (PatternSyntaxException e) {
            return e.getMessage();
        }
    }
}
