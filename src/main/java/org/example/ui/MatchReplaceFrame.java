package org.example.ui;

import org.example.proxy.MatchReplaceEngine;
import org.example.proxy.MatchReplaceRule;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.table.JTableHeader;
import javax.swing.table.TableColumnModel;
import java.awt.*;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;

/**
 * Manages Match &amp; Replace rules: regex/literal rewrites applied by the proxy in real time to
 * request URLs, headers and bodies (and responses). Useful for IDOR/authz testing at scale —
 * e.g. rewrite {@code summonerId:X} to {@code Y} on every request without editing each one.
 */
public class MatchReplaceFrame extends JFrame implements MatchReplaceEngine.Listener {

    private final MatchReplaceEngine engine = MatchReplaceEngine.getInstance();
    private final MatchReplaceTableModel model = new MatchReplaceTableModel();
    private final JTable table;
    private JLabel statusLabel;

    public MatchReplaceFrame() {
        super("Match & Replace");
        setSize(860, 460);
        setLocationByPlatform(true);
        setDefaultCloseOperation(JFrame.HIDE_ON_CLOSE);

        JPanel content = new JPanel(new BorderLayout());
        content.setBackground(Theme.BG_DARK);
        setContentPane(content);

        JLabel help = new JLabel("<html>Regras aplicadas pelo proxy em tempo real. "
                + "URL/Body usam match (texto ou regex, com $1 na substituição); "
                + "Header define o valor (vazio = <b>remover</b> o header). "
                + "Host vazio = todos os hosts.</html>");
        help.setForeground(Theme.TEXT_MUTED);
        help.setFont(Theme.UI);
        help.setBorder(new EmptyBorder(8, 10, 8, 10));
        help.setOpaque(true);
        help.setBackground(Theme.BG_DARKEST);
        content.add(help, BorderLayout.NORTH);

        table = new JTable(model);
        table.setDefaultRenderer(Object.class, new MatchReplaceCellRenderer(model));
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
        header.setReorderingAllowed(false);

        TableColumnModel columns = table.getColumnModel();
        int[] widths = {36, 130, 150, 240, 240};
        int[] minWidths = {36, 110, 90, 140, 140};
        for (int i = 0; i < widths.length; i++) {
            columns.getColumn(i).setMinWidth(minWidths[i]);
            columns.getColumn(i).setPreferredWidth(widths[i]);
        }
        columns.getColumn(MatchReplaceTableModel.COL_ENABLED).setMaxWidth(40);

        table.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                if (e.getClickCount() == 2) {
                    int row = table.rowAtPoint(e.getPoint());
                    if (row != -1 && table.columnAtPoint(e.getPoint()) != MatchReplaceTableModel.COL_ENABLED) {
                        editRule(row);
                    }
                }
            }
        });

        JScrollPane scroll = new JScrollPane(table);
        scroll.setBorder(null);
        scroll.getViewport().setBackground(Theme.BG_DARKEST);
        content.add(scroll, BorderLayout.CENTER);

        content.add(buildToolbar(), BorderLayout.SOUTH);

        engine.addListener(this);
        updateStatus();
    }

    private JPanel buildToolbar() {
        JPanel bar = new JPanel(new BorderLayout());
        bar.setBackground(Theme.BG_DARKEST);
        bar.setBorder(BorderFactory.createMatteBorder(1, 0, 0, 0, Theme.BORDER));

        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 6));
        buttons.setOpaque(false);
        buttons.add(RequestDetailPanel.createButton("Add", "Nova regra", e -> addRule()));
        buttons.add(RequestDetailPanel.createButton("Edit", "Editar a regra selecionada", e -> editSelected()));
        buttons.add(RequestDetailPanel.createButton("Remove", "Remover a regra selecionada", e -> removeSelected()));
        buttons.add(RequestDetailPanel.createButton("▲", "Subir (ordem de aplicação)", e -> moveSelected(-1)));
        buttons.add(RequestDetailPanel.createButton("▼", "Descer (ordem de aplicação)", e -> moveSelected(1)));
        bar.add(buttons, BorderLayout.WEST);

        statusLabel = new JLabel();
        statusLabel.setForeground(Theme.TEXT_MUTED);
        statusLabel.setFont(new Font("SansSerif", Font.PLAIN, 11));
        statusLabel.setBorder(new EmptyBorder(0, 0, 0, 12));
        bar.add(statusLabel, BorderLayout.EAST);
        return bar;
    }

    // ------------------------------------------------------------------ actions

    private void addRule() {
        MatchReplaceRule rule = MatchReplaceRuleDialog.show(this, null);
        if (rule != null) {
            engine.add(rule);
        }
    }

    private void editSelected() {
        int row = table.getSelectedRow();
        if (row != -1) {
            editRule(row);
        }
    }

    private void editRule(int row) {
        MatchReplaceRule existing = model.getRule(row);
        MatchReplaceRule updated = MatchReplaceRuleDialog.show(this, existing);
        if (updated != null) {
            engine.replace(row, updated);
        }
    }

    private void removeSelected() {
        int row = table.getSelectedRow();
        if (row != -1) {
            engine.remove(row);
        }
    }

    private void moveSelected(int delta) {
        int row = table.getSelectedRow();
        if (row == -1) {
            return;
        }
        engine.move(row, delta);
        int next = Math.max(0, Math.min(model.getRowCount() - 1, row + delta));
        if (next < table.getRowCount()) {
            table.setRowSelectionInterval(next, next);
        }
    }

    private void updateStatus() {
        int total = model.getRowCount();
        long enabled = engine.getRules().stream().filter(MatchReplaceRule::isEnabled).count();
        statusLabel.setText(enabled + " ativa(s) de " + total + " regra(s)  ");
    }

    @Override
    public void onRulesChanged() {
        SwingUtilities.invokeLater(() -> {
            int selected = table.getSelectedRow();
            model.refresh();
            if (selected != -1 && selected < table.getRowCount()) {
                table.setRowSelectionInterval(selected, selected);
            }
            updateStatus();
        });
    }
}
