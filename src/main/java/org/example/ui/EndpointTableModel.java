package org.example.ui;

import javax.swing.table.AbstractTableModel;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Aggregates requests by {@link EndpointKey}. One row per endpoint, with a request count. */
public class EndpointTableModel extends AbstractTableModel {

    public static final int COL_COUNT = 0;
    public static final int COL_METHOD = 1;
    public static final int COL_STATUS = 2;
    public static final int COL_FLAGS = 3;
    public static final int COL_HOST = 4;
    public static final int COL_ENDPOINT = 5;
    public static final int COL_LAST = 6;

    private static final String[] COLUMNS = {"Count", "Method", "Status", "Flags", "Host", "Endpoint", "Last"};
    private static final Class<?>[] TYPES = {Integer.class, String.class, Integer.class, Integer.class,
            String.class, String.class, Long.class};

    /** Mutable aggregate for one endpoint. */
    static final class Stat {
        final EndpointKey key;
        int count;
        int lastStatus = -1;
        int flags;
        long lastSeen;
        RequestLog lastLog;

        Stat(EndpointKey key) {
            this.key = key;
        }

        void addOccurrence(RequestLog log) {
            count++;
            lastLog = log;
            lastSeen = log.getTimestamp();
            lastStatus = log.getStatusCode();
            flags |= log.getFlags();
        }

        void refresh(RequestLog log) {
            lastStatus = log.getStatusCode();
            flags |= log.getFlags();
        }
    }

    private final List<Stat> rows = new ArrayList<>();
    private final Map<EndpointKey, Stat> index = new HashMap<>();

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
        Stat s = rows.get(row);
        return switch (column) {
            case COL_COUNT -> s.count;
            case COL_METHOD -> s.key.method();
            case COL_STATUS -> s.lastStatus;
            case COL_FLAGS -> s.flags;
            case COL_HOST -> s.key.host();
            case COL_ENDPOINT -> s.key.template();
            case COL_LAST -> s.lastSeen;
            default -> null;
        };
    }

    public EndpointKey getKey(int modelRow) {
        return rows.get(modelRow).key;
    }

    public void add(RequestLog log) {
        EndpointKey key = EndpointKey.of(log);
        Stat s = index.get(key);
        if (s == null) {
            s = new Stat(key);
            s.addOccurrence(log);
            index.put(key, s);
            rows.add(s);
            fireTableRowsInserted(rows.size() - 1, rows.size() - 1);
        } else {
            s.addOccurrence(log);
            int i = rows.indexOf(s);
            fireTableRowsUpdated(i, i);
        }
    }

    public void update(RequestLog log) {
        Stat s = index.get(EndpointKey.of(log));
        if (s != null) {
            s.refresh(log);
            int i = rows.indexOf(s);
            if (i != -1) {
                fireTableRowsUpdated(i, i);
            }
        }
    }

    public void clear() {
        rows.clear();
        index.clear();
        fireTableDataChanged();
    }
}
