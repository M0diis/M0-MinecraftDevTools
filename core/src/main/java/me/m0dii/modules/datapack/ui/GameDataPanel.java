package me.m0dii.modules.datapack.ui;

import me.m0dii.modules.datapack.DatapackGame;

import javax.swing.*;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import java.awt.*;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.Consumer;

/**
 * Browses the files the game itself loaded (recipes, loot tables, functions...), with starred favourites, and copies
 * one into a pack to start from.
 */
final class GameDataPanel extends JPanel {
    private static final String[] FOLDERS = {"recipe", "loot_table", "advancement", "function", "predicate",
            "item_modifier", "enchantment", "tags/item", "tags/block", "tags/entity_type", "tags/function",
            "assets:textures/block", "assets:textures/item", "assets:textures/entity", "assets:models/block",
            "assets:models/item", "assets:blockstates", "assets:items", "assets:lang", "structure",
            "worldgen/template_pool", "worldgen/structure", "worldgen/structure_set", "worldgen/processor_list"};

    private final DatapackGame game;
    private final Consumer<String> insert;
    /** folder, id, text, extension */
    private final CopyAction copy;
    private final JComboBox<String> folders = new JComboBox<>(FOLDERS);
    private final JTextField filter = new JTextField(18);
    private final JToggleButton starred = new JToggleButton("★");
    private final DefaultListModel<String> model = new DefaultListModel<>();
    private final JList<String> list = new JList<>(model);
    private final JTextArea preview = new JTextArea();
    private final JLabel picture = new JLabel("", SwingConstants.CENTER);
    private final CardLayout previewCards = new CardLayout();
    private final JPanel previewHost = new JPanel(previewCards);
    private final AssetCopy assetCopy;
    private final AssetCopy dataCopy;
    private byte[] shownBytes;
    private final JLabel count = new JLabel(" ");
    private List<String> ids = List.of();
    private String shownText;

    /** Copies a client file (texture, model...) into a resource pack. */
    interface AssetCopy {
        void copy(String folder, String id, byte[] data, String extension);
    }

    interface CopyAction {
        void copy(String folder, String id, String text, String extension);
    }

    GameDataPanel(DatapackGame game, Consumer<String> insert, CopyAction copy, AssetCopy assetCopy,
                  AssetCopy dataCopy) {
        this.assetCopy = assetCopy;
        this.dataCopy = dataCopy;
        super(new BorderLayout(0, 4));
        this.game = game;
        this.insert = insert;
        this.copy = copy;
        setBorder(BorderFactory.createEmptyBorder(4, 4, 4, 4));
        filter.putClientProperty("JTextField.placeholderText", "Filter");
        starred.setToolTipText("Only favourites");
        JButton create = new JButton("Create From…");
        create.setToolTipText("Copy this file into one of your packs");
        create.addActionListener(e -> createFrom());
        JPanel bar = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 0));
        bar.add(folders);
        bar.add(filter);
        bar.add(starred);
        bar.add(create);
        bar.add(count);
        add(bar, BorderLayout.NORTH);

        preview.setEditable(false);
        preview.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 12));
        list.setCellRenderer(new DefaultListCellRenderer() {
            @Override
            public Component getListCellRendererComponent(JList<?> l, Object value, int index, boolean selected, boolean focus) {
                boolean star = Favorites.all(category()).contains((String) value);
                JLabel label = (JLabel) super.getListCellRendererComponent(l, value, index, selected, focus);
                label.setText((String) value);
                label.setIcon(FileIcons.row(star, GameIcons.of(game, (String) value, l) == GameIcons.BLANK
                        ? FileIcons.forPath("data/x/" + folders.getSelectedItem() + "/x") : GameIcons.of(game, (String) value, l)));
                return label;
            }
        });
        picture.setOpaque(true);
        picture.setBackground(new Color(0x14161A));
        previewHost.add(new JScrollPane(preview), "text");
        previewHost.add(new JScrollPane(picture), "image");
        JSplitPane split = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, new JScrollPane(list), previewHost);
        SplitMemory.remember(split, "gamedata");
        split.setResizeWeight(0.4);
        add(split, BorderLayout.CENTER);

        folders.addActionListener(e -> load());
        starred.addActionListener(e -> applyFilter());
        filter.getDocument().addDocumentListener(new DocumentListener() {
            @Override
            public void insertUpdate(DocumentEvent e) {
                applyFilter();
            }

            @Override
            public void removeUpdate(DocumentEvent e) {
                applyFilter();
            }

            @Override
            public void changedUpdate(DocumentEvent e) {
            }
        });
        list.addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting()) {
                showSelected();
            }
        });
        list.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                int index = list.locationToIndex(e.getPoint());
                if (index < 0 || !list.getCellBounds(index, index).contains(e.getPoint())) {
                    return;
                }
                list.setSelectedIndex(index);
                String id = model.get(index);
                if (e.getX() < 28) {
                    Favorites.toggle(category(), id);
                    applyFilter();
                } else if (SwingUtilities.isRightMouseButton(e)) {
                    JPopupMenu menu = new JPopupMenu();
                    JMenuItem insertItem = new JMenuItem("Insert " + id);
                    insertItem.addActionListener(a -> GameDataPanel.this.insert.accept(id));
                    JMenuItem createItem = new JMenuItem("Create from…");
                    createItem.addActionListener(a -> createFrom());
                    menu.add(insertItem);
                    menu.add(createItem);
                    menu.show(list, e.getX(), e.getY());
                } else if (e.getClickCount() == 2) {
                    GameDataPanel.this.insert.accept(id);
                }
            }
        });
        load();
    }

    private static boolean asset(String folder) {
        return folder.startsWith("assets:");
    }

    private static String extension(String folder) {
        return folder.startsWith("assets:textures") ? ".png" : ".json";
    }

    private String category() {
        return "data/" + folders.getSelectedItem();
    }

    private void load() {
        String folder = (String) folders.getSelectedItem();
        ids = List.of();
        applyFilter();
        count.setText("Loading…");
        (asset(folder) ? game.assetIds(folder.substring(7), extension(folder)) : game.dataIds(folder)).whenComplete((result, failure) -> SwingUtilities.invokeLater(() -> {
            if (!folder.equals(folders.getSelectedItem())) {
                return;
            }
            ids = failure == null ? result : List.of();
            applyFilter();
            if (failure != null) {
                count.setText("Unavailable");
            }
        }));
    }

    private void applyFilter() {
        String query = filter.getText().strip().toLowerCase(Locale.ROOT);
        Set<String> stars = Favorites.all(category());
        String keep = list.getSelectedValue();
        model.clear();
        ids.stream()
                .filter(id -> (!starred.isSelected() || stars.contains(id)) && (query.isEmpty() || id.contains(query)))
                .sorted((a, b) -> stars.contains(a) == stars.contains(b) ? a.compareTo(b) : stars.contains(a) ? -1 : 1)
                .forEach(model::addElement);
        count.setText(model.size() + " of " + ids.size());
        if (keep != null && model.contains(keep)) {
            list.setSelectedValue(keep, true);
        }
    }

    private void showSelected() {
        String id = list.getSelectedValue();
        shownText = null;
        preview.setText("");
        if (id == null) {
            return;
        }
        String folder = (String) folders.getSelectedItem();
        shownBytes = null;
        if (asset(folder)) {
            game.assetBytes(folder.substring(7), id, extension(folder)).whenComplete((bytes, failure) -> SwingUtilities.invokeLater(() -> {
                if (!id.equals(list.getSelectedValue())) {
                    return;
                }
                shownBytes = failure == null ? bytes : null;
                if (failure != null) {
                    preview.setText("Could not read " + id + ": " + failure.getMessage());
                    previewCards.show(previewHost, "text");
                } else if (extension(folder).equals(".png")) {
                    try {
                        java.awt.image.BufferedImage image = javax.imageio.ImageIO.read(new java.io.ByteArrayInputStream(bytes));
                        int scale = Math.max(1, 256 / Math.max(1, Math.max(image.getWidth(), image.getHeight())));
                        picture.setIcon(new ImageIcon(image.getScaledInstance(image.getWidth() * scale, image.getHeight() * scale,
                                Image.SCALE_REPLICATE)));
                        picture.setText(null);
                        previewCards.show(previewHost, "image");
                    } catch (java.io.IOException | RuntimeException e) {
                        preview.setText("Not a readable image.");
                        previewCards.show(previewHost, "text");
                    }
                } else {
                    preview.setText(new String(bytes, java.nio.charset.StandardCharsets.UTF_8));
                    preview.setCaretPosition(0);
                    previewCards.show(previewHost, "text");
                }
            }));
            return;
        }
        previewCards.show(previewHost, "text");
        if (folder.equals("structure")) {
            game.dataBytes(folder, id, ".nbt").whenComplete((bytes, failure) -> SwingUtilities.invokeLater(() -> {
                if (!id.equals(list.getSelectedValue())) {
                    return;
                }
                shownBytes = failure == null ? bytes : null;
                preview.setText(failure != null ? "Could not read " + id + ": " + failure.getMessage() : describeStructure(bytes));
                preview.setCaretPosition(0);
            }));
            return;
        }
        game.dataText(folder, id).whenComplete((text, failure) -> SwingUtilities.invokeLater(() -> {
            if (!id.equals(list.getSelectedValue())) {
                return;
            }
            shownText = failure == null ? text : null;
            preview.setText(failure == null ? text : "Could not read " + id + ": " + failure.getMessage());
            preview.setCaretPosition(0);
        }));
    }

    private static String describeStructure(byte[] bytes) {
        try {
            me.m0dii.modules.datapack.Structure s = me.m0dii.modules.datapack.Structure.of(
                    me.m0dii.modules.datapack.nbt.NbtIo.read(bytes).root());
            StringBuilder text = new StringBuilder(String.format("Size %d x %d x %d, %d blocks, %d block kinds, %d entities%n",
                    s.size()[0], s.size()[1], s.size()[2], s.blocks().size(), s.palette().size(), s.entities()));
            text.append(s.jigsaws().isEmpty() ? "No jigsaw blocks." + System.lineSeparator() : "Jigsaw blocks:" + System.lineSeparator());
            for (var j : s.jigsaws()) {
                text.append(String.format("  %d,%d,%d  %s -> %s  pool %s  (%s)%n", j.x(), j.y(), j.z(), j.name(), j.target(), j.pool(), j.joint()));
            }
            return text.toString();
        } catch (java.io.IOException | RuntimeException e) {
            return "Could not read this structure: " + e.getMessage();
        }
    }

    private void createFrom() {
        String id = list.getSelectedValue();
        String folder = (String) folders.getSelectedItem();
        if (id != null && folder.equals("structure") && shownBytes != null) {
            dataCopy.copy(folder, id, shownBytes, ".nbt");
            return;
        }
        if (id != null && asset(folder) && shownBytes != null) {
            assetCopy.copy(folder.substring(7), id, shownBytes, extension(folder));
            return;
        }
        if (id == null || shownText == null) {
            return;
        }
        copy.copy(folder, id, shownText, folder.equals("function") ? ".mcfunction" : ".json");
    }
}
