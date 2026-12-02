package org.example.ui;

import org.example.proxy.MatchReplaceEngine;
import org.example.proxy.MatchReplaceRule;

import javax.swing.table.AbstractTableModel;
import java.util.List;

/** Backs the Match &amp; Replace rules table; the engine is the source of truth. */
class MatchReplaceTableModel extends AbstractTableModel {

    static final int COL_ENABLED = 0;
    static final int COL_TARGET = 1;
    static final int COL_HOST = 2;
    static final int COL_MATCH = 3;
    static final int COL_REPLACE = 4;

    private static final String[] COLUMNS = {"On", "Alvo", "Host", "Match / Header", "Replace / Valor"};

    private final MatchReplaceEngine engine = MatchReplaceEngine.getInstance();
    private List<MatchReplaceRule> rules = engine.getRules();

    void refresh() {
        rules = engine.getRules();
        fireTableDataChanged();
    }

    MatchReplaceRule getRule(int row) {
        return rules.get(row);
    }

    @Override
    public int getRowCount() {
        return rules.size();
    }

    @Override
    public int getColumnCount() {
        return COLUMNS.length;
    }

    @Override
    public String getColumnName(int column) {
        return COLUMNS[column];
    }

    @Override
    public Class<?> getColumnClass(int column) {
        return column == COL_ENABLED ? Boolean.class : String.class;
    }

    @Override
    public boolean isCellEditable(int row, int column) {
        return column == COL_ENABLED;
    }

    @Override
    public Object getValueAt(int row, int column) {
        MatchReplaceRule rule = rules.get(row);
        return switch (column) {
            case COL_ENABLED -> rule.isEnabled();
            case COL_TARGET -> rule.getTarget().label();
            case COL_HOST -> rule.getHost().isEmpty() ? "(todos)" : rule.getHost();
            case COL_MATCH -> rule.getA() + (rule.getTarget().isHeader() ? "" : (rule.isRegex() ? "  [regex]" : ""));
            case COL_REPLACE -> rule.getTarget().isHeader() && rule.getB().isEmpty() ? "(remover header)" : rule.getB();
            default -> "";
        };
    }

    @Override
    public void setValueAt(Object value, int row, int column) {
        if (column == COL_ENABLED && value instanceof Boolean enabled) {
            engine.setEnabled(row, enabled);
            // engine fires a change -> refresh() repaints; update this cell immediately too.
            fireTableCellUpdated(row, column);
        }
    }
}
