package org.example.ui;

import java.awt.Color;
import java.awt.Font;

/** Colors and fonts shared by the visualizer components. */
public final class Theme {

    public static final Color BG_DARKEST = new Color(17, 17, 27);
    public static final Color BG_DARKER = new Color(24, 24, 37);
    public static final Color BG_DARK = new Color(30, 30, 46);
    public static final Color BG_SELECTED = new Color(49, 50, 68);
    public static final Color BORDER = new Color(49, 50, 68);
    public static final Color BORDER_LIGHT = new Color(69, 71, 90);

    public static final Color TEXT = new Color(205, 214, 244);
    public static final Color TEXT_MUTED = new Color(166, 173, 200);
    public static final Color ACCENT = new Color(137, 180, 250);

    public static final Color GREEN = new Color(166, 227, 161);
    public static final Color YELLOW = new Color(249, 226, 175);
    public static final Color ORANGE = new Color(250, 179, 135);
    public static final Color RED = new Color(243, 139, 168);

    public static final Color SEARCH_HIGHLIGHT = new Color(249, 226, 175, 90);
    public static final Color SEARCH_CURRENT = new Color(250, 179, 135);

    public static final Font UI = new Font("SansSerif", Font.PLAIN, 12);
    public static final Font UI_BOLD = new Font("SansSerif", Font.BOLD, 12);
    public static final Font MONO = new Font("Monospaced", Font.PLAIN, 12);

    private Theme() {
    }

    /** Color for an HTTP status code (-1 = pending). */
    public static Color statusColor(int status) {
        if (status == -1) return ORANGE;
        if (status >= 200 && status < 300) return GREEN;
        if (status >= 300 && status < 400) return YELLOW;
        return RED;
    }

    /** "#rrggbb" for use in Swing HTML snippets. */
    public static String hex(Color c) {
        return String.format("#%02x%02x%02x", c.getRed(), c.getGreen(), c.getBlue());
    }

    public static String formatSize(long bytes) {
        if (bytes < 0) return "…";
        if (bytes < 1024) return bytes + " B";
        if (bytes < 1024 * 1024) return String.format("%.1f KB", bytes / 1024.0);
        return String.format("%.1f MB", bytes / (1024.0 * 1024.0));
    }

    public static String formatDuration(long ms) {
        if (ms < 0) return "…";
        if (ms < 1000) return ms + " ms";
        return String.format("%.2f s", ms / 1000.0);
    }
}
