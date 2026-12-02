package org.example.ui;

import javax.swing.JCheckBoxMenuItem;
import javax.swing.JMenuItem;
import javax.swing.JPopupMenu;
import javax.swing.JTable;
import javax.swing.table.TableColumn;
import javax.swing.table.TableColumnModel;

/**
 * Lets the user hide/show table columns. Hidden columns are removed from the column model
 * (the data stays in the table model) and can be added back individually or all at once.
 */
final class ColumnChooser {

    private final JTable table;
    /** Every column, indexed by model index, captured before anything is hidden. */
    private final TableColumn[] allColumns;

    ColumnChooser(JTable table) {
        this.table = table;
        TableColumnModel model = table.getColumnModel();
        allColumns = new TableColumn[model.getColumnCount()];
        for (int i = 0; i < model.getColumnCount(); i++) {
            TableColumn column = model.getColumn(i);
            allColumns[column.getModelIndex()] = column;
        }
    }

    boolean isVisible(int modelIndex) {
        TableColumnModel model = table.getColumnModel();
        for (int i = 0; i < model.getColumnCount(); i++) {
            if (model.getColumn(i).getModelIndex() == modelIndex) return true;
        }
        return false;
    }

    int visibleCount() {
        return table.getColumnModel().getColumnCount();
    }

    void setVisible(int modelIndex, boolean visible) {
        if (visible == isVisible(modelIndex)) return;
        TableColumnModel model = table.getColumnModel();

        if (!visible) {
            if (visibleCount() <= 1) return; // always keep at least one column
            model.removeColumn(allColumns[modelIndex]);
            return;
        }

        // Re-insert next to its original neighbours: after every visible column that came before it.
        model.addColumn(allColumns[modelIndex]);
        int target = 0;
        for (int i = 0; i < model.getColumnCount() - 1; i++) {
            if (model.getColumn(i).getModelIndex() < modelIndex) target = i + 1;
        }
        model.moveColumn(model.getColumnCount() - 1, target);
    }

    /** Shows every column again in the default order. */
    void reset() {
        TableColumnModel model = table.getColumnModel();
        while (model.getColumnCount() > 0) {
            model.removeColumn(model.getColumn(0));
        }
        for (TableColumn column : allColumns) {
            model.addColumn(column);
        }
    }

    /** Builds a fresh menu reflecting the current state (call it each time the menu opens). */
    JPopupMenu buildMenu() {
        JPopupMenu menu = new JPopupMenu();
        boolean lastOne = visibleCount() <= 1;

        for (TableColumn column : allColumns) {
            int modelIndex = column.getModelIndex();
            boolean visible = isVisible(modelIndex);
            JCheckBoxMenuItem item = new JCheckBoxMenuItem(table.getModel().getColumnName(modelIndex), visible);
            item.setEnabled(!(visible && lastOne));
            if (visible && lastOne) {
                item.setToolTipText("At least one column must stay visible");
            }
            item.addActionListener(e -> setVisible(modelIndex, item.isSelected()));
            menu.add(item);
        }

        menu.addSeparator();
        JMenuItem reset = new JMenuItem("Show all columns (reset)");
        reset.setEnabled(visibleCount() < allColumns.length || !isDefaultOrder());
        reset.addActionListener(e -> reset());
        menu.add(reset);
        return menu;
    }

    private boolean isDefaultOrder() {
        TableColumnModel model = table.getColumnModel();
        for (int i = 0; i < model.getColumnCount(); i++) {
            if (model.getColumn(i).getModelIndex() != i) return false;
        }
        return true;
    }
}
