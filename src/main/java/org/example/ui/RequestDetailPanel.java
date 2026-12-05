package org.example.ui;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.text.BadLocationException;
import javax.swing.text.DefaultHighlighter;
import javax.swing.text.Highlighter;
import java.awt.*;
import java.awt.datatransfer.StringSelection;
import java.awt.event.ActionEvent;
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;
import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import java.awt.geom.Rectangle2D;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Supplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class RequestDetailPanel extends JPanel {

    /** Bodies larger than this are pretty-printed in the background so the window doesn't freeze. */
    private static final int ASYNC_FORMAT_THRESHOLD = 200 * 1024;
    /** Above this, skip pretty-printing entirely: it balloons size/line count and the render below caps anyway. */
    private static final int PRETTY_PRINT_LIMIT = 1024 * 1024;
    /** Hard cap on what we feed the JTextArea: beyond this its layout on the EDT freezes the whole app. */
    private static final int MAX_RENDER_CHARS = 200 * 1024;
    private static final int MAX_SEARCH_HIGHLIGHTS = 5000;
    private static final String SHOWN_TEXT = "shownText";

    private final JTextArea urlField;
    private final JLabel hostLabel;
    private final JLabel methodLabel;
    private final JLabel statusLabel;
    private final JLabel metaLabel;

    private final JTabbedPane tabbedPane;
    private final JTextArea requestBodyArea;
    private final JTextArea responseBodyArea;
    private final JTextArea headersArea;

    // Search bar (Ctrl+F)
    private final JPanel searchBar;
    private final JTextField searchField;
    private final JLabel searchCountLabel;
    private final Highlighter.HighlightPainter matchPainter =
            new DefaultHighlighter.DefaultHighlightPainter(Theme.SEARCH_HIGHLIGHT);
    private final Highlighter.HighlightPainter currentPainter =
            new DefaultHighlighter.DefaultHighlightPainter(Theme.SEARCH_CURRENT);
    private final List<Integer> matchStarts = new ArrayList<>();
    private int matchLength;
    private int currentMatch = -1;
    private Object currentMatchTag;

    private RequestLog current;
    /** "logId:response" / "logId:request" for bodies being formatted in the background. */
    private final Set<String> formattingInProgress = new HashSet<>();

    public RequestDetailPanel() {
        setLayout(new BorderLayout());
        setBackground(Theme.BG_DARK);
        setBorder(new EmptyBorder(10, 10, 10, 10));

        // 1. Top Summary Panel
        JPanel summaryPanel = new JPanel(new GridBagLayout());
        summaryPanel.setOpaque(false);
        summaryPanel.setBorder(new EmptyBorder(0, 0, 10, 0));

        GridBagConstraints gbc = new GridBagConstraints();
        gbc.fill = GridBagConstraints.HORIZONTAL;
        gbc.insets = new Insets(4, 4, 4, 4);

        gbc.gridx = 0; gbc.gridy = 0; gbc.weightx = 0.0;
        methodLabel = new JLabel();
        methodLabel.setFont(new Font("SansSerif", Font.BOLD, 14));
        methodLabel.setForeground(Theme.TEXT);
        summaryPanel.add(methodLabel, gbc);

        gbc.gridx = 1;
        statusLabel = new JLabel();
        statusLabel.setFont(new Font("SansSerif", Font.BOLD, 14));
        summaryPanel.add(statusLabel, gbc);

        // Host gets its own prominent label so it is readable at a glance
        gbc.gridx = 2; gbc.weightx = 1.0;
        hostLabel = new JLabel();
        hostLabel.setFont(new Font("SansSerif", Font.BOLD, 14));
        hostLabel.setForeground(Theme.ACCENT);
        summaryPanel.add(hostLabel, gbc);

        gbc.gridx = 3; gbc.weightx = 0.0;
        metaLabel = new JLabel();
        metaLabel.setFont(Theme.UI);
        metaLabel.setForeground(Theme.TEXT_MUTED);
        summaryPanel.add(metaLabel, gbc);

        // Full URL on its own line, wrapped so nothing is hidden (selectable for copying)
        gbc.gridx = 0; gbc.gridy = 1; gbc.gridwidth = 4; gbc.weightx = 1.0;
        urlField = new JTextArea();
        urlField.setEditable(false);
        urlField.setLineWrap(true);
        urlField.setWrapStyleWord(false);
        urlField.setBorder(BorderFactory.createEmptyBorder(4, 6, 4, 6));
        urlField.setBackground(Theme.BG_DARKEST);
        urlField.setForeground(Theme.TEXT);
        urlField.setCaretColor(Theme.TEXT);
        urlField.setSelectionColor(Theme.BG_SELECTED);
        urlField.setSelectedTextColor(Theme.TEXT);
        urlField.setFont(Theme.MONO);
        summaryPanel.add(urlField, gbc);

        add(summaryPanel, BorderLayout.NORTH);

        // 2. Tabs for Response Body, Request Body, Headers
        tabbedPane = new JTabbedPane();
        tabbedPane.setBackground(Theme.BG_DARK);
        tabbedPane.setForeground(Theme.TEXT);
        tabbedPane.setFont(Theme.UI_BOLD);

        requestBodyArea = createTextArea();
        responseBodyArea = createTextArea();
        headersArea = createTextArea();

        tabbedPane.addTab("Response Body", copyableArea(responseBodyArea, () -> fullBody(current, true)));
        tabbedPane.addTab("Request Body", copyableArea(requestBodyArea, () -> fullBody(current, false)));
        tabbedPane.addTab("Headers & Metadata",
                copyableArea(headersArea, () -> current == null ? "" : buildHeadersText(current)));

        add(tabbedPane, BorderLayout.CENTER);

        // 3. Search bar (hidden until Ctrl+F)
        searchBar = new JPanel(new BorderLayout(6, 0));
        searchBar.setBackground(Theme.BG_DARKER);
        searchBar.setBorder(new EmptyBorder(6, 0, 0, 0));

        JLabel findLabel = new JLabel("Find:");
        findLabel.setForeground(Theme.TEXT);
        findLabel.setFont(Theme.UI_BOLD);

        searchField = new JTextField();
        styleInput(searchField);
        searchField.setToolTipText("Enter = next, Shift+Enter = previous, Esc = close");
        searchField.getDocument().addDocumentListener(SimpleDocumentListener.of(this::runSearch));
        UndoSupport.install(searchField);

        searchCountLabel = new JLabel(" ");
        searchCountLabel.setForeground(Theme.TEXT_MUTED);
        searchCountLabel.setFont(Theme.UI);

        JPanel searchButtons = new JPanel(new FlowLayout(FlowLayout.RIGHT, 4, 0));
        searchButtons.setOpaque(false);
        searchButtons.add(searchCountLabel);
        searchButtons.add(createButton("▲", "Previous (Shift+Enter)", e -> moveMatch(-1)));
        searchButtons.add(createButton("▼", "Next (Enter)", e -> moveMatch(1)));
        searchButtons.add(createButton("✕", "Close (Esc)", e -> closeSearch()));

        searchBar.add(findLabel, BorderLayout.WEST);
        searchBar.add(searchField, BorderLayout.CENTER);
        searchBar.add(searchButtons, BorderLayout.EAST);
        searchBar.setVisible(false);
        add(searchBar, BorderLayout.SOUTH);

        // Re-run the search on the newly selected tab
        tabbedPane.addChangeListener(e -> {
            if (searchBar.isVisible()) runSearch();
        });

        installKeyBindings();
        clear();
    }

    // ------------------------------------------------------------------ building blocks

    private JTextArea createTextArea() {
        JTextArea area = new JTextArea();
        area.setEditable(false);
        area.setBackground(Theme.BG_DARKEST);
        area.setForeground(Theme.TEXT);
        area.setCaretColor(Theme.TEXT);
        area.setSelectionColor(Theme.BG_SELECTED);
        area.setSelectedTextColor(Theme.TEXT);
        area.setFont(Theme.MONO);
        area.setLineWrap(false);
        area.setTabSize(4);
        area.setMargin(new Insets(8, 8, 8, 8));
        return area;
    }

    private JScrollPane createScrollPane(JTextArea area) {
        JScrollPane scroll = new JScrollPane(area);
        scroll.setBorder(BorderFactory.createLineBorder(Theme.BORDER, 1));
        return scroll;
    }

    /**
     * Wraps a text area's scroll pane and floats a small "copy" button in the top-right corner.
     * The button copies the <em>full</em> content from {@code contentSupplier} — not the truncated
     * on-screen text — so huge bodies still copy whole.
     */
    private JComponent copyableArea(JTextArea area, Supplier<String> contentSupplier) {
        JScrollPane scroll = createScrollPane(area);
        JButton copyButton = createCopyButton(contentSupplier);

        JLayeredPane layer = new JLayeredPane();
        layer.setLayout(null);
        layer.add(scroll, JLayeredPane.DEFAULT_LAYER);
        layer.add(copyButton, JLayeredPane.PALETTE_LAYER);
        layer.addComponentListener(new ComponentAdapter() {
            @Override
            public void componentResized(ComponentEvent e) {
                Dimension size = layer.getSize();
                scroll.setBounds(0, 0, size.width, size.height);
                Dimension pref = copyButton.getPreferredSize();
                int gutter = 18; // keep clear of a vertical scrollbar
                copyButton.setBounds(size.width - pref.width - gutter, 8, pref.width, pref.height);
            }
        });
        return layer;
    }

    /** The little clipboard button (⧉) that copies content to the system clipboard with brief feedback. */
    private JButton createCopyButton(Supplier<String> contentSupplier) {
        JButton button = new JButton("⧉");
        button.setToolTipText("Copiar todo o conteúdo");
        button.setFocusPainted(false);
        button.setBackground(Theme.BG_SELECTED);
        button.setForeground(Theme.TEXT);
        button.setFont(new Font("SansSerif", Font.PLAIN, 13));
        button.setMargin(new Insets(2, 6, 2, 6));
        button.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(Theme.BORDER_LIGHT, 1),
                BorderFactory.createEmptyBorder(1, 5, 1, 5)));
        button.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        button.addActionListener(e -> {
            String content = contentSupplier.get();
            Toolkit.getDefaultToolkit().getSystemClipboard()
                    .setContents(new StringSelection(content == null ? "" : content), null);
            button.setText("✓");
            button.setToolTipText("Copiado!");
            Timer reset = new Timer(900, ev -> {
                button.setText("⧉");
                button.setToolTipText("Copiar todo o conteúdo");
            });
            reset.setRepeats(false);
            reset.start();
        });
        return button;
    }

    /** The full (untruncated) content currently shown for a body: cached format, decoded binary, or raw. */
    private String fullBody(RequestLog log, boolean response) {
        if (log == null) {
            return "";
        }
        String cached = response ? log.getFormattedResponseBody() : log.getFormattedRequestBody();
        if (cached != null) {
            return cached;
        }
        byte[] bytes = response ? log.getResponseBodyBytes() : log.getRequestBodyBytes();
        if (bytes != null && bytes.length > 0 && BodyDecoder.isBinary(bytes)) {
            return renderBinary(bytes);
        }
        String raw = response ? log.getResponseBody() : log.getRequestBody();
        return raw == null ? "" : raw;
    }

    static void styleInput(JTextField field) {
        field.setBackground(Theme.BG_DARKER);
        field.setForeground(Theme.TEXT);
        field.setCaretColor(Theme.TEXT);
        field.setFont(Theme.UI);
        field.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(Theme.BORDER, 1),
                BorderFactory.createEmptyBorder(4, 6, 4, 6)));
    }

    static JButton createButton(String text, String tooltip, java.awt.event.ActionListener action) {
        JButton button = new JButton(text);
        button.setToolTipText(tooltip);
        button.setFocusPainted(false);
        button.setBackground(Theme.BG_SELECTED);
        button.setForeground(Theme.TEXT);
        button.setFont(Theme.UI);
        button.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(Theme.BORDER_LIGHT, 1),
                BorderFactory.createEmptyBorder(4, 10, 4, 10)));
        button.addActionListener(action);
        return button;
    }

    private void installKeyBindings() {
        // Ctrl+F / F3 work anywhere in the window
        InputMap windowKeys = getInputMap(WHEN_IN_FOCUSED_WINDOW);
        windowKeys.put(KeyStroke.getKeyStroke(KeyEvent.VK_F, InputEvent.CTRL_DOWN_MASK), "openSearch");
        windowKeys.put(KeyStroke.getKeyStroke(KeyEvent.VK_F3, 0), "nextMatch");
        windowKeys.put(KeyStroke.getKeyStroke(KeyEvent.VK_F3, InputEvent.SHIFT_DOWN_MASK), "prevMatch");
        getActionMap().put("openSearch", action(this::openSearch));
        getActionMap().put("nextMatch", action(() -> moveMatch(1)));
        getActionMap().put("prevMatch", action(() -> moveMatch(-1)));

        InputMap fieldKeys = searchField.getInputMap(WHEN_FOCUSED);
        fieldKeys.put(KeyStroke.getKeyStroke(KeyEvent.VK_ENTER, 0), "next");
        fieldKeys.put(KeyStroke.getKeyStroke(KeyEvent.VK_ENTER, InputEvent.SHIFT_DOWN_MASK), "prev");
        fieldKeys.put(KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), "close");
        searchField.getActionMap().put("next", action(() -> moveMatch(1)));
        searchField.getActionMap().put("prev", action(() -> moveMatch(-1)));
        searchField.getActionMap().put("close", action(this::closeSearch));
    }

    private static Action action(Runnable r) {
        return new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent e) {
                r.run();
            }
        };
    }

    // ------------------------------------------------------------------ display

    public void displayRequest(RequestLog log) {
        if (log == null) {
            clear();
            return;
        }
        current = log;

        methodLabel.setText(log.getMethod());
        hostLabel.setText(log.getHost());
        hostLabel.setToolTipText(log.getHost());
        if (!log.getUrl().equals(urlField.getText())) {
            urlField.setText(log.getUrl());
            urlField.setCaretPosition(0);
        }

        int status = log.getStatusCode();
        statusLabel.setText(status == -1 ? "PENDING" : String.valueOf(status));
        statusLabel.setForeground(Theme.statusColor(status));
        String meta = status == -1 ? "" :
                Theme.formatDuration(log.getDurationMs()) + "  ·  " + Theme.formatSize(log.getResponseSize());
        if (log.isMatchReplaceApplied()) {
            meta = (meta.isEmpty() ? "" : meta + "  ·  ") + "✎ Match & Replace";
            metaLabel.setForeground(Theme.ORANGE);
            metaLabel.setToolTipText("Esta requisição foi modificada por uma regra de Match & Replace");
        } else {
            metaLabel.setForeground(Theme.TEXT_MUTED);
            metaLabel.setToolTipText(null);
        }
        metaLabel.setText(meta);

        showBody(responseBodyArea, log, true);
        showBody(requestBodyArea, log, false);
        setTextIfChanged(headersArea, buildHeadersText(log));

        if (searchBar.isVisible()) {
            runSearch();
        }
    }

    public void clear() {
        current = null;
        methodLabel.setText("");
        hostLabel.setText("");
        hostLabel.setToolTipText(null);
        statusLabel.setText("");
        metaLabel.setText("");
        urlField.setText("Select a request to inspect details");
        setTextIfChanged(requestBodyArea, "");
        setTextIfChanged(responseBodyArea, "");
        setTextIfChanged(headersArea, "");
        if (searchBar.isVisible()) {
            runSearch();
        }
    }

    /**
     * Shows the pretty-printed body. The formatted text is cached on the RequestLog, so selecting the
     * same request again is instant; large bodies are formatted in a background thread.
     */
    private void showBody(JTextArea area, RequestLog log, boolean response) {
        String cached = response ? log.getFormattedResponseBody() : log.getFormattedRequestBody();
        if (cached != null) {
            setBodyText(area, cached);
            return;
        }

        // Binary body (protobuf, compressed, telemetry): decode it instead of showing mojibake.
        byte[] bytes = response ? log.getResponseBodyBytes() : log.getRequestBodyBytes();
        if (bytes != null && bytes.length > 0 && BodyDecoder.isBinary(bytes)) {
            String rendered = renderBinary(bytes);
            store(log, response, rendered);
            setBodyText(area, rendered);
            return;
        }

        String raw = response ? log.getResponseBody() : log.getRequestBody();

        // Huge bodies (e.g. a 2 MB challenges payload): pretty-printing balloons size and line count,
        // and feeding all of it to the JTextArea freezes the EDT. Skip formatting, cache the raw text
        // so reselecting is instant, and let setBodyText cap what is actually rendered.
        if (raw.length() > PRETTY_PRINT_LIMIT) {
            store(log, response, raw);
            setBodyText(area, raw);
            return;
        }

        if (raw.length() < ASYNC_FORMAT_THRESHOLD) {
            String formatted = BodyFormatter.format(raw);
            store(log, response, formatted);
            setBodyText(area, formatted);
            return;
        }

        setTextIfChanged(area, "Formatting large body (" + Theme.formatSize(raw.length()) + ")…");
        String key = log.getId() + (response ? ":response" : ":request");
        if (!formattingInProgress.add(key)) {
            return; // Already being formatted
        }
        new SwingWorker<String, Void>() {
            @Override
            protected String doInBackground() {
                return BodyFormatter.format(raw);
            }

            @Override
            protected void done() {
                formattingInProgress.remove(key);
                try {
                    String formatted = get();
                    // Only cache if the body didn't change meanwhile
                    String now = response ? log.getResponseBody() : log.getRequestBody();
                    if (now == raw) {
                        store(log, response, formatted);
                    }
                    if (current == log) {
                        displayRequest(log);
                    }
                } catch (Exception e) {
                    if (current == log) {
                        setBodyText(area, raw);
                    }
                }
            }
        }.execute();
    }

    /**
     * Renders a body into the area, capping the length first. A JTextArea lays out its whole
     * document on the EDT, so a multi-MB body would freeze the app — we show the first
     * {@link #MAX_RENDER_CHARS} and point to "Copy Body" for the full content.
     */
    private void setBodyText(JTextArea area, String text) {
        if (text != null && text.length() > MAX_RENDER_CHARS) {
            int hidden = text.length() - MAX_RENDER_CHARS;
            String notice = "\n\n──────── corpo truncado na exibição ────────\n"
                    + Theme.formatSize(hidden) + " ocultos de " + Theme.formatSize(text.length())
                    + ". Use o botão ⧉ (canto superior direito) para copiar o conteúdo completo.";
            setTextIfChanged(area, text.substring(0, MAX_RENDER_CHARS) + notice);
        } else {
            setTextIfChanged(area, text);
        }
    }

    /** Builds the decoded view of a binary body, prefixed with a banner that names what it is. */
    private static String renderBinary(byte[] bytes) {
        BodyDecoder.Result result = bytes.length <= PRETTY_PRINT_LIMIT
                ? BodyDecoder.decode(bytes)
                : new BodyDecoder.Result("binary", BodyDecoder.hexDump(bytes, BodyDecoder.HEX_LIMIT));
        String banner = "⬢ corpo binário — " + result.badge() + " · " + Theme.formatSize(bytes.length)
                + "   (decodificado; não é o texto cru)\n"
                + "──────────────────────────────────────────────\n\n";
        return banner + result.text();
    }

    private static void store(RequestLog log, boolean response, String formatted) {
        if (response) {
            log.setFormattedResponseBody(formatted);
        } else {
            log.setFormattedRequestBody(formatted);
        }
    }

    /** Replaces the text only if it changed, so updates of the selected request don't reset the scroll. */
    private static void setTextIfChanged(JTextArea area, String text) {
        if (Objects.equals(area.getClientProperty(SHOWN_TEXT), text)) {
            return;
        }
        area.putClientProperty(SHOWN_TEXT, text);
        area.setText(text);
        area.setCaretPosition(0);
    }

    private static String buildHeadersText(RequestLog log) {
        int status = log.getStatusCode();
        StringBuilder sb = new StringBuilder();
        sb.append("=== GENERAL ===\n");
        sb.append("URL: ").append(log.getUrl()).append("\n");
        sb.append("Method: ").append(log.getMethod()).append("\n");
        sb.append("Status Code: ").append(status == -1 ? "PENDING" : status).append("\n");
        sb.append("Timestamp: ").append(new java.util.Date(log.getTimestamp())).append("\n");
        if (status != -1) {
            sb.append("Duration: ").append(Theme.formatDuration(log.getDurationMs())).append("\n");
            sb.append("Response Size: ").append(Theme.formatSize(log.getResponseSize())).append("\n");
        }

        sb.append("\n=== REQUEST HEADERS ===\n");
        appendHeaders(sb, log.getRequestHeaders());

        sb.append("\n=== RESPONSE HEADERS ===\n");
        appendHeaders(sb, log.getResponseHeaders());
        return sb.toString();
    }

    private static void appendHeaders(StringBuilder sb, Map<String, List<String>> headers) {
        if (headers == null || headers.isEmpty()) {
            sb.append("(None)\n");
            return;
        }
        headers.forEach((key, values) -> {
            String k = key == null ? "(None)" : key;
            sb.append(k).append(": ").append(String.join(", ", values)).append("\n");
        });
    }

    // ------------------------------------------------------------------ search

    public void openSearch() {
        searchBar.setVisible(true);
        revalidate();
        searchField.requestFocusInWindow();
        searchField.selectAll();
        runSearch();
    }

    private void closeSearch() {
        searchBar.setVisible(false);
        clearHighlights();
        revalidate();
    }

    private JTextArea activeArea() {
        return switch (tabbedPane.getSelectedIndex()) {
            case 0 -> responseBodyArea;
            case 1 -> requestBodyArea;
            default -> headersArea;
        };
    }

    private void clearHighlights() {
        requestBodyArea.getHighlighter().removeAllHighlights();
        responseBodyArea.getHighlighter().removeAllHighlights();
        headersArea.getHighlighter().removeAllHighlights();
        matchStarts.clear();
        currentMatch = -1;
        currentMatchTag = null;
    }

    private void runSearch() {
        clearHighlights();
        String query = searchField.getText();
        if (query.isEmpty()) {
            searchCountLabel.setText(" ");
            return;
        }

        JTextArea area = activeArea();
        Matcher m = Pattern.compile(Pattern.quote(query), Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE)
                .matcher(area.getText());
        Highlighter highlighter = area.getHighlighter();
        matchLength = query.length();
        while (m.find() && matchStarts.size() < MAX_SEARCH_HIGHLIGHTS) {
            matchStarts.add(m.start());
            try {
                highlighter.addHighlight(m.start(), m.end(), matchPainter);
            } catch (BadLocationException ignored) {
            }
        }

        if (matchStarts.isEmpty()) {
            searchCountLabel.setText("No matches");
            searchCountLabel.setForeground(Theme.RED);
        } else {
            searchCountLabel.setForeground(Theme.TEXT_MUTED);
            goToMatch(0);
        }
    }

    private void moveMatch(int delta) {
        if (!searchBar.isVisible()) {
            openSearch();
            return;
        }
        if (matchStarts.isEmpty()) return;
        int next = (currentMatch + delta + matchStarts.size()) % matchStarts.size();
        goToMatch(next);
    }

    private void goToMatch(int index) {
        JTextArea area = activeArea();
        Highlighter highlighter = area.getHighlighter();
        if (currentMatchTag != null) {
            highlighter.removeHighlight(currentMatchTag);
        }
        currentMatch = index;
        int start = matchStarts.get(index);
        try {
            currentMatchTag = highlighter.addHighlight(start, start + matchLength, currentPainter);
            Rectangle2D rect = area.modelToView2D(start);
            if (rect != null) {
                Rectangle r = rect.getBounds();
                r.grow(40, 40); // keep some context around the match
                area.scrollRectToVisible(r);
            }
        } catch (BadLocationException ignored) {
        }
        String suffix = matchStarts.size() >= MAX_SEARCH_HIGHLIGHTS ? "+" : "";
        searchCountLabel.setText((index + 1) + " / " + matchStarts.size() + suffix);
    }
}
