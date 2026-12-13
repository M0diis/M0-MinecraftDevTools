package me.m0dii.modules.datapack.ui;

import me.m0dii.modules.datapack.DatapackGame;

import javax.swing.*;
import java.awt.*;
import java.awt.datatransfer.StringSelection;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.List;
import java.util.Set;
import java.util.Locale;
import java.util.function.Consumer;

/**
 * Browses the world's registries: pick one, filter its entries or tags, and for a tag see what it expands to.
 * Double-click inserts the id into the open editor; the context menu copies it.
 */
final class RegistryBrowserPanel extends JPanel {
    private final DatapackGame game;
    private final Consumer<String> insert;
    private final GameDataPanel.CopyAction copy;
    private final JToggleButton starred = new JToggleButton("★");
    private final JComboBox<String> registries = new JComboBox<>();
    private final JToggleButton tags = new JToggleButton("Tags");
    private final JTextField filter = new JTextField(20);
    private final DefaultListModel<String> listModel = new DefaultListModel<>();
    private final JList<String> list = new JList<>(listModel);
    private final DefaultListModel<String> memberModel = new DefaultListModel<>();
    private final JList<String> members = new JList<>(memberModel);
    private final JLabel count = new JLabel(" ");
    private List<String> shown = List.of();

    RegistryBrowserPanel(DatapackGame game, Consumer<String> insert, GameDataPanel.CopyAction copy) {
        super(new BorderLayout(0, 4));
        this.game = game;
        this.insert = insert;
        this.copy = copy;
        starred.setToolTipText("Only favourites");
        starred.addActionListener(e -> applyFilter());
        list.setCellRenderer(new DefaultListCellRenderer() {
            @Override
            public Component getListCellRendererComponent(JList<?> l, Object value, int index, boolean selected, boolean focus) {
                boolean star = Favorites.all(category()).contains((String) value);
                JLabel label = (JLabel) super.getListCellRendererComponent(l, value, index, selected, focus);
                label.setText((String) value);
                label.setIcon(FileIcons.row(star, GameIcons.of(game, (String) value, l)));
                return label;
            }
        });
        setBorder(BorderFactory.createEmptyBorder(4, 4, 4, 4));

        filter.putClientProperty("JTextField.placeholderText", "Filter");
        JButton refresh = new JButton("Refresh");
        refresh.addActionListener(e -> loadRegistries());
        JPanel bar = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 0));
        bar.add(registries);
        bar.add(tags);
        bar.add(filter);
        bar.add(starred);
        bar.add(refresh);
        bar.add(count);
        add(bar, BorderLayout.NORTH);

        JScrollPane left = new JScrollPane(list);
        JScrollPane right = new JScrollPane(members);
        right.setBorder(BorderFactory.createTitledBorder("Expands to"));
        JSplitPane split = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, left, right);
        SplitMemory.remember(split, "registry");
        split.setResizeWeight(0.5);
        add(split, BorderLayout.CENTER);

        registries.addActionListener(e -> reload());
        tags.addActionListener(e -> reload());
        filter.getDocument().addDocumentListener(new javax.swing.event.DocumentListener() {
            @Override
            public void insertUpdate(javax.swing.event.DocumentEvent e) {
                applyFilter();
            }

            @Override
            public void removeUpdate(javax.swing.event.DocumentEvent e) {
                applyFilter();
            }

            @Override
            public void changedUpdate(javax.swing.event.DocumentEvent e) {
            }
        });
        members.setCellRenderer(new DefaultListCellRenderer() {
            @Override
            public Component getListCellRendererComponent(JList<?> l, Object value, int index, boolean selected, boolean focus) {
                JLabel label = (JLabel) super.getListCellRendererComponent(l, value, index, selected, focus);
                label.setIcon(GameIcons.of(game, (String) value, l));
                return label;
            }
        });
        list.addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting()) {
                showMembers();
            }
        });
        list.addMouseListener(clicks(list, true));
        members.addMouseListener(clicks(members, false));
        loadRegistries();
    }

    private MouseAdapter clicks(JList<String> target, boolean tagList) {
        return new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                int index = target.locationToIndex(e.getPoint());
                if (index < 0 || !target.getCellBounds(index, index).contains(e.getPoint())) {
                    return;
                }
                target.setSelectedIndex(index);
                String id = target.getModel().getElementAt(index);
                String text = tagList && tags.isSelected() ? "#" + id : id;
                if (tagList && e.getX() < 28) {
                    Favorites.toggle(category(), id);
                    applyFilter();
                    return;
                }
                if (SwingUtilities.isRightMouseButton(e)) {
                    JPopupMenu menu = new JPopupMenu();
                    JMenuItem copy = new JMenuItem("Copy " + text);
                    copy.addActionListener(a -> Toolkit.getDefaultToolkit().getSystemClipboard()
                            .setContents(new StringSelection(text), null));
                    menu.add(copy);
                    if (tagList) {
                        JMenuItem create = new JMenuItem("Create from " + text + "…");
                        create.addActionListener(a -> createFrom(id));
                        menu.add(create);
                    }
                    menu.show(target, e.getX(), e.getY());
                } else if (e.getClickCount() == 2) {
                    insert.accept(text);
                }
            }
        };
    }

    private void loadRegistries() {
        Object keep = registries.getSelectedItem();
        registries.removeAllItems();
        for (String name : game.registryNames()) {
            registries.addItem(name);
        }
        registries.setSelectedItem(keep != null ? keep : "minecraft:item");
        reload();
    }

    private void reload() {
        String registry = (String) registries.getSelectedItem();
        shown = registry == null ? List.of() : tags.isSelected() ? game.tagIds(registry) : game.registryIds(registry);
        applyFilter();
    }

    private String category() {
        return "registry/" + registries.getSelectedItem() + (tags.isSelected() ? "/tags" : "");
    }

    /** Copies the entry's data file, or for a tag the entries it resolves to, into a pack. */
    private void createFrom(String id) {
        String registry = (String) registries.getSelectedItem();
        if (registry == null) {
            return;
        }
        String folder = game.elementsDir(registry);
        if (tags.isSelected()) {
            StringBuilder json = new StringBuilder("{\n  \"replace\": false,\n  \"values\": [");
            List<String> values = game.tagMembers(registry, id);
            for (int i = 0; i < values.size(); i++) {
                json.append(i == 0 ? "\n    \"" : ",\n    \"").append(values.get(i)).append('"');
            }
            json.append(values.isEmpty() ? "]\n}\n" : "\n  ]\n}\n");
            copy.copy("tags/" + folder, id, json.toString(), ".json");
            return;
        }
        game.dataText(folder, id).whenComplete((text, failure) -> SwingUtilities.invokeLater(() -> {
            if (failure != null) {
                count.setText(id + " is not a data file in " + folder);
            } else {
                copy.copy(folder, id, text, ".json");
            }
        }));
    }

    private void applyFilter() {
        String query = filter.getText().strip().toLowerCase(Locale.ROOT);
        Set<String> stars = Favorites.all(category());
        String keep = list.getSelectedValue();
        listModel.clear();
        memberModel.clear();
        shown.stream()
                .filter(id -> (!starred.isSelected() || stars.contains(id))
                        && (query.isEmpty() || id.toLowerCase(Locale.ROOT).contains(query)))
                .sorted((a, b) -> stars.contains(a) == stars.contains(b) ? 0 : stars.contains(a) ? -1 : 1)
                .forEach(listModel::addElement);
        if (keep != null && listModel.contains(keep)) {
            list.setSelectedValue(keep, true);
        }
        count.setText(listModel.size() + " of " + shown.size());
    }

    private void showMembers() {
        memberModel.clear();
        String registry = (String) registries.getSelectedItem();
        String selected = list.getSelectedValue();
        if (!tags.isSelected() || registry == null || selected == null) {
            return;
        }
        for (String member : game.tagMembers(registry, selected)) {
            memberModel.addElement(member);
        }
    }
}
