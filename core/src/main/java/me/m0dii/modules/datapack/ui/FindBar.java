package me.m0dii.modules.datapack.ui;

import org.fife.ui.rsyntaxtextarea.RSyntaxTextArea;
import org.fife.ui.rtextarea.SearchContext;
import org.fife.ui.rtextarea.SearchEngine;
import org.fife.ui.rtextarea.SearchResult;

import javax.swing.*;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.text.BadLocationException;
import java.awt.*;
import java.awt.event.ActionEvent;
import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

/**
 * Find and replace above an editor, in the manner of VS Code and IntelliJ: every match is highlighted, the counter says
 * which one you are on ("3 of 12"), and there are switches for case, whole word and regular expressions.
 *
 * <p>Ctrl+F opens it (with the selected word), Ctrl+H or Ctrl+R opens it with the replace row, Enter / F3 go to the next
 * match, Shift+Enter / Shift+F3 to the previous, Esc closes. In the replace box Enter replaces one match and
 * Ctrl+Alt+Enter replaces all of them.
 */
final class FindBar extends JPanel {
    private final RSyntaxTextArea area;
    private final JTextField field = new JTextField(24);
    private final JTextField replacement = new JTextField(24);
    private final JLabel counter = new JLabel(" ");
    private final JToggleButton expand = new JToggleButton("▸");
    private final JToggleButton matchCase = toggle("Aa", "Match case (Alt+C)");
    private final JToggleButton wholeWord = toggle("W", "Whole word (Alt+W)");
    private final JToggleButton regex = toggle(".*", "Regular expression (Alt+R)");
    private final JToggleButton inSelection = toggle("▤", "Search only in the text that was selected (Alt+S)");
    /** The part of the text a search is limited to while "in selection" is on; -1 when it is not. */
    private int scopeStart = -1;
    private int scopeEnd = -1;
    private static final java.util.LinkedList<String> HISTORY = new java.util.LinkedList<>();
    private int historyAt = -1;

    /** Remembers a search for the history of every find bar and the Search tab. */
    static void remember(String query) {
        if (query == null || query.isBlank()) {
            return;
        }
        HISTORY.remove(query);
        HISTORY.addFirst(query);
        while (HISTORY.size() > 30) {
            HISTORY.removeLast();
        }
    }

    static java.util.List<String> history() {
        return java.util.List.copyOf(HISTORY);
    }
    private final JPanel replaceRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 0));
    private final Timer recount = new Timer(180, e -> updateCounter());
    /** A search is remembered once you stop typing for a moment, not for every letter on the way. */
    private final Timer settle = new Timer(1200, e -> remember(field.getText()));

    FindBar(RSyntaxTextArea area) {
        super();
        this.area = area;
        setLayout(new BoxLayout(this, BoxLayout.Y_AXIS));
        setBorder(BorderFactory.createEmptyBorder(3, 4, 3, 4));
        setVisible(false);
        recount.setRepeats(false);
        settle.setRepeats(false);

        field.putClientProperty("JTextField.placeholderText", "Find");
        replacement.putClientProperty("JTextField.placeholderText", "Replace");
        expand.setToolTipText("Show the replace box (Ctrl+H)");
        expand.setFocusable(false);
        expand.addActionListener(e -> showReplace(expand.isSelected()));

        JPanel findRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 0));
        findRow.add(expand);
        findRow.add(field);
        findRow.add(button("⌄", "Earlier searches (Up and Down arrows in the box step through them)", this::showHistory));
        findRow.add(matchCase);
        findRow.add(wholeWord);
        findRow.add(regex);
        findRow.add(inSelection);
        findRow.add(counter);
        findRow.add(button("▲", "Previous match (Shift+Enter)", () -> {
            remember(field.getText());
            find(false);
        }));
        findRow.add(button("▼", "Next match (Enter)", () -> {
            remember(field.getText());
            find(true);
        }));
        findRow.add(button("✕", "Close (Esc)", this::close));

        JLabel spacer = new JLabel();
        spacer.setPreferredSize(new Dimension(expand.getPreferredSize().width, 1));
        replaceRow.add(spacer);
        replaceRow.add(replacement);
        replaceRow.add(button("Replace", "Replace this match and go to the next (Enter)", this::replaceOne));
        replaceRow.add(button("Replace all", "Replace every match (Ctrl+Alt+Enter)", this::replaceAll));
        replaceRow.setVisible(false);
        replaceRow.setBorder(BorderFactory.createEmptyBorder(3, 0, 0, 0));
        add(findRow);
        add(replaceRow);

        field.getDocument().addDocumentListener(new Changed(this::restart));
        matchCase.addItemListener(e -> restart());
        wholeWord.addItemListener(e -> restart());
        regex.addItemListener(e -> restart());
        inSelection.addItemListener(e -> scopeChanged());
        area.getDocument().addDocumentListener(new Changed(() -> {
            if (isVisible()) {
                recount.restart();
            }
        }));
        area.addCaretListener(e -> {
            if (isVisible()) {
                recount.restart();
            }
        });

        int menu = Toolkit.getDefaultToolkit().getMenuShortcutKeyMaskEx();
        for (JComponent c : new JComponent[]{field, replacement}) {
            bind(c, KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), this::close);
            bind(c, KeyStroke.getKeyStroke(KeyEvent.VK_F, menu), this::open);
            bind(c, KeyStroke.getKeyStroke(KeyEvent.VK_H, menu), this::openReplace);
            bind(c, KeyStroke.getKeyStroke(KeyEvent.VK_F3, 0), () -> find(true));
            bind(c, KeyStroke.getKeyStroke(KeyEvent.VK_F3, InputEvent.SHIFT_DOWN_MASK), () -> find(false));
            bind(c, KeyStroke.getKeyStroke(KeyEvent.VK_C, InputEvent.ALT_DOWN_MASK), matchCase::doClick);
            bind(c, KeyStroke.getKeyStroke(KeyEvent.VK_W, InputEvent.ALT_DOWN_MASK), wholeWord::doClick);
            bind(c, KeyStroke.getKeyStroke(KeyEvent.VK_R, InputEvent.ALT_DOWN_MASK), regex::doClick);
            bind(c, KeyStroke.getKeyStroke(KeyEvent.VK_S, InputEvent.ALT_DOWN_MASK), inSelection::doClick);
        }
        bind(field, KeyStroke.getKeyStroke(KeyEvent.VK_ENTER, 0), () -> {
            remember(field.getText());
            find(true);
        });
        bind(field, KeyStroke.getKeyStroke(KeyEvent.VK_ENTER, InputEvent.SHIFT_DOWN_MASK), () -> find(false));
        bind(field, KeyStroke.getKeyStroke(KeyEvent.VK_UP, 0), () -> step(1));
        bind(field, KeyStroke.getKeyStroke(KeyEvent.VK_DOWN, 0), () -> step(-1));
        bind(replacement, KeyStroke.getKeyStroke(KeyEvent.VK_ENTER, 0), this::replaceOne);
        bind(replacement, KeyStroke.getKeyStroke(KeyEvent.VK_ENTER, InputEvent.CTRL_DOWN_MASK | InputEvent.ALT_DOWN_MASK), this::replaceAll);

        bind(area, KeyStroke.getKeyStroke(KeyEvent.VK_F, menu), this::open);
        bind(area, KeyStroke.getKeyStroke(KeyEvent.VK_H, menu), this::openReplace);
        bind(area, KeyStroke.getKeyStroke(KeyEvent.VK_R, menu), this::openReplace);
        bind(area, KeyStroke.getKeyStroke(KeyEvent.VK_F3, 0), () -> find(true));
        bind(area, KeyStroke.getKeyStroke(KeyEvent.VK_F3, InputEvent.SHIFT_DOWN_MASK), () -> find(false));
    }

    private static JToggleButton toggle(String label, String tip) {
        JToggleButton b = new JToggleButton(label);
        b.setToolTipText(tip);
        b.setFocusable(false);
        b.setMargin(new Insets(2, 5, 2, 5));
        return b;
    }

    private JButton button(String label, String tip, Runnable action) {
        JButton b = new JButton(label);
        b.setToolTipText(tip);
        b.setFocusable(false);
        b.setMargin(new Insets(2, 7, 2, 7));
        b.addActionListener(e -> action.run());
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

    private record Changed(Runnable action) implements DocumentListener {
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
        }
    }

    // ---- opening and closing ----

    void open() {
        String selected = area.getSelectedText();
        setVisible(true);
        if (selected != null && !selected.isEmpty() && selected.indexOf('\n') < 0) {
            field.setText(selected);
        }
        restart();
        revalidate();
        SwingUtilities.invokeLater(() -> {
            field.requestFocusInWindow();
            field.selectAll();
        });
    }

    void openReplace() {
        showReplace(true);
        open();
    }

    private void showReplace(boolean show) {
        expand.setSelected(show);
        expand.setText(show ? "▾" : "▸");
        replaceRow.setVisible(show);
        revalidate();
        repaint();
    }

    private void close() {
        remember(field.getText());
        inSelection.setSelected(false);
        setVisible(false);
        area.clearMarkAllHighlights();
        area.requestFocusInWindow();
    }

    // ---- history ----

    private void showHistory() {
        JPopupMenu menu = new JPopupMenu();
        if (HISTORY.isEmpty()) {
            JMenuItem none = new JMenuItem("No earlier searches");
            none.setEnabled(false);
            menu.add(none);
        }
        for (String query : HISTORY) {
            JMenuItem item = new JMenuItem(query.length() > 60 ? query.substring(0, 59) + "…" : query);
            item.addActionListener(e -> {
                field.setText(query);
                field.requestFocusInWindow();
            });
            menu.add(item);
        }
        menu.show(field, 0, field.getHeight());
    }

    /** Up (1) goes back to an earlier search, Down (-1) forward again. */
    private void step(int by) {
        if (HISTORY.isEmpty()) {
            return;
        }
        historyAt = Math.max(-1, Math.min(HISTORY.size() - 1, historyAt + by));
        if (historyAt >= 0) {
            field.setText(HISTORY.get(historyAt));
        }
    }

    // ---- in selection ----

    private void scopeChanged() {
        if (inSelection.isSelected()) {
            int a = area.getSelectionStart();
            int b = area.getSelectionEnd();
            if (a == b) {
                inSelection.setSelected(false);
                counter.setText("Select text first");
                return;
            }
            scopeStart = a;
            scopeEnd = b;
            area.clearMarkAllHighlights();
            find(true);
        } else {
            scopeStart = -1;
            scopeEnd = -1;
            restart();
        }
    }

    private boolean scoped() {
        return scopeStart >= 0 && inSelection.isSelected();
    }

    /** The matches inside the scope, as {start, end} offsets. */
    private List<int[]> scopedMatches(Pattern pattern) {
        List<int[]> out = new ArrayList<>();
        Matcher m = pattern.matcher(area.getText());
        m.region(scopeStart, Math.min(scopeEnd, area.getDocument().getLength()));
        m.useTransparentBounds(true);
        m.useAnchoringBounds(false);
        while (m.find()) {
            if (m.end() > m.start()) {
                out.add(new int[]{m.start(), m.end()});
            }
        }
        return out;
    }

    private void findInScope(boolean forward, Pattern pattern) {
        List<int[]> all = scopedMatches(pattern);
        if (all.isEmpty()) {
            counter.setText("No results in selection");
            field.putClientProperty("JComponent.outline", "error");
            return;
        }
        field.putClientProperty("JComponent.outline", null);
        int from = forward ? area.getSelectionEnd() : area.getSelectionStart();
        int[] pick = forward ? all.get(0) : all.getLast();
        if (forward) {
            for (int[] m : all) {
                if (m[0] >= from) {
                    pick = m;
                    break;
                }
            }
        } else {
            for (int i = all.size() - 1; i >= 0; i--) {
                if (all.get(i)[1] <= from) {
                    pick = all.get(i);
                    break;
                }
            }
        }
        area.select(pick[0], pick[1]);
        counter.setText((all.indexOf(pick) + 1) + " of " + all.size() + " in selection");
    }

    // ---- searching ----

    private SearchContext context(boolean forward) {
        SearchContext context = new SearchContext(field.getText(), matchCase.isSelected());
        context.setRegularExpression(regex.isSelected());
        context.setWholeWord(wholeWord.isSelected());
        context.setMarkAll(true);
        context.setSearchWrap(true);
        context.setSearchForward(forward);
        context.setReplaceWith(replacement.getText());
        return context;
    }

    /** The pattern the switches describe, or null when the regular expression is not valid. */
    private Pattern pattern() {
        String query = field.getText();
        try {
            String source = regex.isSelected() ? query : Pattern.quote(query);
            if (wholeWord.isSelected()) {
                source = "\\b(?:" + source + ")\\b";
            }
            return Pattern.compile(source, matchCase.isSelected() ? 0 : Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
        } catch (PatternSyntaxException e) {
            return null;
        }
    }

    /** Starts again from the start of the current selection, so typing more letters keeps the same match. */
    private void restart() {
        if (isVisible()) {
            historyAt = -1;
            settle.restart();
            if (!scoped()) {
                area.setCaretPosition(area.getSelectionStart());
            }
            find(true);
        }
    }

    private void find(boolean forward) {
        String query = field.getText();
        if (query.isEmpty()) {
            area.clearMarkAllHighlights();
            counter.setText(" ");
            field.putClientProperty("JComponent.outline", null);
            return;
        }
        setVisible(true);
        if (pattern() == null) {
            area.clearMarkAllHighlights();
            counter.setText("Invalid regex");
            field.putClientProperty("JComponent.outline", "error");
            return;
        }
        if (scoped()) {
            findInScope(forward, pattern());
            return;
        }
        SearchResult result = SearchEngine.find(area, context(forward));
        field.putClientProperty("JComponent.outline", result.wasFound() ? null : "error");
        updateCounter();
    }

    /** "3 of 12": which match the selection is, out of how many. */
    private void updateCounter() {
        String query = field.getText();
        if (query.isEmpty()) {
            counter.setText(" ");
            return;
        }
        Pattern pattern = pattern();
        if (pattern == null) {
            counter.setText("Invalid regex");
            return;
        }
        if (scoped()) {
            List<int[]> inside = scopedMatches(pattern);
            counter.setText(inside.isEmpty() ? "No results in selection" : inside.size() + " in selection");
            return;
        }
        Matcher m = pattern.matcher(area.getText());
        List<Integer> starts = new ArrayList<>();
        while (m.find() && starts.size() < 100000) {
            starts.add(m.start());
            if (m.end() == m.start() && m.end() >= area.getDocument().getLength()) {
                break;
            }
        }
        if (starts.isEmpty()) {
            counter.setText("No results");
            return;
        }
        int at = area.getSelectionStart() == area.getSelectionEnd() ? -1 : starts.indexOf(area.getSelectionStart());
        counter.setText((at >= 0 ? (at + 1) + " of " : "") + starts.size() + (at >= 0 ? "" : starts.size() == 1 ? " result" : " results"));
    }

    // ---- replacing ----

    private void replaceOne() {
        remember(field.getText());
        if (field.getText().isEmpty() || pattern() == null || !area.isEditable()) {
            return;
        }
        if (scoped()) {
            replaceInScope(false);
            return;
        }
        SearchResult result = SearchEngine.replace(area, context(true));
        field.putClientProperty("JComponent.outline", result.wasFound() ? null : "error");
        updateCounter();
    }

    private void replaceInScope(boolean all) {
        Pattern pattern = pattern();
        String with = regex.isSelected() ? replacement.getText() : Matcher.quoteReplacement(replacement.getText());
        try {
            if (all) {
                String text = area.getText(scopeStart, scopeEnd - scopeStart);
                Matcher m = pattern.matcher(text);
                int count = 0;
                while (m.find()) {
                    count++;
                }
                String changed = pattern.matcher(text).replaceAll(with);
                area.replaceRange(changed, scopeStart, scopeEnd);
                scopeEnd = scopeStart + changed.length();
                counter.setText(count == 0 ? "No results in selection" : "Replaced " + count + " in selection");
                return;
            }
            String selected = area.getSelectedText();
            if (selected != null && pattern.matcher(selected).matches() && area.getSelectionStart() >= scopeStart
                    && area.getSelectionEnd() <= scopeEnd) {
                String changed = pattern.matcher(selected).replaceFirst(with);
                int at = area.getSelectionStart();
                area.replaceRange(changed, at, area.getSelectionEnd());
                scopeEnd += changed.length() - selected.length();
                area.setCaretPosition(at + changed.length());
            }
            findInScope(true, pattern);
        } catch (BadLocationException | IllegalArgumentException | IndexOutOfBoundsException e) {
            counter.setText("Could not replace");
        }
    }

    private void replaceAll() {
        remember(field.getText());
        if (field.getText().isEmpty() || pattern() == null || !area.isEditable()) {
            return;
        }
        if (scoped()) {
            replaceInScope(true);
            return;
        }
        SearchResult result = SearchEngine.replaceAll(area, context(true));
        area.clearMarkAllHighlights();
        counter.setText(result.getCount() == 0 ? "No results" : "Replaced " + result.getCount());
        field.putClientProperty("JComponent.outline", result.getCount() == 0 ? "error" : null);
    }
}
