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
final class IdeContentTools {
    private final IdeWindow ide;

    IdeContentTools(IdeWindow ide) {
        this.ide = ide;
    }

    private final Map<String, Path> dialogFiles = new HashMap<>();

    /** Opens the commands to give or place an item defined by an {@code assets/<ns>/items/<name>.json} file. */
    boolean hasDatapack() {
        try {
            return !ide.workspace.packs().isEmpty();
        } catch (IOException e) {
            return false;
        }
    }

    /** The place function of an item definition when a datapack already has one, else null. */
    Path placementFile(Path itemFile) {
        Path pack = ide.fileActions.packOf(itemFile);
        String id = pack == null ? null : PackWorkspace.resourceId(pack, itemFile);
        if (id == null) {
            return null;
        }
        String ns = id.substring(0, id.indexOf(':'));
        String name = id.substring(id.indexOf(':') + 1);
        try {
            for (Path datapack : ide.workspace.packs()) {
                Path file = datapack.resolve("data").resolve(ns).resolve(me.m0dii.modules.datapack.PlacementFunctions.relativePath(name, ""));
                if (Files.isRegularFile(file)) {
                    return file;
                }
            }
        } catch (IOException e) {
            // None found.
        }
        return null;
    }

    /** True when a datapack has every placement file for the item and none is out of date. */
    boolean placementComplete(Path itemFile) {
        Path pack = ide.fileActions.packOf(itemFile);
        String id = pack == null ? null : PackWorkspace.resourceId(pack, itemFile);
        if (id == null) {
            return false;
        }
        String ns = id.substring(0, id.indexOf(':'));
        String name = id.substring(id.indexOf(':') + 1);
        try {
            for (Path datapack : ide.workspace.packs()) {
                boolean all = true;
                for (String rel : me.m0dii.modules.datapack.PlacementFunctions.allPaths(name)) {
                    Path file = datapack.resolve("data").resolve(ns).resolve(rel);
                    if (!Files.isRegularFile(file) || (rel.endsWith(".json")
                            && me.m0dii.modules.datapack.PlacementFunctions.isOldAdvancement(Files.readString(file)))) {
                        all = false;
                        break;
                    }
                }
                if (all) {
                    return true;
                }
            }
        } catch (IOException e) {
            return false;
        }
        return false;
    }

    /** The function id to offer in Try in game: {@code ns:place/name} when it exists in a datapack. */
    private String placementOf(String itemId) {
        int colon = itemId.indexOf(':');
        String ns = itemId.substring(0, colon);
        String name = itemId.substring(colon + 1);
        try {
            for (Path datapack : ide.workspace.packs()) {
                if (Files.isRegularFile(datapack.resolve("data").resolve(ns).resolve(me.m0dii.modules.datapack.PlacementFunctions.relativePath(name, "")))) {
                    return me.m0dii.modules.datapack.PlacementFunctions.functionId(ns, name);
                }
            }
        } catch (IOException e) {
            // No placement function.
        }
        return null;
    }

    /** Opens the item's placement function, or writes one (and the datapack for it, if there is none) first. */
    void placementFunction(Path itemFile) {
        if (placementComplete(itemFile)) {
            ide.openFile(placementFile(itemFile));
            return;
        }
        Path pack = ide.fileActions.packOf(itemFile);
        String id = pack == null ? null : PackWorkspace.resourceId(pack, itemFile);
        if (id == null) {
            ide.error("Pick an item definition (a file in assets/<namespace>/items/) first.");
            return;
        }
        String ns = id.substring(0, id.indexOf(':'));
        String name = id.substring(id.indexOf(':') + 1);
        String definition;
        try {
            definition = ide.ws(itemFile).read(itemFile);
        } catch (IOException e) {
            ide.error(e.getMessage());
            return;
        }
        ide.status.setText("Looking at the model…");
        Thread worker = new Thread(() -> {
            String model = me.m0dii.modules.datapack.PlacementFunctions.modelOf(definition);
            var shape = model == null ? null
                    : me.m0dii.modules.datapack.PlacementFunctions.shapeOf(me.m0dii.modules.datapack.ModelPreview.normal(model), ide.assets::modelText);
            SwingUtilities.invokeLater(() -> {
                if (shape == null) {
                    ide.error("The item definition does not point at a model, so there is no shape to place.");
                    return;
                }
                writePlacement(ns, name, shape);
            });
        }, "m0-placement");
        worker.setDaemon(true);
        worker.start();
    }

    private void writePlacement(String ns, String name, me.m0dii.modules.datapack.PlacementFunctions.Shape shape) {
        try {
            List<Path> packs = ide.workspace.packs();
            Path target;
            if (packs.isEmpty()) {
                int[] format = ide.game.packFormat();
                target = ide.workspace.createPack(ns, ns, "Placement functions for " + ns, format[0], format[1]);
            } else if (packs.size() == 1) {
                target = packs.getFirst();
            } else {
                Object choice = JOptionPane.showInputDialog(ide.frame, "Which datapack should get the placement functions?", "Placement function",
                        JOptionPane.PLAIN_MESSAGE, null, packs.stream().map(p -> p.getFileName().toString()).toArray(), packs.getFirst().getFileName().toString());
                if (choice == null) {
                    ide.status.setText(" ");
                    return;
                }
                target = packs.stream().filter(p -> p.getFileName().toString().equals(choice)).findFirst().orElse(packs.getFirst());
            }
            Map<String, String> files = new java.util.LinkedHashMap<>();
            me.m0dii.modules.datapack.PlacementFunctions.files(ns, name, shape)
                    .forEach((path, text) -> files.put("data/" + ns + "/" + path, text));
            // An advancement from an earlier version is rejected by the game and would stop every reload: replace it.
            Path advancement = target.resolve("data").resolve(ns).resolve("advancement/place/" + name + ".json");
            if (Files.isRegularFile(advancement)
                    && me.m0dii.modules.datapack.PlacementFunctions.isOldAdvancement(Files.readString(advancement))) {
                Files.delete(advancement);
            }
            List<Path> changed = ide.workspace.apply(target, files);
            ide.refreshTrees();
            if (!changed.isEmpty()) {
                ide.openFile(changed.getFirst());
                ide.reveal(changed.getFirst());
            }
            ide.status.setText("Added placement functions for " + ns + ":" + name + " (" + shape.why() + "). Reload (F5), then use Try in game.");
        } catch (IOException e) {
            ide.error(e.getMessage());
        }
    }

    void tryInGame(Path file) {
        Path pack = file == null ? null : ide.fileActions.packOf(file);
        String id = pack == null ? null : PackWorkspace.resourceId(pack, file);
        if (id == null || !file.toString().replace('\\', '/').contains("/items/")) {
            ide.error("Pick an item definition (a file in assets/<namespace>/items/) first.");
            return;
        }
        // Looking the model up can ask the game, so it happens off the event thread.
        String folder = pack.getFileName().toString();
        String text;
        try {
            text = ide.ws(file).read(file);
        } catch (IOException e) {
            text = "{}";
        }
        String source = text;
        Thread worker = new Thread(() -> {
            boolean flat = false;
            try {
                com.google.gson.JsonObject json = com.google.gson.JsonParser.parseString(source).getAsJsonObject();
                if (json.has("model") && json.get("model").isJsonObject() && json.getAsJsonObject("model").has("model")) {
                    String model = json.getAsJsonObject("model").get("model").getAsString();
                    flat = me.m0dii.modules.datapack.ModelPreview.load(me.m0dii.modules.datapack.ModelPreview.normal(model), ide.assets::modelText).flat();
                }
            } catch (RuntimeException e) {
                // Unreadable: treat it as a block-like model.
            }
            boolean isFlat = flat;
            SwingUtilities.invokeLater(() -> new TryItDialog(ide.frame, ide.game, folder, id, isFlat, placementOf(id)).setVisible(true));
        }, "m0-try-it");
        worker.setDaemon(true);
        worker.start();
    }

    /** For the self test: splits the editor area with two files open, checks the panes, and folds them back. */
    public String checkSplit(Path first, Path second, java.util.function.Consumer<java.awt.image.BufferedImage> shot) {
        ide.openFile(first);
        ide.openFile(second);
        int tabs = ide.editors.getTabCount();
        if (!ide.editors.splitSelected(JSplitPane.HORIZONTAL_SPLIT)) {
            return "Could not split.";
        }
        if (ide.editors.paneCount() != 2 || ide.editors.getTabCount() != tabs) {
            return "Expected two panes with " + tabs + " tabs, got " + ide.editors.paneCount() + " and " + ide.editors.getTabCount();
        }
        ide.frame.getContentPane().validate();
        shot.accept(ide.snapshot());
        if (!ide.editors.moveSelectedToNext() || ide.editors.paneCount() != 1 || ide.editors.getTabCount() != tabs) {
            return "Moving the tab back did not fold the empty pane.";
        }
        // Dragging a tab onto the bottom edge splits the pane in two, one above the other.
        if (!ide.editors.dropSelectedOnEdge("BOTTOM") || ide.editors.paneCount() != 2 || ide.editors.getTabCount() != tabs) {
            return "Dropping a tab on an edge did not split the pane.";
        }
        if (!ide.editors.moveSelectedToNext() || ide.editors.paneCount() != 1) {
            return "The pane made by a drop did not fold away.";
        }
        return null;
    }

    /** Opens a font such as {@code my:icons} from the resource packs in the glyph editor. */
    void openFontFile(String id) {
        int colon = id.indexOf(':');
        String namespace = id.substring(0, colon);
        String path = id.substring(colon + 1);
        try {
            for (Path pack : ide.resources.packs()) {
                Path file = pack.resolve("assets").resolve(namespace).resolve("font").resolve(path + ".json");
                if (Files.isRegularFile(file)) {
                    ide.openFile(file);
                    ide.reveal(file);
                    return;
                }
            }
        } catch (IOException e) {
            ide.error(e.getMessage());
            return;
        }
        ide.error("The font " + id + " is not in your resource packs (it may be one of the game's).");
    }

    /** Every dialog in the datapacks being edited, by id such as {@code ns:menu}. */
    Map<String, Path> listDialogs() {
        Map<String, Path> found = new java.util.TreeMap<>();
        try {
            for (Path pack : ide.workspace.packs()) {
                Path data = pack.resolve("data");
                if (!Files.isDirectory(data)) {
                    continue;
                }
                try (Stream<Path> walk = Files.walk(data)) {
                    walk.filter(Files::isRegularFile).forEach(f -> {
                        String id = dialogIdOf(f);
                        if (id != null) {
                            found.put(id, f);
                        }
                    });
                }
            }
        } catch (IOException e) {
            // Whatever was found is offered.
        }
        return found;
    }

    /** Asks which dialog and which text (title or a button label) should get the glyph, and puts it in front of the words. */
    void glyphToDialog(String font, int code) {
        Map<String, Path> dialogs = listDialogs();
        if (dialogs.isEmpty()) {
            ide.error("There are no dialogs in your datapacks yet. Make one with New Content, then come back.");
            return;
        }
        Object picked = JOptionPane.showInputDialog(ide.frame, "Which dialog should get the glyph?", "Put glyph in a dialog",
                JOptionPane.PLAIN_MESSAGE, null, dialogs.keySet().toArray(), dialogs.keySet().iterator().next());
        if (picked == null) {
            return;
        }
        Path file = dialogs.get((String) picked);
        try {
            // Save an open copy first so the change is made to what is on screen.
            ide.saveAll();
            com.google.gson.JsonObject root = com.google.gson.JsonParser.parseString(ide.ws(file).read(file)).getAsJsonObject();
            List<String> names = new ArrayList<>();
            List<com.google.gson.JsonObject> owners = new ArrayList<>();
            List<String> keys = new ArrayList<>();
            names.add("Title");
            owners.add(root);
            keys.add("title");
            collectLabels(root, names, owners, keys);
            Object where = names.size() == 1 ? names.getFirst() : JOptionPane.showInputDialog(ide.frame, "Put it in which text?", "Put glyph in a dialog",
                    JOptionPane.PLAIN_MESSAGE, null, names.toArray(), names.getFirst());
            if (where == null) {
                return;
            }
            int at = names.indexOf(where);
            com.google.gson.JsonObject owner = owners.get(at);
            String key = keys.get(at);
            com.google.gson.JsonObject piece = new com.google.gson.JsonObject();
            piece.addProperty("text", new String(Character.toChars(code)));
            piece.addProperty("font", font);
            com.google.gson.JsonArray array = new com.google.gson.JsonArray();
            com.google.gson.JsonElement old = owner.get(key);
            if (old != null && old.isJsonArray() && !old.getAsJsonArray().isEmpty() && old.getAsJsonArray().get(0).isJsonPrimitive()
                    && old.getAsJsonArray().get(0).getAsString().isEmpty()) {
                // Already "[\"\", ...]": the glyph goes right after the empty first entry.
                array.add("");
                array.add(piece);
                array.add(" ");
                for (int i = 1; i < old.getAsJsonArray().size(); i++) {
                    array.add(old.getAsJsonArray().get(i));
                }
            } else {
                // The empty first entry keeps the glyph's font from spreading to the words; the space is outside the glyph font.
                array.add("");
                array.add(piece);
                if (old != null && !(old.isJsonPrimitive() && old.getAsString().isEmpty())) {
                    array.add(" ");
                    array.add(old);
                }
            }
            owner.add(key, array);
            String json = me.m0dii.modules.datapack.JsonTools.pretty(root);
            StringBuilder escaped = new StringBuilder();
            json.codePoints().forEach(c -> escaped.append(c >= 0xE000 && c <= 0xF8FF ? String.format("\\u%04X", c) : new String(Character.toChars(c))));
            ide.ws(file).write(file, escaped.toString());
            ide.checkExternalChanges();
            ide.openFile(file);
            ide.status.setText("Put the glyph in " + picked + " (" + where + "). Turn the resource pack on to see it in the game.");
        } catch (IOException | RuntimeException e) {
            ide.error("Could not change the dialog: " + e.getMessage());
        }
    }

    /** Finds the {@code label} texts of buttons anywhere in a dialog. */
    private static void collectLabels(com.google.gson.JsonElement element, List<String> names, List<com.google.gson.JsonObject> owners, List<String> keys) {
        if (element.isJsonArray()) {
            element.getAsJsonArray().forEach(e -> collectLabels(e, names, owners, keys));
        } else if (element.isJsonObject()) {
            com.google.gson.JsonObject object = element.getAsJsonObject();
            if (object.has("label")) {
                String text = me.m0dii.modules.datapack.DialogText.plain(object.get("label")).replaceAll("[\\uE000-\\uF8FF]", "").strip();
                names.add("Button: " + (text.isEmpty() ? "(no text)" : text) + (names.contains("Button: " + text) ? " #" + names.size() : ""));
                owners.add(object);
                keys.add("label");
            }
            object.entrySet().forEach(e -> {
                if (!e.getKey().equals("title") && !e.getKey().equals("label")) {
                    collectLabels(e.getValue(), names, owners, keys);
                }
            });
        }
    }

    /** Makes a font for dialog art (icons, a banner, negative space) in a resource pack; returns its id, or null. */
    String createDialogFont() {
        Path pack = ide.resourceTree.selected() != null ? ide.fileActions.packOf(ide.resourceTree.selected()) : null;
        try {
            if (pack == null) {
                List<Path> packs = ide.resources.packs();
                pack = packs.isEmpty() ? null : packs.getFirst();
            }
            if (pack == null) {
                ide.error("Make a resource pack first (New Pack on the Resource packs tab).");
                return null;
            }
            String namespace = IdeFileActions.namespaceOf(pack);
            var template = PackTemplates.resourceTemplates().stream().filter(t -> t.id().equals("icon_font")).findFirst().orElseThrow();
            ide.resources.apply(pack, template.files(namespace, "dialog_ui"));
            ide.refreshTrees();
            ide.status.setText("Made the font " + namespace + ":dialog_ui in " + pack.getFileName() + ". Turn that resource pack on to see it in the game.");
            return namespace + ":dialog_ui";
        } catch (IOException e) {
            ide.error(e.getMessage());
            return null;
        }
    }

    /** Rescans the datapacks for dialogs and redraws the map of which opens which. */
    void refreshDialogGraph(String focus) {
        Thread worker = new Thread(() -> {
            Map<String, String> dialogs = new java.util.LinkedHashMap<>();
            Map<String, Path> files = new HashMap<>();
            Map<String, List<String>> entries = new HashMap<>();
            try {
                for (Path pack : ide.workspace.packs()) {
                    Path data = pack.resolve("data");
                    if (!Files.isDirectory(data)) {
                        continue;
                    }
                    try (Stream<Path> walk = Files.walk(data)) {
                        for (Path file : walk.filter(f -> f.toString().endsWith(".json")).toList()) {
                            Path relative = data.relativize(file);
                            if (relative.getNameCount() > 2 && relative.getName(1).toString().equals("dialog")) {
                                String id = PackWorkspace.resourceId(pack, file);
                                if (id != null) {
                                    dialogs.put(id, ide.workspace.read(file));
                                    files.put(id, file);
                                }
                            } else if (relative.getNameCount() == 4 && relative.getName(0).toString().equals("minecraft")
                                    && relative.getName(1).toString().equals("tags") && relative.getName(2).toString().equals("dialog")) {
                                String name = relative.getName(3).toString().replace(".json", "");
                                String key = name.equals("pause_screen_additions") ? me.m0dii.modules.datapack.DialogGraph.PAUSE
                                        : name.equals("quick_actions") ? me.m0dii.modules.datapack.DialogGraph.QUICK : null;
                                if (key != null) {
                                    var json = com.google.gson.JsonParser.parseString(ide.workspace.read(file)).getAsJsonObject();
                                    if (json.has("values")) {
                                        json.getAsJsonArray("values").forEach(v -> {
                                            if (v.isJsonPrimitive()) {
                                                entries.computeIfAbsent(key, k -> new ArrayList<>()).add(v.getAsString());
                                            }
                                        });
                                    }
                                }
                            }
                        }
                    }
                }
            } catch (IOException | RuntimeException e) {
                // Whatever was read is still drawn.
            }
            var graph = me.m0dii.modules.datapack.DialogGraph.build(dialogs, entries);
            SwingUtilities.invokeLater(() -> {
                dialogFiles.clear();
                dialogFiles.putAll(files);
                EditorTab open = ide.current();
                String shown = focus != null ? focus : open == null ? null : dialogIdOf(open.file());
                ide.dialogGraph.show(graph, shown);
            });
        }, "m0-dialog-graph");
        worker.setDaemon(true);
        worker.start();
    }

    private static String dialogIdOf(Path file) {
        String path = file.toString().replace('\\', '/');
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("data/([^/]+)/dialog/(.+)\\.json$").matcher(path);
        return m.find() ? m.group(1) + ":" + m.group(2) : null;
    }

    void openDialog(String id) {
        Path file = dialogFiles.get(id);
        if (file != null) {
            ide.openFile(file);
        }
    }

    /** Shows the dialog map with a dialog marked. */
    void showDialogGraph(String focus) {
        ide.bottom.setSelectedComponent(ide.dialogGraph);
        refreshDialogGraph(focus);
    }

    /**
     * Adds a dialog to a vanilla dialog tag, such as the pause menu additions, in the pack the file belongs to, keeping
     * what the tag already lists. A tag name starting with "-" removes the dialog from that tag in every pack instead.
     */
    void addToTag(Path file, String tagName, String dialogId) {
        try {
            if (tagName.startsWith("-")) {
                removeFromTag(tagName.substring(1), dialogId);
                return;
            }
            Path pack = ide.fileActions.packOf(file);
            if (pack == null) {
                return;
            }
            String rel = "data/minecraft/tags/dialog/" + tagName + ".json";
            com.google.gson.JsonArray values = tagValues(ide.ws(file), pack.resolve(rel));
            boolean present = false;
            for (var v : values) {
                present |= v.isJsonPrimitive() && v.getAsString().equals(dialogId);
            }
            if (!present) {
                values.add(dialogId);
            }
            ide.ws(file).apply(pack, Map.of(rel, tagText(values)));
            ide.refreshTrees();
        } catch (IOException | RuntimeException e) {
            ide.error(String.valueOf(e.getMessage()));
        }
    }

    /** Lists what the tag holds in every pack, preselects {@code dialogId}, and removes what the user ticks. */
    private void removeFromTag(String tagName, String dialogId) throws IOException {
        String rel = "data/minecraft/tags/dialog/" + tagName + ".json";
        java.util.Set<String> entries = new java.util.TreeSet<>();
        for (Path pack : ide.workspace.packs()) {
            Path tagFile = pack.resolve(rel);
            if (java.nio.file.Files.isRegularFile(tagFile)) {
                tagValues(ide.workspace, tagFile).forEach(v -> {
                    if (v.isJsonPrimitive()) {
                        entries.add(v.getAsString());
                    }
                });
            }
        }
        String where = tagName.equals("pause_screen_additions") ? "the pause menu" : "the quick actions";
        if (entries.isEmpty()) {
            JOptionPane.showMessageDialog(ide.frame, "Nothing is on " + where + " in your data packs.", "Remove", JOptionPane.INFORMATION_MESSAGE);
            return;
        }
        JList<String> list = new JList<>(entries.toArray(String[]::new));
        list.setSelectionMode(ListSelectionModel.MULTIPLE_INTERVAL_SELECTION);
        if (entries.contains(dialogId)) {
            list.setSelectedValue(dialogId, true);
        }
        Object[] prompt = {"These dialogs are on " + where + ". Pick the ones to take off:", new JScrollPane(list)};
        if (JOptionPane.showConfirmDialog(ide.frame, prompt, "Remove from " + where, JOptionPane.OK_CANCEL_OPTION,
                JOptionPane.PLAIN_MESSAGE) != JOptionPane.OK_OPTION || list.getSelectedValuesList().isEmpty()) {
            return;
        }
        java.util.Set<String> drop = new java.util.HashSet<>(list.getSelectedValuesList());
        for (Path pack : ide.workspace.packs()) {
            Path tagFile = pack.resolve(rel);
            if (!java.nio.file.Files.isRegularFile(tagFile)) {
                continue;
            }
            com.google.gson.JsonArray values = tagValues(ide.workspace, tagFile);
            com.google.gson.JsonArray kept = new com.google.gson.JsonArray();
            for (var v : values) {
                if (!(v.isJsonPrimitive() && drop.contains(v.getAsString()))) {
                    kept.add(v);
                }
            }
            if (kept.size() != values.size()) {
                ide.workspace.apply(pack, Map.of(rel, tagText(kept)));
            }
        }
        ide.refreshTrees();
        ide.status.setText("Removed " + String.join(", ", drop) + " from " + where + ". Dialogs load when a world opens, so leave and rejoin the world.");
    }

    private static com.google.gson.JsonArray tagValues(PackWorkspace workspace, Path tagFile) throws IOException {
        if (!java.nio.file.Files.isRegularFile(tagFile)) {
            return new com.google.gson.JsonArray();
        }
        var json = com.google.gson.JsonParser.parseString(workspace.read(tagFile)).getAsJsonObject();
        return json.has("values") && json.get("values").isJsonArray() ? json.getAsJsonArray("values") : new com.google.gson.JsonArray();
    }

    private static String tagText(com.google.gson.JsonArray values) {
        com.google.gson.JsonObject root = new com.google.gson.JsonObject();
        root.add("values", values);
        return new com.google.gson.GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create().toJson(root) + "\n";
    }
}
