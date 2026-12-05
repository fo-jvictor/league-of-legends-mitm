package org.example.ui;

import org.example.lifecycle.ProxyLifecycleManager;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.table.JTableHeader;
import javax.swing.table.TableColumnModel;
import javax.swing.table.TableRowSorter;
import java.awt.*;
import java.awt.datatransfer.StringSelection;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.function.Predicate;

public class RequestVisualizerFrame extends JFrame implements RequestLogManager.RequestLogListener {

    private final RequestTableModel tableModel = new RequestTableModel();
    private final TableRowSorter<RequestTableModel> sorter = new TableRowSorter<>(tableModel);
    private final JTable table;
    private final RequestDetailPanel detailPanel;
    private final JTextField filterField;
    private final JToggleButton pauseButton;
    private final JCheckBox autoScrollBox;
    private final JCheckBox onlyFlaggedBox;
    private final JButton methodFilterButton;
    private final JButton authFilterButton;
    private final JLabel statusTextLabel;

    private static final String[] HTTP_METHODS = {
            "GET", "POST", "PUT", "PATCH", "DELETE", "HEAD", "OPTIONS"
    };

    /** Auth-filter categories: {key, rótulo do menu}. Keys ligam a {@link #authMatcher}. */
    private static final String[][] AUTH_CATEGORIES = {
            {"ledge-jwt", "Origem do Bearer ledge (login-queue + session/create)"},
            {"token", "Tokens / JWT"},
            {"auth", "Headers de auth enviados"},
            {"cookie", "Set-Cookie na resposta"},
            {"host:auth", "Host de login / RSO"},
            {"host:entitlements", "Entitlements"},
    };

    /** Methods selected in the toolbar (empty = all methods pass). */
    private final java.util.Set<String> selectedMethods = new java.util.LinkedHashSet<>();
    /** Auth categories selected (empty = no auth filtering); combined with OR, then AND with the rest. */
    private final java.util.Set<String> selectedAuth = new java.util.LinkedHashSet<>();
    private final Settings settings = Settings.getInstance();

    /** Waits for typing to stop before re-filtering the table. */
    private final Timer filterDebounce;
    private Predicate<RequestLog> filter = log -> true;

    public RequestVisualizerFrame() {
        super("Riot Client HTTP Interceptor Visualizer");

        setSize(1300, 780);
        setLocationRelativeTo(null);
        setDefaultCloseOperation(JFrame.DO_NOTHING_ON_CLOSE); // Shut down via WindowListener

        UIManager.put("TabbedPane.background", Theme.BG_DARK);
        UIManager.put("TabbedPane.foreground", Theme.TEXT);
        UIManager.put("TabbedPane.selected", Theme.BG_DARKER);

        JPanel mainPanel = new JPanel(new BorderLayout());
        mainPanel.setBackground(Theme.BG_DARK);
        setContentPane(mainPanel);

        // 1. Toolbar (Filter, Pause, Auto-scroll, Clear)
        JPanel toolbarPanel = new JPanel(new BorderLayout(10, 0));
        toolbarPanel.setBackground(Theme.BG_DARKEST);
        toolbarPanel.setBorder(new EmptyBorder(8, 10, 8, 10));

        JPanel filterPanel = new JPanel(new BorderLayout(5, 0));
        filterPanel.setOpaque(false);
        JLabel filterLabel = new JLabel("Filter:");
        filterLabel.setForeground(Theme.TEXT);
        filterLabel.setFont(Theme.UI_BOLD);
        filterLabel.setToolTipText(RequestFilter.HELP);

        filterField = new JTextField();
        RequestDetailPanel.styleInput(filterField);
        filterField.setToolTipText(RequestFilter.HELP);
        UndoSupport.install(filterField);
        filterPanel.add(filterLabel, BorderLayout.WEST);
        filterPanel.add(filterField, BorderLayout.CENTER);
        toolbarPanel.add(filterPanel, BorderLayout.CENTER);

        JPanel actionPanel = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        actionPanel.setOpaque(false);

        selectedMethods.addAll(settings.getMethods());
        methodFilterButton = RequestDetailPanel.createButton("Method ▾",
                "Mostrar apenas requests destes métodos HTTP (pode escolher vários)",
                e -> {
                    Component src = (Component) e.getSource();
                    buildMethodMenu().show(src, 0, src.getHeight());
                });
        updateMethodButton();
        actionPanel.add(methodFilterButton);

        autoScrollBox = new JCheckBox("Auto-scroll", settings.isAutoScroll());
        autoScrollBox.setOpaque(false);
        autoScrollBox.setForeground(Theme.TEXT);
        autoScrollBox.setFont(Theme.UI);
        autoScrollBox.setFocusPainted(false);
        autoScrollBox.setToolTipText("Scroll to new requests as they arrive");
        autoScrollBox.addActionListener(e -> settings.setAutoScroll(autoScrollBox.isSelected()));
        actionPanel.add(autoScrollBox);

        onlyFlaggedBox = new JCheckBox("Only flagged", settings.isOnlyFlagged());
        onlyFlaggedBox.setOpaque(false);
        onlyFlaggedBox.setForeground(Theme.TEXT);
        onlyFlaggedBox.setFont(Theme.UI);
        onlyFlaggedBox.setFocusPainted(false);
        onlyFlaggedBox.setToolTipText("Show only requests with an auto-triage flag (A/C/T/#)");
        onlyFlaggedBox.addActionListener(e -> {
            settings.setOnlyFlagged(onlyFlaggedBox.isSelected());
            applyFilter();
        });
        actionPanel.add(onlyFlaggedBox);

        pauseButton = new JToggleButton("Pause");
        pauseButton.setFocusPainted(false);
        pauseButton.setBackground(Theme.BG_SELECTED);
        pauseButton.setForeground(Theme.TEXT);
        pauseButton.setFont(Theme.UI);
        pauseButton.setToolTipText("Stop recording new requests (traffic is still proxied)");
        pauseButton.addActionListener(e -> {
            boolean paused = pauseButton.isSelected();
            RequestLogManager.getInstance().setPaused(paused);
            pauseButton.setText(paused ? "Resume" : "Pause");
            updateStatusLabel();
        });
        actionPanel.add(pauseButton);

        actionPanel.add(RequestDetailPanel.createButton("Clear Log", "Remove all captured requests",
                e -> RequestLogManager.getInstance().clear()));

        toolbarPanel.add(actionPanel, BorderLayout.EAST);
        mainPanel.add(toolbarPanel, BorderLayout.NORTH);

        // 2. Request table
        table = new JTable(tableModel);
        table.setRowSorter(sorter);
        sorter.setSortsOnUpdates(true); // re-apply filter/sort when a pending request gets its response
        sorter.setRowFilter(new RowFilter<>() {
            @Override
            public boolean include(Entry<? extends RequestTableModel, ? extends Integer> entry) {
                return filter.test(tableModel.getLog(entry.getIdentifier()));
            }
        });
        table.setDefaultRenderer(Object.class, new RequestTableCellRenderer());
        table.setDefaultRenderer(Long.class, new RequestTableCellRenderer());
        table.setDefaultRenderer(Integer.class, new RequestTableCellRenderer());
        table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        table.setBackground(Theme.BG_DARKEST);
        table.setForeground(Theme.TEXT);
        table.setGridColor(Theme.BORDER);
        table.setShowGrid(false);
        table.setIntercellSpacing(new Dimension(0, 0));
        table.setRowHeight(24);
        table.setFillsViewportHeight(true);
        table.setAutoResizeMode(JTable.AUTO_RESIZE_SUBSEQUENT_COLUMNS);

        JTableHeader header = table.getTableHeader();
        header.setBackground(Theme.BG_DARKER);
        header.setForeground(Theme.TEXT);
        header.setFont(Theme.UI_BOLD);
        header.setReorderingAllowed(true);

        TableColumnModel columns = table.getColumnModel();
        // Small columns get a fixed minimum so they never truncate; host/path share the remaining space.
        int[] minWidths = {40, 92, 58, 52, 46, 120, 160, 72, 72};
        int[] widths = {40, 92, 58, 52, 62, 190, 330, 72, 72};
        for (int i = 0; i < widths.length; i++) {
            columns.getColumn(i).setMinWidth(minWidths[i]);
            columns.getColumn(i).setPreferredWidth(widths[i]);
        }

        // Column visibility: right-click the header or use the "Columns" button
        ColumnChooser columnChooser = new ColumnChooser(table);
        columnChooser.applyHidden(settings.getHiddenColumns());
        columnChooser.setOnChange(() -> settings.setHiddenColumns(columnChooser.hiddenModelIndices()));
        header.addMouseListener(new MouseAdapter() {
            @Override
            public void mousePressed(MouseEvent e) {
                maybeShow(e);
            }

            @Override
            public void mouseReleased(MouseEvent e) {
                maybeShow(e);
            }

            private void maybeShow(MouseEvent e) {
                if (e.isPopupTrigger()) {
                    columnChooser.buildMenu().show(header, e.getX(), e.getY());
                }
            }
        });
        JButton[] columnsButton = new JButton[1];
        columnsButton[0] = RequestDetailPanel.createButton("Columns ▾", "Show / hide table columns",
                e -> columnChooser.buildMenu().show(columnsButton[0], 0, columnsButton[0].getHeight()));
        actionPanel.add(columnsButton[0], 0);

        actionPanel.add(RequestDetailPanel.createButton("Match & Replace", "Regras que reescrevem requests/responses em tempo real",
                e -> openMatchReplace()), 0);

        actionPanel.add(RequestDetailPanel.createButton("Endpoints", "Agrupar requisições por endpoint (com contador)",
                e -> openEndpoints()), 0);

        actionPanel.add(RequestDetailPanel.createButton("Export HAR", "Exportar tudo que foi capturado em .har (headers+body; reimportável no Burp/DevTools)",
                e -> exportHar()), 0);

        authFilterButton = RequestDetailPanel.createButton("Auth ▾",
                "Isolar requisições de login / token (RSO) — pode marcar várias (OU entre elas)",
                e -> {
                    Component src = (Component) e.getSource();
                    buildAuthMenu().show(src, 0, src.getHeight());
                });
        actionPanel.add(authFilterButton, 0);

        JScrollPane tableScroll = new JScrollPane(table);
        tableScroll.setBorder(BorderFactory.createMatteBorder(0, 0, 0, 1, Theme.BORDER));
        tableScroll.getViewport().setBackground(Theme.BG_DARKEST);

        detailPanel = new RequestDetailPanel();

        JSplitPane splitPane = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, tableScroll, detailPanel);
        splitPane.setDividerLocation(700);
        splitPane.setDividerSize(4);
        splitPane.setBorder(null);
        splitPane.setBackground(Theme.BG_DARK);
        mainPanel.add(splitPane, BorderLayout.CENTER);

        // 3. Status Bar at the bottom
        JPanel statusBar = new JPanel(new FlowLayout(FlowLayout.LEFT, 10, 3));
        statusBar.setBackground(Theme.BG_DARKEST);
        statusBar.setBorder(BorderFactory.createMatteBorder(1, 0, 0, 0, Theme.BORDER));
        statusTextLabel = new JLabel();
        statusTextLabel.setForeground(Theme.TEXT_MUTED);
        statusTextLabel.setFont(new Font("SansSerif", Font.PLAIN, 11));
        statusBar.add(statusTextLabel);
        JLabel hint = new JLabel("Flags: A=auth C=set-cookie T=token #=id  ·  Right-click a row: Send to Repeater / copy  ·  Ctrl+F: search body");
        hint.setForeground(Theme.TEXT_MUTED);
        hint.setFont(new Font("SansSerif", Font.PLAIN, 11));
        statusBar.add(hint);
        mainPanel.add(statusBar, BorderLayout.SOUTH);

        // Selection -> details
        table.getSelectionModel().addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting()) {
                RequestLog selected = getSelectedLog();
                if (selected != null) {
                    detailPanel.displayRequest(selected);
                }
            }
        });

        // Right-click menu
        installContextMenu();

        // Filter with debounce
        filterDebounce = new Timer(200, e -> applyFilter());
        filterDebounce.setRepeats(false);
        filterField.getDocument().addDocumentListener(SimpleDocumentListener.of(filterDebounce::restart));

        // Window closing handling
        addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosing(WindowEvent e) {
                int confirm = JOptionPane.showConfirmDialog(
                        RequestVisualizerFrame.this,
                        "Are you sure you want to exit? This will shut down all active proxies and restore configurations.",
                        "Exit Proxy Visualizer",
                        JOptionPane.YES_NO_OPTION,
                        JOptionPane.QUESTION_MESSAGE
                );
                if (confirm == JOptionPane.YES_OPTION) {
                    new Thread(() -> {
                        System.out.println("[UI] User closed window. Shutting down proxy servers...");
                        ProxyLifecycleManager manager = ProxyLifecycleManager.getInstance();
                        if (manager != null) {
                            manager.close();
                        }
                        System.exit(0);
                    }).start();
                }
            }
        });

        // Subscribe to log events and load what was captured before the window opened
        RequestLogManager.getInstance().addListener(this);
        tableModel.setAll(RequestLogManager.getInstance().getLogs());
        applyFilter(); // reflect any restored method / only-flagged settings
    }

    // ------------------------------------------------------------------ helpers

    private RequestLog getSelectedLog() {
        int viewRow = table.getSelectedRow();
        if (viewRow == -1) return null;
        return tableModel.getLog(table.convertRowIndexToModel(viewRow));
    }

    /** Builds the multi-select method menu fresh each time it opens. */
    private JPopupMenu buildMethodMenu() {
        JPopupMenu menu = new JPopupMenu();
        for (String method : HTTP_METHODS) {
            JCheckBoxMenuItem item = new JCheckBoxMenuItem(method, selectedMethods.contains(method));
            item.addActionListener(e -> {
                if (item.isSelected()) {
                    selectedMethods.add(method);
                } else {
                    selectedMethods.remove(method);
                }
                settings.setMethods(selectedMethods);
                updateMethodButton();
                applyFilter();
            });
            menu.add(item);
        }
        menu.addSeparator();
        JMenuItem all = new JMenuItem("Todos (limpar seleção)");
        all.setEnabled(!selectedMethods.isEmpty());
        all.addActionListener(e -> {
            selectedMethods.clear();
            settings.setMethods(selectedMethods);
            updateMethodButton();
            applyFilter();
        });
        menu.add(all);
        return menu;
    }

    /**
     * Multi-select menu that narrows the table to login / token traffic (RSO auth flow).
     * Categories combine with OR (any selected category matches); the result is ANDed with the
     * text filter, only-flagged and method filters. Independent of the filter box (doesn't overwrite it).
     */
    private JPopupMenu buildAuthMenu() {
        JPopupMenu menu = new JPopupMenu();
        for (String[] category : AUTH_CATEGORIES) {
            String key = category[0];
            JCheckBoxMenuItem item = new JCheckBoxMenuItem(category[1], selectedAuth.contains(key));
            item.addActionListener(e -> {
                if (item.isSelected()) {
                    selectedAuth.add(key);
                } else {
                    selectedAuth.remove(key);
                }
                updateAuthButton();
                applyFilter();
            });
            menu.add(item);
        }
        menu.addSeparator();
        JMenuItem clear = new JMenuItem("Limpar seleção");
        clear.setEnabled(!selectedAuth.isEmpty());
        clear.addActionListener(e -> {
            selectedAuth.clear();
            updateAuthButton();
            applyFilter();
        });
        menu.add(clear);
        return menu;
    }

    private void updateAuthButton() {
        if (selectedAuth.isEmpty()) {
            authFilterButton.setText("Auth ▾");
        } else {
            authFilterButton.setText("Auth: " + String.join(",", selectedAuth) + " ▾");
        }
    }

    /** Predicate for one auth category key (see {@link #AUTH_CATEGORIES}). */
    private static Predicate<RequestLog> authMatcher(String key) {
        return switch (key) {
            // The calls that mint the Bearer used by ledge/SGP endpoints:
            // login-queue → login-queue token, session/create → session token (the ledge Bearer, in its response).
            case "ledge-jwt" -> log -> {
                String p = log.getPath();
                return p != null && (p.contains("/session-external/") || p.contains("/login-queue/"));
            };
            case "token" -> log -> (log.getFlags() & RequestFlags.TOKEN) != 0;
            case "auth" -> log -> (log.getFlags() & RequestFlags.AUTH) != 0;
            case "cookie" -> log -> (log.getFlags() & RequestFlags.COOKIE) != 0;
            case "host:auth" -> log -> containsIgnoreCase(log.getHost(), "auth");
            case "host:entitlements" -> log -> containsIgnoreCase(log.getHost(), "entitlements");
            default -> log -> true;
        };
    }

    private static boolean containsIgnoreCase(String haystack, String needle) {
        return haystack != null && haystack.toLowerCase().contains(needle);
    }

    private void updateMethodButton() {
        if (selectedMethods.isEmpty()) {
            methodFilterButton.setText("Method ▾");
        } else {
            methodFilterButton.setText("Method: " + String.join(",", selectedMethods) + " ▾");
        }
    }

    private void applyFilter() {
        Predicate<RequestLog> base = RequestFilter.parse(filterField.getText());
        if (onlyFlaggedBox.isSelected()) {
            base = base.and(log -> log.getFlags() != 0);
        }
        if (!selectedMethods.isEmpty()) {
            base = base.and(log -> {
                String m = log.getMethod();
                return m != null && selectedMethods.contains(m.toUpperCase());
            });
        }
        if (!selectedAuth.isEmpty()) {
            Predicate<RequestLog> authPred = null;
            for (String key : selectedAuth) {
                Predicate<RequestLog> m = authMatcher(key);
                authPred = (authPred == null) ? m : authPred.or(m);
            }
            base = base.and(authPred);
        }
        filter = base;

        RequestLog selected = getSelectedLog();
        sorter.allRowsChanged();

        // Keep the selection if it is still visible, otherwise clear the details
        if (selected != null) {
            int modelRow = tableModel.indexOf(selected);
            int viewRow = modelRow == -1 ? -1 : table.convertRowIndexToView(modelRow);
            if (viewRow != -1) {
                table.setRowSelectionInterval(viewRow, viewRow);
                table.scrollRectToVisible(table.getCellRect(viewRow, 0, true));
            } else {
                table.clearSelection();
                detailPanel.clear();
            }
        }
        updateStatusLabel();
    }

    private RepeaterFrame repeaterFrame;

    private void sendToRepeater(RequestLog log) {
        if (repeaterFrame == null) {
            repeaterFrame = new RepeaterFrame();
        }
        repeaterFrame.addRequest(log);
    }

    private MatchReplaceFrame matchReplaceFrame;

    private void openMatchReplace() {
        if (matchReplaceFrame == null) {
            matchReplaceFrame = new MatchReplaceFrame();
        }
        matchReplaceFrame.setVisible(true);
        matchReplaceFrame.setExtendedState(matchReplaceFrame.getExtendedState() & ~Frame.ICONIFIED);
        matchReplaceFrame.toFront();
    }

    private EndpointsFrame endpointsFrame;

    private void openEndpoints() {
        if (endpointsFrame == null) {
            endpointsFrame = new EndpointsFrame(this::focusEndpoint);
        }
        endpointsFrame.setVisible(true);
        endpointsFrame.setExtendedState(endpointsFrame.getExtendedState() & ~Frame.ICONIFIED);
        endpointsFrame.toFront();
    }

    /** Called when an endpoint is double-clicked: narrows the main table to it and comes forward. */
    private void focusEndpoint(EndpointKey key) {
        String text = "method:" + key.method().toLowerCase()
                + " host:" + key.host()
                + " " + key.staticPrefix();
        filterField.setText(text.trim());
        applyFilter();
        toFront();
        requestFocus();
    }

    /** Exports every captured request to a HAR file chosen by the user (runs off the EDT). */
    private void exportHar() {
        java.util.List<RequestLog> logs = RequestLogManager.getInstance().getLogs();
        if (logs.isEmpty()) {
            JOptionPane.showMessageDialog(this, "Nada capturado para exportar.",
                    "Export HAR", JOptionPane.INFORMATION_MESSAGE);
            return;
        }

        java.io.File dir = SessionLogger.logsDir();
        java.io.File startDir = dir.isDirectory() ? dir : new java.io.File(System.getProperty("user.home"));
        String stamp = new java.text.SimpleDateFormat("yyyy-MM-dd_HH-mm-ss").format(new java.util.Date());

        JFileChooser chooser = new JFileChooser(startDir);
        chooser.setDialogTitle("Exportar captura como HAR");
        chooser.setSelectedFile(new java.io.File(startDir, "mitm-capture-" + stamp + ".har"));
        if (chooser.showSaveDialog(this) != JFileChooser.APPROVE_OPTION) {
            return;
        }
        java.io.File chosen = chooser.getSelectedFile();
        if (!chosen.getName().toLowerCase().endsWith(".har")) {
            chosen = new java.io.File(chosen.getParentFile(), chosen.getName() + ".har");
        }

        final java.io.File target = chosen;
        new SwingWorker<Void, Void>() {
            private Exception error;

            @Override
            protected Void doInBackground() {
                try {
                    HarExporter.export(target, logs);
                } catch (Exception e) {
                    error = e;
                }
                return null;
            }

            @Override
            protected void done() {
                if (error != null) {
                    JOptionPane.showMessageDialog(RequestVisualizerFrame.this,
                            "Falha ao exportar: " + error.getMessage(),
                            "Export HAR", JOptionPane.ERROR_MESSAGE);
                } else {
                    JOptionPane.showMessageDialog(RequestVisualizerFrame.this,
                            logs.size() + " requisições exportadas para:\n" + target.getAbsolutePath(),
                            "Export HAR", JOptionPane.INFORMATION_MESSAGE);
                }
            }
        }.execute();
    }

    private void updateStatusLabel() {
        int total = tableModel.getRowCount();
        int shown = table.getRowCount();
        String text = "Captured: " + total;
        if (shown != total) {
            text += "  ·  Showing: " + shown;
        }
        if (RequestLogManager.getInstance().isPaused()) {
            text += "  ·  CAPTURE PAUSED";
        }
        statusTextLabel.setText(text);
    }

    private void installContextMenu() {
        JPopupMenu menu = new JPopupMenu();
        JMenuItem toRepeater = new JMenuItem("Send to Repeater");
        toRepeater.addActionListener(e -> {
            RequestLog log = getSelectedLog();
            if (log != null) {
                sendToRepeater(log);
            }
        });
        menu.add(toRepeater);
        menu.addSeparator();
        menu.add(copyItem("Copy URL", RequestLog::getUrl));
        menu.add(copyItem("Copy as cURL (bash)", CurlBuilder::toCurl));
        menu.addSeparator();
        menu.add(copyItem("Copy response body", log -> BodyFormatter.format(log.getResponseBody())));
        menu.add(copyItem("Copy request body", log -> BodyFormatter.format(log.getRequestBody())));
        menu.addSeparator();
        menu.add(copyItem("Copy request headers", log -> headersToText(log.getRequestHeaders())));
        menu.add(copyItem("Copy response headers", log -> headersToText(log.getResponseHeaders())));

        table.addMouseListener(new MouseAdapter() {
            @Override
            public void mousePressed(MouseEvent e) {
                maybeShow(e);
            }

            @Override
            public void mouseReleased(MouseEvent e) {
                maybeShow(e);
            }

            private void maybeShow(MouseEvent e) {
                if (!e.isPopupTrigger()) return;
                int row = table.rowAtPoint(e.getPoint());
                if (row == -1) return;
                table.setRowSelectionInterval(row, row);
                menu.show(table, e.getX(), e.getY());
            }
        });
    }

    private JMenuItem copyItem(String label, Function<RequestLog, String> extractor) {
        JMenuItem item = new JMenuItem(label);
        item.addActionListener(e -> {
            RequestLog log = getSelectedLog();
            if (log != null) {
                Toolkit.getDefaultToolkit().getSystemClipboard()
                        .setContents(new StringSelection(extractor.apply(log)), null);
            }
        });
        return item;
    }

    private static String headersToText(Map<String, List<String>> headers) {
        StringBuilder sb = new StringBuilder();
        headers.forEach((key, values) -> {
            if (key == null) return;
            for (String v : values) {
                sb.append(key).append(": ").append(v).append('\n');
            }
        });
        return sb.toString();
    }

    // ------------------------------------------------------------------ RequestLogListener (any thread)

    @Override
    public void onRequestAdded(RequestLog log) {
        SwingUtilities.invokeLater(() -> {
            int modelRow = tableModel.add(log);
            if (autoScrollBox.isSelected()) {
                int viewRow = table.convertRowIndexToView(modelRow);
                if (viewRow != -1) {
                    table.scrollRectToVisible(table.getCellRect(viewRow, 0, true));
                }
            }
            updateStatusLabel();
        });
    }

    @Override
    public void onRequestUpdated(RequestLog log) {
        SwingUtilities.invokeLater(() -> {
            RequestLog selected = getSelectedLog();
            tableModel.update(log);
            if (selected != null && selected.getId().equals(log.getId())) {
                detailPanel.displayRequest(log);
            }
            updateStatusLabel();
        });
    }

    @Override
    public void onLogsCleared() {
        SwingUtilities.invokeLater(() -> {
            tableModel.clear();
            detailPanel.clear();
            updateStatusLabel();
        });
    }
}
