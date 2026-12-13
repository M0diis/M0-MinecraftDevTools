package me.m0dii.modules.datapack.ui;

import me.m0dii.modules.datapack.DatapackGame;

import javax.swing.*;
import javax.swing.text.BadLocationException;
import javax.swing.text.JTextComponent;
import java.awt.*;
import java.awt.event.KeyAdapter;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.Rectangle2D;
import java.util.List;
import java.util.function.Consumer;

/** A suggestion list under the caret. It never takes focus, so typing keeps going into the editor. */
final class CompletionPopup {
    private final JTextComponent editor;
    private final Consumer<DatapackGame.Completion> accept;
    private final DefaultListModel<DatapackGame.Completion> model = new DefaultListModel<>();
    private final JList<DatapackGame.Completion> list = new JList<>(model);
    private final JPopupMenu popup = new JPopupMenu();

    CompletionPopup(JTextComponent editor, Consumer<DatapackGame.Completion> accept) {
        this.editor = editor;
        this.accept = accept;
        list.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        list.setVisibleRowCount(10);
        list.setFocusable(false);
        list.setFont(editor.getFont());
        list.setCellRenderer(new DefaultListCellRenderer() {
            @Override
            public Component getListCellRendererComponent(JList<?> l, Object value, int index, boolean selected, boolean focus) {
                return super.getListCellRendererComponent(l, ((DatapackGame.Completion) value).text(), index, selected, focus);
            }
        });
        list.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                choose();
            }
        });
        JScrollPane scroll = new JScrollPane(list);
        scroll.setBorder(null);
        popup.setFocusable(false);
        popup.add(scroll);
        editor.addKeyListener(new KeyAdapter() {
            @Override
            public void keyPressed(KeyEvent e) {
                if (!popup.isVisible()) {
                    return;
                }
                int index = list.getSelectedIndex();
                switch (e.getKeyCode()) {
                    case KeyEvent.VK_DOWN -> select(Math.min(model.size() - 1, index + 1));
                    case KeyEvent.VK_UP -> select(Math.max(0, index - 1));
                    case KeyEvent.VK_TAB, KeyEvent.VK_ENTER -> choose();
                    case KeyEvent.VK_ESCAPE -> hide();
                    case KeyEvent.VK_LEFT, KeyEvent.VK_RIGHT, KeyEvent.VK_HOME, KeyEvent.VK_END -> {
                        hide();
                        return;
                    }
                    default -> {
                        return;
                    }
                }
                e.consume();
            }
        });
    }

    void show(List<DatapackGame.Completion> completions) {
        model.clear();
        completions.stream().limit(200).forEach(model::addElement);
        if (model.isEmpty() || !editor.isShowing() || !editor.isFocusOwner()) {
            hide();
            return;
        }
        select(0);
        try {
            Rectangle2D caret = editor.modelToView2D(editor.getCaretPosition());
            int rows = Math.min(10, model.size());
            popup.setPopupSize(new Dimension(320, rows * list.getFontMetrics(list.getFont()).getHeight() + rows * 2 + 8));
            popup.show(editor, (int) caret.getX(), (int) (caret.getY() + caret.getHeight()));
        } catch (BadLocationException e) {
            hide();
        }
    }

    void hide() {
        popup.setVisible(false);
    }

    boolean visible() {
        return popup.isVisible();
    }

    private void select(int index) {
        list.setSelectedIndex(index);
        list.ensureIndexIsVisible(index);
    }

    private void choose() {
        DatapackGame.Completion chosen = list.getSelectedValue();
        hide();
        if (chosen != null) {
            accept.accept(chosen);
        }
    }
}
