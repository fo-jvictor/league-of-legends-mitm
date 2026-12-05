package org.example.ui;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.text.JTextComponent;
import java.awt.*;
import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

/** One Repeater tab: edit a request on the left, send it, inspect the response on the right. */
public class RepeaterPanel extends JPanel {

    private static final String[] METHODS = {"GET", "POST", "PUT", "PATCH", "DELETE", "HEAD", "OPTIONS"};

    private final HttpSender sender = new HttpSender();

    private final JComboBox<String> methodBox;
    private final JTextField urlField;
    private final JButton sendButton;

    private final JTextArea requestHeadersArea;
    private final JTextArea requestBodyArea;
    private final JTabbedPane requestTabs;
    private final String originalBody;

    private final JLabel responseMeta;
    private final JTextArea responseBodyArea;
    private final JTextArea responseHeadersArea;

    private final String tabTitle;

    public RepeaterPanel(RequestLog log) {
        this.tabTitle = log.getMethod() + " " + log.getHost();
        this.originalBody = log.getRequestBody();
        setLayout(new BorderLayout(0, 8));
        setBackground(Theme.BG_DARK);
        setBorder(new EmptyBorder(8, 8, 8, 8));

        // --- Top bar: method, URL, send -------------------------------------------------
        JPanel topBar = new JPanel(new BorderLayout(6, 0));
        topBar.setOpaque(false);

        methodBox = new JComboBox<>(METHODS);
        methodBox.setEditable(true);
        methodBox.setSelectedItem(log.getMethod());
        methodBox.setFont(Theme.UI_BOLD);
        methodBox.setPreferredSize(new Dimension(100, 30));

        urlField = new JTextField(log.getUrl());
        RequestDetailPanel.styleInput(urlField);
        urlField.setFont(Theme.MONO);
        urlField.setCaretPosition(0);

        // Enable undo/redo (Ctrl+Z / Ctrl+Y) on the editable fields. Install AFTER the initial
        // text above, so the first undo reverts the user's edits, not the preloaded value.
        UndoSupport.install(urlField);
        if (methodBox.getEditor().getEditorComponent() instanceof JTextComponent methodEditor) {
            UndoSupport.install(methodEditor);
        }

        sendButton = RequestDetailPanel.createButton("Send  ▶", "Send this request (Ctrl+Enter)", e -> send());
        sendButton.setFont(Theme.UI_BOLD);

        topBar.add(methodBox, BorderLayout.WEST);
        topBar.add(urlField, BorderLayout.CENTER);
        topBar.add(sendButton, BorderLayout.EAST);
        add(topBar, BorderLayout.NORTH);

        // --- Request (left) -------------------------------------------------------------
        requestHeadersArea = createArea(true);
        requestHeadersArea.setText(HttpSender.headersToText(log.getRequestHeaders()));
        requestHeadersArea.setCaretPosition(0);
        requestBodyArea = createArea(true);
        // Pretty-print JSON on load so the body is readable; Minify reverts to the exact single line.
        requestBodyArea.setText(prettyJson(log.getRequestBody()));
        requestBodyArea.setCaretPosition(0);
        UndoSupport.install(requestHeadersArea);
        UndoSupport.install(requestBodyArea);

        requestTabs = themedTabs();
        requestTabs.addTab("Request Headers", scroll(requestHeadersArea));
        requestTabs.addTab("Request Body", scroll(requestBodyArea));

        JPanel requestPanel = requestSection(requestTabs);

        // --- Response (right) -----------------------------------------------------------
        responseMeta = new JLabel("Not sent yet.");
        responseMeta.setFont(Theme.UI_BOLD);
        responseMeta.setForeground(Theme.TEXT_MUTED);
        responseMeta.setBorder(new EmptyBorder(0, 2, 6, 2));

        responseBodyArea = createArea(false);
        responseHeadersArea = createArea(false);

        JTabbedPane responseTabs = themedTabs();
        responseTabs.addTab("Response Body", scroll(responseBodyArea));
        responseTabs.addTab("Response Headers", scroll(responseHeadersArea));

        JPanel responsePanel = new JPanel(new BorderLayout());
        responsePanel.setOpaque(false);
        JLabel responseTitle = sectionLabel("RESPONSE");
        JPanel responseHeader = new JPanel(new BorderLayout());
        responseHeader.setOpaque(false);
        responseHeader.add(responseTitle, BorderLayout.NORTH);
        responseHeader.add(responseMeta, BorderLayout.SOUTH);
        responsePanel.add(responseHeader, BorderLayout.NORTH);
        responsePanel.add(responseTabs, BorderLayout.CENTER);

        JSplitPane split = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, requestPanel, responsePanel);
        split.setResizeWeight(0.5);
        split.setDividerLocation(560);
        split.setDividerSize(4);
        split.setBorder(null);
        split.setBackground(Theme.BG_DARK);
        add(split, BorderLayout.CENTER);

        // Ctrl+Enter sends from anywhere in the panel
        KeyStroke ctrlEnter = KeyStroke.getKeyStroke(KeyEvent.VK_ENTER, InputEvent.CTRL_DOWN_MASK);
        getInputMap(WHEN_ANCESTOR_OF_FOCUSED_COMPONENT).put(ctrlEnter, "send");
        getActionMap().put("send", new AbstractAction() {
            @Override
            public void actionPerformed(java.awt.event.ActionEvent e) {
                send();
            }
        });
    }

    public String getTabTitle() {
        return tabTitle;
    }

    private void send() {
        String method = String.valueOf(methodBox.getEditor().getItem()).trim();
        String url = urlField.getText().trim();
        String headers = requestHeadersArea.getText();
        String body = requestBodyArea.getText();

        if (url.isEmpty()) {
            responseMeta.setText("Enter a URL first.");
            responseMeta.setForeground(Theme.RED);
            return;
        }

        sendButton.setEnabled(false);
        responseMeta.setText("Sending…");
        responseMeta.setForeground(Theme.ORANGE);

        new SwingWorker<HttpSender.Response, Void>() {
            private Exception error;

            @Override
            protected HttpSender.Response doInBackground() {
                try {
                    return sender.send(method, url, headers, body);
                } catch (Exception e) {
                    error = e;
                    return null;
                }
            }

            @Override
            protected void done() {
                sendButton.setEnabled(true);
                if (error != null) {
                    responseMeta.setText("Error: " + error.getClass().getSimpleName() + " — " + error.getMessage());
                    responseMeta.setForeground(Theme.RED);
                    responseBodyArea.setText("");
                    responseHeadersArea.setText("");
                    return;
                }
                showResponse(getResult());
            }

            private HttpSender.Response getResult() {
                try {
                    return get();
                } catch (Exception e) {
                    return null;
                }
            }
        }.execute();
    }

    private void showResponse(HttpSender.Response response) {
        if (response == null) {
            return;
        }
        long size = response.body().length;
        StringBuilder meta = new StringBuilder();
        meta.append("Status ").append(response.status())
                .append("   ·   ").append(Theme.formatDuration(response.durationMs()))
                .append("   ·   ").append(Theme.formatSize(size));
        if (!response.skippedHeaders().isEmpty()) {
            meta.append("   ·   dropped headers: ").append(String.join(", ", response.skippedHeaders()));
        }
        responseMeta.setText(meta.toString());
        responseMeta.setForeground(Theme.statusColor(response.status()));

        String bodyText = new String(response.body(), StandardCharsets.UTF_8);
        responseBodyArea.setText(BodyFormatter.format(bodyText));
        responseBodyArea.setCaretPosition(0);

        StringBuilder headers = new StringBuilder();
        response.headers().forEach((key, values) -> {
            if (key == null || key.startsWith(":")) return;
            for (String value : values) {
                headers.append(key).append(": ").append(value).append('\n');
            }
        });
        responseHeadersArea.setText(headers.toString());
        responseHeadersArea.setCaretPosition(0);
    }

    // ---------------------------------------------------------------- JSON formatting

    /** Pretty-prints a JSON body; blank or non-JSON is returned as plain text (never "[Empty Body]"). */
    private static String prettyJson(String body) {
        if (body == null || body.isBlank()) {
            return "";
        }
        return BodyFormatter.format(body);
    }

    /** Reformats the Request Body as indented JSON (undoable with Ctrl+Z). */
    private void formatBody() {
        applyToBody(BodyFormatter.format(requestBodyArea.getText()));
    }

    /** Compacts the Request Body JSON back to a single line (reparses, so key order may change). */
    private void minifyBody() {
        applyToBody(BodyFormatter.minify(requestBodyArea.getText()));
    }

    /** Restores the exact original body as captured (byte-faithful: same keys, order and spacing). */
    private void rawBody() {
        applyToBody(originalBody);
    }

    private void applyToBody(String text) {
        requestTabs.setSelectedIndex(1); // Request Body tab, so the change is visible
        if (!text.equals(requestBodyArea.getText())) {
            requestBodyArea.setText(text);
            requestBodyArea.setCaretPosition(0);
        }
    }

    /** REQUEST section: title on the left, Format/Minify buttons on the right. */
    private JPanel requestSection(Component content) {
        JPanel header = new JPanel(new BorderLayout());
        header.setOpaque(false);
        header.add(sectionLabel("REQUEST"), BorderLayout.WEST);

        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT, 4, 0));
        buttons.setOpaque(false);
        buttons.add(RequestDetailPanel.createButton("Format JSON", "Indent the JSON body (Request Body)", e -> formatBody()));
        buttons.add(RequestDetailPanel.createButton("Minify", "Compact the JSON onto one line (reparses)", e -> minifyBody()));
        buttons.add(RequestDetailPanel.createButton("Raw", "Restore the exact original body (same order/bytes)", e -> rawBody()));
        header.add(buttons, BorderLayout.EAST);

        JPanel panel = new JPanel(new BorderLayout());
        panel.setOpaque(false);
        panel.add(header, BorderLayout.NORTH);
        panel.add(content, BorderLayout.CENTER);
        return panel;
    }

    // ---------------------------------------------------------------- styling helpers

    private static JTextArea createArea(boolean editable) {
        JTextArea area = new JTextArea();
        area.setEditable(editable);
        area.setBackground(Theme.BG_DARKEST);
        area.setForeground(Theme.TEXT);
        area.setCaretColor(Theme.TEXT);
        area.setSelectionColor(Theme.BG_SELECTED);
        area.setSelectedTextColor(Theme.TEXT);
        area.setFont(Theme.MONO);
        area.setTabSize(4);
        // Wrap long lines so a single-line JSON body doesn't force horizontal scrolling.
        // This is purely visual: it inserts no newlines, so the bytes sent are unchanged.
        area.setLineWrap(true);
        area.setWrapStyleWord(false);
        area.setMargin(new Insets(8, 8, 8, 8));
        return area;
    }

    private static JScrollPane scroll(JTextArea area) {
        JScrollPane pane = new JScrollPane(area);
        pane.setBorder(BorderFactory.createLineBorder(Theme.BORDER, 1));
        pane.getViewport().setBackground(Theme.BG_DARKEST);
        return pane;
    }

    private static JTabbedPane themedTabs() {
        JTabbedPane tabs = new JTabbedPane();
        tabs.setBackground(Theme.BG_DARK);
        tabs.setForeground(Theme.TEXT);
        tabs.setFont(Theme.UI_BOLD);
        return tabs;
    }

    private static JLabel sectionLabel(String text) {
        JLabel label = new JLabel(text);
        label.setFont(Theme.UI_BOLD);
        label.setForeground(Theme.ACCENT);
        label.setBorder(new EmptyBorder(0, 2, 4, 2));
        return label;
    }

}
