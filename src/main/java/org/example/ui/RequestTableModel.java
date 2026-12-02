package org.example.ui;

import javax.swing.table.AbstractTableModel;
import java.util.ArrayList;
import java.util.List;

/** Table rows = captured requests, oldest first. Must only be touched on the Swing thread. */
public class RequestTableModel extends AbstractTableModel {

    public static final int COL_SEQ = 0;
    public static final int COL_TIME = 1;
    public static final int COL_METHOD = 2;
    public static final int COL_STATUS = 3;
    public static final int COL_FLAGS = 4;
    public static final int COL_HOST = 5;
    public static final int COL_PATH = 6;
    public static final int COL_DURATION = 7;
    public static final int COL_SIZE = 8;

    private static final String[] COLUMNS = {"#", "Time", "Method", "Status", "Flags", "Host", "Path", "Duration", "Size"};
    private static final Class<?>[] TYPES = {Long.class, Long.class, String.class, Integer.class,
            Integer.class, String.class, String.class, Long.class, Long.class};

    private final List<RequestLog> rows = new ArrayList<>();

    @Override
    public int getRowCount() {
        return rows.size();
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
        return TYPES[column];
    }

    @Override
    public Object getValueAt(int row, int column) {
        RequestLog log = rows.get(row);
        return switch (column) {
            case COL_SEQ -> log.getSequence();
            case COL_TIME -> log.getTimestamp();
            case COL_METHOD -> log.getMethod();
            case COL_STATUS -> log.getStatusCode();
            case COL_FLAGS -> log.getFlags();
            case COL_HOST -> log.getHost();
            case COL_PATH -> log.getPath();
            case COL_DURATION -> log.getDurationMs();
            case COL_SIZE -> log.getResponseSize();
            default -> null;
        };
    }

    public RequestLog getLog(int modelRow) {
        return rows.get(modelRow);
    }

    /** Adds a row; drops the oldest one when over the limit. Returns the new row's model index. */
    public int add(RequestLog log) {
        if (rows.size() >= RequestLogManager.MAX_LOGS) {
            rows.remove(0);
            fireTableRowsDeleted(0, 0);
        }
        rows.add(log);
        int index = rows.size() - 1;
        fireTableRowsInserted(index, index);
        return index;
    }

    public void setAll(List<RequestLog> logs) {
        rows.clear();
        rows.addAll(logs);
        fireTableDataChanged();
    }

    /** Refreshes the row of this log (searching from the end: updates are usually for recent requests). */
    public void update(RequestLog log) {
        int index = indexOf(log);
        if (index != -1) {
            fireTableRowsUpdated(index, index);
        }
    }

    public int indexOf(RequestLog log) {
        for (int i = rows.size() - 1; i >= 0; i--) {
            if (rows.get(i).getId().equals(log.getId())) {
                return i;
            }
        }
        return -1;
    }

    public void clear() {
        rows.clear();
        fireTableDataChanged();
    }
}
