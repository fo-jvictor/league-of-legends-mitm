package org.example.ui;

import org.json.JSONArray;
import org.json.JSONObject;

/** Pretty-prints JSON bodies; anything else is returned unchanged. */
public final class BodyFormatter {

    public static final String EMPTY = "[Empty Body]";

    private BodyFormatter() {
    }

    public static String format(String raw) {
        if (raw == null || raw.isBlank()) {
            return EMPTY;
        }

        String trimmed = raw.trim();
        try {
            if (trimmed.startsWith("{")) {
                return new JSONObject(trimmed).toString(4);
            } else if (trimmed.startsWith("[")) {
                return new JSONArray(trimmed).toString(4);
            }
        } catch (Exception e) {
            // Not JSON or parse failed, return as is
        }
        return raw;
    }

    /** Compacts JSON onto a single line; non-JSON (or invalid) is returned unchanged. */
    public static String minify(String raw) {
        if (raw == null || raw.isBlank()) {
            return raw == null ? "" : raw;
        }
        String trimmed = raw.trim();
        try {
            if (trimmed.startsWith("{")) {
                return new JSONObject(trimmed).toString();
            } else if (trimmed.startsWith("[")) {
                return new JSONArray(trimmed).toString();
            }
        } catch (Exception e) {
            // Not JSON or parse failed, return as is
        }
        return raw;
    }
}
