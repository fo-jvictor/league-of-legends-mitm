package org.example.ui;

import javax.swing.JTable;
import javax.swing.SwingConstants;
import javax.swing.border.EmptyBorder;
import javax.swing.table.DefaultTableCellRenderer;
import java.awt.Component;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;

/** Plain-text renderer for data cells; only the fixed-content Flags column uses HTML. */
public class RequestTableCellRenderer extends DefaultTableCellRenderer {

    private final SimpleDateFormat timeFormat = new SimpleDateFormat("HH:mm:ss.SSS");

    public RequestTableCellRenderer() {
        setBorder(new EmptyBorder(0, 6, 0, 6));
    }

    @Override
    public Component getTableCellRendererComponent(JTable table, Object value, boolean isSelected,
                                                   boolean hasFocus, int row, int column) {
        super.getTableCellRendererComponent(table, value, isSelected, false, row, column);
        setBorder(new EmptyBorder(0, 6, 0, 6));

        int modelColumn = table.convertColumnIndexToModel(column);
        setHorizontalAlignment(SwingConstants.LEFT);
        setFont(Theme.UI);
        setForeground(Theme.TEXT);

        switch (modelColumn) {
            case RequestTableModel.COL_SEQ -> {
                setForeground(Theme.TEXT_MUTED);
                setHorizontalAlignment(SwingConstants.RIGHT);
            }
            case RequestTableModel.COL_TIME -> {
                setText(timeFormat.format(new Date((Long) value)));
                setForeground(Theme.TEXT_MUTED);
            }
            case RequestTableModel.COL_METHOD -> setFont(Theme.UI_BOLD);
            case RequestTableModel.COL_STATUS -> {
                int status = (Integer) value;
                setText(status == -1 ? "…" : String.valueOf(status));
                setForeground(Theme.statusColor(status));
                setFont(Theme.UI_BOLD);
            }
            case RequestTableModel.COL_FLAGS -> {
                setText(flagsHtml((Integer) value));
                setToolTipText(flagsTooltip((Integer) value));
                setHorizontalAlignment(SwingConstants.CENTER);
                setFont(Theme.UI_BOLD);
            }
            case RequestTableModel.COL_PATH -> setForeground(Theme.ACCENT);
            case RequestTableModel.COL_DURATION -> {
                setText(Theme.formatDuration((Long) value));
                setHorizontalAlignment(SwingConstants.RIGHT);
            }
            case RequestTableModel.COL_SIZE -> {
                setText(Theme.formatSize((Long) value));
                setHorizontalAlignment(SwingConstants.RIGHT);
            }
            default -> {
            }
        }

        // Full value as tooltip (useful for long hosts/paths); the flags column set its own above.
        if (modelColumn == RequestTableModel.COL_PATH || modelColumn == RequestTableModel.COL_HOST) {
            setToolTipText(getText());
        } else if (modelColumn != RequestTableModel.COL_FLAGS) {
            setToolTipText(null);
        }

        if (isSelected) {
            setBackground(Theme.BG_SELECTED);
        } else {
            setBackground(row % 2 == 0 ? Theme.BG_DARKER : Theme.BG_DARK);
        }
        return this;
    }

    /** Colored letters for the flags bitmask (safe fixed content, so HTML is fine here). */
    private static String flagsHtml(int flags) {
        List<RequestFlags.Marker> markers = RequestFlags.markers(flags);
        if (markers.isEmpty()) {
            return "";
        }
        StringBuilder sb = new StringBuilder("<html>");
        for (int i = 0; i < markers.size(); i++) {
            RequestFlags.Marker m = markers.get(i);
            if (i > 0) sb.append("&nbsp;");
            sb.append("<b><font color='").append(Theme.hex(m.color())).append("'>")
                    .append(m.letter()).append("</font></b>");
        }
        return sb.append("</html>").toString();
    }

    private static String flagsTooltip(int flags) {
        List<RequestFlags.Marker> markers = RequestFlags.markers(flags);
        if (markers.isEmpty()) {
            return null;
        }
        StringBuilder sb = new StringBuilder("<html>");
        for (RequestFlags.Marker m : markers) {
            sb.append("<b>").append(m.letter()).append("</b> ").append(m.description()).append("<br>");
        }
        return sb.append("</html>").toString();
    }
}
