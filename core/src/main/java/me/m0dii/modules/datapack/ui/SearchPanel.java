package me.m0dii.modules.datapack.ui;

import me.m0dii.modules.datapack.PackSearch;

import javax.swing.*;
import javax.swing.tree.DefaultMutableTreeNode;
import javax.swing.tree.DefaultTreeCellRenderer;
import javax.swing.tree.DefaultTreeModel;
import java.awt.*;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.io.IOException;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * "Find in Files": searches every text file of the datapacks and resource packs, shows the matches grouped by file, opens
 * one at its line when double-clicked, and can replace across all of them.
 */
final class SearchPanel extends JPanel {
    /** What the panel needs from the window. */
    interface Host {
        List<Path> packs();

        /** Opens the file with the match selected; {@code line} and {@code column} count from 0. */
        void open(Path file, int line, int column, int length);

        /** Saves what is open, so that a replace works on the same text you see. */
        /** False when something could not be saved. */
        boolean saveAll();

        void write(Path file, String text) throws IOException;

        /** Called after files were changed on disk, so that open tabs and the tree catch up. */
        void changed();

        String display(Path file);
    }

    private record FileNode(Path file, int count) {
    }

    private static final int LIMIT = 3000;

    private final Host host;
    private final JTextField query = new JTextField(26);
    private final JTextField replacement = new JTextField(20);
    private final JTextField mask = new JTextField(16);
    private final JToggleButton matchCase = toggle("Aa", "Match case");
    private final JToggleButton wholeWord = toggle("W", "Whole word");
    private final JToggleButton regex = toggle(".*", "Regular expression");
    private final JLabel status = new JLabel("Type something to look for and press Enter.");
    private final DefaultMutableTreeNode root = new DefaultMutableTreeNode();
    private final DefaultTreeModel model = new DefaultTreeModel(root);
    private final JTree results = new JTree(model);
    private PackSearch.Result last;
    private int generation;

    SearchPanel(Host host) {
        super(new BorderLayout(0, 4));
        this.host = host;
        setBorder(BorderFactory.createEmptyBorder(4, 6, 4, 6));
        query.putClientProperty("JTextField.placeholderText", "Find in all packs");
        replacement.putClientProperty("JTextField.placeholderText", "Replace with");
        mask.putClientProperty("JTextField.placeholderText", "*.json, *.mcfunction");
        mask.setToolTipText("Only files whose name or path matches; empty means all text files. Example: *.json, data/*/function/*");

        JPanel top = new JPanel();
        top.setLayout(new BoxLayout(top, BoxLayout.Y_AXIS));
        JPanel row1 = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 0));
        row1.add(query);
        JButton history = small("⌄", "Earlier searches", this::showHistory);
        row1.add(history);
        row1.add(matchCase);
        row1.add(wholeWord);
        row1.add(regex);
        row1.add(new JLabel("Files"));
        row1.add(mask);
        JButton go = new JButton("Search");
        go.setFocusable(false);
        go.addActionListener(e -> search());
        row1.add(go);
        JPanel row2 = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 0));
        row2.setBorder(BorderFactory.createEmptyBorder(3, 0, 0, 0));
        row2.add(replacement);
        JButton replaceAll = new JButton("Replace all…");
        replaceAll.setFocusable(false);
        replaceAll.setToolTipText("Replace every match in every file listed, after asking");
        replaceAll.addActionListener(e -> replaceAll());
        row2.add(replaceAll);
        row2.add(status);
        top.add(row1);
        top.add(row2);
        add(top, BorderLayout.NORTH);

        results.setRootVisible(false);
        results.setShowsRootHandles(true);
        results.setCellRenderer(new Renderer());
        ToolTipManager.sharedInstance().registerComponent(results);
        add(new JScrollPane(results), BorderLayout.CENTER);

        query.addActionListener(e -> {
            FindBar.remember(query.getText());
            search();
        });
        mask.addActionListener(e -> search());
        replacement.addActionListener(e -> replaceAll());
        matchCase.addItemListener(e -> searchIfAny());
        wholeWord.addItemListener(e -> searchIfAny());
        regex.addItemListener(e -> searchIfAny());
        results.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                if (e.getClickCount() == 2) {
                    openSelected();
                }
            }
        });
        results.getInputMap().put(KeyStroke.getKeyStroke(KeyEvent.VK_ENTER, 0), "open");
        results.getActionMap().put("open", new AbstractAction() {
            @Override
            public void actionPerformed(java.awt.event.ActionEvent e) {
                openSelected();
            }
        });
    }

    private static JToggleButton toggle(String label, String tip) {
        JToggleButton b = new JToggleButton(label);
        b.setToolTipText(tip);
        b.setFocusable(false);
        b.setMargin(new Insets(2, 5, 2, 5));
        return b;
    }

    private static JButton small(String label, String tip, Runnable action) {
        JButton b = new JButton(label);
        b.setToolTipText(tip);
        b.setFocusable(false);
        b.setMargin(new Insets(2, 7, 2, 7));
        b.addActionListener(e -> action.run());
        return b;
    }

    /** Puts the cursor in the search box, with a word to look for if there is one. */
    void focusQuery(String text) {
        if (text != null && !text.isBlank() && text.indexOf('\n') < 0) {
            query.setText(text);
        }
        query.requestFocusInWindow();
        query.selectAll();
    }

    private void showHistory() {
        JPopupMenu menu = new JPopupMenu();
        List<String> items = FindBar.history();
        if (items.isEmpty()) {
            JMenuItem none = new JMenuItem("No earlier searches");
            none.setEnabled(false);
            menu.add(none);
        }
        for (String item : items) {
            JMenuItem entry = new JMenuItem(item.length() > 60 ? item.substring(0, 59) + "…" : item);
            entry.addActionListener(e -> {
                query.setText(item);
                search();
            });
            menu.add(entry);
        }
        menu.show(query, 0, query.getHeight());
    }

    private PackSearch.Options options() {
        return new PackSearch.Options(query.getText(), matchCase.isSelected(), wholeWord.isSelected(), regex.isSelected(), mask.getText().strip());
    }

    private void searchIfAny() {
        if (!query.getText().isEmpty() && last != null) {
            search();
        }
    }

    private void search() {
        PackSearch.Options options = options();
        if (options.query().isEmpty()) {
            return;
        }
        FindBar.remember(options.query());
        int mine = ++generation;
        status.setText("Searching…");
        List<Path> packs = host.packs();
        Thread worker = new Thread(() -> {
            PackSearch.Result result = PackSearch.search(packs, options, LIMIT);
            SwingUtilities.invokeLater(() -> {
                if (mine == generation) {
                    show(result);
                }
            });
        }, "m0-pack-search");
        worker.setDaemon(true);
        worker.start();
    }

    private void show(PackSearch.Result result) {
        last = result;
        root.removeAllChildren();
        if (result.error() != null) {
            status.setText(result.error());
            model.reload();
            return;
        }
        Map<Path, DefaultMutableTreeNode> byFile = new LinkedHashMap<>();
        for (PackSearch.Hit hit : result.hits()) {
            DefaultMutableTreeNode file = byFile.computeIfAbsent(hit.file(), f -> {
                DefaultMutableTreeNode node = new DefaultMutableTreeNode();
                root.add(node);
                return node;
            });
            file.add(new DefaultMutableTreeNode(hit));
        }
        byFile.forEach((path, node) -> node.setUserObject(new FileNode(path, node.getChildCount())));
        model.reload();
        if (result.hits().size() <= 400) {
            for (int i = 0; i < results.getRowCount(); i++) {
                results.expandRow(i);
            }
        }
        status.setText(result.hits().isEmpty() ? "No results." : result.hits().size() + (result.truncated() ? "+" : "") + " result(s) in "
                + result.files() + " file(s)" + (result.truncated() ? " (showing the first " + LIMIT + ")" : "") + ".");
    }

    private void openSelected() {
        Object node = results.getLastSelectedPathComponent();
        if (node instanceof DefaultMutableTreeNode n && n.getUserObject() instanceof PackSearch.Hit hit) {
            host.open(hit.file(), hit.line(), hit.column(), hit.length());
        } else if (node instanceof DefaultMutableTreeNode n && n.getUserObject() instanceof FileNode file) {
            host.open(file.file(), 0, 0, 0);
        }
    }

    private void replaceAll() {
        PackSearch.Options options = options();
        if (options.query().isEmpty()) {
            status.setText("Type what to replace first.");
            return;
        }
        if (PackSearch.pattern(options) == null) {
            status.setText("Not a valid regular expression.");
            return;
        }
        List<Path> packs = host.packs();
        PackSearch.Result found = PackSearch.search(packs, options, Integer.MAX_VALUE);
        if (found.hits().isEmpty()) {
            status.setText("Nothing to replace.");
            return;
        }
        String with = replacement.getText();
        int answer = JOptionPane.showConfirmDialog(this, "Replace " + found.hits().size() + " match(es) in " + found.files() + " file(s)\n"
                        + "\"" + options.query() + "\"  →  \"" + with + "\"\n\nThis changes the files on disk. Open files are saved first.",
                "Replace in files", JOptionPane.OK_CANCEL_OPTION, JOptionPane.WARNING_MESSAGE);
        if (answer != JOptionPane.OK_OPTION) {
            return;
        }
        if (!host.saveAll()) {
            status.setText("Nothing was replaced: some open files could not be saved.");
            return;
        }
        try {
            int[] done = PackSearch.replaceAll(packs, options, with, host::write);
            host.changed();
            status.setText("Replaced " + done[0] + " match(es) in " + done[1] + " file(s).");
            root.removeAllChildren();
            model.reload();
        } catch (IOException e) {
            status.setText("Could not replace everything: " + e.getMessage());
        }
    }

    private final class Renderer extends DefaultTreeCellRenderer {
        @Override
        public Component getTreeCellRendererComponent(JTree tree, Object value, boolean selected, boolean expanded, boolean leaf, int row,
                                                      boolean focus) {
            super.getTreeCellRendererComponent(tree, value, selected, expanded, leaf, row, focus);
            setIcon(null);
            Object user = ((DefaultMutableTreeNode) value).getUserObject();
            if (user instanceof FileNode file) {
                setText("<html><b>" + escape(host.display(file.file())) + "</b> <span style='color:gray'>" + file.count() + "</span></html>");
            } else if (user instanceof PackSearch.Hit hit) {
                String line = hit.text();
                int from = Math.max(0, hit.column() - 40);
                int to = Math.min(line.length(), hit.column() + hit.length() + 80);
                String before = line.substring(from, hit.column());
                String match = line.substring(hit.column(), Math.min(line.length(), hit.column() + hit.length()));
                String after = line.substring(Math.min(line.length(), hit.column() + hit.length()), to);
                setText("<html><span style='color:gray'>" + (hit.line() + 1) + "</span>&nbsp;&nbsp;" + (from > 0 ? "…" : "")
                        + escape(before.stripLeading().isEmpty() ? before.stripLeading() : before) + "<b style='background:#4F6B3A;color:white'>"
                        + escape(match) + "</b>" + escape(after) + (to < line.length() ? "…" : "") + "</html>");
                setToolTipText(line.strip());
            } else {
                setText("");
            }
            return this;
        }

        private String escape(String s) {
            return s.replace("&", "&amp;").replace("<", "&lt;").replace(" ", "&nbsp;");
        }
    }
}
