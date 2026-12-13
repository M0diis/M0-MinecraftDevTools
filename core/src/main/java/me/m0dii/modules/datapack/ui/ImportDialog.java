package me.m0dii.modules.datapack.ui;

import me.m0dii.modules.datapack.PackImporter;
import me.m0dii.modules.datapack.PackImporter.Entry;

import javax.swing.*;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.table.AbstractTableModel;
import java.awt.*;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;

/** Choose what to take from another pack or mod, where it goes, and whether to rename its namespace. */
final class ImportDialog {
    record Request(List<Entry> chosen, Path dataPack, Path resourcePack, String from, String to, boolean overwrite) {
    }

    private ImportDialog() {
    }

    static Optional<Request> ask(Component parent, String title, PackImporter importer, List<Path> dataPacks,
                                 List<Path> resourcePacks) throws java.io.IOException {
        List<Entry> entries = importer.entries();
        Set<Entry> ticked = new HashSet<>();
        JTextField filter = new JTextField(20);
        filter.putClientProperty("JTextField.placeholderText", "Filter paths");
        JLabel count = new JLabel(" ");
        List<Entry>[] shown = new List[]{entries};

        AbstractTableModel model = new AbstractTableModel() {
            @Override
            public int getRowCount() {
                return shown[0].size();
            }

            @Override
            public int getColumnCount() {
                return 3;
            }

            @Override
            public String getColumnName(int column) {
                return column == 0 ? "" : column == 1 ? "File" : "Size";
            }

            @Override
            public Class<?> getColumnClass(int column) {
                return column == 0 ? Boolean.class : String.class;
            }

            @Override
            public boolean isCellEditable(int row, int column) {
                return column == 0;
            }

            @Override
            public Object getValueAt(int row, int column) {
                Entry entry = shown[0].get(row);
                return column == 0 ? ticked.contains(entry) : column == 1 ? entry.path()
                        : entry.size() < 0 ? "" : entry.size() < 1024 ? entry.size() + " B" : entry.size() / 1024 + " KB";
            }

            @Override
            public void setValueAt(Object value, int row, int column) {
                Entry entry = shown[0].get(row);
                if ((Boolean) value) {
                    ticked.add(entry);
                } else {
                    ticked.remove(entry);
                }
                count.setText(ticked.size() + " of " + entries.size() + " selected");
            }
        };
        JTable table = new JTable(model);
        table.getColumnModel().getColumn(0).setMaxWidth(30);
        table.getColumnModel().getColumn(2).setMaxWidth(80);
        count.setText("0 of " + entries.size() + " selected");

        Runnable refilter = () -> {
            String query = filter.getText().strip().toLowerCase(Locale.ROOT);
            shown[0] = entries.stream().filter(e -> query.isEmpty() || e.path().toLowerCase(Locale.ROOT).contains(query)).toList();
            model.fireTableDataChanged();
        };
        filter.getDocument().addDocumentListener(new DocumentListener() {
            @Override
            public void insertUpdate(DocumentEvent e) {
                refilter.run();
            }

            @Override
            public void removeUpdate(DocumentEvent e) {
                refilter.run();
            }

            @Override
            public void changedUpdate(DocumentEvent e) {
            }
        });

        JPanel quick = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 0));
        quick.add(filter);
        quick.add(button("Tick shown", () -> {
            ticked.addAll(shown[0]);
            model.fireTableDataChanged();
            count.setText(ticked.size() + " of " + entries.size() + " selected");
        }));
        quick.add(button("Untick all", () -> {
            ticked.clear();
            model.fireTableDataChanged();
            count.setText("0 of " + entries.size() + " selected");
        }));
        quick.add(count);

        List<String> namespaces = importer.namespaces();
        JComboBox<String> from = new JComboBox<>();
        from.addItem("(keep names)");
        namespaces.forEach(from::addItem);
        JTextField to = new JTextField(14);
        to.putClientProperty("JTextField.placeholderText", "new namespace");
        JComboBox<String> dataTarget = packBox(dataPacks);
        JComboBox<String> resourceTarget = packBox(resourcePacks);
        JCheckBox overwrite = new JCheckBox("Replace files that already exist");

        JPanel options = new JPanel(new GridLayout(0, 2, 6, 4));
        options.setBorder(BorderFactory.createEmptyBorder(6, 0, 0, 0));
        options.add(new JLabel("data/ files go into"));
        options.add(dataTarget);
        options.add(new JLabel("assets/ files go into"));
        options.add(resourceTarget);
        options.add(new JLabel("Rename namespace"));
        options.add(from);
        options.add(new JLabel("… to"));
        options.add(to);
        options.add(overwrite);

        JPanel body = new JPanel(new BorderLayout(0, 4));
        body.add(quick, BorderLayout.NORTH);
        JScrollPane scroll = new JScrollPane(table);
        scroll.setPreferredSize(new Dimension(640, 320));
        body.add(scroll, BorderLayout.CENTER);
        body.add(options, BorderLayout.SOUTH);

        if (JOptionPane.showConfirmDialog(parent, body, title, JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE) != JOptionPane.OK_OPTION
                || ticked.isEmpty()) {
            return Optional.empty();
        }
        String renameFrom = from.getSelectedIndex() <= 0 ? null : (String) from.getSelectedItem();
        return Optional.of(new Request(new ArrayList<>(ticked), pick(dataTarget, dataPacks), pick(resourceTarget, resourcePacks),
                renameFrom, to.getText().strip(), overwrite.isSelected()));
    }

    private static JComboBox<String> packBox(List<Path> packs) {
        JComboBox<String> box = new JComboBox<>();
        box.addItem("(leave out)");
        packs.forEach(p -> box.addItem(p.getFileName().toString()));
        if (!packs.isEmpty()) {
            box.setSelectedIndex(1);
        }
        return box;
    }

    private static Path pick(JComboBox<String> box, List<Path> packs) {
        return box.getSelectedIndex() <= 0 ? null : packs.get(box.getSelectedIndex() - 1);
    }

    private static JButton button(String label, Runnable action) {
        JButton button = new JButton(label);
        button.addActionListener(e -> action.run());
        return button;
    }
}
