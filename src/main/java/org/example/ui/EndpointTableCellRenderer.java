package org.example.ui;

import javax.swing.JTable;
import javax.swing.SwingConstants;
import javax.swing.border.EmptyBorder;
import javax.swing.table.DefaultTableCellRenderer;
import java.awt.Component;
import java.text.SimpleDateFormat;
import java.util.Date;

/** Renders the aggregated endpoints table (see {@link EndpointTableModel}). */
public class EndpointTableCellRenderer extends DefaultTableCellRenderer {

    private final SimpleDateFormat timeFormat = new SimpleDateFormat("HH:mm:ss");

    @Override
    public Component getTableCellRendererComponent(JTable table, Object value, boolean isSelected,
                                                   boolean hasFocus, int row, int column) {
        super.getTableCellRendererComponent(table, value, isSelected, false, row, column);
        setBorder(new EmptyBorder(0, 6, 0, 6));

        int modelColumn = table.convertColumnIndexToModel(column);
        setHorizontalAlignment(SwingConstants.LEFT);
        setFont(Theme.UI);
        setForeground(Theme.TEXT);
        setToolTipText(null);

        switch (modelColumn) {
            case EndpointTableModel.COL_COUNT -> {
                setHorizontalAlignment(SwingConstants.RIGHT);
                setFont(Theme.UI_BOLD);
                setForeground(Theme.ACCENT);
            }
            case EndpointTableModel.COL_METHOD -> setFont(Theme.UI_BOLD);
            case EndpointTableModel.COL_STATUS -> {
                int status = (Integer) value;
                setText(status == -1 ? "…" : String.valueOf(status));
                setForeground(Theme.statusColor(status));
                setFont(Theme.UI_BOLD);
            }
            case EndpointTableModel.COL_FLAGS -> {
                setText(RequestFlags.html((Integer) value));
                setToolTipText(RequestFlags.tooltip((Integer) value));
                setHorizontalAlignment(SwingConstants.CENTER);
            }
            case EndpointTableModel.COL_ENDPOINT -> {
                setForeground(Theme.ACCENT);
                setToolTipText(String.valueOf(value));
            }
            case EndpointTableModel.COL_HOST -> setToolTipText(String.valueOf(value));
            case EndpointTableModel.COL_LAST -> {
                setText(timeFormat.format(new Date((Long) value)));
                setForeground(Theme.TEXT_MUTED);
                setHorizontalAlignment(SwingConstants.RIGHT);
            }
            default -> {
            }
        }

        setBackground(isSelected ? Theme.BG_SELECTED : (row % 2 == 0 ? Theme.BG_DARKER : Theme.BG_DARK));
        return this;
    }
}
