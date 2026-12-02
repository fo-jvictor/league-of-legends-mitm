package org.example.ui;

import javax.swing.AbstractAction;
import javax.swing.ActionMap;
import javax.swing.InputMap;
import javax.swing.JComponent;
import javax.swing.KeyStroke;
import javax.swing.text.JTextComponent;
import javax.swing.undo.CannotRedoException;
import javax.swing.undo.CannotUndoException;
import javax.swing.undo.CompoundEdit;
import javax.swing.undo.UndoManager;
import javax.swing.undo.UndoableEdit;
import java.awt.Toolkit;
import java.awt.event.ActionEvent;
import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;

/**
 * Adds undo/redo to a Swing text component — Swing has none by default, so Ctrl+Z does nothing
 * until this is installed. Bind it AFTER setting any initial text, so the first undo doesn't
 * wipe pre-loaded content.
 *
 * <p>Swing fires one undoable edit per keystroke, so a plain {@link UndoManager} would make
 * Ctrl+Z remove a single character at a time. We coalesce edits that arrive close together in
 * time into one step, so a burst of typing (or a paste) is undone in a single Ctrl+Z.
 */
final class UndoSupport {

    /** Edits within this gap are treated as one typing burst. */
    private static final long COALESCE_GAP_MS = 350;

    private UndoSupport() {
    }

    static void install(JTextComponent component) {
        CoalescingUndoManager manager = new CoalescingUndoManager();
        manager.setLimit(1000);
        component.getDocument().addUndoableEditListener(manager);

        int shortcut = Toolkit.getDefaultToolkit().getMenuShortcutKeyMaskEx(); // Ctrl on Win/Linux, Cmd on macOS
        InputMap in = component.getInputMap(JComponent.WHEN_FOCUSED);
        ActionMap am = component.getActionMap();

        in.put(KeyStroke.getKeyStroke(KeyEvent.VK_Z, shortcut), "undo");
        in.put(KeyStroke.getKeyStroke(KeyEvent.VK_Y, shortcut), "redo");
        in.put(KeyStroke.getKeyStroke(KeyEvent.VK_Z, shortcut | InputEvent.SHIFT_DOWN_MASK), "redo");

        am.put("undo", new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent e) {
                try {
                    if (manager.canUndo()) manager.undo();
                } catch (CannotUndoException ignored) {
                }
            }
        });
        am.put("redo", new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent e) {
                try {
                    if (manager.canRedo()) manager.redo();
                } catch (CannotRedoException ignored) {
                }
            }
        });
    }

    /**
     * Groups consecutive edits (keystrokes) that happen within {@link #COALESCE_GAP_MS} into a
     * single open {@link CompoundEdit}. The compound reports {@code isInProgress() == false} so
     * the manager will undo it, yet keeps accepting sub-edits until the gap elapses or the user
     * triggers undo/redo. A single setText() emits a remove+insert pair back-to-back, so those
     * fold into one step too — one Ctrl+Z restores the previous value.
     */
    private static final class CoalescingUndoManager extends UndoManager {
        private transient OpenCompoundEdit current;
        private long lastEditTime;

        @Override
        public synchronized boolean addEdit(UndoableEdit edit) {
            long now = System.currentTimeMillis();
            if (current != null && now - lastEditTime <= COALESCE_GAP_MS) {
                lastEditTime = now;
                return current.addEdit(edit);
            }
            closeCurrent();
            current = new OpenCompoundEdit();
            current.addEdit(edit);
            lastEditTime = now;
            return super.addEdit(current);
        }

        @Override
        public synchronized void undo() {
            closeCurrent();
            super.undo();
        }

        @Override
        public synchronized void redo() {
            closeCurrent();
            super.redo();
        }

        @Override
        public synchronized void discardAllEdits() {
            current = null;
            super.discardAllEdits();
        }

        private void closeCurrent() {
            if (current != null) {
                current.end();
                current = null;
            }
        }
    }

    /** A CompoundEdit that is undoable while still open, so edits can keep folding into it. */
    private static final class OpenCompoundEdit extends CompoundEdit {
        @Override
        public boolean isInProgress() {
            return false; // allow undo() before end(), while addEdit() still works
        }
    }
}
