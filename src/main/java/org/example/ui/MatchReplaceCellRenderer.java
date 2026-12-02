package org.example.ui;

import org.example.proxy.MatchReplaceRule;

import javax.swing.JLabel;
import javax.swing.JTable;
import javax.swing.border.EmptyBorder;
import javax.swing.table.DefaultTableCellRenderer;
import java.awt.Component;

/** Themes the Match &amp; Replace table and greys out disabled rules. */
class MatchReplaceCellRenderer extends DefaultTableCellRenderer {

    private final MatchReplaceTableModel model;

    MatchReplaceCellRenderer(MatchReplaceTableModel model) {
        this.model = model;
    }

    @Override
    public Component getTableCellRendererComponent(JTable table, Object value, boolean isSelected,
                                                   boolean hasFocus, int row, int column) {
        JLabel label = (JLabel) super.getTableCellRendererComponent(
                table, value, isSelected, hasFocus, row, column);
        label.setBorder(new EmptyBorder(0, 8, 0, 8));
        label.setFont(column == MatchReplaceTableModel.COL_TARGET ? Theme.UI_BOLD : Theme.UI);

        int modelRow = table.convertRowIndexToModel(row);
        MatchReplaceRule rule = model.getRule(modelRow);
        boolean enabled = rule.isEnabled();

        label.setBackground(isSelected ? Theme.BG_SELECTED : Theme.BG_DARKEST);
        if (!enabled) {
            label.setForeground(Theme.TEXT_MUTED);
        } else if (column == MatchReplaceTableModel.COL_TARGET) {
            label.setForeground(rule.getTarget().isRequest() ? Theme.ACCENT : Theme.ORANGE);
        } else {
            label.setForeground(Theme.TEXT);
        }
        return label;
    }
}
