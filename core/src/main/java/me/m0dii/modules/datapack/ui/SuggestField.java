package me.m0dii.modules.datapack.ui;

import javax.swing.*;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import java.awt.*;
import java.awt.event.*;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/**
 * A text field that suggests values while you type: ids that contain what you typed, best matches first. Up and down
 * pick, Enter or Tab accept, Escape closes, Ctrl+Space opens the list. The values load once, off the event thread.
 */
final class SuggestField extends JTextField {
    private static final int ROWS = 10;

    private final Supplier<List<String>> source;
    private volatile List<String> values;
    private boolean loading;
    private final JPopupMenu popup = new JPopupMenu();
    private final DefaultListModel<String> model = new DefaultListModel<>();
    private final JList<String> list = new JList<>(model);
    private boolean adjusting;

    SuggestField(String text, int columns, Supplier<List<String>> source) {
        super(text, columns);
        this.source = source;
        popup.setFocusable(false);
        list.setFocusable(false);
        list.setVisibleRowCount(ROWS);
        list.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        list.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                accept();
            }
        });
        popup.add(new JScrollPane(list));
        getDocument().addDocumentListener(new DocumentListener() {
            @Override
            public void insertUpdate(DocumentEvent e) {
                typed();
            }

            @Override
            public void removeUpdate(DocumentEvent e) {
                typed();
            }

            @Override
            public void changedUpdate(DocumentEvent e) {
            }
        });
        addKeyListener(new KeyAdapter() {
            @Override
            public void keyPressed(KeyEvent e) {
                if (e.getKeyCode() == KeyEvent.VK_SPACE && e.isControlDown()) {
                    e.consume();
                    refresh(true);
                } else if (popup.isVisible()) {
                    switch (e.getKeyCode()) {
                        case KeyEvent.VK_DOWN -> move(1, e);
                        case KeyEvent.VK_UP -> move(-1, e);
                        case KeyEvent.VK_ESCAPE -> {
                            popup.setVisible(false);
                            e.consume();
                        }
                        case KeyEvent.VK_ENTER, KeyEvent.VK_TAB -> {
                            if (list.getSelectedIndex() >= 0) {
                                e.consume();
                                accept();
                            }
                        }
                        default -> {
                        }
                    }
                } else if (e.getKeyCode() == KeyEvent.VK_DOWN) {
                    refresh(true);
                }
            }
        });
        addFocusListener(new FocusAdapter() {
            @Override
            public void focusLost(FocusEvent e) {
                popup.setVisible(false);
            }
        });
    }

    private void move(int by, KeyEvent e) {
        e.consume();
        int next = Math.clamp(list.getSelectedIndex() + by, 0, model.size() - 1);
        list.setSelectedIndex(next);
        list.ensureIndexIsVisible(next);
    }

    private void typed() {
        if (!adjusting && isFocusOwner()) {
            refresh(false);
        }
    }

    private void accept() {
        String chosen = list.getSelectedValue();
        if (chosen == null) {
            return;
        }
        adjusting = true;
        setText(chosen);
        adjusting = false;
        popup.setVisible(false);
        postActionEvent();
    }

    private void refresh(boolean force) {
        List<String> loaded = values;
        if (loaded == null) {
            if (!loading) {
                loading = true;
                Thread worker = new Thread(() -> {
                    List<String> result;
                    try {
                        result = source.get();
                    } catch (RuntimeException e) {
                        result = List.of();
                    }
                    values = result == null ? List.of() : result;
                    SwingUtilities.invokeLater(() -> {
                        loading = false;
                        if (isFocusOwner()) {
                            refresh(force);
                        }
                    });
                }, "m0-suggestions");
                worker.setDaemon(true);
                worker.start();
            }
            return;
        }
        String typed = getText().strip().toLowerCase(java.util.Locale.ROOT);
        List<String> starts = new ArrayList<>();
        List<String> contains = new ArrayList<>();
        for (String value : loaded) {
            String lower = value.toLowerCase(java.util.Locale.ROOT);
            String bare = lower.contains(":") ? lower.substring(lower.indexOf(':') + 1) : lower;
            if (typed.isEmpty() || lower.startsWith(typed) || bare.startsWith(typed)) {
                starts.add(value);
            } else if (lower.contains(typed)) {
                contains.add(value);
            }
            if (starts.size() + contains.size() >= 200) {
                break;
            }
        }
        starts.addAll(contains);
        if (starts.isEmpty() || (!force && starts.size() == 1 && starts.getFirst().equalsIgnoreCase(getText().strip()))) {
            popup.setVisible(false);
            return;
        }
        model.clear();
        starts.forEach(model::addElement);
        list.setSelectedIndex(0);
        list.setPrototypeCellValue("minecraft:some_rather_long_identifier_here");
        if (!popup.isVisible()) {
            popup.show(this, 0, getHeight());
        } else {
            popup.pack();
        }
    }
}
