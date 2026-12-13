package me.m0dii.modules.datapack.ui;

import me.m0dii.modules.datapack.PackWorkspace;

import javax.swing.*;
import javax.swing.tree.DefaultMutableTreeNode;
import javax.swing.tree.DefaultTreeCellRenderer;
import javax.swing.tree.DefaultTreeModel;
import javax.swing.tree.TreePath;
import java.awt.*;
import java.awt.datatransfer.DataFlavor;
import java.awt.datatransfer.Transferable;
import java.awt.datatransfer.UnsupportedFlavorException;
import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.stream.Stream;

/** The packs of the world as a file tree. */
final class ProjectTree extends JTree {
    private static final int MAX_ENTRIES = 5000;

    /** What the tree can ask the window to do with files; filled in once the window exists. */
    interface Actions {
        void delete(Path path);

        void rename(Path path);

        void duplicate(Path path);

        void newFile(Path folder);

        void copyId(Path path);

        void refresh();

        /** Moves a file or folder into a folder (a drag inside the tree). */
        void move(Path path, Path folder);

        /** Copies a file or folder into a folder (a paste, or a drag with Ctrl held). */
        void copyInto(Path path, Path folder);

        /** Brings files from outside the packs in (a drag from the desktop). */
        void importFiles(List<Path> outside, Path folder);

        /** The resource id a file stands for, or null. */
        String idOf(Path path);
    }

    static final DataFlavor PATH = new DataFlavor(DataFlavor.javaJVMLocalObjectMimeType + ";class=java.nio.file.Path", "pack file");

    private final PackWorkspace workspace;
    private int entries;
    private Actions actions;

    ProjectTree(PackWorkspace workspace, Consumer<Path> open, BiConsumer<JPopupMenu, Path> menu) {
        super(new DefaultTreeModel(new DefaultMutableTreeNode()));
        this.workspace = workspace;
        setRootVisible(false);
        setShowsRootHandles(true);
        setRowHeight(22);
        setCellRenderer(new DefaultTreeCellRenderer() {
            @Override
            public Component getTreeCellRendererComponent(JTree tree, Object value, boolean selected, boolean expanded,
                                                          boolean leaf, int row, boolean focused) {
                Object user = ((DefaultMutableTreeNode) value).getUserObject();
                String label = user instanceof Path path && path.getFileName() != null ? path.getFileName().toString() : "";
                super.getTreeCellRendererComponent(tree, label, selected, expanded, leaf, row, focused);
                if (user instanceof Path path && Files.isDirectory(path)) {
                    boolean pack = path.getParent() != null && path.getParent().equals(workspace.root());
                    setIcon(Icons.of(pack ? Icons.Name.PACK : expanded ? Icons.Name.FOLDER_OPEN : Icons.Name.FOLDER));
                } else if (user instanceof Path path) {
                    setIcon(FileIcons.of(path));
                }
                return this;
            }
        });
        addMouseListener(new MouseAdapter() {
            @Override
            public void mousePressed(MouseEvent e) {
                handle(e);
            }

            @Override
            public void mouseReleased(MouseEvent e) {
                handle(e);
            }

            private TreePath pressedRow;

            private void handle(MouseEvent e) {
                TreePath at = getPathForLocation(e.getX(), e.getY());
                Path path = at == null ? null : pathOf(at);
                if (e.getID() == MouseEvent.MOUSE_PRESSED && SwingUtilities.isLeftMouseButton(e)) {
                    pressedRow = at;
                }
                // Opens when the button comes up on the row it went down on. A "click" event is not sent if the pointer
                // moved even a pixel in between, which made files sometimes not open.
                if (e.getID() == MouseEvent.MOUSE_RELEASED && SwingUtilities.isLeftMouseButton(e) && !e.isPopupTrigger()
                        && at != null && at.equals(pressedRow) && path != null && Files.isRegularFile(path)) {
                    open.accept(path);
                }
                if (e.isPopupTrigger()) {
                    if (at != null) {
                        setSelectionPath(at);
                    }
                    JPopupMenu popup = new JPopupMenu();
                    menu.accept(popup, path);
                    popup.show(ProjectTree.this, e.getX(), e.getY());
                }
            }

        });
        setDragEnabled(true);
        setDropMode(DropMode.ON);
        setTransferHandler(new Handler());
        key(KeyEvent.VK_DELETE, 0, "m0.delete", p -> actions.delete(p));
        key(KeyEvent.VK_BACK_SPACE, InputEvent.META_DOWN_MASK, "m0.delete.mac", p -> actions.delete(p));
        key(KeyEvent.VK_F2, 0, "m0.rename", p -> actions.rename(p));
        key(KeyEvent.VK_ENTER, 0, "m0.open", p -> {
            if (Files.isRegularFile(p)) {
                open.accept(p);
            } else {
                TreePath tp = getSelectionPath();
                if (isExpanded(tp)) {
                    collapsePath(tp);
                } else {
                    expandPath(tp);
                }
            }
        });
        key(KeyEvent.VK_D, shortcutMask(), "m0.duplicate", p -> actions.duplicate(p));
        key(KeyEvent.VK_C, shortcutMask() | InputEvent.SHIFT_DOWN_MASK, "m0.copyid", p -> actions.copyId(p));
        key(KeyEvent.VK_N, shortcutMask() | InputEvent.SHIFT_DOWN_MASK, "m0.newfile", p -> actions.newFile(Files.isDirectory(p) ? p : p.getParent()));
        refresh();
    }

    private static int shortcutMask() {
        return System.getProperty("os.name", "").startsWith("Mac") ? InputEvent.META_DOWN_MASK : InputEvent.CTRL_DOWN_MASK;
    }

    void setActions(Actions actions) {
        this.actions = actions;
    }

    private void key(int code, int modifiers, String name, Consumer<Path> action) {
        getInputMap(WHEN_FOCUSED).put(KeyStroke.getKeyStroke(code, modifiers), name);
        getActionMap().put(name, new AbstractAction() {
            @Override
            public void actionPerformed(java.awt.event.ActionEvent e) {
                Path path = selected();
                if (path != null && actions != null) {
                    action.accept(path);
                }
            }
        });
    }

    /** Drags files out (as paths, as files for other programs and as the id for text editors) and takes drops in. */
    private final class Handler extends TransferHandler {
        @Override
        public int getSourceActions(JComponent c) {
            return COPY_OR_MOVE;
        }

        @Override
        protected Transferable createTransferable(JComponent c) {
            Path path = selected();
            if (path == null) {
                return null;
            }
            String id = actions == null ? null : actions.idOf(path);
            String text = id != null ? id : path.getFileName().toString();
            return new Transferable() {
                @Override
                public DataFlavor[] getTransferDataFlavors() {
                    return new DataFlavor[]{PATH, DataFlavor.javaFileListFlavor, DataFlavor.stringFlavor};
                }

                @Override
                public boolean isDataFlavorSupported(DataFlavor flavor) {
                    return flavor.equals(PATH) || flavor.equals(DataFlavor.javaFileListFlavor) || flavor.equals(DataFlavor.stringFlavor);
                }

                @Override
                public Object getTransferData(DataFlavor flavor) throws UnsupportedFlavorException {
                    if (flavor.equals(PATH)) {
                        return path;
                    }
                    if (flavor.equals(DataFlavor.javaFileListFlavor)) {
                        return List.of(path.toFile());
                    }
                    if (flavor.equals(DataFlavor.stringFlavor)) {
                        return text;
                    }
                    throw new UnsupportedFlavorException(flavor);
                }
            };
        }

        @Override
        public boolean canImport(TransferSupport support) {
            if (actions == null || !(support.isDataFlavorSupported(PATH) || support.isDataFlavorSupported(DataFlavor.javaFileListFlavor))) {
                return false;
            }
            if (support.isDrop()) {
                support.setShowDropLocation(true);
                JTree.DropLocation at = (JTree.DropLocation) support.getDropLocation();
                if (at.getPath() == null) {
                    return false;
                }
            }
            return true;
        }

        @Override
        public boolean importData(TransferSupport support) {
            if (!canImport(support)) {
                return false;
            }
            TreePath at = support.isDrop() ? ((JTree.DropLocation) support.getDropLocation()).getPath() : getSelectionPath();
            if (at == null) {
                return false;
            }
            Path target = pathOf(at);
            Path folder = Files.isDirectory(target) ? target : target.getParent();
            try {
                if (support.isDataFlavorSupported(PATH)) {
                    Path dragged = (Path) support.getTransferable().getTransferData(PATH);
                    if (support.isDrop() && support.getDropAction() == MOVE || support.isDrop() && support.getDropAction() != COPY) {
                        actions.move(dragged, folder);
                    } else {
                        actions.copyInto(dragged, folder);
                    }
                } else {
                    @SuppressWarnings("unchecked")
                    List<java.io.File> files = (List<java.io.File>) support.getTransferable().getTransferData(DataFlavor.javaFileListFlavor);
                    actions.importFiles(files.stream().map(java.io.File::toPath).toList(), folder);
                }
                return true;
            } catch (UnsupportedFlavorException | IOException e) {
                return false;
            }
        }
    }

    Path selected() {
        TreePath path = getSelectionPath();
        return path == null ? null : pathOf(path);
    }

    private static Path pathOf(TreePath path) {
        return (Path) ((DefaultMutableTreeNode) path.getLastPathComponent()).getUserObject();
    }

    /** Opens every folder. */
    void expandAll() {
        // Opening a row adds its children below it, so keep going until there is nothing left to open.
        for (int row = 0; row < getRowCount(); row++) {
            expandRow(row);
        }
    }

    /** Closes every folder but keeps the packs themselves in view (the top level stays open). */
    void collapseAll() {
        for (int row = getRowCount() - 1; row >= 0; row--) {
            if (getPathForRow(row).getPathCount() > 2) {
                collapseRow(row);
            }
        }
        for (int row = getRowCount() - 1; row >= 0; row--) {
            if (getPathForRow(row).getPathCount() == 2) {
                collapseRow(row);
            }
        }
    }

    /** Rereads the disk, keeping what was expanded and selected. */
    void refresh() {
        List<Path> expanded = new ArrayList<>();
        for (int row = 0; row < getRowCount(); row++) {
            if (isExpanded(row)) {
                expanded.add(pathOf(getPathForRow(row)));
            }
        }
        Path selected = selected();
        entries = 0;
        DefaultMutableTreeNode root = new DefaultMutableTreeNode(workspace.root());
        try {
            for (Path pack : workspace.packs()) {
                root.add(node(pack));
            }
        } catch (IOException e) {
            // An unreadable folder shows as empty.
        }
        ((DefaultTreeModel) getModel()).setRoot(root);
        for (int row = 0; row < getRowCount(); row++) {
            Path path = pathOf(getPathForRow(row));
            if (expanded.contains(path)) {
                expandRow(row);
            }
            if (path.equals(selected)) {
                setSelectionRow(row);
            }
        }
    }

    /** Expands the folders leading to the file and selects it. */
    void reveal(Path file) {
        DefaultMutableTreeNode node = (DefaultMutableTreeNode) getModel().getRoot();
        while (node != null) {
            DefaultMutableTreeNode next = null;
            for (int i = 0; i < node.getChildCount(); i++) {
                DefaultMutableTreeNode child = (DefaultMutableTreeNode) node.getChildAt(i);
                if (file.startsWith((Path) child.getUserObject())) {
                    next = child;
                }
            }
            if (next != null && next.getUserObject().equals(file)) {
                TreePath path = new TreePath(next.getPath());
                setSelectionPath(path);
                scrollPathToVisible(path);
                return;
            }
            node = next;
        }
    }

    private DefaultMutableTreeNode node(Path path) throws IOException {
        DefaultMutableTreeNode node = new DefaultMutableTreeNode(path);
        boolean pack = path.getParent().equals(workspace.root());
        if (Files.isDirectory(path) && (pack || !Files.isSymbolicLink(path))) {
            try (Stream<Path> children = Files.list(path)) {
                for (Path child : children
                        .filter(c -> !c.getFileName().toString().startsWith("."))
                        .sorted(Comparator.comparing((Path c) -> !Files.isDirectory(c, LinkOption.NOFOLLOW_LINKS))
                                .thenComparing(c -> c.getFileName().toString()))
                        .toList()) {
                    if (++entries > MAX_ENTRIES) {
                        break;
                    }
                    node.add(node(child));
                }
            }
        }
        return node;
    }
}
