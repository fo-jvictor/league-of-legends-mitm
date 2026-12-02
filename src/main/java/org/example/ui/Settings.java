package org.example.ui;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Properties;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Persists the last-used UI preferences (visible columns, auto-scroll, only-flagged, method filter)
 * to a small properties file in the user's home, so they survive restarts. Every setter saves
 * immediately; all I/O is best-effort (a failure never breaks the UI).
 */
final class Settings {

    private static final String AUTO_SCROLL = "autoScroll";
    private static final String ONLY_FLAGGED = "onlyFlagged";
    private static final String METHODS = "methods";
    private static final String HIDDEN_COLUMNS = "hiddenColumns";

    private static volatile Settings instance;

    private final File file;
    private final Properties props = new Properties();

    Settings(File file) {
        this.file = file;
        load();
    }

    static Settings getInstance() {
        Settings local = instance;
        if (local == null) {
            synchronized (Settings.class) {
                local = instance;
                if (local == null) {
                    File dir = new File(System.getProperty("user.home"), ".league-of-legends-mitm");
                    instance = local = new Settings(new File(dir, "settings.properties"));
                }
            }
        }
        return local;
    }

    /** Test hook: redirect the singleton to a throwaway file. */
    static void useForTests(File file) {
        instance = new Settings(file);
    }

    // ------------------------------------------------------------------ typed accessors

    boolean isAutoScroll() {
        return getBool(AUTO_SCROLL, true);
    }

    void setAutoScroll(boolean value) {
        props.setProperty(AUTO_SCROLL, Boolean.toString(value));
        save();
    }

    boolean isOnlyFlagged() {
        return getBool(ONLY_FLAGGED, false);
    }

    void setOnlyFlagged(boolean value) {
        props.setProperty(ONLY_FLAGGED, Boolean.toString(value));
        save();
    }

    /** Selected HTTP methods (empty = all). */
    List<String> getMethods() {
        return splitCsv(props.getProperty(METHODS, ""));
    }

    void setMethods(Collection<String> methods) {
        props.setProperty(METHODS, String.join(",", methods));
        save();
    }

    Set<Integer> getHiddenColumns() {
        Set<Integer> result = new LinkedHashSet<>();
        for (String part : splitCsv(props.getProperty(HIDDEN_COLUMNS, ""))) {
            try {
                result.add(Integer.parseInt(part));
            } catch (NumberFormatException ignored) {
                // skip malformed entry
            }
        }
        return result;
    }

    void setHiddenColumns(Collection<Integer> columns) {
        props.setProperty(HIDDEN_COLUMNS, columns.stream().map(String::valueOf).collect(Collectors.joining(",")));
        save();
    }

    // ------------------------------------------------------------------ storage

    private boolean getBool(String key, boolean def) {
        String value = props.getProperty(key);
        return value == null ? def : Boolean.parseBoolean(value);
    }

    private static List<String> splitCsv(String value) {
        if (value == null || value.isBlank()) {
            return new ArrayList<>();
        }
        List<String> list = new ArrayList<>();
        for (String part : value.split(",")) {
            String trimmed = part.trim();
            if (!trimmed.isEmpty()) {
                list.add(trimmed);
            }
        }
        return list;
    }

    private void load() {
        if (file == null || !file.exists()) {
            return;
        }
        try (InputStream in = Files.newInputStream(file.toPath())) {
            props.load(in);
        } catch (IOException e) {
            System.err.println("[Settings] Could not read " + file + ": " + e.getMessage());
        }
    }

    private void save() {
        if (file == null) {
            return;
        }
        try {
            File parent = file.getParentFile();
            if (parent != null && !parent.exists()) {
                parent.mkdirs();
            }
            try (OutputStream out = Files.newOutputStream(file.toPath())) {
                props.store(out, "league-of-legends-mitm UI preferences");
            }
        } catch (IOException e) {
            System.err.println("[Settings] Could not write " + file + ": " + e.getMessage());
        }
    }
}
