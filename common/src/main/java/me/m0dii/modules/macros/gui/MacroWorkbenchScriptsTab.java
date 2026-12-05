package me.m0dii.modules.macros.gui;

import com.mojang.blaze3d.platform.InputConstants;
import me.m0dii.gui.local.UiBoundTextField;
import me.m0dii.gui.local.UiKeyCaptureButton;
import me.m0dii.gui.local.UiSelectionList;
import me.m0dii.gui.theme.Theme;
import me.m0dii.gui.theme.ThemeDraw;
import me.m0dii.gui.theme.ThemedWidgets;
import me.m0dii.modules.automation.AutomationActionType;
import me.m0dii.modules.automation.AutomationModule;
import me.m0dii.modules.automation.AutomationRule;
import me.m0dii.modules.scripting.*;
import me.m0dii.modules.scripting.gui.ScriptEditorScreen;
import me.m0dii.modules.scripting.ide.ScriptInfo;
import me.m0dii.modules.scripting.ide.ScriptNames;
import me.m0dii.modules.scripting.ide.ScriptSyntax;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

import java.io.IOException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import me.m0dii.modules.scripting.ScriptEnvironment;

/**
 * Workbench "Scripts" tab: every script in {@code config/m0-dev-tools/scripts} with a preview, run/stop, a key
 * binding, the automation rules that use it and the script console. "Edit" opens the full script editor, which
 * comes back here when closed.
 */
final class MacroWorkbenchScriptsTab {
    private static final int ROW_GAP = Theme.GAP_S;
    private static final int CONSOLE_LINES = 7;
    private static final int INFO_H = 24;
    private static final int RUN_W = 54;
    private static final int EDIT_W = 50;
    private static final int STOP_W = 60;
    private static final int DELETE_W = 58;
    private static final int MIN_KEY_W = 70;
    private static final int MAX_KEY_W = 140;
    private static final int ONE_ROW_BUTTONS_W = RUN_W + EDIT_W + STOP_W + MIN_KEY_W + DELETE_W + Theme.GAP_S * 4;
    private static final String[] NEW_EXTENSIONS = {ScriptTypes.KOTLIN_EXT, ScriptTypes.GROOVY_EXT, ScriptTypes.JAVASCRIPT_EXT};
    private static final String[] NEW_LABELS = {"Kotlin", "Groovy", "JS"};

    /** Remembered across workbench re-inits (resizes, coming back from the editor). */
    private static String selectedName;
    /** A folder row is selected instead of a script (selectedName is null then). */
    private static String selectedFolder;
    /** Folders opened in the tree; remembered like the selection. */
    private static final java.util.Set<String> EXPANDED = new java.util.HashSet<>();
    /** The row that was clicked, so a script shown under Pinned and in the tree keeps the highlight where it was clicked. */
    private static int selectedRow = -1;
    private static String filter = "";
    /** Starts on Groovy when the Kotlin add-on is missing. */
    private static int newLanguage = me.m0dii.modules.scripting.KotlinAddon.isInstalled() ? 0 : 1;

    /** One row of the tree: a folder or a script at some depth. */
    private record Node(String path, boolean folder, int depth, boolean flat, boolean header) {
        Node(String path, boolean folder, int depth, boolean flat) {
            this(path, folder, depth, flat, false);
        }

        String label() {
            if (flat || header) {
                return path;
            }
            int slash = path.lastIndexOf('/');
            return slash < 0 ? path : path.substring(slash + 1);
        }
    }

    private record Layout(int listX, int listY, int listW, int listH, int newY, int pathY, int actionsY,
                          int cardX, int cardY, int cardW, int cardH, int pad,
                          int buttonsY, boolean stacked, int infoY, int consoleY, int consoleLines) {
    }

    private final MacroWorkbenchScreen owner;
    private final List<AbstractWidget> widgets;
    private final UiSelectionList list = new UiSelectionList(0, 0, 1, 1);
    private final List<Node> nodes = new ArrayList<>();
    private UiBoundTextField pathField;
    private Button pinButton;

    private UiBoundTextField searchField;
    private Button newButton;
    private Button languageButton;
    private Button runButton;
    private Button editButton;
    private Button stopButton;
    private Button deleteButton;
    private UiKeyCaptureButton keyButton;

    private String cachedName;
    private String cachedText = "";
    private ScriptInfo cachedInfo = ScriptInfo.of("", "");
    private long cachedModified;
    private String rowsSignature = "";
    private long deleteArmedAt;
    private long lastClickAt;
    private int lastClickIndex = -1;
    private String status = "";

    MacroWorkbenchScriptsTab(MacroWorkbenchScreen owner, List<AbstractWidget> widgets) {
        this.owner = owner;
        this.widgets = widgets;
    }

    // ---- hosted editor ------------------------------------------------------------------------------------
    // The editor fills the content area (the script list is hidden) while the Canvas sidebar stays. It outlives a
    // resize, so it is kept here rather than in the per-init controller.

    private static ScriptEditorScreen editor;
    private static boolean editing;
    /** A script to open in the editor the next time the tab is built (set by {@link MacroWorkbenchScreen#openScriptEditor}). */
    static String pendingOpen;
    static boolean pendingEditor;

    /** The editor while it is showing, so the screen can forward input to it. */
    ScriptEditorScreen activeEditor() {
        return editing ? editor : null;
    }

    private void embedEditor() {
        if (editor == null) {
            editor = new ScriptEditorScreen();
        }
        editor.embed(this.owner, this.owner.contentLeft(), this.owner.contentTop(),
                this.owner.contentRight() - this.owner.contentLeft(), this.owner.contentBottom() - this.owner.contentTop(),
                this::exitEditor);
    }

    private void startEditing(String name) {
        editing = true;
        embedEditor();
        editor.openScript(name);
    }

    private void exitEditor() {
        editing = false;
        reload();
    }

    private <T extends AbstractWidget> T register(T widget) {
        this.widgets.add(widget);
        this.owner.addRenderableWidget(widget);
        return widget;
    }

    private Layout layout() {
        int left = this.owner.contentLeft();
        int top = this.owner.contentTop();
        int right = this.owner.contentRight();
        int bottom = this.owner.contentBottom();
        int listW = Math.clamp(Math.round(this.owner.contentWidth() * 0.32f), 120, 220);
        int listY = top + Theme.CONTROL_H + ROW_GAP;
        int newY = bottom - Theme.CONTROL_H;
        int cardX = left + listW + Theme.GAP_L;
        int cardW = right - cardX;
        int pad = Theme.GAP_M;
        int buttonsY = top + pad + 34;
        boolean stacked = cardW - pad * 2 < ONE_ROW_BUTTONS_W;
        int buttonsH = stacked ? Theme.CONTROL_H * 2 + Theme.GAP_S : Theme.CONTROL_H;
        int infoY = buttonsY + buttonsH + Theme.GAP_M;
        // On short screens the console gives up lines so that the two info lines above it still fit.
        int consoleRoom = bottom - pad - 14 - (infoY + INFO_H + Theme.GAP_S);
        int consoleLines = Math.clamp(consoleRoom / 10, 1, CONSOLE_LINES);
        int consoleY = bottom - pad - 14 - consoleLines * 10;
        int actionsY = newY - ROW_GAP - Theme.CONTROL_H;
        int pathY = actionsY - ROW_GAP - Theme.CONTROL_H;
        return new Layout(left, listY, listW, pathY - ROW_GAP - listY, newY, pathY, actionsY,
                cardX, top, cardW, bottom - top, pad, buttonsY, stacked, infoY, consoleY, consoleLines);
    }

    void initWidgets() {
        if (pendingEditor) {
            pendingEditor = false;
            editing = true;
            embedEditor();
            editor.openScript(pendingOpen);
            pendingOpen = null;
        } else if (editing) {
            embedEditor();
        }
        Layout l = layout();
        Font font = this.owner.workbenchTextRenderer();
        this.searchField = new UiBoundTextField(font, l.listX(), this.owner.contentTop(), l.listW(), Theme.CONTROL_H, "Search scripts")
                .setMaxLength(64)
                .setSaveConsumer(value -> {
                    filter = value == null ? "" : value;
                    reload();
                });
        this.searchField.setText(filter);
        register(this.searchField.widget());

        int newW = l.listW() - 52 - ROW_GAP;
        String newLabel = font.width("+ New script") + 8 <= newW ? "+ New script" : "+ New";
        this.newButton = register(ThemedWidgets.primary(Button.builder(Component.literal(newLabel), b -> createScript())
                .bounds(l.listX(), l.newY(), newW, Theme.CONTROL_H).build()));
        this.languageButton = register(Button.builder(Component.literal(NEW_LABELS[newLanguage]), b -> {
                    newLanguage = (newLanguage + 1) % NEW_LABELS.length;
                    b.setMessage(Component.literal(NEW_LABELS[newLanguage]));
                })
                .bounds(l.listX() + newW + ROW_GAP, l.newY(), 52, Theme.CONTROL_H).build());

        this.pathField = new UiBoundTextField(font, l.listX(), l.pathY(), l.listW(), Theme.CONTROL_H, "Move or rename to (folder/name.js)")
                .setMaxLength(120);
        register(this.pathField.widget());
        int third = (l.listW() - ROW_GAP * 2) / 3;
        boolean roomy = font.width("Move / Rename") + 12 <= third;
        register(Button.builder(Component.literal(roomy ? "Move / Rename" : "Move"), b -> moveSelected())
                .bounds(l.listX(), l.actionsY(), third, Theme.CONTROL_H).build());
        register(Button.builder(Component.literal("+ Folder"), b -> createFolder())
                .bounds(l.listX() + third + ROW_GAP, l.actionsY(), third, Theme.CONTROL_H).build());
        this.pinButton = register(Button.builder(Component.literal("★ Pin"), b -> togglePin())
                .bounds(l.listX() + (third + ROW_GAP) * 2, l.actionsY(), l.listW() - (third + ROW_GAP) * 2, Theme.CONTROL_H).build());

        // One row when the card is wide enough; otherwise Run, Edit and Stop share a row above Key and Delete.
        int x = l.cardX() + l.pad();
        int y = l.buttonsY();
        int innerW = l.cardW() - l.pad() * 2;
        int runW = l.stacked() ? (innerW - Theme.GAP_S * 2) / 3 : RUN_W;
        int editW = l.stacked() ? runW : EDIT_W;
        int stopW = l.stacked() ? innerW - runW - editW - Theme.GAP_S * 2 : STOP_W;
        int editX = x + runW + Theme.GAP_S;
        int stopX = editX + editW + Theme.GAP_S;
        int keyX = l.stacked() ? x : stopX + stopW + Theme.GAP_S;
        int keyY = l.stacked() ? y + Theme.CONTROL_H + Theme.GAP_S : y;
        int keySpace = x + innerW - DELETE_W - Theme.GAP_S - keyX;
        int keyW = l.stacked() ? keySpace : Math.min(keySpace, MAX_KEY_W);
        this.runButton = register(ThemedWidgets.primary(Button.builder(Component.literal("▶ Run"), b -> runSelected())
                .bounds(x, y, runW, Theme.CONTROL_H).build()));
        this.editButton = register(Button.builder(Component.literal("Edit…"), b -> openEditor(selectedName))
                .bounds(editX, y, editW, Theme.CONTROL_H).build());
        this.stopButton = register(Button.builder(Component.literal(stopW < 48 ? "Stop" : "Stop all"), b -> {
                    int stopped = ScriptRunner.cancelAll();
                    this.status = stopped == 0 ? "Nothing is running." : "Stopped " + stopped + " script(s).";
                })
                .bounds(stopX, y, stopW, Theme.CONTROL_H).build());
        this.keyButton = new UiKeyCaptureButton("Key", -1, keyX, keyY, keyW, Theme.CONTROL_H)
                .setLabelFormatter(code -> code < 0 ? "None" : MacroWorkbenchCanvasUtils.keyLabel(code))
                .setSaveConsumer(code -> {
                    if (selectedName == null) {
                        return;
                    }
                    if (code < 0) {
                        InGameScriptingKeybinds.clearKeybind(selectedName);
                        this.status = "Removed the key for " + selectedName + ".";
                    } else {
                        InGameScriptingKeybinds.registerKeybind(selectedName, code);
                        this.status = selectedName + " now runs on " + MacroWorkbenchCanvasUtils.keyLabel(code) + " (in game, no screen open).";
                    }
                });
        register(this.keyButton.widget());
        this.deleteButton = register(ThemedWidgets.danger(Button.builder(Component.literal("Delete"), b -> deleteSelected())
                .bounds(x + innerW - DELETE_W, keyY, DELETE_W, Theme.CONTROL_H).build()));

        this.list.setEmptyText("No scripts yet. + New script makes one.");
        reload();
    }

    /** Re-reads the scripts folder (on tab open, after edits, when the filter changes). */
    void reload() {
        this.nodes.clear();
        String q = filter.toLowerCase(Locale.ROOT).trim();
        List<String> scripts = ScriptStorage.listScripts();
        if (!q.isEmpty()) {
            for (String name : scripts) {
                if (name.toLowerCase(Locale.ROOT).contains(q)) {
                    this.nodes.add(new Node(name, false, 0, true));
                }
            }
        } else {
            List<String> pinned = ScriptPins.list();
            List<String> recent = new ArrayList<>();
            for (String name : ScriptEditorScreen.recentScripts()) {
                if (!pinned.contains(name) && recent.size() < 5) {
                    recent.add(name);
                }
            }
            if (!pinned.isEmpty()) {
                this.nodes.add(new Node("Pinned", false, 0, false, true));
                pinned.forEach(p -> this.nodes.add(new Node(p, false, 0, true)));
            }
            if (!recent.isEmpty()) {
                this.nodes.add(new Node("Recent", false, 0, false, true));
                recent.forEach(p -> this.nodes.add(new Node(p, false, 0, true)));
            }
            if (!pinned.isEmpty() || !recent.isEmpty()) {
                this.nodes.add(new Node("All scripts", false, 0, false, true));
            }
            java.util.Set<String> folders = new java.util.TreeSet<>(String.CASE_INSENSITIVE_ORDER);
            folders.addAll(ScriptStorage.listFolders());
            addChildren("", 0, folders, scripts);
        }
        this.rowsSignature = "";
        refreshRows();
        int index = selectionIndex();
        if (index < 0 && !this.nodes.isEmpty()) {
            index = 0;
        }
        this.list.setSelectedIndex(index);
        select(index);
        this.cachedName = null;
    }

    private static String parentOf(String path) {
        int slash = path.lastIndexOf('/');
        return slash < 0 ? "" : path.substring(0, slash);
    }

    /** Folders first, then scripts, like an IDE's file tree; a folder's contents show only while it is open. */
    private void addChildren(String dir, int depth, java.util.Set<String> folders, List<String> scripts) {
        for (String folder : folders) {
            if (parentOf(folder).equals(dir)) {
                this.nodes.add(new Node(folder, true, depth, false));
                if (EXPANDED.contains(folder)) {
                    addChildren(folder, depth + 1, folders, scripts);
                }
            }
        }
        for (String script : scripts) {
            if (parentOf(script).equals(dir)) {
                this.nodes.add(new Node(script, false, depth, false));
            }
        }
    }

    private int selectionIndex() {
        if (selectedRow >= 0 && selectedRow < this.nodes.size() && matchesSelection(this.nodes.get(selectedRow))) {
            return selectedRow;
        }
        for (int i = 0; i < this.nodes.size(); i++) {
            if (matchesSelection(this.nodes.get(i))) {
                return i;
            }
        }
        return -1;
    }

    private static boolean matchesSelection(Node node) {
        if (node.header()) {
            return false;
        }
        return node.folder() ? node.path().equals(selectedFolder) : node.path().equals(selectedName);
    }

    private void refreshRows() {
        List<String> running = new ArrayList<>();
        for (ScriptJob job : ScriptRunner.activeJobs()) {
            running.add(job.name());
        }
        String signature = this.nodes + "|" + running + "|" + EXPANDED;
        if (signature.equals(this.rowsSignature)) {
            return;
        }
        this.rowsSignature = signature;
        List<String> rows = new ArrayList<>();
        for (Node node : this.nodes) {
            String indent = "  ".repeat(node.depth());
            if (node.header()) {
                rows.add(node.path());
                continue;
            }
            if (node.folder()) {
                rows.add(indent + (EXPANDED.contains(node.path()) ? "▾ " : "▸ ") + node.label() + "/");
                continue;
            }
            String key = keyLabelFor(node.path());
            rows.add(indent + (node.flat() ? "" : "  ") + (running.contains(node.path()) ? "● " : "") + node.label()
                    + (key.isEmpty() ? "" : "  [" + key + "]") + (running.contains(node.path()) ? "      " : ""));
        }
        int selected = this.list.selectedIndex();
        java.util.Set<Integer> headers = new java.util.HashSet<>();
        for (int i = 0; i < this.nodes.size(); i++) {
            if (this.nodes.get(i).header()) {
                headers.add(i);
            }
        }
        this.list.setHeaderRows(headers);
        this.list.setRows(rows);
        this.list.setSelectedIndex(selected);
    }

    private static String keyLabelFor(String name) {
        Integer key = InGameScriptingKeybinds.getKeybindKey(name);
        return key == null || key < 0 ? "" : MacroWorkbenchCanvasUtils.keyLabel(key);
    }

    private void select(int index) {
        Node node = index >= 0 && index < this.nodes.size() ? this.nodes.get(index) : null;
        if (node != null && node.header()) {
            node = null;
        }
        selectedRow = node == null ? -1 : index;
        selectedName = node != null && !node.folder() ? node.path() : null;
        selectedFolder = node != null && node.folder() ? node.path() : null;
        if (this.pathField != null && node != null) {
            this.pathField.setText(node.path());
        }
        Integer key = selectedName == null ? null : InGameScriptingKeybinds.getKeybindKey(selectedName);
        if (this.keyButton != null) {
            this.keyButton.cancelCapture();
            this.keyButton.setValue(key == null ? -1 : key);
        }
        this.deleteArmedAt = 0;
        if (this.deleteButton != null) {
            this.deleteButton.setMessage(Component.literal("Delete"));
        }
        boolean has = selectedName != null;
        for (Button button : new Button[]{this.runButton, this.editButton}) {
            if (button != null) {
                button.active = has && button.visible;
            }
        }
        if (this.deleteButton != null) {
            this.deleteButton.active = (has || selectedFolder != null) && this.deleteButton.visible;
        }
        if (this.pinButton != null) {
            this.pinButton.active = has && this.pinButton.visible;
            this.pinButton.setMessage(Component.literal(has && ScriptPins.isPinned(selectedName) ? "☆ Unpin" : "★ Pin"));
        }
        if (this.keyButton != null) {
            this.keyButton.widget().active = has && this.keyButton.widget().visible;
        }
    }

    private void loadSelectedText() {
        if (selectedName == null) {
            this.cachedName = null;
            this.cachedText = "";
            this.cachedInfo = ScriptInfo.of("", "");
            return;
        }
        long modified = ScriptStorage.lastModified(selectedName);
        if (selectedName.equals(this.cachedName) && modified == this.cachedModified) {
            return;
        }
        try {
            this.cachedText = ScriptStorage.readScript(selectedName);
        } catch (IOException e) {
            this.cachedText = "";
        }
        this.cachedName = selectedName;
        this.cachedModified = modified;
        this.cachedInfo = ScriptInfo.of(selectedName, this.cachedText);
    }

    // ---- actions -----------------------------------------------------------------------------------------

    private void createScript() {
        String base = "new_script";
        String ext = NEW_EXTENSIONS[newLanguage];
        String dir = selectedFolder != null ? selectedFolder : selectedName != null ? parentOf(selectedName) : "";
        String prefix = dir.isEmpty() ? "" : dir + "/";
        String name = prefix + base + ext;
        int i = 1;
        while (ScriptStorage.exists(name)) {
            name = prefix + base + "_" + i++ + ext;
        }
        try {
            ScriptStorage.writeScript(name, ScriptNames.newScriptTemplate(name));
        } catch (IOException e) {
            this.status = "Could not create the script: " + e.getMessage();
            return;
        }
        selectedName = name;
        selectedFolder = null;
        filter = "";
        openParents(name);
        openEditor(name);
    }

    private void openEditor(String name) {
        startEditing(name);
    }

    private void runSelected() {
        String name = selectedName;
        if (name == null) {
            return;
        }
        String source;
        try {
            source = ScriptStorage.readScript(name);
        } catch (IOException e) {
            this.status = "Could not read " + name + ": " + e.getMessage();
            return;
        }
        ScriptEditorScreen.touchRecent(name);
        boolean async = ScriptDirectives.isAsync(source);
        ScriptConsole.add(ScriptConsole.Level.INFO, "▶ " + name + (async ? " (async)" : ""));
        this.status = async ? "Running " + name + " in the background…" : "Running " + name + "…";
        ScriptRunner.run(name, ScriptTypes.managerFor(name), source, ScriptEnvironment.defaultContext(), async, outcome -> {
            if (outcome.success()) {
                ScriptConsole.add(ScriptConsole.Level.RESULT, "✔ " + name + " → " + outcome.displayText());
                this.status = "✔ " + name + " finished.";
            } else {
                this.status = "✘ " + name + ": " + outcome.error();
            }
        });
    }

    private void openParents(String path) {
        for (String dir = parentOf(path); !dir.isEmpty(); dir = parentOf(dir)) {
            EXPANDED.add(dir);
        }
    }

    /** Renames or moves the selected script or folder to the path typed in the field. */
    private void moveSelected() {
        String target = this.pathField.getText().strip().replace('\\', '/');
        String source = selectedFolder != null ? selectedFolder : selectedName;
        if (source == null || target.isEmpty() || target.equals(source)) {
            return;
        }
        try {
            if (selectedFolder != null) {
                if (!ScriptStorage.isValidPath(target) || !ScriptStorage.renameFolder(source, target)) {
                    this.status = "Could not move the folder there (name taken, or inside itself).";
                    return;
                }
                ScriptEditorScreen.onScriptMoved(source + "/", target + "/");
                selectedFolder = target;
                EXPANDED.remove(source);
                EXPANDED.add(target);
                openParents(target);
                this.status = "Moved " + source + " to " + target + ".";
            } else {
                String name = target;
                boolean intoFolder = target.endsWith("/") || (!ScriptTypes.isScriptFile(target) && ScriptStorage.listFolders().contains(target));
                if (intoFolder) {
                    String folder = target.endsWith("/") ? target.substring(0, target.length() - 1) : target;
                    name = folder + "/" + source.substring(source.lastIndexOf('/') + 1);
                } else if (!ScriptTypes.isScriptFile(target)) {
                    name = target + source.substring(source.lastIndexOf('.'));
                }
                if (!ScriptStorage.isValidPath(name) || !ScriptStorage.renameScript(source, name)) {
                    this.status = "Could not move it there (name taken or invalid).";
                    return;
                }
                ScriptEditorScreen.onScriptMoved(source, name);
                selectedName = name;
                openParents(name);
                this.status = "Moved " + source + " to " + name + ". Keys and automation rules follow.";
            }
        } catch (IOException e) {
            this.status = "Move failed: " + e.getMessage();
            return;
        }
        reload();
    }

    private void togglePin() {
        if (selectedName == null) {
            return;
        }
        boolean pinned = ScriptPins.toggle(selectedName);
        this.status = pinned ? "Pinned " + selectedName + " to the top of the list." : "Unpinned " + selectedName + ".";
        reload();
    }

    private void createFolder() {
        String text = this.pathField.getText().strip().replace('\\', '/');
        String dir = selectedFolder != null ? selectedFolder : selectedName != null ? parentOf(selectedName) : "";
        String name = text;
        if (name.isEmpty() || name.equals(selectedFolder) || name.equals(selectedName)) {
            name = (dir.isEmpty() ? "" : dir + "/") + "new_folder";
        }
        try {
            if (!ScriptStorage.isValidPath(name) || ScriptTypes.isScriptFile(name) || !ScriptStorage.createFolder(name)) {
                this.status = "Could not create the folder (invalid name, or it already exists).";
                return;
            }
        } catch (IOException e) {
            this.status = "Could not create the folder: " + e.getMessage();
            return;
        }
        selectedFolder = name;
        selectedName = null;
        EXPANDED.add(name);
        openParents(name);
        this.status = "Created " + name + "/. Type a new path and press Move / Rename to rename it.";
        reload();
    }

    private void deleteSelected() {
        if (selectedName == null && selectedFolder == null) {
            return;
        }
        String label = selectedName != null ? selectedName : selectedFolder + "/";
        long now = System.currentTimeMillis();
        if (now - this.deleteArmedAt > 3000) {
            this.deleteArmedAt = now;
            this.deleteButton.setMessage(Component.literal("Sure?"));
            this.status = "Click Delete again to delete " + label + ".";
            return;
        }
        if (selectedName == null) {
            try {
                if (ScriptStorage.deleteFolder(selectedFolder)) {
                    this.status = "Deleted " + label + ".";
                    EXPANDED.remove(selectedFolder);
                    selectedFolder = null;
                } else {
                    this.status = "The folder is not empty. Move or delete what is in it first.";
                }
            } catch (IOException e) {
                this.status = "Delete failed: " + e.getMessage();
            }
            this.deleteArmedAt = 0;
            this.deleteButton.setMessage(Component.literal("Delete"));
            reload();
            return;
        }
        String name = selectedName;
        try {
            ScriptStorage.deleteScript(name);
            InGameScriptingKeybinds.clearKeybind(name);
            ScriptPins.remove(name);
            this.status = "Deleted " + name + ".";
        } catch (IOException e) {
            this.status = "Delete failed: " + e.getMessage();
        }
        selectedName = null;
        reload();
    }

    // ---- input -------------------------------------------------------------------------------------------

    boolean handleMouseClick(double mouseX, double mouseY, int button) {
        if (button != InputConstants.MOUSE_BUTTON_LEFT) {
            return false;
        }
        int badge = stopBadgeAt(mouseX, mouseY);
        if (badge >= 0) {
            int stopped = ScriptRunner.cancel(this.nodes.get(badge).path());
            this.status = stopped == 0 ? "That script is not running." : "Stopped " + this.nodes.get(badge).path() + ".";
            this.rowsSignature = "";
            return true;
        }
        if (!this.list.handleMouseClick(mouseX, mouseY)) {
            return false;
        }
        if (this.list.lastClickWasScrollbar()) {
            return true;
        }
        int index = this.list.selectedIndex();
        int pressed = this.list.rowIndexAt(mouseX, mouseY);
        if (pressed >= 0 && pressed < this.nodes.size() && this.nodes.get(pressed).header()) {
            return true;
        }
        index = pressed >= 0 ? pressed : index;
        this.list.setSelectedIndex(index);
        dragSource = pressed >= 0 && pressed < this.nodes.size() && !this.nodes.get(pressed).header() ? pressed : -1;
        dragging = false;
        dragStartX = mouseX;
        dragStartY = mouseY;
        long now = System.currentTimeMillis();
        boolean doubleClick = index == this.lastClickIndex && now - this.lastClickAt < 350;
        this.lastClickAt = now;
        this.lastClickIndex = index;
        select(index);
        // A folder opens or closes when the button comes back up without a drag.
        pendingToggle = selectedFolder != null && !doubleClick;
        if (doubleClick && selectedName != null) {
            openEditor(selectedName);
        }
        return true;
    }

    // ---- drag and drop -----------------------------------------------------------------------------------

    /** Stop badges on running rows, and the drag ghost with its drop target. */
    private void renderListOverlays(GuiGraphicsExtractor context, Font font, int mouseX, int mouseY) {
        for (int i = 0; i < this.nodes.size(); i++) {
            Node node = this.nodes.get(i);
            if (node.folder() || node.header() || !isRunning(node.path())) {
                continue;
            }
            int top = this.list.rowTopY(i);
            if (top < 0) {
                continue;
            }
            boolean hot = stopBadgeAt(mouseX, mouseY) == i;
            int x = this.list.rightEdge() - 26;
            context.fill(x, top + 1, x + 14, top + this.list.rowHeight() - 2, hot ? 0xFFB04040 : 0xFF703030);
            context.text(font, "■", x + 3, top + (this.list.rowHeight() - 8) / 2 - 1, Theme.TEXT, false);
        }
        if (dragging && dragSource >= 0 && dragSource < this.nodes.size()) {
            int row = this.list.rowIndexAt(mouseX, mouseY);
            if (row >= 0 && row < this.nodes.size() && this.nodes.get(row).folder()) {
                int top = this.list.rowTopY(row);
                if (top >= 0) {
                    context.fill(this.owner.contentLeft(), top, this.list.rightEdge() - 4, top + this.list.rowHeight() - 1, 0x504F8CFF);
                }
            }
            String ghost = "⇢ " + this.nodes.get(dragSource).label();
            int w = font.width(ghost) + 8;
            context.fill(mouseX + 8, mouseY - 2, mouseX + 8 + w, mouseY + 11, 0xE0202838);
            context.text(font, ghost, mouseX + 12, mouseY + 1, Theme.TEXT, false);
        }
    }

    private int dragSource = -1;
    private boolean dragging;
    private boolean pendingToggle;
    private double dragStartX;
    private double dragStartY;

    /** The index of the running script whose stop badge is under the point, or -1. */
    private int stopBadgeAt(double mouseX, double mouseY) {
        if (mouseX < this.list.rightEdge() - 26 || mouseX >= this.list.rightEdge() - 10) {
            return -1;
        }
        int row = this.list.rowIndexAt(mouseX, mouseY);
        if (row < 0 || row >= this.nodes.size() || this.nodes.get(row).folder() || this.nodes.get(row).header()) {
            return -1;
        }
        return isRunning(this.nodes.get(row).path()) ? row : -1;
    }

    private static boolean isRunning(String name) {
        for (ScriptJob job : ScriptRunner.activeJobs()) {
            if (name.equals(job.name())) {
                return true;
            }
        }
        return false;
    }

    boolean handleMouseDragged(double mouseX, double mouseY) {
        if (dragSource < 0) {
            return false;
        }
        if (!dragging && Math.abs(mouseX - dragStartX) + Math.abs(mouseY - dragStartY) > 5) {
            dragging = true;
            pendingToggle = false;
        }
        return dragging;
    }

    boolean handleMouseReleased(double mouseX, double mouseY) {
        boolean wasDragging = dragging;
        int source = dragSource;
        dragSource = -1;
        dragging = false;
        if (pendingToggle) {
            pendingToggle = false;
            if (selectedFolder != null && !EXPANDED.remove(selectedFolder)) {
                EXPANDED.add(selectedFolder);
            }
            reload();
            return true;
        }
        if (!wasDragging || source < 0 || source >= this.nodes.size()) {
            return false;
        }
        if (!this.list.containsPoint(mouseX, mouseY)) {
            return true;
        }
        int row = this.list.rowIndexAt(mouseX, mouseY);
        String destination = "";
        if (row >= 0) {
            Node target = this.nodes.get(row);
            if (target.header()) {
                return true;
            }
            destination = target.folder() ? target.path() : parentOf(target.path());
        }
        moveInto(this.nodes.get(source), destination);
        return true;
    }

    /** Moves the dragged script or folder into {@code destination} ("" is the scripts folder itself). */
    private void moveInto(Node node, String destination) {
        String name = node.path().substring(node.path().lastIndexOf('/') + 1);
        String target = destination.isEmpty() ? name : destination + "/" + name;
        if (target.equals(node.path())) {
            return;
        }
        try {
            if (node.folder()) {
                if ((destination + "/").startsWith(node.path() + "/")) {
                    this.status = "A folder can't go inside itself.";
                    return;
                }
                if (!ScriptStorage.renameFolder(node.path(), target)) {
                    this.status = "Could not move the folder (a folder with that name is already there).";
                    return;
                }
                ScriptEditorScreen.onScriptMoved(node.path() + "/", target + "/");
                EXPANDED.remove(node.path());
                EXPANDED.add(target);
                selectedFolder = target;
                selectedName = null;
            } else {
                if (!ScriptStorage.renameScript(node.path(), target)) {
                    this.status = "Could not move it (a script with that name is already there).";
                    return;
                }
                ScriptEditorScreen.onScriptMoved(node.path(), target);
                selectedName = target;
                selectedFolder = null;
            }
            if (!destination.isEmpty()) {
                EXPANDED.add(destination);
                openParents(destination + "/x");
            }
            this.status = "Moved " + node.path() + " to " + (destination.isEmpty() ? "the scripts folder" : destination + "/") + ".";
        } catch (IOException e) {
            this.status = "Move failed: " + e.getMessage();
        }
        selectedRow = -1;
        reload();
    }

    boolean handleMouseScroll(double mouseX, double mouseY, double verticalAmount) {
        return this.list.handleMouseScroll(mouseX, mouseY, verticalAmount);
    }

    boolean handleKeyPressed(int keyCode) {
        if (this.keyButton != null && this.keyButton.handleKeyPressed(keyCode)) {
            return true;
        }
        if ((this.searchField != null && this.searchField.widget().isFocused())
                || (this.pathField != null && this.pathField.widget().isFocused())) {
            return false;
        }
        if (keyCode == InputConstants.KEY_RETURN || keyCode == InputConstants.KEY_NUMPADENTER) {
            if (selectedName != null) {
                openEditor(selectedName);
                return true;
            }
        }
        if (keyCode == InputConstants.KEY_F5) {
            runSelected();
            return true;
        }
        if ((keyCode == InputConstants.KEY_LEFT || keyCode == InputConstants.KEY_RIGHT) && selectedFolder != null) {
            if (keyCode == InputConstants.KEY_RIGHT) {
                EXPANDED.add(selectedFolder);
            } else {
                EXPANDED.remove(selectedFolder);
            }
            reload();
            return true;
        }
        if (keyCode == InputConstants.KEY_UP || keyCode == InputConstants.KEY_DOWN) {
            int next = this.list.selectedIndex() + (keyCode == InputConstants.KEY_UP ? -1 : 1);
            if (next >= 0 && next < this.nodes.size()) {
                this.list.setSelectedIndex(next);
                select(next);
            }
            return true;
        }
        return false;
    }

    // ---- rendering ---------------------------------------------------------------------------------------

    void extractRenderState(GuiGraphicsExtractor context, int mouseX, int mouseY) {
        for (AbstractWidget widget : this.widgets) {
            widget.visible = !editing;
            widget.active = !editing;
        }
        if (editing) {
            editor.tick();
            editor.extractRenderState(context, mouseX, mouseY, 0f);
            return;
        }
        Layout l = layout();
        Font font = this.owner.workbenchTextRenderer();
        refreshRows();
        this.list.setBounds(l.listX(), l.listY(), l.listW(), l.listH());
        this.list.extractRenderState(context, font, mouseX, mouseY);
        renderListOverlays(context, font, mouseX, mouseY);

        ThemeDraw.card(context, l.cardX(), l.cardY(), l.cardW(), l.cardH());
        int textX = l.cardX() + l.pad();
        int textW = l.cardW() - l.pad() * 2;
        int titleY = l.cardY() + l.pad();
        if (selectedName == null && selectedFolder != null) {
            context.text(font, ThemeDraw.fit(font, selectedFolder + "/", textW), textX, titleY, Theme.TEXT, false);
            context.text(font, ThemeDraw.fit(font, "Folder. Click to open or close it; Left/Right keys work too.", textW),
                    textX, titleY + 11, Theme.TEXT_MUTED, false);
            context.text(font, ThemeDraw.fit(font, "Move / Rename takes a new path. + Folder makes a subfolder.", textW),
                    textX, titleY + 22, Theme.TEXT_DIM, false);
            renderConsole(context, font, l, textX, textW);
            return;
        }
        if (selectedName == null) {
            context.text(font, "No script selected", textX, titleY, Theme.TEXT, false);
            context.text(font, ThemeDraw.fit(font, "Scripts live in config/m0-dev-tools/scripts (.kts, .groovy, .js).", textW),
                    textX, titleY + 11, Theme.TEXT_MUTED, false);
            renderConsole(context, font, l, textX, textW);
            return;
        }
        loadSelectedText();
        ScriptInfo info = this.cachedInfo;
        context.text(font, ThemeDraw.fit(font, selectedName, textW), textX, titleY, Theme.TEXT, false);
        String meta = info.language() + " · " + info.lines() + " lines · " + (info.async() ? "async" : "game thread")
                + (this.cachedModified > 0 ? " · saved " + new SimpleDateFormat("MMM d HH:mm", Locale.ROOT).format(new Date(this.cachedModified)) : "");
        context.text(font, ThemeDraw.fit(font, meta, textW), textX, titleY + 11, Theme.TEXT_DIM, false);
        if (!info.description().isEmpty()) {
            context.text(font, ThemeDraw.fit(font, info.description(), textW), textX, titleY + 22, Theme.TEXT_MUTED, false);
        }

        String usedBy = automationUsers(selectedName);
        String infoLine = usedBy.isEmpty() ? "Double-click or Enter opens the editor · F5 runs" : "Used by automation: " + usedBy;
        int infoColor = usedBy.isEmpty() ? Theme.TEXT_DIM : Theme.ACCENT_TEXT;
        int previewY = l.infoY();
        for (FormattedCharSequence line : font.split(Component.literal(infoLine), textW).stream().limit(2).toList()) {
            context.text(font, line, textX, previewY, infoColor, false);
            previewY += 10;
        }
        previewY += 4;

        // Preview with syntax colours.
        int previewBottom = l.consoleY() - Theme.GAP_M;
        int rows = Math.max(0, (previewBottom - previewY) / 10);
        if (rows > 0) {
            ThemeDraw.box(context, textX - 2, previewY - 2, textW + 4, rows * 10 + 4, Theme.INPUT);
            List<String> preview = ScriptInfo.preview(this.cachedText, rows);
            List<ScriptSyntax.State> states = ScriptSyntax.startStates(preview, info.language());
            for (int i = 0; i < preview.size(); i++) {
                drawCodeLine(context, font, preview.get(i), info.language(), states.get(i), textX, previewY + i * 10, textW);
            }
            if (preview.isEmpty()) {
                context.text(font, "(empty file)", textX, previewY, Theme.TEXT_DIM, false);
            }
        }
        renderConsole(context, font, l, textX, textW);
    }

    private void drawCodeLine(GuiGraphicsExtractor context, Font font, String line, String language,
                              ScriptSyntax.State state, int x, int y, int maxWidth) {
        int drawX = x;
        int limit = x + maxWidth;
        for (ScriptSyntax.Span span : ScriptSyntax.line(line, language, state).spans()) {
            if (drawX >= limit) {
                break;
            }
            String part = line.substring(span.start(), Math.min(span.end(), line.length()));
            String fitted = ThemeDraw.fit(font, part, limit - drawX);
            context.text(font, fitted, drawX, y, ScriptSyntax.color(span.kind()), false);
            drawX += font.width(fitted);
        }
    }

    private void renderConsole(GuiGraphicsExtractor context, Font font, Layout l, int textX, int textW) {
        int y = l.consoleY();
        ThemeDraw.hDivider(context, l.cardX() + 1, y - 4, l.cardW() - 2);
        List<ScriptJob> jobs = ScriptRunner.activeJobs();
        String header = "Console" + (jobs.isEmpty() ? "" : "  ·  " + jobs.size() + " running");
        ThemeDraw.sectionLabel(context, font, header, textX, y, textW);
        int lineY = y + 12;
        int shown = 0;
        long now = System.currentTimeMillis();
        for (ScriptJob job : jobs) {
            if (shown >= l.consoleLines()) {
                break;
            }
            long seconds = job.startedAtMs() <= 0 ? 0 : (now - job.startedAtMs()) / 1000;
            context.text(font, ThemeDraw.fit(font, "● " + job.name() + (job.isAsync() ? " (async)" : "") + " · " + seconds + "s", textW),
                    textX, lineY, Theme.SUCCESS, false);
            lineY += 10;
            shown++;
        }
        List<ScriptConsole.Line> lines = ScriptConsole.lines();
        int start = Math.max(0, lines.size() - (l.consoleLines() - shown));
        for (int i = start; i < lines.size(); i++) {
            ScriptConsole.Line line = lines.get(i);
            int color = switch (line.level()) {
                case ERROR -> 0xFFFF9D9D;
                case RESULT -> 0xFF9DFFB0;
                case INFO -> Theme.TEXT_MUTED;
            };
            context.text(font, ThemeDraw.fit(font, line.text(), textW), textX, lineY, color, false);
            lineY += 10;
        }
        if (!this.status.isEmpty()) {
            String fitted = ThemeDraw.fit(font, this.status, Math.max(0, textW - font.width(header) - Theme.GAP_M));
            context.text(font, fitted, textX + textW - font.width(fitted), y, Theme.ACCENT_TEXT, false);
        }
    }

    private static String automationUsers(String scriptName) {
        try {
            List<String> users = new ArrayList<>();
            for (AutomationRule rule : AutomationModule.INSTANCE.engine().getRules()) {
                for (AutomationRule.Action action : rule.actions) {
                    if (action.type == AutomationActionType.RUN_SCRIPT && scriptName.equals(action.target)) {
                        users.add(rule.name == null || rule.name.isBlank() ? rule.id : rule.name);
                        break;
                    }
                }
            }
            return String.join(", ", users);
        } catch (RuntimeException e) {
            return "";
        }
    }
}
