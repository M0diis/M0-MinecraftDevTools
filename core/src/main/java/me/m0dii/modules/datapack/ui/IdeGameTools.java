package me.m0dii.modules.datapack.ui;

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
final class IdeGameTools {
    private final IdeWindow ide;

    IdeGameTools(IdeWindow ide) {
        this.ide = ide;
    }

    private static final Pattern OBJECTIVE = Pattern.compile(
            "scoreboard (?:objectives (?:add|remove|setdisplay \\S+)|players (?:set|add|remove|reset|get|enable) \\S+) ([\\w.+-]+)"
                    + "|score \\S+ ([\\w.+-]+) (?:matches|<|<=|=|>=|>)");
    private static final Pattern STORAGE = Pattern.compile("storage ([a-z0-9_.-]+:[a-z0-9_./-]+)");
    private boolean drawing;
    private List<Problem> reloadProblems = List.of();
    private List<Problem> assetProblems = List.of();
    private boolean reloading;

    /** True when what you are working on is a resource pack: the focused tree tab, or else the open file. */
    private boolean inResourcePack() {
        Component focus = KeyboardFocusManager.getCurrentKeyboardFocusManager().getFocusOwner();
        if (focus != null && SwingUtilities.isDescendingFrom(focus, ide.trees)) {
            return ide.trees.getSelectedIndex() == 1;
        }
        Component selected = ide.editors.getSelectedComponent();
        if (selected instanceof EditorTab tab) {
            return ide.ws(tab.file()) == ide.resources;
        }
        if (selected instanceof FileTab tab) {
            return ide.ws(tab.file()) == ide.resources;
        }
        return ide.trees.getSelectedIndex() == 1;
    }

    /** Saves everything, then turns on (if needed) and reloads the resource pack being worked on. */
    private void reloadResources() {
        if (reloading || !ide.saveAll()) {
            return;
        }
        Path pack = null;
        Component selected = ide.editors.getSelectedComponent();
        Path file = selected instanceof EditorTab tab ? tab.file() : selected instanceof FileTab tab ? tab.file() : null;
        if (file != null && ide.ws(file) == ide.resources) {
            pack = ide.fileActions.packOf(file);
        }
        if (pack == null && ide.resourceTree.selected() != null) {
            pack = ide.fileActions.packOf(ide.resourceTree.selected());
        }
        if (pack == null) {
            try {
                List<Path> packs = ide.resources.packs();
                pack = packs.size() == 1 ? packs.getFirst() : null;
            } catch (IOException e) {
                // Falls through to the message below.
            }
        }
        if (pack == null) {
            ide.error("Select a resource pack (or open one of its files) first.");
            return;
        }
        reloading = true;
        String folder = pack.getFileName().toString();
        ide.status.setText("Reloading resources with " + folder + "…");
        ide.game.enableResourcePack(folder).whenComplete((message, failure) -> SwingUtilities.invokeLater(() -> {
            reloading = false;
            ide.status.setText(failure != null ? "Reload failed: " + cause(failure) : message);
        }));
    }

    public void reload() {
        if (inResourcePack()) {
            reloadResources();
            return;
        }
        if (reloading || !ide.saveAll()) {
            return;
        }
        reloading = true;
        ide.status.setText("Reloading data packs…");
        ide.game.reload().whenComplete((messages, failure) -> SwingUtilities.invokeLater(() -> {
            reloading = false;
            if (failure != null) {
                List<String> held = ide.game.conflicts();
                if (!held.isEmpty() && ide.confirm("These files changed on the server since you last saw them, so yours were held back:\n" + String.join("\n", held.stream().limit(8).toList())
                        + "\n\nReplace the server's versions with yours, and reload?")) {
                    ide.game.forceFlush().whenComplete((text, sent) -> SwingUtilities.invokeLater(this::reload));
                    return;
                }
                ide.error("Reload failed: " + cause(failure));
                return;
            }
            reloadProblems = LogProblems.match(messages, resourceFiles());
            refreshProblems();
            if (messages.isEmpty()) {
                ide.status.setText("Reloaded without errors.");
            } else {
                ide.status.setText("Reloaded with " + messages.size() + " warning(s) or error(s).");
                ide.bottom.setSelectedIndex(0);
            }
        }));
    }

    private Map<String, List<Path>> resourceFiles() {
        Map<String, List<Path>> files = new HashMap<>();
        try {
            for (Path pack : ide.workspace.packs()) {
                try (Stream<Path> walk = Files.walk(pack)) {
                    walk.filter(Files::isRegularFile).forEach(file -> {
                        String id = PackWorkspace.resourceId(pack, file);
                        if (id != null) {
                            files.computeIfAbsent(id, k -> new ArrayList<>()).add(file);
                        }
                    });
                }
            }
        } catch (IOException e) {
            ide.status.setText("Could not scan the packs: " + e.getMessage());
        }
        return files;
    }

    /** Looks through every resource pack for models and textures that are named but missing. */
    void checkAssets() {
        ide.status.setText("Checking assets…");
        Thread worker = new Thread(() -> {
            List<Problem> found = new ArrayList<>();
            int files = 0;
            try {
                for (Path pack : ide.resources.packs()) {
                    Path assetsDir = pack.resolve("assets");
                    if (!Files.isDirectory(assetsDir)) {
                        continue;
                    }
                    List<Path> jsons;
                    try (java.util.stream.Stream<Path> walk = Files.walk(assetsDir)) {
                        jsons = walk.filter(f -> f.toString().endsWith(".json")).toList();
                    }
                    for (Path file : jsons) {
                        String path = file.toString().replace('\\', '/');
                        List<Problem> list;
                        if (path.contains("/models/")) {
                            list = me.m0dii.modules.datapack.AssetCheck.model(ide.resources.read(file), ide.assets::hasModel, ide.assets::hasTexture);
                        } else if (path.contains("/blockstates/") || path.contains("/items/")) {
                            list = me.m0dii.modules.datapack.AssetCheck.modelReferences(ide.resources.read(file), ide.assets::hasModel);
                        } else {
                            continue;
                        }
                        files++;
                        for (Problem problem : list) {
                            found.add(problem.in(file.toString()));
                        }
                    }
                }
            } catch (IOException e) {
                found.add(new Problem(null, 0, 0, "Could not check assets: " + e.getMessage(), false));
            }
            int checked = files;
            SwingUtilities.invokeLater(() -> {
                assetProblems = found;
                refreshProblems();
                ide.bottom.setSelectedIndex(0);
                ide.status.setText("Checked " + checked + " resource file(s): " + (found.isEmpty() ? "nothing missing" : found.size() + " problem(s)"));
            });
        }, "m0-asset-check");
        worker.setDaemon(true);
        worker.start();
    }

    void refreshProblems() {
        List<Problem> all = new ArrayList<>();
        EditorTab current = ide.current();
        if (current != null) {
            all.addAll(current.problems());
        }
        ide.tabs().stream().filter(t -> t != current).forEach(t -> all.addAll(t.problems()));
        all.addAll(reloadProblems);
        all.addAll(assetProblems);
        ide.shownProblems = all;
        ide.problemModel.setRowCount(0);
        for (Problem problem : all) {
            ide.problemModel.addRow(new Object[]{problem.message(),
                    problem.file() == null ? "" : Path.of(problem.file()).getFileName(),
                    problem.file() == null ? "" : problem.line() + 1});
        }
        ide.bottom.setTitleAt(0, all.isEmpty() ? "Problems" : "Problems (" + all.size() + ")");
    }

    void jump(Problem problem) {
        if (problem.file() == null) {
            print(List.of(problem.message()));
            return;
        }
        ide.openFile(Path.of(problem.file()));
        if (ide.current() != null) {
            ide.current().goTo(problem.line(), problem.column());
        }
    }

    void runLine() {
        EditorTab tab = ide.current();
        Mcfunction.Command command = tab != null && tab.isFunction() ? tab.commandAtCaret() : null;
        if (command == null) {
            ide.status.setText("Put the cursor on a command in a function.");
        } else if (command.macro()) {
            ide.status.setText("Macro lines need arguments, so they cannot be run on their own.");
        } else {
            ide.game.run(List.of(command.text())).whenComplete(this::showLines);
        }
    }

    void rollLoot() {
        EditorTab tab = ide.current();
        if (tab == null || !tab.file().toString().replace('\\', '/').contains("/loot_table/")) {
            ide.status.setText("Open a loot table (a .json file in a loot_table folder) to roll it.");
            return;
        }
        String name = tab.file().getFileName().toString();
        new LootRollDialog(ide.frame, name, tab.text::getText, id -> {
            try {
                return ide.game.dataText("loot_table", id).join();
            } catch (RuntimeException e) {
                return null;
            }
        }).setVisible(true);
    }

    void formatJson() {
        EditorTab tab = ide.current();
        if (tab == null || !tab.isJson()) {
            ide.status.setText("Format JSON works on .json files.");
            return;
        }
        String problem = tab.formatJson();
        ide.status.setText(problem == null ? "Formatted " + tab.file().getFileName() : problem);
    }

    void insertCrosshair() {
        EditorTab tab = ide.current();
        if (tab == null) {
            return;
        }
        ide.game.crosshair().whenComplete((options, failure) -> SwingUtilities.invokeLater(() -> {
            if (options == null || options.isEmpty()) {
                ide.status.setText(failure != null ? cause(failure) : "Look at a block or entity in the game first.");
                return;
            }
            JPopupMenu menu = new JPopupMenu();
            options.forEach(option -> IdeFileActions.menuItem(menu, option, () -> tab.insert(option)));
            Point caret = tab.text.getCaret().getMagicCaretPosition();
            menu.show(tab.text, caret == null ? 0 : caret.x, caret == null ? 0 : caret.y + 18);
        }));
    }

    void xrayFromEditor() {
        EditorTab tab = ide.current();
        if (tab != null && tab.isFunction()) {
            Mcfunction.Command command = tab.commandAtCaret();
            if (command != null) {
                var match = SelectorText.at(command.text(), tab.caretInCommand(command));
                if (match.isPresent()) {
                    ide.selectorField.setText(match.get().selector());
                }
            }
        }
        xray(ide.selectorField.getText());
    }

    void xray(String selector) {
        if (selector.isBlank()) {
            ide.status.setText("Type a selector, or put the cursor on a line that has one.");
            return;
        }
        ide.game.xray(selector.strip()).whenComplete((lines, failure) -> {
            showLines(lines, failure);
            SwingUtilities.invokeLater(() -> setDrawing(failure == null && !lines.isEmpty() && lines.getFirst().contains(" matches ")));
        });
    }

    void toggleDrawing() {
        if (drawing) {
            ide.game.xrayOff().whenComplete((v, failure) -> SwingUtilities.invokeLater(() -> setDrawing(false)));
        } else {
            xrayFromEditor();
        }
    }

    private void setDrawing(boolean on) {
        drawing = on;
        ide.drawButton.setText(on ? "Stop drawing" : "Draw in-game");
    }

    void showSnippets() {
        JPopupMenu menu = new JPopupMenu();
        Map<String, JMenu> groups = new java.util.LinkedHashMap<>();
        for (Snippets.Snippet snippet : Snippets.all()) {
            JMenu group = groups.computeIfAbsent(snippet.group(), name -> {
                JMenu created = new JMenu(name);
                menu.add(created);
                return created;
            });
            JMenuItem item = new JMenuItem(snippet.title());
            item.setToolTipText(snippet.description());
            item.addActionListener(e -> insertSnippet(snippet));
            group.add(item);
        }
        if (ide.snippetsButton != null && ide.snippetsButton.isShowing()) {
            menu.show(ide.snippetsButton, 0, ide.snippetsButton.getHeight());
        } else {
            menu.show(ide.frame.getRootPane(), 120, 30);
        }
    }

    private void insertSnippet(Snippets.Snippet snippet) {
        EditorTab tab = ide.current();
        if (tab == null) {
            ide.status.setText("Open a function first.");
            return;
        }
        String here = ide.functionId(tab.file());
        Map<String, JTextField> fields = new java.util.LinkedHashMap<>();
        List<Object> form = new ArrayList<>();
        form.add(snippet.description());
        for (Snippets.Param param : snippet.params()) {
            JTextField field = new JTextField(param.fallback().equals("@function") ? (here == null ? "namespace:path" : here)
                    : param.fallback(), 22);
            fields.put(param.name(), field);
            form.add(param.label());
            form.add(field);
        }
        if (!fields.isEmpty() && JOptionPane.showConfirmDialog(ide.frame, form.toArray(), snippet.title(),
                JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE) != JOptionPane.OK_OPTION) {
            return;
        }
        Map<String, String> values = new HashMap<>();
        fields.forEach((name, field) -> values.put(name, field.getText()));
        try {
            tab.insert(snippet.expand(values));
        } catch (IllegalArgumentException e) {
            ide.error(e.getMessage());
        }
    }

    private Path functionFile(String id) {
        int colon = id.indexOf(':');
        if (colon < 0) {
            return null;
        }
        try {
            for (Path pack : ide.workspace.packs()) {
                Path file = pack.resolve("data").resolve(id.substring(0, colon)).resolve("function")
                        .resolve(id.substring(colon + 1) + ".mcfunction");
                if (Files.isRegularFile(file)) {
                    return file;
                }
            }
        } catch (IOException e) {
            return null;
        }
        return null;
    }

    /** The 0-based line of a function's command, or -1 when the file or command is not there. */
    private int lineOf(Path file, int index) {
        try {
            List<Mcfunction.Command> commands = Mcfunction.commands(ide.workspace.read(file));
            return index >= 0 && index < commands.size() ? commands.get(index).line() : -1;
        } catch (IOException e) {
            return -1;
        }
    }

    String describeSource(String source) {
        return ide.sourceNames.computeIfAbsent(source, key -> {
            int hash = key.lastIndexOf('#');
            String id = hash < 0 ? key : key.substring(0, hash);
            int index = hash < 0 ? -1 : Integer.parseInt(key.substring(hash + 1));
            Path file = functionFile(id);
            int line = file == null ? -1 : lineOf(file, index);
            return line >= 0 ? id + "  line " + (line + 1) : id + "  command " + (index + 1) + (file == null ? " (not in your packs)" : "");
        });
    }

    void openSource(String source) {
        int hash = source.lastIndexOf('#');
        String id = hash < 0 ? source : source.substring(0, hash);
        Path file = functionFile(id);
        if (file == null) {
            ide.status.setText(id + " is not in your packs.");
            return;
        }
        ide.openFile(file);
        int line = lineOf(file, hash < 0 ? -1 : Integer.parseInt(source.substring(hash + 1)));
        EditorTab tab = ide.current();
        if (tab != null && line >= 0) {
            tab.goTo(line, 0);
        }
    }

    private void showLines(List<String> lines, Throwable failure) {
        SwingUtilities.invokeLater(() -> {
            print(failure != null ? List.of(cause(failure)) : lines);
            ide.bottom.setSelectedIndex(1);
        });
    }

    void print(List<String> lines) {
        lines.forEach(line -> ide.output.append(line + "\n"));
        ide.output.setCaretPosition(ide.output.getDocument().getLength());
    }

    void refreshWatch() {
        EditorTab tab = ide.current();
        if (ide.bottom.getSelectedIndex() != 2 || tab == null || !ide.frame.isShowing()) {
            return;
        }
        String source = tab.text.getText();
        Set<String> objectives = referenced(OBJECTIVE, source);
        Set<String> storages = referenced(STORAGE, source);
        ide.game.watch(objectives, storages).whenComplete((rows, failure) -> SwingUtilities.invokeLater(() -> {
            ide.watchModel.setRowCount(0);
            if (rows != null) {
                rows.forEach(row -> ide.watchModel.addRow(new Object[]{row.source(), row.key(), row.value()}));
            }
        }));
    }

    /** Names a function refers to: the first non-null group of every match. */
    static Set<String> referenced(Pattern pattern, String source) {
        Set<String> names = new LinkedHashSet<>();
        Matcher matcher = pattern.matcher(source);
        while (matcher.find()) {
            for (int group = 1; group <= matcher.groupCount(); group++) {
                if (matcher.group(group) != null) {
                    names.add(matcher.group(group));
                }
            }
        }
        return names;
    }

    static DefaultTableModel readOnly(String... columns) {
        return new DefaultTableModel(columns, 0) {
            @Override
            public boolean isCellEditable(int row, int column) {
                return false;
            }
        };
    }

    static String cause(Throwable failure) {
        Throwable t = failure;
        while (t.getCause() != null && t.getCause() != t) {
            t = t.getCause();
        }
        return t.getMessage() == null ? t.getClass().getSimpleName() : t.getMessage();
    }
}
