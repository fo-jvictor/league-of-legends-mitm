package org.example.ui;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;

/** Holds the Repeater tabs. One frame, reused; each captured request becomes a closable tab. */
public class RepeaterFrame extends JFrame {

    private final JTabbedPane tabs = new JTabbedPane();

    public RepeaterFrame() {
        super("Repeater");
        setSize(1180, 720);
        setLocationByPlatform(true);
        setDefaultCloseOperation(JFrame.HIDE_ON_CLOSE); // keep tabs when closed

        // Keep the dark tab styling even if this frame opens before the main window sets it.
        UIManager.put("TabbedPane.background", Theme.BG_DARK);
        UIManager.put("TabbedPane.foreground", Theme.TEXT);
        UIManager.put("TabbedPane.selected", Theme.BG_DARKER);

        tabs.setBackground(Theme.BG_DARK);
        tabs.setForeground(Theme.TEXT);
        tabs.setFont(Theme.UI_BOLD);

        JPanel content = new JPanel(new BorderLayout());
        content.setBackground(Theme.BG_DARK);
        JLabel empty = new JLabel("Right-click a request in the main window and choose \"Send to Repeater\".",
                SwingConstants.CENTER);
        empty.setForeground(Theme.TEXT_MUTED);
        content.add(empty, BorderLayout.CENTER);
        setContentPane(content);
    }

    /** Adds a new tab for this request and brings the window forward. */
    public void addRequest(RequestLog log) {
        if (getContentPane() != tabs) {
            setContentPane(tabs);
        }
        RepeaterPanel panel = new RepeaterPanel(log);
        tabs.addTab(null, panel);
        int index = tabs.indexOfComponent(panel);
        tabs.setTabComponentAt(index, new ClosableTab(trim(panel.getTabTitle()), panel));
        tabs.setSelectedComponent(panel);
        revalidate();
        repaint();

        setVisible(true);
        setExtendedState(getExtendedState() & ~Frame.ICONIFIED);
        toFront();
        requestFocus();
    }

    private static String trim(String title) {
        return title.length() > 40 ? title.substring(0, 39) + "…" : title;
    }

    /** Tab header with a close (✕) button. */
    private class ClosableTab extends JPanel {
        ClosableTab(String title, Component tabContent) {
            super(new FlowLayout(FlowLayout.LEFT, 6, 0));
            setOpaque(false);

            JLabel label = new JLabel(title);
            label.setForeground(Theme.TEXT);
            label.setFont(Theme.UI);

            JButton close = new JButton("✕");
            close.setFont(new Font("SansSerif", Font.BOLD, 11));
            close.setForeground(Theme.TEXT_MUTED);
            close.setBorder(new EmptyBorder(0, 2, 0, 0));
            close.setContentAreaFilled(false);
            close.setFocusable(false);
            close.setToolTipText("Close tab");
            close.addActionListener(e -> {
                tabs.remove(tabContent);
                if (tabs.getTabCount() == 0) {
                    RepeaterFrame.this.setVisible(false);
                }
            });

            add(label);
            add(close);
        }
    }
}
