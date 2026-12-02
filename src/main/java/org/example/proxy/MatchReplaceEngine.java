package org.example.proxy;

import com.sun.net.httpserver.Headers;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Holds the active {@link MatchReplaceRule}s and applies them to requests/responses as they pass
 * through {@link HttpReverseProxyServer}. Single instance, shared by all proxy threads and the UI.
 *
 * <p>Rules live in a copy-on-write list so proxy threads iterate them lock-free while the UI edits.
 * A {@link Listener} lets the rules window refresh when the list changes.
 */
public final class MatchReplaceEngine {

    private static final MatchReplaceEngine INSTANCE = new MatchReplaceEngine();

    public static MatchReplaceEngine getInstance() {
        return INSTANCE;
    }

    public interface Listener {
        void onRulesChanged();
    }

    private final CopyOnWriteArrayList<MatchReplaceRule> rules = new CopyOnWriteArrayList<>();
    private final CopyOnWriteArrayList<Listener> listeners = new CopyOnWriteArrayList<>();

    private MatchReplaceEngine() {
    }

    // ------------------------------------------------------------------ rule management (UI)

    public List<MatchReplaceRule> getRules() {
        return List.copyOf(rules);
    }

    public void add(MatchReplaceRule rule) {
        rules.add(rule);
        fire();
    }

    public void replace(int index, MatchReplaceRule rule) {
        if (index >= 0 && index < rules.size()) {
            rules.set(index, rule);
            fire();
        }
    }

    public void remove(int index) {
        if (index >= 0 && index < rules.size()) {
            rules.remove(index);
            fire();
        }
    }

    public void setEnabled(int index, boolean enabled) {
        if (index >= 0 && index < rules.size()) {
            rules.get(index).setEnabled(enabled);
            fire();
        }
    }

    /** Moves the rule at {@code index} by {@code delta} positions (order is the apply order). */
    public void move(int index, int delta) {
        int target = index + delta;
        if (index < 0 || index >= rules.size() || target < 0 || target >= rules.size()) {
            return;
        }
        MatchReplaceRule rule = rules.remove(index);
        rules.add(target, rule);
        fire();
    }

    public void addListener(Listener listener) {
        listeners.add(listener);
    }

    public void removeListener(Listener listener) {
        listeners.remove(listener);
    }

    private void fire() {
        for (Listener listener : listeners) {
            listener.onRulesChanged();
        }
    }

    // ------------------------------------------------------------------ application (proxy)

    /** Mutable view of an outgoing request, modified in place by {@link #applyRequest}. */
    public static final class Request {
        public String url;
        public final Headers headers;
        public byte[] body;
        public boolean modified;

        public Request(String url, Headers headers, byte[] body) {
            this.url = url;
            this.headers = headers;
            this.body = body;
        }
    }

    /** Mutable view of an incoming response, modified in place by {@link #applyResponse}. */
    public static final class Response {
        public final Map<String, List<String>> headers; // case-insensitive map
        public byte[] body;
        public boolean modified;

        public Response(Map<String, List<String>> headers, byte[] body) {
            this.headers = headers;
            this.body = body;
        }
    }

    public void applyRequest(Request request, String targetHost) {
        if (rules.isEmpty()) {
            return;
        }
        for (MatchReplaceRule rule : rules) {
            if (!rule.isEnabled() || !rule.getTarget().isRequest() || !rule.matchesHost(targetHost)) {
                continue;
            }
            switch (rule.getTarget()) {
                case REQUEST_URL -> {
                    String updated = rule.applyText(request.url);
                    if (!updated.equals(request.url)) {
                        request.url = updated;
                        request.modified = true;
                    }
                }
                case REQUEST_BODY -> {
                    String text = new String(request.body, StandardCharsets.UTF_8);
                    String updated = rule.applyText(text);
                    if (!updated.equals(text)) {
                        request.body = updated.getBytes(StandardCharsets.UTF_8);
                        request.modified = true;
                    }
                }
                case REQUEST_HEADER -> {
                    if (applyHeader(request.headers, rule)) {
                        request.modified = true;
                    }
                }
                default -> {
                }
            }
        }
    }

    public void applyResponse(Response response, String targetHost) {
        if (rules.isEmpty()) {
            return;
        }
        for (MatchReplaceRule rule : rules) {
            if (!rule.isEnabled() || rule.getTarget().isRequest() || !rule.matchesHost(targetHost)) {
                continue;
            }
            switch (rule.getTarget()) {
                case RESPONSE_BODY -> {
                    String text = new String(response.body, StandardCharsets.UTF_8);
                    String updated = rule.applyText(text);
                    if (!updated.equals(text)) {
                        response.body = updated.getBytes(StandardCharsets.UTF_8);
                        response.modified = true;
                    }
                }
                case RESPONSE_HEADER -> {
                    if (applyResponseHeader(response.headers, rule)) {
                        response.modified = true;
                    }
                }
                default -> {
                }
            }
        }
    }

    /** Set/remove on com.sun Headers, whose keys are already case-normalized. */
    private static boolean applyHeader(Headers headers, MatchReplaceRule rule) {
        String name = rule.getA();
        if (name.isBlank()) {
            return false;
        }
        if (rule.getB().isEmpty()) {
            if (headers.containsKey(name)) {
                headers.remove(name);
                return true;
            }
            return false;
        }
        List<String> old = headers.get(name);
        headers.set(name, rule.getB());
        return old == null || old.size() != 1 || !old.get(0).equals(rule.getB());
    }

    /** Set/remove on a case-insensitive response-header map. */
    private static boolean applyResponseHeader(Map<String, List<String>> headers, MatchReplaceRule rule) {
        String name = rule.getA();
        if (name.isBlank()) {
            return false;
        }
        if (rule.getB().isEmpty()) {
            return headers.remove(name) != null;
        }
        List<String> old = headers.get(name);
        List<String> value = new ArrayList<>(List.of(rule.getB()));
        headers.remove(name); // drop any case variant before inserting the canonical name
        headers.put(name, value);
        return old == null || old.size() != 1 || !old.get(0).equals(rule.getB());
    }
}
