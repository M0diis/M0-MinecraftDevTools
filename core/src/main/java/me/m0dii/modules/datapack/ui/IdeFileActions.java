package me.m0dii.modules.datapack.ui;

import me.m0dii.modules.datapack.ui.IdeWindow.FileStep;
import me.m0dii.modules.datapack.ui.IdeWindow.FileOp;
import com.formdev.flatlaf.FlatDarkLaf;
import com.formdev.flatlaf.FlatLaf;
import me.m0dii.modules.datapack.DatapackGame;
import me.m0dii.modules.datapack.LogProblems;
import me.m0dii.modules.datapack.Mcfunction;
import me.m0dii.modules.datapack.PackTemplates;
import me.m0dii.modules.datapack.PackWorkspace;
import me.m0dii.modules.datapack.Problem;
import me.m0dii.modules.datapack.Snippets;
import me.m0dii.modules.selectorxray.SelectorText;
import org.fife.ui.rsyntaxtextarea.AbstractTokenMakerFactory;
import org.fife.ui.rsyntaxtextarea.TokenMakerFactory;

import javax.swing.text.JTextComponent;
import javax.swing.*;
import javax.swing.table.DefaultTableModel;
import java.awt.*;
import java.awt.event.ActionEvent;
import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BiConsumer;
import java.util.function.BiFunction;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/** Split out of {@link IdeWindow}. */
final class IdeFileActions {
    private final IdeWindow ide;

    IdeFileActions(IdeWindow ide) {
        this.ide = ide;
    }

    private final java.util.Deque<FileOp> fileUndo = new java.util.ArrayDeque<>();
    private final java.util.Deque<FileOp> fileRedo = new java.util.ArrayDeque<>();

    void newPack() {
        boolean resource = ide.activeWorkspace() == ide.resources;
        NewPackDialog.ask(ide.frame, ide.activeWorkspace().root(), resource ? ide.game.resourcePackFormat() : ide.game.packFormat(), resource)
                .ifPresent(r -> createPack(r.name(), r.namespace(), r.description(), resource));
    }

    public Path createPack(String name, String namespace, String description) {
        return createPack(name, namespace, description, false);
    }

    public Path createPack(String name, String namespace, String description, boolean resource) {
        try {
            int[] format = resource ? ide.game.resourcePackFormat() : ide.game.packFormat();
            Path pack = resource ? ide.resources.createResourcePack(name, namespace, description, format[0], format[1])
                    : ide.workspace.createPack(name, namespace, description, format[0], format[1]);
            ide.refreshTrees();
            ide.reveal(pack);
            ide.status.setText("Created " + name + ". Reload (F5) to load it.");
            return pack;
        } catch (IOException e) {
            ide.error(e.getMessage());
            return null;
        }
    }

    void newContent() {
        List<Path> packs;
        try {
            packs = ide.activeWorkspace().packs();
        } catch (IOException e) {
            ide.error(e.getMessage());
            return;
        }
        if (packs.isEmpty()) {
            newPack();
            return;
        }
        boolean resource = ide.activeWorkspace() == ide.resources;
        Path selected = ide.activeTree().selected() != null ? ide.activeTree().selected() : ide.current() != null ? ide.current().file() : null;
        NewContentDialog.ask(ide.frame, ide.game, packs, packOf(selected), IdeFileActions::namespaceOf,
                        resource ? PackTemplates.resourceTemplates() : PackTemplates.all(), !resource)
                .ifPresent(r -> createContent(r.pack(), r.template(), r.namespace(), r.name()));
    }

    public void createContent(Path pack, PackTemplates.Template template, String namespace, String name) {
        if (!PackWorkspace.validNamespace(namespace) || !name.matches("[a-z0-9_.-]+(/[a-z0-9_.-]+)*")
                || name.contains("..")) {
            ide.error("Namespace and name may only use a-z, 0-9, _ . - (and / in names).");
            return;
        }
        try {
            List<Path> changed = ide.ws(pack).apply(pack, template.files(namespace, name));
            ide.checkExternalChanges();
            if (changed.isEmpty()) {
                ide.status.setText("Nothing created: those files already exist.");
                return;
            }
            ide.openFile(changed.getFirst());
            ide.reveal(changed.getFirst());
            ide.status.setText("Created " + changed.size() + " file(s). Reload (F5) to load them.");
            if (ide.ws(pack) == ide.resources) {
                changed.stream().filter(f -> f.toString().replace('\\', '/').contains("/items/")).findFirst().ifPresent(ide.contentTools::tryInGame);
            }
        } catch (IOException e) {
            ide.error(e.getMessage());
        }
    }

    Path packOf(Path path) {
        PackWorkspace owner = ide.ws(path);
        if (path == null || !path.startsWith(owner.root()) || path.equals(owner.root())) {
            return null;
        }
        return owner.root().resolve(owner.root().relativize(path).getName(0));
    }

    static String namespaceOf(Path pack) {
        Path namespaces = Files.isDirectory(pack.resolve("data")) ? pack.resolve("data") : pack.resolve("assets");
        try (Stream<Path> children = Files.list(namespaces)) {
            return children.map(p -> p.getFileName().toString()).filter(n -> !n.equals("minecraft"))
                    .sorted().findFirst().orElse(pack.getFileName().toString().toLowerCase(java.util.Locale.ROOT));
        } catch (IOException e) {
            return "my_pack";
        }
    }

    void treeMenu(JPopupMenu menu, Path path) {
        if (path == null) {
            menuItem(menu, "New Pack…", this::newPack);
            menuItem(menu, "Expand all folders", () -> ide.activeTree().expandAll());
            menuItem(menu, "Collapse all folders", () -> ide.activeTree().collapseAll());
            menuItem(menu, "Refresh", ide::syncAndRefresh);
            return;
        }
        Path folder = Files.isDirectory(path) ? path : path.getParent();
        menuItem(menu, "New file…", () -> newFile(folder));
        if (ide.ws(path) == ide.resources) {
            menuItem(menu, "New texture…", () -> ide.newTexture(folder));
        }
        menuItem(menu, "New from template…", this::newContent);
        if (ide.ws(path) == ide.resources && path.toString().replace('\\', '/').contains("/items/") && Files.isRegularFile(path)) {
            menuItem(menu, "Try in game…", Icons.Name.RUN, "", () -> ide.contentTools.tryInGame(path));
            String placeLabel = ide.contentTools.placementComplete(path) ? "Open placement function" : ide.contentTools.placementFile(path) != null ? "Complete placement function" : ide.contentTools.hasDatapack() ? "Add placement function" : "Create placement function";
            menuItem(menu, placeLabel, Icons.Name.RUN, "", () -> ide.contentTools.placementFunction(path));
        }
        Path pack = packOf(path);
        String id = pack == null ? null : PackWorkspace.resourceId(pack, path);
        if (id != null && Files.isRegularFile(path)) {
            menuItem(menu, "Copy id " + id, () -> Toolkit.getDefaultToolkit().getSystemClipboard()
                    .setContents(new java.awt.datatransfer.StringSelection(id), null));
        }
        menu.addSeparator();
        menuItem(menu, "Duplicate", Icons.Name.COPY, "Ctrl+D", () -> duplicate(path));
        menuItem(menu, "Rename…", Icons.Name.RENAME, "F2", () -> rename(path));
        menuItem(menu, "Delete", Icons.Name.DELETE, "Del", () -> delete(path));
        menuItem(menu, "Expand all folders", () -> ide.treeFor(path).expandAll());
        menuItem(menu, "Collapse all folders", () -> ide.treeFor(path).collapseAll());
        menuItem(menu, "Refresh", ide::syncAndRefresh);
    }

    private static void menuItem(JPopupMenu menu, String label, Icons.Name icon, String hint, Runnable action) {
        JMenuItem item = new JMenuItem("<html>" + label + "&nbsp;&nbsp;&nbsp;<font color='gray'>" + hint + "</font></html>");
        item.setIcon(Icons.of(icon));
        item.addActionListener(e -> action.run());
        menu.add(item);
    }

    static void menuItem(JPopupMenu menu, String label, Runnable action) {
        JMenuItem item = new JMenuItem(label);
        item.addActionListener(e -> action.run());
        menu.add(item);
    }

    void newFile(Path folder) {
        String name = JOptionPane.showInputDialog(ide.frame, "File name (may include folders)", "example.mcfunction");
        if (name == null || name.isBlank()) {
            return;
        }
        try {
            Path file = ide.ws(folder).resolve(folder.resolve(name.strip()));
            if (Files.exists(file)) {
                ide.error(name + " already exists.");
                return;
            }
            ide.ws(folder).write(file, name.endsWith(".json") ? "{}\n" : "");
            ide.refreshTrees();
            ide.openFile(file);
            ide.reveal(file);
        } catch (IOException | java.nio.file.InvalidPathException e) {
            ide.error(e.getMessage());
        }
    }

    private void remember(String label, FileStep undo, FileStep redo) {
        fileUndo.push(new FileOp(label, undo, redo));
        while (fileUndo.size() > 50) {
            fileUndo.removeLast();
        }
        fileRedo.clear();
    }

    void undoFile() {
        FileOp op = fileUndo.poll();
        if (op == null) {
            ide.status.setText("Nothing to undo in the file tree.");
            return;
        }
        try {
            op.undo().run();
            fileRedo.push(op);
            ide.status.setText("Undid: " + op.label());
        } catch (IOException e) {
            ide.error(e.getMessage());
        }
        ide.refreshTrees();
    }

    void redoFile() {
        FileOp op = fileRedo.poll();
        if (op == null) {
            ide.status.setText("Nothing to redo in the file tree.");
            return;
        }
        try {
            op.redo().run();
            fileUndo.push(op);
            ide.status.setText("Redid: " + op.label());
        } catch (IOException e) {
            ide.error(e.getMessage());
        }
        ide.refreshTrees();
    }

    /** Points open tabs at a file's new place; a tab whose kind of file changed is closed unless it has unsaved work. */
    private void retarget(Path from, Path to) {
        for (EditorTab tab : ide.tabs()) {
            if (tab.file().startsWith(from)) {
                tab.moved(tab.file().equals(from) ? to : to.resolve(from.relativize(tab.file())));
            }
        }
        for (FileTab tab : ide.fileTabs()) {
            if (!tab.file().startsWith(from)) {
                continue;
            }
            Path target = tab.file().equals(from) ? to : to.resolve(from.relativize(tab.file()));
            if (!tab.dirty() && !extension(target).equals(extension(tab.file()))) {
                ide.editors.removeTab(tab.component());
            } else {
                ide.forgetLiveTexture(tab.file());
                tab.moved(target);
            }
        }
        if (ide.editors.getTabCount() == 0) {
            ((CardLayout) ide.center.getLayout()).show(ide.center, "welcome");
        }
    }

    private static String extension(Path file) {
        String name = file.getFileName().toString().toLowerCase(java.util.Locale.ROOT);
        return name.substring(name.lastIndexOf('.') + 1);
    }

    void rename(Path path) {
        String name = JOptionPane.showInputDialog(ide.frame, "New name", path.getFileName().toString());
        if (name == null || name.equals(path.getFileName().toString())) {
            return;
        }
        String old = path.getFileName().toString();
        try {
            Path moved = ide.ws(path).rename(path, name);
            retarget(path, moved);
            remember("rename " + old + " to " + name, () -> {
                Path back = ide.ws(moved).rename(moved, old);
                retarget(moved, back);
            }, () -> {
                Path again = ide.ws(path).rename(path, name);
                retarget(path, again);
            });
            ide.refreshTrees();
            ide.reveal(moved);
        } catch (IOException | java.nio.file.InvalidPathException e) {
            ide.error(e.getMessage());
        }
    }

    void delete(Path path) {
        boolean unsaved = ide.tabs().stream().anyMatch(t -> t.file().startsWith(path) && t.dirty())
                || ide.fileTabs().stream().anyMatch(t -> t.file().startsWith(path) && t.dirty());
        if (unsaved && !ide.confirm(path.getFileName() + " has unsaved changes. Delete it anyway?")) {
            return;
        }
        try {
            Path[] kept = {ide.ws(path).trash(path)};
            closeTabsUnder(path);
            remember("delete " + path.getFileName(), () -> ide.ws(path).restore(kept[0], path), () -> {
                closeTabsUnder(path);
                kept[0] = ide.ws(path).trash(path);
            });
            ide.status.setText("Deleted " + path.getFileName() + ". Ctrl+Z brings it back.");
            ide.refreshTrees();
            ide.gameTools.refreshProblems();
        } catch (IOException e) {
            ide.error(e.getMessage());
        }
    }

    private void closeTabsUnder(Path path) {
        for (EditorTab tab : ide.tabs()) {
            if (tab.file().startsWith(path)) {
                IdeWindow.stopBlinking(tab);
                ide.editors.removeTab(tab);
            }
        }
        for (FileTab tab : ide.fileTabs()) {
            if (tab.file().startsWith(path)) {
                ide.editors.removeTab(tab.component());
            }
        }
        if (ide.editors.getTabCount() == 0) {
            ((CardLayout) ide.center.getLayout()).show(ide.center, "welcome");
        }
    }

    /** Remembers files that were just created so Ctrl+Z can take them away again and Ctrl+Y bring them back. */
    private void rememberCreated(String label, List<Path> created) {
        Path[] kept = new Path[created.size()];
        remember(label, () -> {
            for (int i = 0; i < created.size(); i++) {
                closeTabsUnder(created.get(i));
                kept[i] = ide.ws(created.get(i)).trash(created.get(i));
            }
        }, () -> {
            for (int i = 0; i < created.size(); i++) {
                ide.ws(created.get(i)).restore(kept[i], created.get(i));
            }
        });
    }

    void duplicate(Path path) {
        try {
            Path copy = ide.ws(path).copy(path, path.getParent());
            rememberCreated("duplicate " + path.getFileName(), List.of(copy));
            ide.refreshTrees();
            ide.reveal(copy);
            ide.status.setText("Created " + copy.getFileName());
        } catch (IOException e) {
            ide.error(e.getMessage());
        }
    }

    void moveFile(Path path, Path folder) {
        if (path.getParent().equals(folder)) {
            return;
        }
        try {
            if (ide.ws(path) != ide.ws(folder)) {
                ide.error("Files cannot move between datapacks and resource packs.");
                return;
            }
            Path moved = ide.ws(path).move(path, folder);
            retarget(path, moved);
            Path original = path.getParent();
            remember("move " + path.getFileName(), () -> {
                Path back = ide.ws(moved).move(moved, original);
                retarget(moved, back);
            }, () -> {
                Path again = ide.ws(path).move(path, folder);
                retarget(path, again);
            });
            ide.refreshTrees();
            ide.reveal(moved);
            ide.status.setText("Moved " + path.getFileName() + " to " + folder.getFileName());
        } catch (IOException e) {
            ide.error(e.getMessage());
        }
    }

    void copyInto(Path path, Path folder) {
        try {
            if (ide.ws(path) != ide.ws(folder)) {
                ide.error("Files cannot be copied between datapacks and resource packs here. Use Import instead.");
                return;
            }
            Path copy = ide.ws(path).copy(path, folder);
            rememberCreated("copy " + path.getFileName(), List.of(copy));
            ide.refreshTrees();
            ide.reveal(copy);
        } catch (IOException e) {
            ide.error(e.getMessage());
        }
    }

    void importFiles(List<Path> outside, Path folder) {
        List<Path> created = new ArrayList<>();
        try {
            for (Path file : outside) {
                created.add(ide.ws(folder).importFrom(file, folder));
            }
        } catch (IOException e) {
            ide.error(e.getMessage());
        }
        if (!created.isEmpty()) {
            rememberCreated("import " + created.size() + " file(s)", created);
            ide.refreshTrees();
            ide.reveal(created.getFirst());
            ide.status.setText("Imported " + created.size() + " file(s) into " + folder.getFileName());
        }
    }
}
