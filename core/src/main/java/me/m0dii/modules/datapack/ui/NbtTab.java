package me.m0dii.modules.datapack.ui;

import me.m0dii.modules.datapack.DatapackGame;
import me.m0dii.modules.datapack.PackWorkspace;
import me.m0dii.modules.datapack.Structure;
import me.m0dii.modules.datapack.nbt.NbtIo;
import me.m0dii.modules.datapack.nbt.Snbt;
import me.m0dii.modules.datapack.nbt.Tag;

import javax.swing.*;
import javax.swing.tree.DefaultMutableTreeNode;
import javax.swing.tree.DefaultTreeCellRenderer;
import javax.swing.tree.DefaultTreeModel;
import javax.swing.tree.TreePath;
import java.awt.*;
import java.awt.datatransfer.StringSelection;
import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Enumeration;
import java.util.Map;
import java.util.function.Consumer;

/** An editor for NBT files (structures and the like): a tree you can change, the value as text, and a structure view. */
final class NbtTab extends JPanel implements FileTab, Undoable {
    /** A tree row: the tag, the key it sits under in a compound, or its place in a list. */
    private static final class Row {
        Tag tag;
        String key;
        Tag parent;

        Row(Tag tag, String key, Tag parent) {
            this.tag = tag;
            this.key = key;
            this.parent = parent;
        }
    }

    private static final Map<Tag.Type, Color> COLOURS = Map.ofEntries(
            Map.entry(Tag.Type.BYTE, new Color(0xE0B84A)), Map.entry(Tag.Type.SHORT, new Color(0xE0B84A)),
            Map.entry(Tag.Type.INT, new Color(0xE0B84A)), Map.entry(Tag.Type.LONG, new Color(0xE0B84A)),
            Map.entry(Tag.Type.FLOAT, new Color(0xF2A266)), Map.entry(Tag.Type.DOUBLE, new Color(0xF2A266)),
            Map.entry(Tag.Type.STRING, new Color(0x7FD08A)), Map.entry(Tag.Type.LIST, new Color(0x82AAFF)),
            Map.entry(Tag.Type.COMPOUND, new Color(0xC792EA)), Map.entry(Tag.Type.BYTE_ARRAY, new Color(0x7FD8C8)),
            Map.entry(Tag.Type.INT_ARRAY, new Color(0x7FD8C8)), Map.entry(Tag.Type.LONG_ARRAY, new Color(0x7FD8C8)));

    private final PackWorkspace workspace;
    private Path file;
    private long modified;
    private final Consumer<NbtTab> changed;
    private String rootName;
    private boolean gzip;
    private Tag root;
    private final DefaultTreeModel model = new DefaultTreeModel(null);
    private final JTree tree = new JTree(model);
    private final JTextArea text = new JTextArea();
    private final Deque<Tag> undo = new ArrayDeque<>();
    private final Deque<Tag> redo = new ArrayDeque<>();
    private boolean dirty;

    NbtTab(DatapackGame game, PackWorkspace workspace, Path file, Consumer<NbtTab> changed) throws IOException {
        super(new BorderLayout());
        this.workspace = workspace;
        this.file = file;
        this.modified = EditorTab.modifiedTime(file);
        this.changed = changed;
        NbtIo.File read = NbtIo.read(workspace.readBytes(file));
        this.rootName = read.name();
        this.gzip = read.gzip();
        this.root = read.root();

        tree.setRootVisible(true);
        tree.setRowHeight(22);
        tree.setCellRenderer(new DefaultTreeCellRenderer() {
            @Override
            public Component getTreeCellRendererComponent(JTree t, Object value, boolean selected, boolean expanded,
                                                          boolean leaf, int row, boolean focused) {
                Row r = (Row) ((DefaultMutableTreeNode) value).getUserObject();
                String label = (r.key == null ? "(root)" : r.key) + ": " + r.tag.summary();
                super.getTreeCellRendererComponent(t, label, selected, expanded, leaf, row, focused);
                setIcon(FileIcons.badge(badge(r.tag.type), COLOURS.getOrDefault(r.tag.type, Color.GRAY)));
                return this;
            }
        });
        tree.addMouseListener(new MouseAdapter() {
            @Override
            public void mousePressed(MouseEvent e) {
                popup(e);
            }

            @Override
            public void mouseReleased(MouseEvent e) {
                popup(e);
            }

            @Override
            public void mouseClicked(MouseEvent e) {
                if (e.getClickCount() == 2 && selectedRow() != null && !selectedRow().tag.isContainer()) {
                    editValue(selectedRow());
                }
            }
        });
        tree.addTreeSelectionListener(e -> showText());
        text.setEditable(false);
        text.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 12));

        JSplitPane treeSplit = new JSplitPane(JSplitPane.VERTICAL_SPLIT, new JScrollPane(tree), new JScrollPane(text));
        treeSplit.setResizeWeight(0.75);
        treeSplit.setDividerLocation(420);
        SplitMemory.remember(treeSplit, "nbt.tree");

        JComponent body = treeSplit;
        Structure structure = null;
        try {
            structure = Structure.of(root);
        } catch (RuntimeException e) {
            // Not a structure; the tree is all there is.
        }
        if (structure != null) {
            JTabbedPane tabs = new JTabbedPane();
            tabs.addTab("Structure", new StructureView(game, structure));
            SceneView scene = new SceneView();
            scene.setTextures(new BlockTextures(
                    id -> {
                        try {
                            return new String(game.assetBytes("models", id, ".json").join(), java.nio.charset.StandardCharsets.UTF_8);
                        } catch (RuntimeException e) {
                            return null;
                        }
                    },
                    id -> {
                        try {
                            return javax.imageio.ImageIO.read(new java.io.ByteArrayInputStream(game.assetBytes("textures", id, ".png").join()));
                        } catch (java.io.IOException | RuntimeException e) {
                            return null;
                        }
                    }));
            tabs.addTab("3D", scene);
            final Structure shown = structure;
            Thread worker = new Thread(() -> {
                java.util.List<me.m0dii.modules.datapack.IsoScene.Voxel> voxels = me.m0dii.modules.datapack.SceneBuilder.single(shown,
                        state -> BlockColours.of(game, state), 0xE040FB);
                SwingUtilities.invokeLater(() -> scene.show(voxels));
            }, "m0-structure-scene");
            worker.setDaemon(true);
            worker.start();
            tabs.addTab("Tree", treeSplit);
            body = tabs;
        }
        add(toolbar(), BorderLayout.NORTH);
        add(body, BorderLayout.CENTER);
        rebuild();
    }

    private static String badge(Tag.Type type) {
        return switch (type) {
            case BYTE -> "B";
            case SHORT -> "S";
            case INT -> "I";
            case LONG -> "L";
            case FLOAT -> "F";
            case DOUBLE -> "D";
            case STRING -> "Aa";
            case LIST -> "[]";
            case COMPOUND -> "{}";
            default -> "[:]";
        };
    }

    // ---- FileTab ----

    @Override
    public Path file() {
        return file;
    }

    @Override
    public boolean dirty() {
        return dirty;
    }

    @Override
    public byte[] content() throws IOException {
        return NbtIo.write(new NbtIo.File(rootName, root, gzip));
    }

    @Override
    public void moved(Path to) {
        file = to;
        changed.accept(this);
    }

    @Override
    public long modified() {
        return modified;
    }

    @Override
    public void reload() throws IOException {
        long time = EditorTab.modifiedTime(file);
        NbtIo.File read = NbtIo.read(workspace.readBytes(file));
        rootName = read.name();
        gzip = read.gzip();
        root = read.root();
        undo.clear();
        redo.clear();
        dirty = false;
        rebuild();
        modified = time;
        changed.accept(this);
    }

    @Override
    public void save() throws IOException {
        workspace.writeBytes(file, content());
        modified = EditorTab.modifiedTime(file);
        dirty = false;
        changed.accept(this);
    }

    @Override
    public JComponent component() {
        return this;
    }

    // ---- tree ----

    private JToolBar toolbar() {
        JToolBar bar = new JToolBar();
        bar.setFloatable(false);
        JButton undoButton = new JButton("Undo");
        undoButton.setFocusable(false);
        undoButton.putClientProperty("JButton.buttonType", "toolBarButton");
        undoButton.addActionListener(e -> undo());
        bar.add(undoButton);
        JButton redoButton = new JButton("Redo");
        redoButton.setFocusable(false);
        redoButton.putClientProperty("JButton.buttonType", "toolBarButton");
        redoButton.addActionListener(e -> redo());
        bar.add(redoButton);
        bar.add(new JLabel("   " + (gzip ? "compressed" : "uncompressed") + "   double-click a value to edit, right-click for more"));
        return bar;
    }

    private void rebuild() {
        model.setRoot(build(new Row(root, null, null)));
        tree.expandRow(0);
        showText();
    }

    private DefaultMutableTreeNode build(Row row) {
        DefaultMutableTreeNode node = new DefaultMutableTreeNode(row);
        populate(node);
        return node;
    }

    private void populate(DefaultMutableTreeNode node) {
        node.removeAllChildren();
        Row row = (Row) node.getUserObject();
        if (row.tag.type == Tag.Type.COMPOUND) {
            row.tag.map().forEach((key, tag) -> node.add(build(new Row(tag, key, row.tag))));
        } else if (row.tag.type == Tag.Type.LIST) {
            for (int i = 0; i < row.tag.items().size(); i++) {
                node.add(build(new Row(row.tag.items().get(i), "[" + i + "]", row.tag)));
            }
        }
    }

    private Row selectedRow() {
        return tree.getLastSelectedPathComponent() instanceof DefaultMutableTreeNode node ? (Row) node.getUserObject() : null;
    }

    private DefaultMutableTreeNode selectedNode() {
        return tree.getLastSelectedPathComponent() instanceof DefaultMutableTreeNode node ? node : null;
    }

    private void showText() {
        Row row = selectedRow();
        text.setText(row == null ? "" : Snbt.format(row.tag, true));
        text.setCaretPosition(0);
    }

    private String pathOf(DefaultMutableTreeNode node) {
        StringBuilder path = new StringBuilder();
        for (Object part : node.getUserObjectPath()) {
            Row row = (Row) part;
            if (row.key == null) {
                continue;
            }
            if (row.key.startsWith("[")) {
                path.append(row.key);
            } else {
                path.append(path.isEmpty() ? "" : ".").append(row.key);
            }
        }
        return path.toString();
    }

    // ---- editing ----

    private void remember() {
        redo.clear();
        undo.push(root.deepCopy());
        while (undo.size() > 50) {
            undo.removeLast();
        }
    }

    private void undo() {
        if (undo.isEmpty()) {
            return;
        }
        redo.push(root.deepCopy());
        root = undo.pop();
        edited();
        rebuild();
    }

    private void redo() {
        if (redo.isEmpty()) {
            return;
        }
        undo.push(root.deepCopy());
        root = redo.pop();
        edited();
        rebuild();
    }

    @Override
    public void undoEdit() {
        undo();
    }

    @Override
    public void redoEdit() {
        redo();
    }

    private void edited() {
        dirty = true;
        changed.accept(this);
    }

    /** Refreshes one node and everything under it after its tag changed. */
    private void refresh(DefaultMutableTreeNode node) {
        populate(node);
        model.nodeStructureChanged(node);
        tree.expandPath(new TreePath(node.getPath()));
        showText();
    }

    private void editValue(Row row) {
        String current = switch (row.tag.type) {
            case STRING -> (String) row.tag.value;
            case BYTE_ARRAY -> join((byte[]) row.tag.value);
            case INT_ARRAY -> java.util.Arrays.toString((int[]) row.tag.value).replaceAll("[\\[\\]]", "");
            case LONG_ARRAY -> java.util.Arrays.toString((long[]) row.tag.value).replaceAll("[\\[\\]]", "");
            default -> String.valueOf(row.tag.value);
        };
        JTextArea field = new JTextArea(current, row.tag.type == Tag.Type.STRING ? 4 : 2, 36);
        if (JOptionPane.showConfirmDialog(this, new JScrollPane(field), (row.key == null ? "Value" : row.key) + "  (" + row.tag.type.label() + ")",
                JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE) != JOptionPane.OK_OPTION) {
            return;
        }
        try {
            Object value = parse(row.tag.type, field.getText());
            remember();
            row.tag.value = value;
            edited();
            model.nodeChanged(selectedNode());
            showText();
        } catch (NumberFormatException e) {
            JOptionPane.showMessageDialog(this, "That is not a valid " + row.tag.type.label() + ".");
        }
    }

    private static String join(byte[] values) {
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < values.length; i++) {
            out.append(i == 0 ? "" : ", ").append(values[i]);
        }
        return out.toString();
    }

    private static Object parse(Tag.Type type, String text) {
        String t = text.strip();
        return switch (type) {
            case BYTE -> Byte.parseByte(t);
            case SHORT -> Short.parseShort(t);
            case INT -> Integer.parseInt(t);
            case LONG -> Long.parseLong(t);
            case FLOAT -> Float.parseFloat(t);
            case DOUBLE -> Double.parseDouble(t);
            case STRING -> text;
            case BYTE_ARRAY -> {
                String[] parts = t.isEmpty() ? new String[0] : t.split("[,\\s]+");
                byte[] values = new byte[parts.length];
                for (int i = 0; i < parts.length; i++) {
                    values[i] = Byte.parseByte(parts[i]);
                }
                yield values;
            }
            case INT_ARRAY -> {
                String[] parts = t.isEmpty() ? new String[0] : t.split("[,\\s]+");
                int[] values = new int[parts.length];
                for (int i = 0; i < parts.length; i++) {
                    values[i] = Integer.parseInt(parts[i]);
                }
                yield values;
            }
            case LONG_ARRAY -> {
                String[] parts = t.isEmpty() ? new String[0] : t.split("[,\\s]+");
                long[] values = new long[parts.length];
                for (int i = 0; i < parts.length; i++) {
                    values[i] = Long.parseLong(parts[i]);
                }
                yield values;
            }
            default -> throw new NumberFormatException();
        };
    }

    private void popup(MouseEvent e) {
        if (!e.isPopupTrigger()) {
            return;
        }
        TreePath at = tree.getPathForLocation(e.getX(), e.getY());
        if (at == null) {
            return;
        }
        tree.setSelectionPath(at);
        DefaultMutableTreeNode node = (DefaultMutableTreeNode) at.getLastPathComponent();
        Row row = (Row) node.getUserObject();
        JPopupMenu menu = new JPopupMenu();
        if (!row.tag.isContainer()) {
            item(menu, "Edit value…", () -> editValue(row));
        }
        if (row.tag.type == Tag.Type.COMPOUND) {
            item(menu, "Add entry…", () -> addEntry(node, row));
        }
        if (row.tag.type == Tag.Type.LIST) {
            item(menu, "Add item…", () -> addItem(node, row));
        }
        if (row.parent != null && row.parent.type == Tag.Type.COMPOUND) {
            item(menu, "Rename key…", () -> rename(node, row));
        }
        if (row.parent != null) {
            item(menu, "Duplicate", () -> duplicate(node, row));
            item(menu, "Delete", () -> delete(node, row));
        }
        if (row.parent != null && row.parent.type == Tag.Type.LIST) {
            item(menu, "Move up", () -> move(node, row, -1));
            item(menu, "Move down", () -> move(node, row, 1));
        }
        menu.addSeparator();
        item(menu, "Copy as SNBT", () -> Toolkit.getDefaultToolkit().getSystemClipboard()
                .setContents(new StringSelection(Snbt.format(row.tag, false)), null));
        item(menu, "Copy path", () -> Toolkit.getDefaultToolkit().getSystemClipboard()
                .setContents(new StringSelection(pathOf(node)), null));
        menu.show(tree, e.getX(), e.getY());
    }

    private static void item(JPopupMenu menu, String label, Runnable run) {
        JMenuItem item = new JMenuItem(label);
        item.addActionListener(e -> run.run());
        menu.add(item);
    }

    private Tag.Type askType(Tag.Type fixed) {
        if (fixed != null && fixed != Tag.Type.END) {
            return fixed;
        }
        Tag.Type[] types = java.util.Arrays.stream(Tag.Type.values()).filter(t -> t != Tag.Type.END).toArray(Tag.Type[]::new);
        JComboBox<Tag.Type> box = new JComboBox<>(types);
        box.setSelectedItem(Tag.Type.STRING);
        return JOptionPane.showConfirmDialog(this, box, "Type", JOptionPane.OK_CANCEL_OPTION) == JOptionPane.OK_OPTION
                ? (Tag.Type) box.getSelectedItem() : null;
    }

    private void addEntry(DefaultMutableTreeNode node, Row row) {
        String key = JOptionPane.showInputDialog(this, "Key");
        if (key == null || key.isBlank()) {
            return;
        }
        if (row.tag.map().containsKey(key)) {
            JOptionPane.showMessageDialog(this, "There is already a \"" + key + "\".");
            return;
        }
        Tag.Type type = askType(null);
        if (type == null) {
            return;
        }
        remember();
        row.tag.map().put(key, Tag.empty(type));
        edited();
        refresh(node);
    }

    private void addItem(DefaultMutableTreeNode node, Row row) {
        Tag.Type type = row.tag.items().isEmpty() ? askType(row.tag.listType) : row.tag.items().getFirst().type;
        if (type == null) {
            return;
        }
        remember();
        row.tag.items().add(Tag.empty(type));
        row.tag.listType = type;
        edited();
        refresh(node);
    }

    private void rename(DefaultMutableTreeNode node, Row row) {
        String key = JOptionPane.showInputDialog(this, "New key", row.key);
        if (key == null || key.isBlank() || key.equals(row.key)) {
            return;
        }
        if (row.parent.map().containsKey(key)) {
            JOptionPane.showMessageDialog(this, "There is already a \"" + key + "\".");
            return;
        }
        remember();
        // Rebuild the map so the entry keeps its place.
        java.util.LinkedHashMap<String, Tag> rebuilt = new java.util.LinkedHashMap<>();
        row.parent.map().forEach((k, v) -> rebuilt.put(k.equals(row.key) ? key : k, v));
        row.parent.map().clear();
        row.parent.map().putAll(rebuilt);
        edited();
        refresh((DefaultMutableTreeNode) node.getParent());
    }

    private void duplicate(DefaultMutableTreeNode node, Row row) {
        remember();
        if (row.parent.type == Tag.Type.LIST) {
            row.parent.items().add(row.parent.items().indexOf(row.tag) + 1, row.tag.deepCopy());
        } else {
            String key = row.key + "_copy";
            while (row.parent.map().containsKey(key)) {
                key += "_copy";
            }
            row.parent.map().put(key, row.tag.deepCopy());
        }
        edited();
        refresh((DefaultMutableTreeNode) node.getParent());
    }

    private void delete(DefaultMutableTreeNode node, Row row) {
        remember();
        if (row.parent.type == Tag.Type.LIST) {
            row.parent.items().remove(row.tag);
        } else {
            row.parent.map().remove(row.key);
        }
        edited();
        refresh((DefaultMutableTreeNode) node.getParent());
    }

    private void move(DefaultMutableTreeNode node, Row row, int by) {
        int index = row.parent.items().indexOf(row.tag);
        int to = index + by;
        if (to < 0 || to >= row.parent.items().size()) {
            return;
        }
        remember();
        row.parent.items().remove(index);
        row.parent.items().add(to, row.tag);
        edited();
        refresh((DefaultMutableTreeNode) node.getParent());
    }
}
