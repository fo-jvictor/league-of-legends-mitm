package org.example.ui;

import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;

/** DocumentListener that runs the same action for any change. */
final class SimpleDocumentListener implements DocumentListener {

    private final Runnable action;

    private SimpleDocumentListener(Runnable action) {
        this.action = action;
    }

    static SimpleDocumentListener of(Runnable action) {
        return new SimpleDocumentListener(action);
    }

    @Override
    public void insertUpdate(DocumentEvent e) {
        action.run();
    }

    @Override
    public void removeUpdate(DocumentEvent e) {
        action.run();
    }

    @Override
    public void changedUpdate(DocumentEvent e) {
        action.run();
    }
}
