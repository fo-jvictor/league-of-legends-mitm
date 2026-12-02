package org.example.ui;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.table.JTableHeader;
import javax.swing.table.TableColumnModel;
import javax.swing.table.TableRowSorter;
import java.awt.*;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.List;
import java.util.function.Consumer;

/**
 * Deduplicated view: one row per endpoint (method + host + normalized path) with a request count.
 * Listens to the log manager live. Double-clicking a row asks the owner to filter the main table
 * to that endpoint.
 */
public class EndpointsFrame extends JFrame implements RequestLogManager.RequestLogListener {

    private final EndpointTableModel model = new EndpointTableModel();
    private final JTable table;
    private final JLabel statusLabel;

    public EndpointsFrame(Consumer<EndpointKey> onEndpointChosen) {
        super("Endpoints");
        setSize(900, 560);
        setLocationByPlatform(true);
        setDefaultCloseOperation(JFrame.HIDE_ON_CLOSE);

        JPanel content = new JPanel(new BorderLayout());
        content.setBackground(Theme.BG_DARK);
        setContentPane(content);

        JLabel help = new JLabel("Requisições agrupadas por endpoint (UUID/número viram {id}). "
                + "Duplo-clique filtra a janela principal.");
        help.setForeground(Theme.TEXT_MUTED);
        help.setFont(Theme.UI);
        help.setBorder(new EmptyBorder(8, 10, 8, 10));
        help.setOpaque(true);
        help.setBackground(Theme.BG_DARKEST);
        content.add(help, BorderLayout.NORTH);

        table = new JTable(model);
        TableRowSorter<EndpointTableModel> sorter = new TableRowSorter<>(model);
        sorter.setSortsOnUpdates(true);
        table.setRowSorter(sorter);
        // Default: most frequent endpoints on top.
        sorter.setSortKeys(List.of(new RowSorter.SortKey(EndpointTableModel.COL_COUNT, SortOrder.DESCENDING)));

        EndpointTableCellRenderer renderer = new EndpointTableCellRenderer();
        table.setDefaultRenderer(Object.class, renderer);
        table.setDefaultRenderer(Integer.class, renderer);
        table.setDefaultRenderer(Long.class, renderer);
        table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        table.setBackground(Theme.BG_DARKEST);
        table.setForeground(Theme.TEXT);
        table.setShowGrid(false);
        table.setIntercellSpacing(new Dimension(0, 0));
        table.setRowHeight(24);
        table.setFillsViewportHeight(true);
        table.setAutoResizeMode(JTable.AUTO_RESIZE_SUBSEQUENT_COLUMNS);

        JTableHeader header = table.getTableHeader();
        header.setBackground(Theme.BG_DARKER);
        header.setForeground(Theme.TEXT);
        header.setFont(Theme.UI_BOLD);

        TableColumnModel columns = table.getColumnModel();
        int[] widths = {55, 62, 58, 62, 200, 330, 70};
        int[] minWidths = {50, 58, 52, 46, 120, 160, 60};
        for (int i = 0; i < widths.length; i++) {
            columns.getColumn(i).setMinWidth(minWidths[i]);
            columns.getColumn(i).setPreferredWidth(widths[i]);
        }

        JScrollPane scroll = new JScrollPane(table);
        scroll.setBorder(null);
        scroll.getViewport().setBackground(Theme.BG_DARKEST);
        content.add(scroll, BorderLayout.CENTER);

        statusLabel = new JLabel();
        statusLabel.setForeground(Theme.TEXT_MUTED);
        statusLabel.setFont(new Font("SansSerif", Font.PLAIN, 11));
        statusLabel.setBorder(BorderFactory.createMatteBorder(1, 0, 0, 0, Theme.BORDER));
        statusLabel.setOpaque(true);
        statusLabel.setBackground(Theme.BG_DARKEST);
        content.add(statusLabel, BorderLayout.SOUTH);

        table.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                if (e.getClickCount() == 2) {
                    int viewRow = table.rowAtPoint(e.getPoint());
                    if (viewRow != -1) {
                        EndpointKey key = model.getKey(table.convertRowIndexToModel(viewRow));
                        onEndpointChosen.accept(key);
                    }
                }
            }
        });

        RequestLogManager.getInstance().addListener(this);
        for (RequestLog log : RequestLogManager.getInstance().getLogs()) {
            model.add(log);
        }
        updateStatus();
    }

    private void updateStatus() {
        statusLabel.setText("  " + model.getRowCount() + " endpoints distintos");
    }

    @Override
    public void onRequestAdded(RequestLog log) {
        SwingUtilities.invokeLater(() -> {
            model.add(log);
            updateStatus();
        });
    }

    @Override
    public void onRequestUpdated(RequestLog log) {
        SwingUtilities.invokeLater(() -> model.update(log));
    }

    @Override
    public void onLogsCleared() {
        SwingUtilities.invokeLater(() -> {
            model.clear();
            updateStatus();
        });
    }
}
