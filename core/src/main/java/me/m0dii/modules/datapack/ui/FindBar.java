package me.m0dii.modules.datapack.ui;

import org.fife.ui.rsyntaxtextarea.RSyntaxTextArea;
import org.fife.ui.rtextarea.SearchContext;
import org.fife.ui.rtextarea.SearchEngine;
import org.fife.ui.rtextarea.SearchResult;

import javax.swing.*;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import java.awt.*;
import java.awt.event.ActionEvent;
import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;

/** Ctrl+F bar above an editor: highlights every match, Enter / F3 for next, Shift for previous, Esc closes. */
final class FindBar extends JPanel {
    private final RSyntaxTextArea area;
    private final JTextField field = new JTextField(22);
    private final JLabel matches = new JLabel();
    private final JToggleButton matchCase = new JToggleButton("Aa");

    FindBar(RSyntaxTextArea area) {
        super(new FlowLayout(FlowLayout.LEFT, 4, 3));
        this.area = area;
        setVisible(false);
        field.putClientProperty("JTextField.placeholderText", "Find");
        matchCase.setToolTipText("Match case");
        matchCase.setFocusable(false);
        JButton previous = button("▲", "Previous (Shift+Enter)", false);
        JButton next = button("▼", "Next (Enter)", true);
        JButton close = new JButton("✕");
        close.setToolTipText("Close (Esc)");
        close.setFocusable(false);
        close.addActionListener(e -> close());
        add(field);
        add(previous);
        add(next);
        add(matchCase);
        add(matches);
        add(close);

        field.getDocument().addDocumentListener(new DocumentListener() {
            @Override
            public void insertUpdate(DocumentEvent e) {
                restart();
            }

            @Override
            public void removeUpdate(DocumentEvent e) {
                restart();
            }

            @Override
            public void changedUpdate(DocumentEvent e) {
            }
        });
        matchCase.addItemListener(e -> restart());
        bind(field, KeyStroke.getKeyStroke(KeyEvent.VK_ENTER, 0), () -> find(true));
        bind(field, KeyStroke.getKeyStroke(KeyEvent.VK_ENTER, InputEvent.SHIFT_DOWN_MASK), () -> find(false));
        bind(field, KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), this::close);
        bind(area, KeyStroke.getKeyStroke(KeyEvent.VK_F, InputEvent.CTRL_DOWN_MASK), this::open);
        bind(area, KeyStroke.getKeyStroke(KeyEvent.VK_F3, 0), () -> find(true));
        bind(area, KeyStroke.getKeyStroke(KeyEvent.VK_F3, InputEvent.SHIFT_DOWN_MASK), () -> find(false));
    }

    private JButton button(String label, String tip, boolean forward) {
        JButton b = new JButton(label);
        b.setToolTipText(tip);
        b.setFocusable(false);
        b.addActionListener(e -> find(forward));
        return b;
    }

    private static void bind(JComponent c, KeyStroke stroke, Runnable action) {
        String name = "m0.find." + stroke;
        c.getInputMap(JComponent.WHEN_FOCUSED).put(stroke, name);
        c.getActionMap().put(name, new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent e) {
                action.run();
            }
        });
    }

    void open() {
        String selected = area.getSelectedText();
        setVisible(true);
        if (selected != null && !selected.isEmpty() && selected.indexOf('\n') < 0) {
            field.setText(selected);
        } else {
            restart();
        }
        revalidate();
        SwingUtilities.invokeLater(() -> {
            field.requestFocusInWindow();
            field.selectAll();
        });
    }

    private void close() {
        setVisible(false);
        area.clearMarkAllHighlights();
        area.requestFocusInWindow();
    }

    private void restart() {
        if (isVisible()) {
            area.setCaretPosition(area.getSelectionStart());
            find(true);
        }
    }

    private void find(boolean forward) {
        String query = field.getText();
        if (query.isEmpty()) {
            area.clearMarkAllHighlights();
            matches.setText("");
            field.putClientProperty("JComponent.outline", null);
            return;
        }
        setVisible(true);
        SearchContext context = new SearchContext(query, matchCase.isSelected());
        context.setMarkAll(true);
        context.setSearchWrap(true);
        context.setSearchForward(forward);
        SearchResult result = SearchEngine.find(area, context);
        boolean missing = !result.wasFound();
        field.putClientProperty("JComponent.outline", missing ? "error" : null);
        matches.setText(missing ? "No matches" : result.getMarkedCount() + " matches");
    }
}
