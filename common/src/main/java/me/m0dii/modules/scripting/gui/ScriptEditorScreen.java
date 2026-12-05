package me.m0dii.modules.scripting.gui;

import com.mojang.blaze3d.platform.InputConstants;
import groovy.lang.GroovyShell;
import me.m0dii.gui.GuiSystem;
import me.m0dii.gui.theme.Theme;
import me.m0dii.gui.theme.ThemedScreen;
import me.m0dii.modules.scripting.*;
import me.m0dii.modules.scripting.ide.*;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

import javax.script.Compilable;
import javax.script.ScriptEngine;
import javax.script.ScriptEngineManager;
import javax.script.ScriptException;
import java.io.IOException;
import java.util.*;

import static me.m0dii.modules.scripting.ide.ScriptCompletions.*;
import static me.m0dii.modules.scripting.ide.ScriptNames.*;
import static me.m0dii.modules.scripting.ide.ScriptText.*;
import static me.m0dii.modules.scripting.ide.ScriptValidation.*;
import me.m0dii.modules.scripting.KotlinAddonPrompt;
import me.m0dii.modules.scripting.ScriptEnvironment;

public class ScriptEditorScreen extends Screen implements ThemedScreen {
    /** Editor-only colours derived from the theme accent (selection and the current line). */
    private static final int SELECTION = 0x664C8BF5;
    private static final int CURRENT_LINE = 0x144C8BF5;
    /** Recently opened scripts for the Ctrl+E switcher. */
    private static final me.m0dii.modules.scripting.ide.RecentFiles RECENT =
            new me.m0dii.modules.scripting.ide.RecentFiles(java.nio.file.Paths.get("config/m0-dev-tools/script-recent.txt"));

    private static final int PAD = 10;
    private static final int TAB_H = 22;
    private static final int TAB_W = 96;
    private static final int CODE_LINE_H = 10;
    private static final int DIAG_ROW_H = 11;
    private static final int HISTORY_LIMIT = 180;
    private static final int SUGGESTION_ROW_H = 11;
    private enum UiTab {MAIN, DOCS}

    private record Rect(int x, int y, int w, int h) {
        private boolean contains(double mx, double my) {
            return mx >= x && mx < x + w && my >= y && my < y + h;
        }
    }

    private record Snapshot(String text, int cursor, int anchor, int scrollLine, int viewLeft) {
    }

    private static final class EditorState {
        private String text = "";
        private int cursor = 0;
        private int selectionAnchor = -1;
        private int scrollLine = 0;
        private int viewLeft = 0;
        private int preferredColumn = -1;
        private boolean focused = false;
        private boolean dragging = false;
        private int dragStartCursor = 0;
        private int clickCount = 0;
        private long lastClickAt = 0L;
        private int lastClickCursor = -1;
    }

    /** One open file: its own text, cursor, scroll and undo history. */
    private static final class Buffer {
        private String name;
        private final EditorState state = new EditorState();
        private final Deque<Snapshot> undo = new ArrayDeque<>();
        private final Deque<Snapshot> redo = new ArrayDeque<>();
        /** Text as last saved/loaded; null for a file that was never saved. */
        private String savedText;

        private Buffer(String name, String text, String savedText) {
            this.name = name;
            this.state.text = text;
            this.savedText = savedText;
        }

        private boolean dirty() {
            return savedText == null ? !state.text.isEmpty() : !savedText.equals(state.text);
        }
    }

    private enum FindMode {NONE, FIND, REPLACE, GOTO}

    private static final int FILE_TAB_H = 14;
    private static final int STATUS_H = 11;

    /** Open files survive closing the editor (until the game quits), like an IDE session. */
    private static final List<Buffer> SESSION = new ArrayList<>();
    private static Buffer sessionActive;
    private static boolean sessionCaseSensitive;
    private static boolean sessionWholeWord;


    // Hosted inside the Workbench Scripts tab: the editor draws in this region and the host forwards input.
    private Screen inputOwner = this;
    private Runnable onExit = () -> {
    };
    private int ox = PAD;
    private int oy = PAD;
    private int rw;
    private int rh;
    private Buffer active;
    private Buffer pendingClose;
    private long closeWarnedAtEdit = Long.MIN_VALUE;
    private long globalEdits;

    private FindMode findMode = FindMode.NONE;
    private String findQuery = "";
    private String replaceText = "";
    private String gotoText = "";
    private boolean replaceFocused;
    private boolean findFocused;
    private List<TextSearch.Match> findMatches = List.of();
    private int findCurrent = -1;
    private long findMatchesVersion = -1;
    private Object findMatchesBuffer;

    private boolean outlineVisible;
    private String outlineQuery = "";
    private int outlineSelected;
    private List<ScriptOutline.Symbol> outlineItems = List.of();
    /** The outline popup lists recent files (Ctrl+E) instead of symbols (Ctrl+O). */
    private boolean recentMode;

    private List<ScriptSyntax.State> cachedStates = List.of();
    private long cachedStatesVersion = -1;
    private Object cachedStatesBuffer;

    private UiTab tab = UiTab.MAIN;
    private String currentScriptName = ScriptNames.DEFAULT_SCRIPT_NAME;
    private EditorState editor = new EditorState();

    private final List<String> docsLines = new ArrayList<>();
    private final List<Diagnostic> diagnostics = new ArrayList<>();
    private int diagnosticsScroll = 0;
    /** Bottom panel shows the Console tab instead of Problems. */
    private boolean consoleTab = false;
    /** The bottom panel shows the Chat tab (a terminal for chat and commands); {@link #consoleTab} is true too. */
    private boolean chatTab = false;
    /** The bottom panel shows find-usages results; {@link #consoleTab} is true too. */
    private boolean usagesTab = false;
    private record UsageHit(String file, int line, int column, String text) {
    }
    private List<UsageHit> usageHits = List.of();
    private String usageWord = "";
    private long usagesVersion;
    private Buffer draggedTab;
    private static final int CHAT_INPUT_H = 14;
    private static final List<String> SENT_HISTORY = new ArrayList<>();
    private String chatInput = "";
    private boolean chatFocused;
    private int chatHistoryIndex = -1;
    // Tab completion for /commands, from the same command tree the vanilla chat box uses.
    private java.util.concurrent.CompletableFuture<com.mojang.brigadier.suggestion.Suggestions> chatSuggestFuture;
    private String chatSuggestFor = "";
    private List<String> chatSuggestions = List.of();
    private int chatSuggestStart;
    private int chatSuggestEnd;
    private int chatSuggestIndex = -1;
    /** What the input was before the last Tab, so repeated Tab cycles through the same list. */
    private String chatSuggestBase = "";
    private record TermLine(long timeMs, String text, int color) {
    }
    private List<TermLine> termLines = List.of();
    private int consoleScroll = 0;
    /** Height of the Problems/Console panel; dragged with the handle above it, kept for the session. */
    private static int panelH = 106;
    private static final int PANEL_MIN_H = 48;
    private static final int SPLIT_H = 6;
    private boolean resizingPanel;
    private int resizeGrab;
    private final me.m0dii.gui.local.ScrollbarDrag consoleBar = new me.m0dii.gui.local.ScrollbarDrag();
    private final me.m0dii.gui.local.ScrollbarDrag problemsBar = new me.m0dii.gui.local.ScrollbarDrag();
    private record ConsoleRow(int line, String text, int color, boolean first) {
    }
    private List<ConsoleRow> consoleRows = List.of();
    private long consoleRowsVersion = -1;
    private int consoleRowsKind = -1;
    private int consoleRowsWidth = -1;
    private long consoleSeenVersion = -1;
    private int docsScroll = 0;
    private String outputText = "";
    private long lastEditAt = 0L;
    private long lastValidationAt = 0L;
    private long editVersion = 0L;
    private long lastAutoValidatedEditVersion = -1L;
    private long lastStrictValidatedEditVersion = -1L;

    private final List<Suggestion> suggestions = new ArrayList<>();
    private final List<DisplaySuggestion> visibleSuggestions = new ArrayList<>();
    private final Map<String, Boolean> expandedMethodGroups = new LinkedHashMap<>();
    private final boolean placeholderSuggestionsInScripts = false;
    private boolean suggestionsVisible = false;
    private int suggestionSelected = 0;
    private int suggestionScroll = 0;
    private int suggestionReplaceStart = -1;
    private int suggestionReplaceEnd = -1;

    private Deque<Snapshot> undo = new ArrayDeque<>();
    private Deque<Snapshot> redo = new ArrayDeque<>();

    public ScriptEditorScreen() {
        super(Component.literal("Scripting"));
    }

    /**
     * Hosts the editor in a region of {@code host}: call again after a resize. {@code onExit} runs when the editor
     * is closed (Esc, or the back button) and nothing is left unsaved without a warning.
     */
    public void embed(Screen host, int x, int y, int w, int h, Runnable exit) {
        this.inputOwner = host;
        this.onExit = exit;
        this.ox = x;
        this.oy = y;
        this.rw = w;
        this.rh = h;
        if (active != null) {
            currentScriptName = active.name; // it may have been moved while the editor was hidden
        }
        if (tab != UiTab.DOCS) {
            tab = UiTab.MAIN;
        }
        this.width = host.width;
        this.height = host.height;
        init();
    }

    /** Recently opened or run scripts that still exist, newest first. */
    public static List<String> recentScripts() {
        return RECENT.list(ScriptStorage::exists);
    }

    public static void touchRecent(String name) {
        RECENT.touch(name);
    }

    /** A script (or, with trailing slashes, a folder) was moved: open files follow it. */
    public static void onScriptMoved(String from, String to) {
        for (Buffer buffer : SESSION) {
            if (buffer.name.equals(from)) {
                buffer.name = to;
            } else if (from.endsWith("/") && buffer.name.startsWith(from)) {
                buffer.name = to + buffer.name.substring(from.length());
            }
        }
    }

    /** Opens {@code name} in the editor (embedded use) and focuses the text. */
    public void openScript(String name) {
        if (name != null && ScriptStorage.exists(name)) {
            openScriptByName(name);
            tab = UiTab.MAIN;
            editor.focused = true;
        }
    }

    @Override
    protected void init() {
        // This screen draws its own text fields, so SDL text input has to be switched on by hand;
        // without it no character events arrive and nothing can be typed.
        if (minecraft != null) {
            minecraft.textInputManager().startTextInput(inputOwner);
        }
        rebuildDocs();
        if (active != null) {
            // Window resized: keep the open file as it is.
            return;
        }
        restoreSession();
        if (active == null) {
            activate(new Buffer(DEFAULT_SCRIPT_NAME, "", null));
        }
    }

    // ---- open files ----------------------------------------------------------------------------------------

    private void restoreSession() {
        // Drop saved files that were deleted outside the editor; keep unsaved work.
        SESSION.removeIf(buffer -> !buffer.dirty() && buffer.savedText != null && !ScriptStorage.exists(buffer.name));
        if (sessionActive != null && SESSION.contains(sessionActive)) {
            activate(sessionActive);
        } else if (!SESSION.isEmpty()) {
            activate(SESSION.getFirst());
        }
    }

    private void activate(Buffer buffer) {
        if (!SESSION.contains(buffer)) {
            SESSION.add(buffer);
        }
        active = buffer;
        sessionActive = buffer;
        if (buffer.savedText != null) {
            RECENT.touch(buffer.name);
        }
        editor = buffer.state;
        undo = buffer.undo;
        redo = buffer.redo;
        currentScriptName = buffer.name;
        diagnostics.clear();
        hideSuggestions();
        outlineVisible = false;
        clampEditor();
    }

    private Buffer findBuffer(String name) {
        for (Buffer buffer : SESSION) {
            if (buffer.name.equals(name)) {
                return buffer;
            }
        }
        return null;
    }

    /** Switches to the open file, or loads it from disk into a new tab. */
    private void openScriptByName(String name) {
        Buffer existing = findBuffer(name);
        if (existing != null) {
            activate(existing);
            return;
        }
        try {
            String text = normalize(ScriptStorage.readScript(name));
            Buffer buffer = new Buffer(name, text, text);
            activate(buffer);
            outputText = "Opened " + name;
        } catch (IOException e) {
            outputText = "Load error: " + e.getMessage();
        }
    }

    /** Closes a file tab. Unsaved changes need a second click (or Ctrl+W) to discard. */
    private void closeBuffer(Buffer buffer) {
        if (buffer.dirty() && pendingClose != buffer) {
            pendingClose = buffer;
            outputText = buffer.name + " has unsaved changes. Close again to discard them, or Ctrl+S to save.";
            return;
        }
        pendingClose = null;
        int index = SESSION.indexOf(buffer);
        SESSION.remove(buffer);
        if (buffer == active) {
            active = null;
            if (!SESSION.isEmpty()) {
                activate(SESSION.get(Math.clamp(index, 0, SESSION.size() - 1)));
            } else {
                activate(new Buffer(DEFAULT_SCRIPT_NAME, "", null));
            }
        }
        outputText = "Closed " + buffer.name;
    }

    private void cycleBuffer(int direction) {
        if (SESSION.size() < 2 || active == null) {
            return;
        }
        int index = SESSION.indexOf(active);
        activate(SESSION.get(Math.floorMod(index + direction, SESSION.size())));
    }

    private int dirtyCount() {
        int count = 0;
        for (Buffer buffer : SESSION) {
            if (buffer.dirty()) {
                count++;
            }
        }
        return count;
    }

    @Override
    public void tick() {
        if (!editor.focused) {
            return;
        }
        long now = System.currentTimeMillis();
        if (editVersion != lastAutoValidatedEditVersion
                && editVersion != lastStrictValidatedEditVersion
                && now - lastEditAt >= 350L
                && now - lastValidationAt >= 300L) {
            diagnostics.clear();
            diagnostics.addAll(validateSyntax(editor.text, inferLanguage(currentScriptName), false));
            lastValidationAt = now;
            lastAutoValidatedEditVersion = editVersion;
        }
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent click, boolean doubled) {
        if (click.button() == InputConstants.MOUSE_BUTTON_MIDDLE && !readingTab()) {
            for (FileTab fileTab : fileTabs()) {
                if (fileTab.rect().contains(click.x(), click.y())) {
                    closeBuffer(fileTab.buffer());
                    return true;
                }
            }
        }
        if (click.button() != InputConstants.MOUSE_BUTTON_LEFT) {
            return false;
        }

        editor.dragging = false;
        chatFocused = false;

        if (!readingTab()) {
            if (outlineVisible && handleOutlineClick(click.x(), click.y())) {
                return true;
            }
            if (findMode != FindMode.NONE && handleFindBarClick(click.x(), click.y())) {
                return true;
            }
            for (FileTab fileTab : fileTabs()) {
                if (fileTab.close().contains(click.x(), click.y())) {
                    closeBuffer(fileTab.buffer());
                    return true;
                }
                if (fileTab.rect().contains(click.x(), click.y())) {
                    activate(fileTab.buffer());
                    editor.focused = true;
                    draggedTab = fileTab.buffer();
                    return true;
                }
            }
            Rect diag = diagnosticsRect();
            String clear = "Clear";
            int clearX = diag.x + diag.w - font.width(clear) - 6;
            if (consoleTab && click.y() >= diag.y && click.y() < diag.y + 14 && click.x() >= clearX && click.x() < diag.x + diag.w) {
                if (usagesTab) {
                    usageHits = List.of();
                    usagesVersion++;
                } else if (chatTab) {
                    ChatTerminalLog.clear();
                } else {
                    ScriptConsole.clear();
                }
                outputText = usagesTab ? "Usages cleared." : chatTab ? "Chat cleared." : "Console cleared.";
                return true;
            }
            findFocused = false;
        }

        if (backButton().contains(click.x(), click.y())) {
            onClose();
            return true;
        }
        if (tabsArea().contains(click.x(), click.y())) {
            int idx = Math.clamp((int) ((click.x() - tabsArea().x) / tabW()), 0, visibleTabs().length - 1);
            tab = visibleTabs()[idx];
            hideSuggestions();
            return true;
        }

        if (tab == UiTab.DOCS) {
            editor.focused = false;
            return false;
        }

        {
            if (mainBtnSave().contains(click.x(), click.y())) {
                return saveScript();
            }
            if (mainBtnRun().contains(click.x(), click.y())) {
                return runScript();
            }
            if (mainBtnValidate().contains(click.x(), click.y())) {
                return validateNow();
            }
            if (mainBtnAsync().contains(click.x(), click.y())) {
                return toggleScriptAsync();
            }
        }

        if (splitRect().contains(click.x(), click.y())) {
            resizingPanel = true;
            resizeGrab = (int) (diagnosticsRect().y - click.y());
            return true;
        }
        if (pressPanelBar(click.y(), click.x())) {
            return true;
        }
        chatFocused = false;
        if (diagnosticsRect().contains(click.x(), click.y()) && click.y() < diagnosticsRect().y + 14) {
            // Header: Problems, Console, Chat and Usages act as tabs.
            Rect panel = diagnosticsRect();
            String[] labels = panelLabels();
            int picked = 0;
            for (int i = 0; i < labels.length; i++) {
                if (click.x() >= panelTabX(panel, i) - 4) {
                    picked = i;
                }
            }
            selectPanelTab(picked);
            return true;
        }
        if (chatTab && chatInputRect(diagnosticsRect()).contains(click.x(), click.y())) {
            chatFocused = true;
            editor.focused = false;
            hideSuggestions();
            return true;
        }
        if (consoleTab && diagnosticsRect().contains(click.x(), click.y())) {
            int vrow = consoleScroll + (int) ((click.y() - (diagnosticsRect().y + 16)) / DIAG_ROW_H);
            int idx = vrow >= 0 && vrow < consoleRows.size() ? consoleRows.get(vrow).line() : -1;
            if (usagesTab) {
                if (idx >= 0 && idx < usageHits.size()) {
                    UsageHit hit = usageHits.get(idx);
                    openLocation(hit.file(), hit.line(), hit.column());
                }
            } else if (idx >= 0 && idx < termLines.size() && minecraft != null) {
                minecraft.keyboardHandler.setClipboard(termLines.get(idx).text());
                outputText = "Copied console line.";
            }
            return true;
        }
        if (diagnosticsRect().contains(click.x(), click.y())) {
            int idx = diagnosticIndexAt(click.y());
            if (idx >= 0 && idx < diagnostics.size()) {
                Diagnostic diagnostic = diagnostics.get(idx);
                jumpToDiagnostic(diagnostic);
                copyDiagnosticToClipboard(diagnostic);
                return true;
            }
        }

        if (suggestionsVisible && suggestionsRect().contains(click.x(), click.y())) {
            int idx = suggestionIndexAt(click.y());
            if (idx >= 0 && idx < visibleSuggestions.size()) {
                suggestionSelected = idx;
                DisplaySuggestion ds = visibleSuggestions.get(idx);
                if (ds.groupHeader() && ds.hiddenOverloads() > 0) {
                    toggleMethodGroup(ds.groupKey());
                } else {
                    acceptSuggestion();
                }
                return true;
            }
        }

        Rect code = codeTextRect();
        Rect gutter = gutterRect(editorRect());
        if (gutter.contains(click.x(), click.y())) {
            editor.focused = true;
            hideSuggestions();
            return true;
        }
        if (code.contains(click.x(), click.y())) {
            editor.focused = true;
            int idx = indexFromMouse((int) click.x(), (int) click.y(), code);
            if (isCtrlDown()) {
                editor.cursor = idx;
                editor.selectionAnchor = -1;
                clampEditor();
                goToDefinition();
                return true;
            }
            updateClickCount(idx);
            if (editor.clickCount >= 3) {
                selectLineAt(idx);
                editor.dragging = false;
            } else if (editor.clickCount == 2 || doubled) {
                selectWordAt(idx);
                editor.dragging = false;
            } else {
                editor.cursor = idx;
                editor.selectionAnchor = -1;
                editor.dragging = true;
                editor.dragStartCursor = idx;
            }
            clampEditor();
            refreshSuggestions();
            return true;
        }

        editor.focused = false;
        hideSuggestions();
        return false;
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent click, double deltaX, double deltaY) {
        if (draggedTab != null && click.button() == InputConstants.MOUSE_BUTTON_LEFT) {
            // Dragging a file tab: it takes the place of the tab under the pointer.
            for (FileTab other : fileTabs()) {
                if (other.buffer() != draggedTab && click.x() >= other.rect().x && click.x() < other.rect().x + other.rect().w
                        && click.y() >= other.rect().y - 6 && click.y() < other.rect().y + other.rect().h + 6) {
                    SESSION.remove(draggedTab);
                    SESSION.add(Math.max(0, SESSION.indexOf(other.buffer()) + (click.x() > other.rect().x + other.rect().w / 2 ? 1 : 0)), draggedTab);
                    break;
                }
            }
            return true;
        }
        if (click.button() != InputConstants.MOUSE_BUTTON_LEFT || !editor.focused || !editor.dragging) {
            return super.mouseDragged(click, deltaX, deltaY);
        }
        Rect code = codeTextRect();
        int next = indexFromMouse((int) click.x(), (int) click.y(), code);
        if (editor.selectionAnchor < 0) {
            editor.selectionAnchor = editor.dragStartCursor;
        }
        editor.cursor = next;
        clampEditor();
        refreshSuggestions();
        return true;
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount) {
        if (tab == UiTab.DOCS) {
            docsScroll = Math.max(0, docsScroll + (verticalAmount > 0 ? -2 : 2));
            return true;
        }
        if (codeTextRect().contains(mouseX, mouseY) || gutterRect(editorRect()).contains(mouseX, mouseY)) {
            editor.scrollLine = Math.max(0, editor.scrollLine + (verticalAmount > 0 ? -2 : 2));
            clampEditor();
            return true;
        }
        if (diagnosticsRect().contains(mouseX, mouseY)) {
            if (consoleTab) {
                consoleScroll = Math.max(0, consoleScroll + (verticalAmount > 0 ? -1 : 1));
            } else {
                diagnosticsScroll = Math.max(0, diagnosticsScroll + (verticalAmount > 0 ? -1 : 1));
            }
            return true;
        }
        if (suggestionsVisible && suggestionsRect().contains(mouseX, mouseY)) {
            suggestionScroll = Math.max(0, suggestionScroll + (verticalAmount > 0 ? -1 : 1));
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, horizontalAmount, verticalAmount);
    }

    @Override
    public boolean charTyped(CharacterEvent input) {
        int codepoint = input.codepoint();
        if (chatFocused && chatTab) {
            if (codepoint >= 32 && codepoint != 127 && chatInput.length() < 256) {
                chatInput += new String(Character.toChars(codepoint));
                chatHistoryIndex = -1;
            }
            return true;
        }
        if (codepoint >= 32 && codepoint != 127) {
            String typed = new String(Character.toChars(codepoint));
            if (outlineVisible) {
                outlineQuery += typed;
                refreshOutline();
                return true;
            }
            if (findMode != FindMode.NONE && findFocused) {
                if (findMode == FindMode.GOTO) {
                    if (Character.isDigit(codepoint) || codepoint == ':') {
                        gotoText += typed;
                    }
                } else if (replaceFocused) {
                    replaceText += typed;
                } else {
                    findQuery += typed;
                    findMatchesVersion = -1;
                    jumpToFirstMatchFrom(Math.min(editor.cursor, editor.selectionAnchor < 0 ? editor.cursor : editor.selectionAnchor));
                }
                return true;
            }
        }
        if (!editor.focused || readingTab()) {
            return false;
        }
        if (codepoint >= 32 && codepoint != 127) {
            if (codepoint < 0x10000 && typeWithPairs((char) codepoint)) {
                refreshSuggestions();
                return true;
            }
            replaceSelectionOrInsert(new String(Character.toChars(codepoint)), true);
            refreshSuggestions();
            return true;
        }
        return false;
    }

    /** Closing brackets/quotes: wraps a selection, steps over an existing closer, or inserts the pair. */
    private boolean typeWithPairs(char ch) {
        if (hasSelection() && "([{\"'".indexOf(ch) >= 0) {
            char close = switch (ch) {
                case '(' -> ')';
                case '[' -> ']';
                case '{' -> '}';
                default -> ch;
            };
            int start = Math.min(editor.selectionAnchor, editor.cursor);
            int end = Math.max(editor.selectionAnchor, editor.cursor);
            saveUndo();
            editor.text = editor.text.substring(0, start) + ch + editor.text.substring(start, end) + close + editor.text.substring(end);
            editor.selectionAnchor = start + 1;
            editor.cursor = end + 1;
            markEdited();
            clampEditor();
            return true;
        }
        if (hasSelection()) {
            return false;
        }
        if (LineOps.skipsClosing(editor.text, editor.cursor, ch)) {
            editor.cursor++;
            clampEditor();
            return true;
        }
        char close = LineOps.autoClose(editor.text, editor.cursor, ch);
        if (close == 0) {
            return false;
        }
        replaceSelectionOrInsert("" + ch + close, true);
        editor.cursor--;
        clampEditor();
        return true;
    }

    private void applyLineEdit(LineOps.Edit edit) {
        if (edit.text().equals(editor.text) && edit.cursor() == editor.cursor) {
            return;
        }
        saveUndo();
        applyEditWithoutUndo(edit);
    }

    private void applyEditWithoutUndo(LineOps.Edit edit) {
        editor.text = edit.text();
        editor.cursor = Math.clamp(edit.cursor(), 0, editor.text.length());
        editor.selectionAnchor = edit.anchor() < 0 ? -1 : Math.clamp(edit.anchor(), 0, editor.text.length());
        editor.preferredColumn = -1;
        markEdited();
        clampEditor();
        hideSuggestions();
    }

    // ---- find, replace, go to line ------------------------------------------------------------------------

    private void openFind(FindMode mode) {
        findMode = mode;
        findFocused = true;
        replaceFocused = false;
        outlineVisible = false;
        hideSuggestions();
        if (mode == FindMode.GOTO) {
            gotoText = "";
            outputText = "Go to line: type a number (line or line:column), Enter to jump, Esc to cancel.";
            return;
        }
        if (hasSelection()) {
            String selected = selectedTextOrAll();
            if (!selected.contains("\n") && !selected.isBlank()) {
                findQuery = selected;
            }
        }
        findMatchesVersion = -1;
        refreshFindMatches();
        outputText = "Enter/Shift+Enter: next/previous · Tab: replace field · Alt+C case · Alt+W whole word · Esc closes";
    }

    private void closeFind() {
        findMode = FindMode.NONE;
        findFocused = false;
        replaceFocused = false;
        editor.focused = true;
    }

    private void refreshFindMatches() {
        if (findMatchesVersion == editVersion && findMatchesBuffer == active) {
            return;
        }
        findMatches = TextSearch.findAll(editor.text, findQuery, sessionCaseSensitive, sessionWholeWord);
        findMatchesVersion = editVersion;
        findMatchesBuffer = active;
        if (findCurrent >= findMatches.size()) {
            findCurrent = findMatches.isEmpty() ? -1 : 0;
        }
    }

    private void jumpToFirstMatchFrom(int from) {
        refreshFindMatches();
        int index = TextSearch.nextIndex(findMatches, from, false);
        selectMatch(index);
    }

    private void selectMatch(int index) {
        findCurrent = index;
        if (index < 0 || index >= findMatches.size()) {
            return;
        }
        TextSearch.Match match = findMatches.get(index);
        editor.selectionAnchor = match.start();
        editor.cursor = match.end();
        editor.preferredColumn = -1;
        clampEditor();
    }

    private void findStep(boolean backwards) {
        refreshFindMatches();
        if (findMatches.isEmpty()) {
            return;
        }
        int from = backwards ? Math.min(editor.cursor, editor.selectionAnchor < 0 ? editor.cursor : editor.selectionAnchor)
                : editor.cursor;
        selectMatch(TextSearch.nextIndex(findMatches, from, backwards));
    }

    private void replaceCurrent() {
        refreshFindMatches();
        int start = Math.min(editor.cursor, editor.selectionAnchor < 0 ? editor.cursor : editor.selectionAnchor);
        int end = Math.max(editor.cursor, editor.selectionAnchor);
        if (TextSearch.indexAt(findMatches, start, end) < 0) {
            findStep(false);
            return;
        }
        saveUndo();
        editor.text = editor.text.substring(0, start) + replaceText + editor.text.substring(end);
        editor.cursor = start + replaceText.length();
        editor.selectionAnchor = -1;
        markEdited();
        clampEditor();
        refreshFindMatches();
        findStep(false);
    }

    private void replaceAllMatches() {
        TextSearch.Replaced result = TextSearch.replaceAll(editor.text, findQuery, replaceText, sessionCaseSensitive, sessionWholeWord);
        if (result.count() == 0) {
            outputText = "No matches to replace.";
            return;
        }
        saveUndo();
        editor.text = result.text();
        editor.selectionAnchor = -1;
        markEdited();
        clampEditor();
        refreshFindMatches();
        outputText = "Replaced " + result.count() + " match(es). Ctrl+Z undoes.";
    }

    private void goToLine() {
        String[] parts = gotoText.split(":");
        try {
            int line = Integer.parseInt(parts[0].trim());
            int col = parts.length > 1 && !parts[1].isBlank() ? Integer.parseInt(parts[1].trim()) : 1;
            jumpToDiagnostic(new Diagnostic("INFO", currentScriptName, line, col, ""));
            closeFind();
        } catch (NumberFormatException e) {
            outputText = "Type a line number.";
        }
    }

    private boolean handleFindKey(int key, boolean ctrl, boolean shift, boolean alt) {
        if (key == InputConstants.KEY_ESCAPE) {
            closeFind();
            return true;
        }
        if (findMode == FindMode.GOTO) {
            if (key == InputConstants.KEY_BACKSPACE && !gotoText.isEmpty()) {
                gotoText = gotoText.substring(0, gotoText.length() - 1);
                return true;
            }
            if (key == InputConstants.KEY_RETURN || key == InputConstants.KEY_NUMPADENTER) {
                goToLine();
                return true;
            }
            return key == InputConstants.KEY_BACKSPACE;
        }
        if (alt && key == InputConstants.KEY_C) {
            sessionCaseSensitive = !sessionCaseSensitive;
            findMatchesVersion = -1;
            refreshFindMatches();
            return true;
        }
        if (alt && key == InputConstants.KEY_W) {
            sessionWholeWord = !sessionWholeWord;
            findMatchesVersion = -1;
            refreshFindMatches();
            return true;
        }
        if (key == InputConstants.KEY_TAB) {
            if (findMode == FindMode.FIND) {
                findMode = FindMode.REPLACE;
            }
            replaceFocused = !replaceFocused;
            return true;
        }
        if (key == InputConstants.KEY_BACKSPACE) {
            if (replaceFocused) {
                replaceText = replaceText.isEmpty() ? "" : replaceText.substring(0, replaceText.length() - 1);
            } else if (!findQuery.isEmpty()) {
                findQuery = findQuery.substring(0, findQuery.length() - 1);
                findMatchesVersion = -1;
                refreshFindMatches();
            }
            return true;
        }
        if (key == InputConstants.KEY_RETURN || key == InputConstants.KEY_NUMPADENTER) {
            if (replaceFocused) {
                if (ctrl) {
                    replaceAllMatches();
                } else {
                    replaceCurrent();
                }
            } else {
                findStep(shift);
            }
            return true;
        }
        if (ctrl && key == InputConstants.KEY_V && minecraft != null) {
            String clip = minecraft.keyboardHandler.getClipboard().replace("\n", " ");
            if (replaceFocused) {
                replaceText += clip;
            } else {
                findQuery += clip;
                findMatchesVersion = -1;
                jumpToFirstMatchFrom(editor.cursor);
            }
            return true;
        }
        if (key == InputConstants.KEY_F3) {
            findStep(shift);
            return true;
        }
        return false;
    }

    // ---- outline (Ctrl+O) ------------------------------------------------------------------------------------

    /** Ctrl+E: recently opened scripts, newest first; type to filter, Enter to open. */
    private void openRecent() {
        outlineVisible = true;
        recentMode = true;
        outlineQuery = "";
        outlineSelected = 0;
        findFocused = false;
        hideSuggestions();
        refreshOutline();
        // The current file is first; preselect the previous one so Ctrl+E, Enter flips between two files.
        if (outlineItems.size() > 1 && outlineItems.getFirst().name().equals(currentScriptName)) {
            outlineSelected = 1;
        }
        if (outlineItems.isEmpty()) {
            outputText = "No recent scripts yet.";
        }
    }

    private void openOutline() {
        recentMode = false;
        outlineVisible = true;
        outlineQuery = "";
        outlineSelected = 0;
        findFocused = false;
        hideSuggestions();
        refreshOutline();
        if (outlineItems.isEmpty()) {
            outputText = "No functions, classes or top-level values found.";
        }
    }

    private void refreshOutline() {
        if (recentMode) {
            String q = outlineQuery.toLowerCase(Locale.ROOT);
            List<ScriptOutline.Symbol> files = new ArrayList<>();
            for (String name : RECENT.list(name -> ScriptStorage.exists(name) || findBuffer(name) != null)) {
                if (q.isEmpty() || name.toLowerCase(Locale.ROOT).contains(q)) {
                    Buffer open = findBuffer(name);
                    files.add(new ScriptOutline.Symbol(name, open != null && open.dirty() ? "●" : open != null ? "open" : "", -1, 0));
                }
            }
            outlineItems = files;
            outlineSelected = Math.clamp(outlineSelected, 0, Math.max(0, files.size() - 1));
            return;
        }
        String language = inferLanguage(currentScriptName).name();
        List<ScriptOutline.Symbol> all = ScriptOutline.symbols(editor.text, language);
        String q = outlineQuery.toLowerCase(Locale.ROOT);
        List<ScriptOutline.Symbol> filtered = new ArrayList<>();
        for (ScriptOutline.Symbol symbol : all) {
            if (q.isEmpty() || symbol.name().toLowerCase(Locale.ROOT).contains(q)) {
                filtered.add(symbol);
            }
        }
        outlineItems = filtered;
        outlineSelected = Math.clamp(outlineSelected, 0, Math.max(0, filtered.size() - 1));
    }

    private boolean handleOutlineKey(int key) {
        switch (key) {
            case InputConstants.KEY_ESCAPE -> outlineVisible = false;
            case InputConstants.KEY_UP -> outlineSelected = Math.max(0, outlineSelected - 1);
            case InputConstants.KEY_DOWN -> outlineSelected = Math.min(Math.max(0, outlineItems.size() - 1), outlineSelected + 1);
            case InputConstants.KEY_BACKSPACE -> {
                if (!outlineQuery.isEmpty()) {
                    outlineQuery = outlineQuery.substring(0, outlineQuery.length() - 1);
                    refreshOutline();
                }
            }
            case InputConstants.KEY_RETURN, InputConstants.KEY_NUMPADENTER -> jumpToOutlineItem(outlineSelected);
            default -> {
                return false;
            }
        }
        return true;
    }

    private void jumpToOutlineItem(int index) {
        if (index < 0 || index >= outlineItems.size()) {
            outlineVisible = false;
            return;
        }
        ScriptOutline.Symbol symbol = outlineItems.get(index);
        outlineVisible = false;
        if (recentMode) {
            openScriptByName(symbol.name());
            return;
        }
        jumpToDiagnostic(new Diagnostic("INFO", currentScriptName, symbol.line() + 1, symbol.column() + 1, ""));
        // Put the symbol near the top of the view.
        editor.scrollLine = Math.max(0, symbol.line() - 3);
        clampEditor();
    }

    private boolean isAltDown() {
        return InputConstants.isKeyDown(InputConstants.KEY_LALT) || InputConstants.isKeyDown(InputConstants.KEY_RALT);
    }

    @Override
    public boolean keyPressed(KeyEvent input) {
        int key = input.input();
        boolean ctrl = isCtrlDown();
        boolean shift = isShiftDown();
        boolean alt = isAltDown();

        if (chatFocused && chatTab && handleChatKey(key, ctrl)) {
            return true;
        }
        if (outlineVisible && handleOutlineKey(key)) {
            return true;
        }
        if (findMode != FindMode.NONE && findFocused && handleFindKey(key, ctrl, shift, alt)) {
            return true;
        }
        if (!readingTab()) {
            if (key == InputConstants.KEY_F12) {
                if (shift) {
                    findUsages();
                } else {
                    goToDefinition();
                }
                return true;
            }
            if (key == InputConstants.KEY_F5) {
                if (shift) {
                    int stopped = ScriptRunner.cancelAll();
                    outputText = stopped == 0 ? "Nothing is running." : "Stopped " + stopped + " script(s).";
                    return true;
                }
                return runScript();
            }
            if (ctrl && !shift && key == InputConstants.KEY_F) {
                openFind(FindMode.FIND);
                return true;
            }
            if (ctrl && key == InputConstants.KEY_H) {
                openFind(FindMode.REPLACE);
                return true;
            }
            if (ctrl && key == InputConstants.KEY_G) {
                openFind(FindMode.GOTO);
                return true;
            }
            if (ctrl && key == InputConstants.KEY_O) {
                openOutline();
                return true;
            }
            if (ctrl && key == InputConstants.KEY_E) {
                openRecent();
                return true;
            }
            if (ctrl && key == InputConstants.KEY_TAB) {
                cycleBuffer(shift ? -1 : 1);
                return true;
            }
            if (ctrl && key == InputConstants.KEY_W && active != null) {
                closeBuffer(active);
                return true;
            }
            if (ctrl && shift && key == InputConstants.KEY_S) {
                return saveAll();
            }
        }

        if (key == InputConstants.KEY_ESCAPE) {
            if (suggestionsVisible) {
                hideSuggestions();
                return true;
            }
            if (hasSelection() && editor.focused) {
                editor.selectionAnchor = -1;
                return true;
            }
            onClose();
            return true;
        }

        if (!editor.focused || readingTab()) {
            return false;
        }

        if (ctrl && key == InputConstants.KEY_Z && shift) {
            return redoEdit();
        }
        if (ctrl && key == InputConstants.KEY_Y) {
            return redoEdit();
        }
        if (ctrl && key == InputConstants.KEY_Z) {
            return undoEdit();
        }

        if (suggestionsVisible) {
            if (key == InputConstants.KEY_UP) {
                suggestionSelected = Math.max(0, suggestionSelected - 1);
                ensureSuggestionVisible();
                return true;
            }
            if (key == InputConstants.KEY_DOWN) {
                suggestionSelected = Math.min(visibleSuggestions.size() - 1, suggestionSelected + 1);
                ensureSuggestionVisible();
                return true;
            }
            if (key == InputConstants.KEY_RETURN || key == InputConstants.KEY_TAB) {
                acceptSuggestion();
                return true;
            }
        }

        if (ctrl && key == InputConstants.KEY_A) {
            editor.selectionAnchor = 0;
            editor.cursor = editor.text.length();
            return true;
        }
        if (ctrl && key == InputConstants.KEY_C && minecraft != null) {
            minecraft.keyboardHandler.setClipboard(selectedTextOrAll());
            return true;
        }
        if (ctrl && key == InputConstants.KEY_X && minecraft != null) {
            if (hasSelection()) {
                minecraft.keyboardHandler.setClipboard(selectedTextOrAll());
                deleteSelection(true);
            } else {
                // No selection: cut the current line (like most editors), never the whole file.
                int start = lineStart(editor.cursor);
                int end = lineEnd(editor.cursor);
                minecraft.keyboardHandler.setClipboard(editor.text.substring(start, end) + "\n");
                saveUndo();
                applyEditWithoutUndo(LineOps.deleteLines(editor.text, editor.cursor, -1));
            }
            refreshSuggestions();
            return true;
        }
        if (ctrl && key == InputConstants.KEY_V && minecraft != null) {
            replaceSelectionOrInsert(minecraft.keyboardHandler.getClipboard(), true);
            refreshSuggestions();
            return true;
        }
        if (ctrl && key == InputConstants.KEY_S) {
            return saveScript();
        }
        if (ctrl && shift && key == InputConstants.KEY_R) {
            return runSelection();
        }
        if (ctrl && shift && key == InputConstants.KEY_F) {
            return formatCode();
        }
        if (ctrl && key == InputConstants.KEY_J) {
            return showSnippets();
        }
        if (ctrl && key == InputConstants.KEY_R) {
            return runScript();
        }

        if (ctrl && key == InputConstants.KEY_SLASH) {
            applyLineEdit(LineOps.toggleComment(editor.text, editor.cursor, editor.selectionAnchor,
                    LineOps.commentPrefix(currentScriptName)));
            return true;
        }
        if (ctrl && key == InputConstants.KEY_D) {
            applyLineEdit(LineOps.duplicate(editor.text, editor.cursor, editor.selectionAnchor));
            return true;
        }
        if (ctrl && shift && key == InputConstants.KEY_K) {
            applyLineEdit(LineOps.deleteLines(editor.text, editor.cursor, editor.selectionAnchor));
            return true;
        }
        if (alt && (key == InputConstants.KEY_UP || key == InputConstants.KEY_DOWN)) {
            applyLineEdit(LineOps.moveLines(editor.text, editor.cursor, editor.selectionAnchor,
                    key == InputConstants.KEY_UP ? -1 : 1));
            return true;
        }
        if (ctrl && (key == InputConstants.KEY_LEFT || key == InputConstants.KEY_RIGHT)) {
            int target = key == InputConstants.KEY_LEFT
                    ? LineOps.wordLeft(editor.text, editor.cursor)
                    : LineOps.wordRight(editor.text, editor.cursor);
            editor.preferredColumn = -1;
            moveCursor(target, shift);
            hideSuggestions();
            return true;
        }
        if (ctrl && key == InputConstants.KEY_BACKSPACE && !hasSelection()) {
            int start = LineOps.wordLeft(editor.text, editor.cursor);
            if (start < editor.cursor) {
                saveUndo();
                editor.text = editor.text.substring(0, start) + editor.text.substring(editor.cursor);
                editor.cursor = start;
                markEdited();
                clampEditor();
            }
            refreshSuggestions();
            return true;
        }
        if (ctrl && key == InputConstants.KEY_DELETE && !hasSelection()) {
            int end = LineOps.wordRight(editor.text, editor.cursor);
            if (end > editor.cursor) {
                saveUndo();
                editor.text = editor.text.substring(0, editor.cursor) + editor.text.substring(end);
                markEdited();
                clampEditor();
            }
            refreshSuggestions();
            return true;
        }

        if (key == InputConstants.KEY_TAB) {
            if (shift) {
                unindentSelectionOrLine();
            } else {
                indentSelectionOrInsert();
            }
            refreshSuggestions();
            return true;
        }
        if (key == InputConstants.KEY_RETURN || key == InputConstants.KEY_NUMPADENTER) {
            insertNewlineWithAutoIndent();
            refreshSuggestions();
            return true;
        }

        if (key == InputConstants.KEY_BACKSPACE) {
            if (hasSelection()) {
                deleteSelection(true);
            } else if (editor.cursor > 0) {
                saveUndo();
                int after = LineOps.betweenEmptyPair(editor.text, editor.cursor) ? editor.cursor + 1 : editor.cursor;
                editor.text = editor.text.substring(0, editor.cursor - 1) + editor.text.substring(after);
                editor.cursor--;
                markEdited();
            }
            editor.selectionAnchor = -1;
            refreshSuggestions();
            return true;
        }
        if (key == InputConstants.KEY_DELETE) {
            if (hasSelection()) {
                deleteSelection(true);
            } else if (editor.cursor < editor.text.length()) {
                saveUndo();
                editor.text = editor.text.substring(0, editor.cursor) + editor.text.substring(editor.cursor + 1);
                markEdited();
            }
            editor.selectionAnchor = -1;
            refreshSuggestions();
            return true;
        }

        if (key == InputConstants.KEY_LEFT) {
            moveCursor(editor.cursor - 1, shift);
            refreshSuggestions();
            return true;
        }
        if (key == InputConstants.KEY_RIGHT) {
            moveCursor(editor.cursor + 1, shift);
            refreshSuggestions();
            return true;
        }
        if (key == InputConstants.KEY_HOME) {
            moveCursor(ctrl ? 0 : LineOps.smartHome(editor.text, editor.cursor), shift);
            refreshSuggestions();
            return true;
        }
        if (key == InputConstants.KEY_END) {
            moveCursor(ctrl ? editor.text.length() : lineEnd(editor.cursor), shift);
            refreshSuggestions();
            return true;
        }
        if (key == InputConstants.KEY_UP) {
            moveCursor(verticalMove(editor.cursor, -1), shift);
            refreshSuggestions();
            return true;
        }
        if (key == InputConstants.KEY_DOWN) {
            moveCursor(verticalMove(editor.cursor, 1), shift);
            refreshSuggestions();
            return true;
        }

        return false;
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor context, int mouseX, int mouseY, float delta) {
        // Something (a click changing focus, another tab) can switch SDL text input off again; the start call is
        // cheap and does nothing when it is already on, so it is repeated until typing works again.
        if (minecraft != null) {
            minecraft.textInputManager().startTextInput(inputOwner);
        }
        if (draggedTab != null && !me.m0dii.gui.local.ScrollbarDrag.leftDown()) {
            draggedTab = null;
        }
        drawTabs(context, mouseX, mouseY);

        if (tab == UiTab.DOCS) {
            renderDocs(context);
        } else {
            renderMainHeader(context, mouseX, mouseY);
            renderFileTabs(context, mouseX, mouseY);
            renderEditor(context, mouseX, mouseY);
            renderStatusBar(context);
            pollResize();
            renderDiagnostics(context, mouseX, mouseY);
            renderSplit(context, mouseX, mouseY);
            if (findMode != FindMode.NONE) {
                renderFindBar(context, mouseX, mouseY);
            }
            if (outlineVisible) {
                renderOutline(context, mouseX, mouseY);
            }
        }

        if (suggestionsVisible && !suggestions.isEmpty() && editor.focused) {
            renderSuggestions(context, mouseX, mouseY);
        }
    }

    // ---- file tabs, status bar, find bar and outline rendering -----------------------------------------------

    private record FileTab(Buffer buffer, Rect rect, Rect close) {
    }

    private List<FileTab> fileTabs() {
        Rect panel = editorRect();
        List<FileTab> tabs = new ArrayList<>();
        int x = panel.x;
        int y = panel.y - FILE_TAB_H;
        int maxX = panel.x + panel.w;
        for (Buffer buffer : SESSION) {
            String label = buffer.name + (buffer.dirty() ? " ●" : "");
            int w = font.width(label) + 20;
            if (x + w > maxX) {
                break;
            }
            Rect rect = new Rect(x, y, w, FILE_TAB_H - 1);
            tabs.add(new FileTab(buffer, rect, new Rect(x + w - 11, y + 2, 9, FILE_TAB_H - 5)));
            x += w + 1;
        }
        return tabs;
    }

    private void renderFileTabs(GuiGraphicsExtractor context, int mouseX, int mouseY) {
        int shown = 0;
        for (FileTab fileTab : fileTabs()) {
            Rect r = fileTab.rect();
            boolean isActive = fileTab.buffer() == active;
            boolean hover = r.contains(mouseX, mouseY);
            context.fill(r.x, r.y, r.x + r.w, r.y + r.h, isActive ? Theme.SURFACE_PRESSED : hover ? Theme.SURFACE_HOVER : Theme.SURFACE);
            if (isActive) {
                context.fill(r.x, r.y + r.h - 1, r.x + r.w, r.y + r.h, Theme.ACCENT);
            }
            String label = fileTab.buffer().name + (fileTab.buffer().dirty() ? " ●" : "");
            context.text(font, label, r.x + 5, r.y + 3, isActive ? Theme.TEXT : Theme.TEXT_MUTED, false);
            boolean closeHover = fileTab.close().contains(mouseX, mouseY);
            context.text(font, "×", fileTab.close().x + 1, r.y + 3, closeHover ? Theme.DANGER : Theme.TEXT_DIM, false);
            shown++;
        }
        if (shown < SESSION.size()) {
            Rect panel = editorRect();
            String more = "+" + (SESSION.size() - shown) + " (Ctrl+Tab)";
            context.text(font, more, panel.x + panel.w - font.width(more) - 2, panel.y - FILE_TAB_H + 3, Theme.TEXT_DIM, false);
        }
    }

    private void renderStatusBar(GuiGraphicsExtractor context) {
        Rect panel = editorRect();
        int y = panel.y + panel.h + 2;
        int lineNo = lineNumberOfCursor() + 1;
        int col = editor.cursor - lineStart(editor.cursor) + 1;
        StringBuilder left = new StringBuilder("Ln " + lineNo + ", Col " + col);
        if (hasSelection()) {
            left.append(" (").append(Math.abs(editor.cursor - editor.selectionAnchor)).append(" selected)");
        }
        left.append("  ·  ").append(inferLanguage(currentScriptName).name().charAt(0))
                .append(inferLanguage(currentScriptName).name().substring(1).toLowerCase(Locale.ROOT));
        left.append("  ·  ").append(splitLines(editor.text).size()).append(" lines");
        left.append("  ·  ").append(active != null && active.dirty() ? "modified" : "saved");
        left.append("  ·  async ").append(scriptRunsAsync(editor.text) ? "on" : "off");
        String leftText = trimToWidth(left.toString(), Math.max(40, panel.w - 8));
        context.text(font, leftText, panel.x + 2, y, Theme.TEXT_MUTED, false);
        int running = ScriptRunner.activeJobs().size();
        String right = (running > 0 ? "● " + running + " running (Shift+F5 stops)   " : "")
                + "F5 run · Ctrl+F find · Ctrl+O outline · Ctrl+E recent · Ctrl+/ comment";
        // The hints only get the room the status text leaves, and are dropped when there is none.
        int room = panel.w - font.width(leftText) - 24;
        if (room >= 80) {
            String fitted = trimToWidth(right, room);
            context.text(font, fitted, panel.x + panel.w - font.width(fitted) - 2, y,
                    running > 0 ? Theme.SUCCESS : Theme.TEXT_DIM, false);
        }
    }

    private Rect findBarRect() {
        Rect code = codeTextRect();
        int w = Math.min(360, code.w - 8);
        int h = findMode == FindMode.REPLACE ? 30 : 16;
        return new Rect(code.x + code.w - w - 4, code.y + 2, w, h);
    }

    private Rect findButton(int index, int row) {
        Rect bar = findBarRect();
        int bw = 18;
        return new Rect(bar.x + bar.w - (index + 1) * (bw + 2) - 2, bar.y + 2 + row * 14, bw, 12);
    }

    private void renderFindBar(GuiGraphicsExtractor context, int mouseX, int mouseY) {
        Rect bar = findBarRect();
        context.fill(bar.x - 1, bar.y - 1, bar.x + bar.w + 1, bar.y + bar.h + 1, Theme.BORDER_STRONG);
        context.fill(bar.x, bar.y, bar.x + bar.w, bar.y + bar.h, Theme.SURFACE_RAISED);
        if (findMode == FindMode.GOTO) {
            String text = "Go to line: " + gotoText + (blinkOn() ? "_" : "");
            context.text(font, text, bar.x + 4, bar.y + 4, Theme.TEXT, false);
            return;
        }
        refreshFindMatches();
        String count = findQuery.isEmpty() ? "" : findMatches.isEmpty() ? "No results"
                : (findCurrent >= 0 ? (findCurrent + 1) + "/" : "") + findMatches.size();
        int fieldRight = findButton(4, 0).x - 4;
        String query = "Find: " + findQuery + (findFocused && !replaceFocused && blinkOn() ? "_" : "");
        context.fill(bar.x + 2, bar.y + 2, fieldRight, bar.y + 14, !replaceFocused && findFocused ? Theme.SURFACE_PRESSED : Theme.INPUT);
        context.text(font, trimToWidth(query, fieldRight - bar.x - 50), bar.x + 4, bar.y + 4, Theme.TEXT, false);
        context.text(font, count, fieldRight - font.width(count) - 2, bar.y + 4, findMatches.isEmpty() && !findQuery.isEmpty() ? Theme.DANGER : Theme.TEXT_MUTED, false);
        drawFindToggle(context, findButton(4, 0), "Aa", sessionCaseSensitive, mouseX, mouseY);
        drawFindToggle(context, findButton(3, 0), "W", sessionWholeWord, mouseX, mouseY);
        drawFindToggle(context, findButton(2, 0), "↑", false, mouseX, mouseY);
        drawFindToggle(context, findButton(1, 0), "↓", false, mouseX, mouseY);
        drawFindToggle(context, findButton(0, 0), "×", false, mouseX, mouseY);
        if (findMode == FindMode.REPLACE) {
            int replaceRight = findButton(1, 1).x - 4;
            String replace = "Replace: " + replaceText + (findFocused && replaceFocused && blinkOn() ? "_" : "");
            context.fill(bar.x + 2, bar.y + 16, replaceRight, bar.y + 28, replaceFocused ? Theme.SURFACE_PRESSED : Theme.INPUT);
            context.text(font, trimToWidth(replace, replaceRight - bar.x - 6), bar.x + 4, bar.y + 18, Theme.TEXT, false);
            drawFindToggle(context, findButton(1, 1), "1", false, mouseX, mouseY);
            drawFindToggle(context, findButton(0, 1), "All", false, mouseX, mouseY);
        }
    }

    private void drawFindToggle(GuiGraphicsExtractor context, Rect r, String label, boolean on, int mouseX, int mouseY) {
        boolean hover = r.contains(mouseX, mouseY);
        context.fill(r.x, r.y, r.x + r.w, r.y + r.h, on ? Theme.ACCENT_PRESSED : hover ? Theme.SURFACE_HOVER : Theme.SURFACE_RAISED);
        context.text(font, label, r.x + (r.w - font.width(label)) / 2, r.y + 2, Theme.TEXT, false);
    }

    private boolean handleFindBarClick(double mx, double my) {
        Rect bar = findBarRect();
        if (!bar.contains(mx, my)) {
            return false;
        }
        findFocused = true;
        if (findMode == FindMode.GOTO) {
            return true;
        }
        if (findButton(4, 0).contains(mx, my)) {
            sessionCaseSensitive = !sessionCaseSensitive;
            findMatchesVersion = -1;
        } else if (findButton(3, 0).contains(mx, my)) {
            sessionWholeWord = !sessionWholeWord;
            findMatchesVersion = -1;
        } else if (findButton(2, 0).contains(mx, my)) {
            findStep(true);
        } else if (findButton(1, 0).contains(mx, my)) {
            findStep(false);
        } else if (findButton(0, 0).contains(mx, my)) {
            closeFind();
        } else if (findMode == FindMode.REPLACE && findButton(1, 1).contains(mx, my)) {
            replaceCurrent();
        } else if (findMode == FindMode.REPLACE && findButton(0, 1).contains(mx, my)) {
            replaceAllMatches();
        } else {
            replaceFocused = findMode == FindMode.REPLACE && my >= bar.y + 15;
        }
        return true;
    }

    private Rect outlineRect() {
        Rect code = codeTextRect();
        int w = Math.min(300, code.w - 20);
        int rows = Math.clamp(outlineItems.size(), 1, 12);
        return new Rect(code.x + (code.w - w) / 2, code.y + 6, w, 16 + rows * SUGGESTION_ROW_H + 4);
    }

    private void renderOutline(GuiGraphicsExtractor context, int mouseX, int mouseY) {
        Rect r = outlineRect();
        context.fill(r.x - 1, r.y - 1, r.x + r.w + 1, r.y + r.h + 1, Theme.BORDER_STRONG);
        context.fill(r.x, r.y, r.x + r.w, r.y + r.h, Theme.SURFACE_RAISED);
        context.text(font, (recentMode ? "Recent files: " : "Go to symbol: ") + outlineQuery + (blinkOn() ? "_" : ""), r.x + 4, r.y + 4, Theme.TEXT, false);
        if (outlineItems.isEmpty()) {
            context.text(font, "Nothing found", r.x + 4, r.y + 18, Theme.TEXT_DIM, false);
            return;
        }
        int rows = Math.clamp(outlineItems.size(), 1, 12);
        int first = Math.clamp(outlineSelected - rows + 1, 0, Math.max(0, outlineItems.size() - rows));
        for (int i = 0; i < rows && first + i < outlineItems.size(); i++) {
            ScriptOutline.Symbol symbol = outlineItems.get(first + i);
            int y = r.y + 16 + i * SUGGESTION_ROW_H;
            boolean selected = first + i == outlineSelected;
            boolean hover = mouseX >= r.x && mouseX < r.x + r.w && mouseY >= y && mouseY < y + SUGGESTION_ROW_H;
            if (selected || hover) {
                context.fill(r.x + 1, y, r.x + r.w - 1, y + SUGGESTION_ROW_H, selected ? SELECTION : Theme.SURFACE_HOVER);
            }
            if (recentMode) {
                context.text(font, symbol.name(), r.x + 4, y + 1, symbol.name().equals(currentScriptName) ? Theme.ACCENT_TEXT : Theme.TEXT, false);
                context.text(font, symbol.kind(), r.x + r.w - font.width(symbol.kind()) - 4, y + 1, Theme.TEXT_DIM, false);
                continue;
            }
            context.text(font, symbol.kind(), r.x + 4, y + 1, ScriptSyntax.color(ScriptSyntax.Kind.KEYWORD), false);
            context.text(font, symbol.name(), r.x + 8 + font.width("const val"), y + 1, ScriptSyntax.color(ScriptSyntax.Kind.FUNCTION), false);
            String line = ":" + (symbol.line() + 1);
            context.text(font, line, r.x + r.w - font.width(line) - 4, y + 1, Theme.TEXT_DIM, false);
        }
    }

    private boolean handleOutlineClick(double mx, double my) {
        Rect r = outlineRect();
        if (!r.contains(mx, my)) {
            outlineVisible = false;
            return false;
        }
        int rows = Math.clamp(outlineItems.size(), 1, 12);
        int first = Math.clamp(outlineSelected - rows + 1, 0, Math.max(0, outlineItems.size() - rows));
        int row = (int) ((my - (r.y + 16)) / SUGGESTION_ROW_H);
        if (row >= 0 && row < rows) {
            jumpToOutlineItem(first + row);
        }
        return true;
    }

    private void drawTabs(GuiGraphicsExtractor context, int mouseX, int mouseY) {
        Rect tabs = tabsArea();
        context.fill(tabs.x, tabs.y, tabs.x + tabs.w, tabs.y + tabs.h, Theme.SIDEBAR);
        context.fill(tabs.x, tabs.y + tabs.h - 1, tabs.x + tabs.w, tabs.y + tabs.h, Theme.DIVIDER);
        UiTab[] values = visibleTabs();
        renderBackButton(context, mouseX, mouseY);
        for (int i = 0; i < values.length; i++) {
            int x = tabs.x + i * tabW();
            boolean active = values[i] == tab;
            boolean hover = mouseX >= x && mouseX < x + tabW() && mouseY >= tabs.y && mouseY < tabs.y + tabs.h;
            int bg = active ? Theme.SURFACE_PRESSED : (hover ? Theme.SURFACE_HOVER : Theme.SIDEBAR);
            context.fill(x + 1, tabs.y + 1, x + tabW() - 1, tabs.y + tabs.h - 1, bg);
            if (active) {
                context.fill(x + 1, tabs.y + tabs.h - 2, x + tabW() - 1, tabs.y + tabs.h, Theme.ACCENT);
            }
            context.centeredText(font, Component.literal(switch (values[i]) {
                        case MAIN -> "Editor";
                        case DOCS -> "Docs";
                    }),
                    x + tabW() / 2, tabs.y + 7, active ? Theme.TEXT : (hover ? Theme.TEXT : Theme.TEXT_MUTED));
        }
    }

    private void renderBackButton(GuiGraphicsExtractor context, int mouseX, int mouseY) {
        Rect back = backButton();
        boolean hover = back.contains(mouseX, mouseY);
        context.fill(back.x, back.y + 1, back.x + back.w, back.y + back.h - 1, hover ? Theme.SURFACE_HOVER : Theme.SIDEBAR);
        context.centeredText(font, Component.literal("◀ Script list"), back.x + back.w / 2, back.y + 7,
                hover ? Theme.TEXT : Theme.TEXT_MUTED);
    }

    private void renderMainHeader(GuiGraphicsExtractor context, int mouseX, int mouseY) {
        Rect header = mainHeaderRect();
        context.fill(header.x, header.y, header.x + header.w, header.y + header.h, Theme.SURFACE);
        Rect[] buttons = headerButtons();
        int labelRight = header.x + header.w - 4;
        for (Rect r : buttons) {
            if (r.w > 0) {
                labelRight = Math.min(labelRight, r.x - 8);
            }
        }
        String dirty = active != null && active.dirty() ? " ●" : "";
        String full = currentScriptName + dirty + " [" + inferLanguage(currentScriptName).name().toLowerCase(Locale.ROOT) + "]  Undo: "
                + undo.size() + "  Redo: " + redo.size();
        String label = font.width(full) <= labelRight - header.x - 8 ? full : currentScriptName + dirty;
        context.text(font, trimToWidth(label, Math.max(20, labelRight - header.x - 8)), header.x + 8, header.y + 7, Theme.TEXT);
        if (buttons[0].w > 0) {
            drawButton(context, buttons[0], "Save", mouseX, mouseY);
        }
        if (buttons[1].w > 0) {
            drawPrimaryButton(context, buttons[1], "▶ Run", mouseX, mouseY);
        }
        if (buttons[2].w > 0) {
            drawButton(context, buttons[2], "Validate", mouseX, mouseY);
        }
        if (buttons[3].w > 0) {
            drawButton(context, buttons[3], "Async:" + (scriptRunsAsync(editor.text) ? "ON" : "OFF"), mouseX, mouseY);
        }
    }

    private void renderEditor(GuiGraphicsExtractor context, int mouseX, int mouseY) {
        Rect panel = editorRect();
        Rect gutter = gutterRect(panel);
        Rect code = codeTextRect(panel, gutter);
        context.fill(panel.x, panel.y, panel.x + panel.w, panel.y + panel.h, editor.focused ? Theme.INPUT : Theme.SIDEBAR);
        context.fill(gutter.x, gutter.y, gutter.x + gutter.w, gutter.y + gutter.h, Theme.SIDEBAR);
        context.fill(gutter.x + gutter.w, panel.y, gutter.x + gutter.w + 1, panel.y + panel.h, Theme.BORDER);

        List<String> lines = splitLines(editor.text);
        int visible = Math.max(1, (code.h - 6) / CODE_LINE_H);
        int maxScroll = Math.max(0, lines.size() - visible);
        editor.scrollLine = Math.clamp(editor.scrollLine, 0, maxScroll);

        drawFindMatches(context, code, lines);
        drawSelection(context, code, lines);
        drawCurrentLineHighlight(context, code);

        List<ScriptSyntax.State> states = syntaxStates(lines);
        Set<Integer> errorLines = new HashSet<>();
        for (Diagnostic d : diagnostics) {
            errorLines.add(Math.max(1, d.line()) - 1);
        }
        int cursorLine = lineNumberOfCursor();
        String language = inferLanguage(currentScriptName).name();
        String hoverMessage = null;
        int y = code.y + 3;
        for (int lineIdx = editor.scrollLine; lineIdx < lines.size(); lineIdx++) {
            if (y > code.y + code.h - CODE_LINE_H) {
                break;
            }
            String line = lines.get(lineIdx);
            String n = Integer.toString(lineIdx + 1);
            boolean error = errorLines.contains(lineIdx);
            if (error) {
                context.fill(gutter.x + 1, y, gutter.x + 3, y + 9, Theme.DANGER);
                if (mouseX >= gutter.x && mouseX < gutter.x + gutter.w && mouseY >= y && mouseY < y + CODE_LINE_H) {
                    hoverMessage = diagnosticMessageForLine(lineIdx);
                }
            }
            context.text(font, n, gutter.x + gutter.w - 4 - font.width(n), y,
                    error ? Theme.DANGER : lineIdx == cursorLine ? Theme.TEXT : Theme.TEXT_DIM, false);
            ScriptSyntax.State start = lineIdx < states.size() ? states.get(lineIdx) : ScriptSyntax.State.CODE;
            drawSyntaxLine(context, line, code.x + 4 - editor.viewLeft, y, ScriptSyntax.line(line, language, start));
            y += CODE_LINE_H;
        }
        drawIndentGuides(context, code, lines);

        highlightErrorSpans(context, code);
        highlightMatchingBracket(context, code);

        if (editor.focused && blinkOn()) {
            int[] p = cursorPixel(code, editor.cursor);
            context.fill(p[0], p[1], p[0] + 1, p[1] + 9, Theme.TEXT);
        }
        if (hoverMessage != null) {
            int w = Math.min(font.width(hoverMessage) + 8, ox + rw - mouseX - 12);
            context.fill(mouseX + 7, mouseY + 3, mouseX + 9 + w, mouseY + 19, Theme.DANGER);
            context.fill(mouseX + 8, mouseY + 4, mouseX + 8 + w, mouseY + 18, Theme.SURFACE_RAISED);
            context.text(font, trimToWidth(hoverMessage, w - 6), mouseX + 11, mouseY + 7, 0xFFFFB0B0, false);
        }
    }

    private String diagnosticMessageForLine(int zeroBasedLine) {
        for (Diagnostic d : diagnostics) {
            if (Math.max(1, d.line()) - 1 == zeroBasedLine) {
                return d.message();
            }
        }
        return null;
    }

    /** Block-comment / multi-line string state at the start of each line, recomputed only after edits. */
    private List<ScriptSyntax.State> syntaxStates(List<String> lines) {
        if (cachedStatesVersion != editVersion || cachedStatesBuffer != active || cachedStates.size() != lines.size()) {
            cachedStates = ScriptSyntax.startStates(lines, inferLanguage(currentScriptName).name());
            cachedStatesVersion = editVersion;
            cachedStatesBuffer = active;
        }
        return cachedStates;
    }

    private void drawSyntaxLine(GuiGraphicsExtractor context, String line, int x, int y, ScriptSyntax.LineResult result) {
        int drawX = x;
        int pos = 0;
        for (ScriptSyntax.Span span : result.spans()) {
            if (span.start() > pos) {
                String gap = line.substring(pos, span.start());
                context.text(font, gap, drawX, y, ScriptSyntax.color(ScriptSyntax.Kind.PLAIN), false);
                drawX += font.width(gap);
            }
            String part = line.substring(span.start(), Math.min(span.end(), line.length()));
            context.text(font, part, drawX, y, ScriptSyntax.color(span.kind()), false);
            drawX += font.width(part);
            pos = Math.min(span.end(), line.length());
        }
        if (pos < line.length()) {
            context.text(font, line.substring(pos), drawX, y, ScriptSyntax.color(ScriptSyntax.Kind.PLAIN), false);
        }
    }

    /** Faint vertical lines at each 4-space indent level of the visible lines. */
    private void drawIndentGuides(GuiGraphicsExtractor context, Rect code, List<String> lines) {
        int spaceW = Math.max(1, font.width("    "));
        int y = code.y + 3;
        for (int lineIdx = editor.scrollLine; lineIdx < lines.size(); lineIdx++) {
            if (y > code.y + code.h - CODE_LINE_H) {
                break;
            }
            String line = lines.get(lineIdx);
            int indent = 0;
            while (indent < line.length() && line.charAt(indent) == ' ') {
                indent++;
            }
            if (line.isBlank()) {
                indent = 0;
            }
            for (int level = 1; level * 4 <= indent; level++) {
                int gx = code.x + 4 + (level - 1) * spaceW - editor.viewLeft;
                if (gx > code.x) {
                    context.fill(gx, y, gx + 1, y + CODE_LINE_H, 0x18FFFFFF);
                }
            }
            y += CODE_LINE_H;
        }
    }

    private void drawFindMatches(GuiGraphicsExtractor context, Rect code, List<String> lines) {
        if (findMode == FindMode.NONE || findMode == FindMode.GOTO || findQuery.isEmpty()) {
            return;
        }
        refreshFindMatches();
        if (findMatches.isEmpty()) {
            return;
        }
        int firstVisible = editor.scrollLine;
        int lastVisible = firstVisible + Math.max(1, (code.h - 6) / CODE_LINE_H);
        int offset = 0;
        int lineIdx = 0;
        int matchIdx = 0;
        while (lineIdx < lines.size() && lineIdx <= lastVisible && matchIdx < findMatches.size()) {
            String line = lines.get(lineIdx);
            int lineEndOffset = offset + line.length();
            while (matchIdx < findMatches.size() && findMatches.get(matchIdx).start() <= lineEndOffset) {
                TextSearch.Match match = findMatches.get(matchIdx);
                if (match.start() >= offset && lineIdx >= firstVisible) {
                    int s = match.start() - offset;
                    int e = Math.min(match.end() - offset, line.length());
                    int y = code.y + 3 + (lineIdx - editor.scrollLine) * CODE_LINE_H;
                    int sx = code.x + 4 + font.width(line.substring(0, s)) - editor.viewLeft;
                    int ex = code.x + 4 + font.width(line.substring(0, e)) - editor.viewLeft;
                    context.fill(sx, y, Math.max(sx + 2, ex), y + 9, matchIdx == findCurrent ? 0x90E5A00D : 0x50E5C07B);
                }
                matchIdx++;
            }
            offset = lineEndOffset + 1;
            lineIdx++;
        }
    }

    private void ensureSuggestionVisible() {
        int visible = Math.clamp(visibleSuggestions.size(), 1, 8);
        if (suggestionSelected < suggestionScroll) {
            suggestionScroll = suggestionSelected;
        } else if (suggestionSelected >= suggestionScroll + visible) {
            suggestionScroll = suggestionSelected - visible + 1;
        }
        int maxScroll = Math.max(0, visibleSuggestions.size() - visible);
        suggestionScroll = Math.clamp(suggestionScroll, 0, maxScroll);
    }

    private String problemsLabel() {
        return "Problems (" + diagnostics.size() + ")";
    }

    private String[] panelLabels() {
        return new String[]{problemsLabel(), consoleLabel(), "Chat", "Usages (" + usageHits.size() + ")"};
    }

    private int panelTabX(Rect panel, int index) {
        String[] labels = panelLabels();
        int x = panel.x + 6;
        for (int i = 0; i < index; i++) {
            x += font.width(labels[i]) + 12;
        }
        return x;
    }

    private int panelTabIndex() {
        return !consoleTab ? 0 : usagesTab ? 3 : chatTab ? 2 : 1;
    }

    private void selectPanelTab(int index) {
        consoleTab = index > 0;
        chatTab = index == 2;
        usagesTab = index == 3;
    }

    private String consoleLabel() {
        return "Console (" + ScriptConsole.size() + ")";
    }

    /** Wraps every console line to {@code width}: the time stamp starts a line, the rest is indented under it. */
    private void rebuildConsoleRows(List<TermLine> lines, int width) {
        java.text.SimpleDateFormat time = new java.text.SimpleDateFormat("HH:mm:ss");
        List<ConsoleRow> rows = new ArrayList<>();
        for (int i = 0; i < lines.size(); i++) {
            TermLine line = lines.get(i);
            int color = line.color();
            String prefix = line.timeMs() < 0 ? "" : time.format(new java.util.Date(line.timeMs())) + "  ";
            int indent = line.timeMs() < 0 ? font.width("    ") : font.width(prefix);
            boolean first = true;
            for (String paragraph : line.text().split("\\R", -1)) {
                String rest = paragraph;
                do {
                    String part = font.plainSubstrByWidth(rest, Math.max(20, width - indent));
                    if (part.isEmpty() && !rest.isEmpty()) {
                        part = rest.substring(0, 1);
                    }
                    rows.add(new ConsoleRow(i, first ? prefix + part : part, color, first));
                    first = false;
                    rest = rest.substring(part.length());
                } while (!rest.isEmpty());
            }
        }
        consoleRows = rows;
    }

    private void renderConsole(GuiGraphicsExtractor context, Rect panel) {
        int rows = Math.max(1, (listH(panel)) / DIAG_ROW_H);
        int textW = panel.w - 12 - 8;
        int kind = usagesTab ? 2 : chatTab ? 1 : 0;
        long version = usagesTab ? usagesVersion : chatTab ? ChatTerminalLog.version() : ScriptConsole.version();
        if (version != consoleRowsVersion || textW != consoleRowsWidth || kind != consoleRowsKind) {
            termLines = usagesTab ? usageTermLines() : chatTab ? chatTermLines() : consoleTermLines();
            rebuildConsoleRows(termLines, textW);
            consoleRowsVersion = version;
            consoleRowsWidth = textW;
            consoleRowsKind = kind;
            consoleSeenVersion = -1; // follow the newest line after switching tab or resizing
        }
        List<TermLine> lines = termLines;
        int maxScroll = Math.max(0, consoleRows.size() - rows);
        if (version != consoleSeenVersion) {
            consoleSeenVersion = version;
            consoleScroll = maxScroll; // follow new output
        }
        consoleScroll = Math.clamp(consoleScroll, 0, maxScroll);
        int indent = usagesTab ? font.width("    ") : font.width("00:00:00  ");
        consoleScroll = consoleBar.drag(panel.y + 16, listH(panel), barThumbH(rows, consoleRows.size(), listH(panel)), maxScroll, consoleScroll);
        if (lines.isEmpty()) {
            String hint = usagesTab ? "Shift+F12 on a name lists where it is used. F12 or Ctrl+click jumps to its definition."
                    : chatTab ? "Chat and commands show here. Type below and press Enter; start with / for a command."
                    : "m0.print(...) output, run results and script errors appear here. Ctrl+Shift+R runs the selection.";
            context.text(font, trimToWidth(hint, panel.w - 12), panel.x + 6, panel.y + 18, Theme.TEXT_DIM, false);
            if (chatTab) {
                renderChatInput(context, panel);
            }
            return;
        }
        for (int i = 0; i < rows && consoleScroll + i < consoleRows.size(); i++) {
            ConsoleRow row = consoleRows.get(consoleScroll + i);
            int x = panel.x + 6 + (row.first() ? 0 : indent);
            context.text(font, row.text(), x, panel.y + 16 + i * DIAG_ROW_H + 1, row.color(), false);
        }
        drawPanelBar(context, panel, rows, consoleRows.size(), consoleScroll, consoleBar);
        if (chatTab) {
            renderChatInput(context, panel);
        }
    }

    private List<TermLine> consoleTermLines() {
        List<TermLine> out = new ArrayList<>();
        for (ScriptConsole.Line line : ScriptConsole.lines()) {
            int color = switch (line.level()) {
                case ERROR -> 0xFFFF9D9D;
                case RESULT -> Theme.SUCCESS;
                case INFO -> Theme.TEXT;
            };
            out.add(new TermLine(line.timeMs(), line.text(), color));
        }
        return out;
    }

    private List<TermLine> usageTermLines() {
        List<TermLine> out = new ArrayList<>();
        for (UsageHit hit : usageHits) {
            out.add(new TermLine(-1, hit.file() + ":" + hit.line() + "  " + hit.text().strip(), Theme.TEXT));
        }
        return out;
    }

    // ---- go to definition and usages ---------------------------------------------------------------------------

    private static boolean isWordChar(char c) {
        return Character.isLetterOrDigit(c) || c == '_' || c == '$';
    }

    /** The identifier around {@code index}, or "" when the cursor is not on one. */
    private static String wordAt(String text, int index) {
        int start = Math.clamp(index, 0, text.length());
        int end = start;
        while (start > 0 && isWordChar(text.charAt(start - 1))) {
            start--;
        }
        while (end < text.length() && isWordChar(text.charAt(end))) {
            end++;
        }
        return text.substring(start, end);
    }

    /** The module path in a string on the cursor's line: from "x", require("x"), m0.run("x"), m0.load("x"). */
    private String modulePathOnLine(String line, int column) {
        java.util.regex.Matcher m = java.util.regex.Pattern
                .compile("(?:from\\s+|require\\(\\s*|m0\\s*\\.\\s*(?:run|load)\\(\\s*|import\\s+)[\"']([^\"']+)[\"']").matcher(line);
        while (m.find()) {
            if (column >= m.start(1) - 1 && column <= m.end(1) + 1) {
                return m.group(1);
            }
        }
        return null;
    }

    private int cursorLine() {
        int line = 0;
        for (int i = 0; i < Math.min(editor.cursor, editor.text.length()); i++) {
            if (editor.text.charAt(i) == '\n') {
                line++;
            }
        }
        return line;
    }

    /** Opens {@code file} (a script path) and puts the cursor at the 1-based line and column. */
    private void openLocation(String file, int line, int column) {
        if (!file.equals(currentScriptName)) {
            openScriptByName(file);
        }
        jumpToDiagnostic(new Diagnostic("INFO", file, line, column, ""));
        editor.scrollLine = Math.max(0, line - 4);
        clampEditor();
    }

    /** F12 / Ctrl+click: opens an imported script, or jumps to where the name under the cursor is defined. */
    private void goToDefinition() {
        List<String> lines = splitLines(editor.text);
        int lineIndex = Math.min(cursorLine(), Math.max(0, lines.size() - 1));
        String line = lines.isEmpty() ? "" : lines.get(lineIndex);
        int lineStart = 0;
        for (int i = 0; i < lineIndex; i++) {
            lineStart += lines.get(i).length() + 1;
        }
        int column = editor.cursor - lineStart;
        String path = modulePathOnLine(line, column);
        if (path != null) {
            try {
                String ext = ScriptTypes.isJavaScript(currentScriptName) ? ScriptTypes.JAVASCRIPT_EXT
                        : ScriptTypes.isKotlin(currentScriptName) ? ScriptTypes.KOTLIN_EXT : ScriptTypes.GROOVY_EXT;
                String resolved = ScriptStorage.resolveModule(currentScriptName, path, ext);
                if (ScriptStorage.exists(resolved)) {
                    openScriptByName(resolved);
                    editor.cursor = 0;
                    editor.selectionAnchor = -1;
                    editor.focused = true;
                    return;
                }
                outputText = "No script at " + resolved;
                return;
            } catch (IOException e) {
                outputText = e.getMessage();
                return;
            }
        }
        String word = wordAt(editor.text, editor.cursor);
        if (word.isEmpty()) {
            outputText = "Put the cursor on a name (or an import path) first.";
            return;
        }
        // 1. defined in this file
        for (ScriptOutline.Symbol symbol : ScriptOutline.symbols(editor.text, inferLanguage(currentScriptName).name())) {
            if (symbol.name().equals(word) && symbol.line() != lineIndex) {
                openLocation(currentScriptName, symbol.line() + 1, symbol.column() + 1);
                outputText = "Definition of " + word + " in this file.";
                return;
            }
        }
        // 2. defined in another script: ones this file mentions come first
        String best = null;
        int bestLine = 0;
        int bestColumn = 0;
        int matches = 0;
        boolean bestImported = false;
        for (String name : ScriptStorage.listScripts()) {
            if (name.equals(currentScriptName)) {
                continue;
            }
            String text = textOf(name);
            if (text == null) {
                continue;
            }
            for (ScriptOutline.Symbol symbol : ScriptOutline.symbols(text, inferLanguage(name).name())) {
                if (symbol.name().equals(word)) {
                    matches++;
                    String baseName = name.substring(name.lastIndexOf('/') + 1);
                    baseName = baseName.contains(".") ? baseName.substring(0, baseName.lastIndexOf('.')) : baseName;
                    boolean imported = editor.text.contains(baseName);
                    if (best == null || (imported && !bestImported)) {
                        best = name;
                        bestLine = symbol.line() + 1;
                        bestColumn = symbol.column() + 1;
                        bestImported = imported;
                    }
                }
            }
        }
        if (best == null) {
            outputText = "No definition found for " + word + ".";
            return;
        }
        openLocation(best, bestLine, bestColumn);
        outputText = "Definition of " + word + " in " + best + (matches > 1 ? " (" + matches + " matches, Shift+F12 lists uses)" : "");
    }

    /** The text of a script: an open file's unsaved text, else what is on disk; null when unreadable. */
    private String textOf(String name) {
        Buffer open = findBuffer(name);
        if (open != null) {
            return open == active ? editor.text : open.state.text;
        }
        try {
            return normalize(ScriptStorage.readScript(name));
        } catch (IOException e) {
            return null;
        }
    }

    /** Shift+F12: every whole-word use of the name under the cursor in all scripts, listed in the Usages tab. */
    private void findUsages() {
        String word = wordAt(editor.text, editor.cursor);
        if (word.isEmpty()) {
            outputText = "Put the cursor on a name first.";
            return;
        }
        List<UsageHit> hits = new ArrayList<>();
        java.util.LinkedHashSet<String> names = new java.util.LinkedHashSet<>(ScriptStorage.listScripts());
        for (Buffer open : SESSION) {
            names.add(open.name);
        }
        for (String name : names) {
            String text = textOf(name);
            if (text == null) {
                continue;
            }
            List<String> lines = splitLines(text);
            int offset = 0;
            for (int i = 0; i < lines.size(); i++) {
                String line = lines.get(i);
                for (TextSearch.Match m : TextSearch.findAll(line, word, true, true)) {
                    hits.add(new UsageHit(name, i + 1, m.start() + 1, line));
                    if (hits.size() >= 500) {
                        break;
                    }
                }
                offset += line.length() + 1;
                if (hits.size() >= 500) {
                    break;
                }
            }
            if (hits.size() >= 500) {
                break;
            }
        }
        usageHits = hits;
        usageWord = word;
        usagesVersion++;
        selectPanelTab(3);
        outputText = hits.isEmpty() ? "No uses of " + word + "." : hits.size() + " use(s) of " + word + (hits.size() >= 500 ? " (first 500)" : "");
    }

    private List<TermLine> chatTermLines() {
        List<TermLine> out = new ArrayList<>();
        for (ChatTerminalLog.Line line : ChatTerminalLog.lines()) {
            out.add(new TermLine(line.timeMs(), line.text(),
                    line.kind() == ChatTerminalLog.Kind.SENT ? Theme.ACCENT_TEXT : Theme.TEXT));
        }
        return out;
    }

    private Rect chatInputRect(Rect panel) {
        return new Rect(panel.x + 4, panel.y + panel.h - CHAT_INPUT_H - 1, panel.w - 8, CHAT_INPUT_H);
    }

    /** Starts (or collects) the completion request for the input line while it is a command. */
    private void updateChatSuggestions() {
        if (!chatFocused || !chatInput.startsWith("/") || minecraft == null || minecraft.player == null) {
            chatSuggestions = List.of();
            chatSuggestFuture = null;
            chatSuggestFor = "";
            return;
        }
        if (!chatInput.equals(chatSuggestFor) && !(chatSuggestIndex >= 0 && !chatSuggestBase.isEmpty() && chatSuggestionApplied())) {
            try {
                var connection = minecraft.player.connection;
                var dispatcher = connection.getCommands();
                com.mojang.brigadier.StringReader reader = new com.mojang.brigadier.StringReader(chatInput);
                reader.skip(); // the leading '/'
                var parse = dispatcher.parse(reader, connection.getSuggestionsProvider());
                chatSuggestFuture = dispatcher.getCompletionSuggestions(parse, chatInput.length());
            } catch (RuntimeException e) {
                chatSuggestFuture = null;
            }
            chatSuggestFor = chatInput;
            chatSuggestions = List.of();
            chatSuggestIndex = -1;
            chatSuggestBase = chatInput;
        }
        if (chatSuggestFuture != null && chatSuggestFuture.isDone() && chatSuggestions.isEmpty()) {
            try {
                var result = chatSuggestFuture.getNow(null);
                if (result != null && !result.isEmpty()) {
                    List<String> texts = new ArrayList<>();
                    for (var suggestion : result.getList()) {
                        texts.add(suggestion.getText());
                        if (texts.size() >= 40) {
                            break;
                        }
                    }
                    chatSuggestions = texts;
                    chatSuggestStart = result.getRange().getStart();
                    chatSuggestEnd = result.getRange().getEnd();
                }
            } catch (RuntimeException ignored) {
                chatSuggestions = List.of();
            }
            chatSuggestFuture = null;
        }
    }

    /** True while the input still holds the text a Tab put there (so cycling goes on instead of starting over). */
    private boolean chatSuggestionApplied() {
        return chatSuggestIndex >= 0 && chatSuggestIndex < chatSuggestions.size()
                && chatInput.equals(chatSuggestBase.substring(0, chatSuggestStart) + chatSuggestions.get(chatSuggestIndex)
                + chatSuggestBase.substring(Math.min(chatSuggestEnd, chatSuggestBase.length())));
    }

    private void cycleChatSuggestion(boolean backwards) {
        if (chatSuggestions.isEmpty()) {
            return;
        }
        int size = chatSuggestions.size();
        chatSuggestIndex = chatSuggestIndex < 0 ? (backwards ? size - 1 : 0) : Math.floorMod(chatSuggestIndex + (backwards ? -1 : 1), size);
        String base = chatSuggestBase;
        chatInput = base.substring(0, Math.min(chatSuggestStart, base.length())) + chatSuggestions.get(chatSuggestIndex)
                + base.substring(Math.min(chatSuggestEnd, base.length()));
    }

    private void renderChatInput(GuiGraphicsExtractor context, Rect panel) {
        updateChatSuggestions();
        Rect r = chatInputRect(panel);
        if (!chatSuggestions.isEmpty() && chatFocused) {
            // A strip of the candidates just above the input line; the Tab-selected one is bright.
            int y = r.y - 12;
            context.fill(r.x, y, r.x + r.w, y + 11, 0xF0181E2A);
            int x = r.x + 4;
            for (int i = 0; i < chatSuggestions.size(); i++) {
                String text = chatSuggestions.get(i);
                int w = font.width(text);
                if (x + w > r.x + r.w - 8) {
                    context.text(font, "…", x, y + 2, Theme.TEXT_DIM, false);
                    break;
                }
                context.text(font, text, x, y + 2, i == chatSuggestIndex ? Theme.ACCENT_TEXT : Theme.TEXT_MUTED, false);
                x += w + 8;
            }
        }
        context.fill(r.x, r.y, r.x + r.w, r.y + r.h, chatFocused ? Theme.SURFACE_PRESSED : Theme.INPUT);
        String shown = chatInput.isEmpty() && !chatFocused ? "Click to chat or run a /command" : chatInput;
        String prompt = "> ";
        String fitted = font.plainSubstrByWidth(shown, Math.max(20, r.w - 12 - font.width(prompt)), true);
        context.text(font, prompt + fitted, r.x + 4, r.y + 3, chatInput.isEmpty() ? Theme.TEXT_DIM : Theme.TEXT, false);
        if (chatFocused && blinkOn()) {
            int cx = r.x + 4 + font.width(prompt + fitted);
            context.fill(cx, r.y + 2, cx + 1, r.y + r.h - 2, Theme.TEXT);
        }
    }

    private void sendChatInput() {
        String text = chatInput.strip();
        if (text.isEmpty()) {
            return;
        }
        ChatTerminalLog.send(minecraft, text);
        if (SENT_HISTORY.isEmpty() || !SENT_HISTORY.getLast().equals(text)) {
            SENT_HISTORY.add(text);
            if (SENT_HISTORY.size() > 100) {
                SENT_HISTORY.removeFirst();
            }
        }
        chatInput = "";
        chatHistoryIndex = -1;
        chatSuggestions = List.of();
        chatSuggestFor = "";
        chatSuggestIndex = -1;
    }

    /** Typing into the Chat tab's input line; true when the key was used. */
    private boolean handleChatKey(int key, boolean ctrl) {
        if (key == InputConstants.KEY_ESCAPE) {
            chatFocused = false;
            return true;
        }
        if (key == InputConstants.KEY_RETURN || key == InputConstants.KEY_NUMPADENTER) {
            sendChatInput();
            return true;
        }
        if (key == InputConstants.KEY_TAB) {
            cycleChatSuggestion(isShiftDown());
            return true;
        }
        if (key == InputConstants.KEY_BACKSPACE) {
            if (!chatInput.isEmpty()) {
                chatInput = chatInput.substring(0, chatInput.length() - 1);
            }
            return true;
        }
        if (key == InputConstants.KEY_UP || key == InputConstants.KEY_DOWN) {
            if (!SENT_HISTORY.isEmpty()) {
                int next = chatHistoryIndex < 0 ? SENT_HISTORY.size() : chatHistoryIndex;
                next = Math.clamp(next + (key == InputConstants.KEY_UP ? -1 : 1), 0, SENT_HISTORY.size());
                chatHistoryIndex = next == SENT_HISTORY.size() ? -1 : next;
                chatInput = chatHistoryIndex < 0 ? "" : SENT_HISTORY.get(chatHistoryIndex);
            }
            return true;
        }
        if (ctrl && key == InputConstants.KEY_V && minecraft != null) {
            chatInput += minecraft.keyboardHandler.getClipboard().replace('\n', ' ');
            return true;
        }
        // Everything else is swallowed so the editor does not act on keys meant for the input line.
        return !ctrl;
    }

    /** Height of the panel's list: the Chat tab keeps a row at the bottom for the input line. */
    private int listH(Rect panel) {
        return panel.h - 18 - (chatTab ? CHAT_INPUT_H : 0);
    }

    private static int barThumbH(int visible, int total, int trackH) {
        return Math.max(10, trackH * visible / Math.max(1, total));
    }

    /** The scrollbar of the Problems/Console list, drawn inside the panel's right edge. */
    private void drawPanelBar(GuiGraphicsExtractor context, Rect panel, int visible, int total, int scroll, me.m0dii.gui.local.ScrollbarDrag drag) {
        if (total <= visible) {
            return;
        }
        int trackY = panel.y + 16;
        int trackH = listH(panel);
        int thumbH = barThumbH(visible, total, trackH);
        int thumbY = trackY + (trackH - thumbH) * scroll / Math.max(1, total - visible);
        int x = panel.x + panel.w - 6;
        context.fill(x, trackY, x + 3, trackY + trackH, Theme.DIVIDER);
        context.fill(x, thumbY, x + 3, thumbY + thumbH, me.m0dii.gui.local.ScrollbarDrag.thumbColor(drag.active(), x, thumbY, 3, thumbH));
    }

    /** A press on the panel's scrollbar: grab the thumb, or jump when the track was clicked. */
    private boolean pressPanelBar(double mouseY, double mouseX) {
        Rect panel = diagnosticsRect();
        int rows = Math.max(1, (listH(panel)) / DIAG_ROW_H);
        int total = consoleTab ? consoleRows.size() : diagnostics.size();
        if (total <= rows || mouseX < panel.x + panel.w - 10 || mouseX >= panel.x + panel.w
                || mouseY < panel.y + 16 || mouseY >= panel.y + panel.h) {
            return false;
        }
        int trackY = panel.y + 16;
        int trackH = listH(panel);
        int thumbH = barThumbH(rows, total, trackH);
        int scroll = consoleTab ? consoleScroll : diagnosticsScroll;
        int thumbY = trackY + (trackH - thumbH) * scroll / Math.max(1, total - rows);
        me.m0dii.gui.local.ScrollbarDrag drag = consoleTab ? consoleBar : problemsBar;
        int next = drag.pressAndScroll(mouseY, trackY, trackH, thumbH, thumbY, total - rows);
        if (consoleTab) {
            consoleScroll = next;
        } else {
            diagnosticsScroll = next;
        }
        return true;
    }

    private void renderDiagnostics(GuiGraphicsExtractor context, int mouseX, int mouseY) {
        Rect panel = diagnosticsRect();
        context.fill(panel.x, panel.y, panel.x + panel.w, panel.y + panel.h, Theme.SURFACE);
        String[] labels = panelLabels();
        int active = panelTabIndex();
        for (int i = 0; i < labels.length; i++) {
            int x = panelTabX(panel, i);
            context.text(font, labels[i], x, panel.y + 4, i == active ? Theme.TEXT : Theme.TEXT_DIM);
            if (i == active) {
                context.fill(x, panel.y + 13, x + font.width(labels[i]), panel.y + 14, Theme.ACCENT);
            }
        }
        int outputX = panelTabX(panel, labels.length) + 2;
        if (!outputText.isBlank()) {
            context.text(font, trimToWidth(outputText, Math.max(40, panel.x + panel.w - outputX - 6)), outputX, panel.y + 4, Theme.TEXT_MUTED, false);
        }
        if (consoleTab) {
            String clear = "Clear";
            int clearX = panel.x + panel.w - font.width(clear) - 6;
            boolean hoverClear = mouseX >= clearX && mouseY >= panel.y && mouseY < panel.y + 14;
            context.text(font, clear, clearX, panel.y + 4, hoverClear ? Theme.TEXT : Theme.TEXT_MUTED, false);
            renderConsole(context, panel);
            return;
        }

        int rows = Math.max(1, (listH(panel)) / DIAG_ROW_H);
        int maxScroll = Math.max(0, diagnostics.size() - rows);
        diagnosticsScroll = Math.clamp(diagnosticsScroll, 0, maxScroll);
        diagnosticsScroll = problemsBar.drag(panel.y + 16, listH(panel), barThumbH(rows, diagnostics.size(), listH(panel)), maxScroll, diagnosticsScroll);
        drawPanelBar(context, panel, rows, diagnostics.size(), diagnosticsScroll, problemsBar);
        for (int i = 0; i < rows; i++) {
            int idx = diagnosticsScroll + i;
            if (idx >= diagnostics.size()) {
                break;
            }
            int y = panel.y + 16 + i * DIAG_ROW_H;
            Diagnostic diagnostic = diagnostics.get(idx);
            boolean hover = panel.contains(mouseX, mouseY) && mouseY >= y && mouseY < y + DIAG_ROW_H;
            if (hover) {
                context.fill(panel.x + 1, y, panel.x + panel.w - 1, y + DIAG_ROW_H, Theme.ACCENT_SOFT);
            }
            int color = "ERROR".equals(diagnostic.severity()) ? 0xFFFF9D9D : 0xFFE8D49E;
            context.text(font, trimToWidth(diagnostic.rowText(), Math.max(40, panel.w - 20)), panel.x + 6, y + 1, color, false);
        }
    }

    private void renderDocs(GuiGraphicsExtractor context) {
        Rect body = docsRect();
        context.fill(body.x, body.y, body.x + body.w, body.y + body.h, Theme.SURFACE);
        int rows = Math.max(1, (body.h - 12) / CODE_LINE_H);
        int maxScroll = Math.max(0, docsLines.size() - rows);
        docsScroll = Math.clamp(docsScroll, 0, maxScroll);

        int y = body.y + 4;
        for (int i = docsScroll; i < docsLines.size(); i++) {
            if (y > body.y + body.h - CODE_LINE_H) {
                break;
            }
            String line = docsLines.get(i);
            int color = line.startsWith("[") ? Theme.ACCENT_TEXT : Theme.TEXT;
            context.text(font, font.plainSubstrByWidth(line, body.w - 16), body.x + 8, y, color, false);
            y += CODE_LINE_H;
        }
    }

    /** Tabs that show a read-only list instead of the editor. */
    private boolean readingTab() {
        return tab == UiTab.DOCS;
    }

    private void renderSuggestions(GuiGraphicsExtractor context, int mouseX, int mouseY) {
        Rect drop = suggestionsRect();
        int breadcrumbH = 11;
        int visible = Math.clamp(visibleSuggestions.size(), 1, 8);
        int maxScroll = Math.max(0, visibleSuggestions.size() - visible);
        suggestionScroll = Math.clamp(suggestionScroll, 0, maxScroll);
        context.fill(drop.x, drop.y, drop.x + drop.w, drop.y + breadcrumbH + visible * SUGGESTION_ROW_H, Theme.SURFACE_RAISED);
        String breadcrumb = suggestionBreadcrumb();
        context.text(font, breadcrumb, drop.x + 4, drop.y + 1, Theme.ACCENT_TEXT, false);

        for (int i = 0; i < visible; i++) {
            int idx = suggestionScroll + i;
            if (idx >= visibleSuggestions.size()) {
                break;
            }
            int y = drop.y + breadcrumbH + i * SUGGESTION_ROW_H;
            if (idx == suggestionSelected) {
                context.fill(drop.x + 1, y, drop.x + drop.w - 1, y + SUGGESTION_ROW_H, SELECTION);
            }
            boolean hover = mouseX >= drop.x && mouseX < drop.x + drop.w && mouseY >= y && mouseY < y + SUGGESTION_ROW_H;
            DisplaySuggestion ds = visibleSuggestions.get(idx);
            Suggestion suggestion = ds.suggestion();
            String marker = ds.groupHeader() && ds.hiddenOverloads() > 0
                    ? (Boolean.TRUE.equals(expandedMethodGroups.get(ds.groupKey())) ? "[-] " : "[+] ")
                    : "";
            String label = marker + suggestionKindTag(suggestion.kind()) + " " + suggestion.token();
            if (ds.groupHeader() && ds.hiddenOverloads() > 0) {
                label += "  (+" + ds.hiddenOverloads() + " overloads)";
            }
            if (suggestion.detail() != null && !suggestion.detail().isBlank()) {
                label += "  : " + suggestion.detail();
            }
            int color = hover ? Theme.TEXT : suggestionKindColor(suggestion.kind());
            context.text(font, label, drop.x + 4, y + 1, color, false);
        }
    }

    private boolean saveScript() {
        currentScriptName = normalizeScriptName(currentScriptName);
        diagnostics.clear();
        diagnostics.addAll(validateSyntax(editor.text, inferLanguage(currentScriptName), true));
        markStrictValidationComplete();
        try {
            String text = normalize(editor.text);
            ScriptStorage.writeScript(currentScriptName, text);
            if (active != null) {
                active.name = currentScriptName;
                active.savedText = text;
            }
            pendingClose = null;
            outputText = "Saved " + currentScriptName + (diagnostics.isEmpty() ? "" : " (" + diagnostics.size() + " problem(s))");
        } catch (IOException e) {
            outputText = "Save error: " + e.getMessage();
        }
        return true;
    }

    /** Ctrl+Shift+S: saves every open file with changes. */
    private boolean saveAll() {
        int saved = 0;
        for (Buffer buffer : List.copyOf(SESSION)) {
            if (!buffer.dirty()) {
                continue;
            }
            try {
                buffer.name = normalizeScriptName(buffer.name);
                String text = normalize(buffer.state.text);
                ScriptStorage.writeScript(buffer.name, text);
                buffer.savedText = text;
                saved++;
            } catch (IOException e) {
                outputText = "Save error (" + buffer.name + "): " + e.getMessage();
                return true;
            }
        }
        if (active != null) {
            currentScriptName = active.name;
        }
        outputText = saved == 0 ? "Nothing to save." : "Saved " + saved + " file(s).";
        return true;
    }

    private boolean runScript() {
        diagnostics.clear();
        Language language = inferLanguage(currentScriptName);
        diagnostics.addAll(validateSyntax(editor.text, language, true));
        markStrictValidationComplete();
        if (!diagnostics.isEmpty()) {
            outputText = "Execution cancelled: syntax errors present.";
            return true;
        }

        String scriptSnapshot = editor.text;
        Map<String, Object> context = ScriptEnvironment.defaultContext();
        ScriptManager manager = ScriptTypes.managerFor(currentScriptName);
        boolean async = scriptRunsAsync(scriptSnapshot);
        return startRun(currentScriptName, manager, scriptSnapshot, context, async);
    }

    private boolean startRun(String name, ScriptManager manager, String source, Map<String, Object> context, boolean async) {
        selectPanelTab(1);
        outputText = async ? "Running in the background... (/runscript stop to cancel)" : "Running...";
        ScriptConsole.add(ScriptConsole.Level.INFO, "▶ " + name + (async ? " (async)" : ""));
        ScriptRunner.run(name, manager, source, context, async, outcome -> {
            outputText = outcome.success() ? outcome.displayText() : "Run error: " + outcome.error();
            if (outcome.success()) {
                ScriptConsole.add(ScriptConsole.Level.RESULT, "✔ " + name + " → " + outcome.displayText());
            }
        });
        return true;
    }

    /** Ctrl+J: lists ready-made snippets for the current language; Enter/Tab inserts at the cursor. */
    private boolean showSnippets() {
        String language = inferLanguage(currentScriptName).name().toLowerCase(Locale.ROOT);
        String indent = currentLineIndent();
        suggestions.clear();
        int score = 0;
        for (me.m0dii.modules.scripting.ScriptSnippets.Snippet snippet : me.m0dii.modules.scripting.ScriptSnippets.forLanguage(language)) {
            suggestions.add(new Suggestion("snippet", snippet.label(),
                    me.m0dii.modules.scripting.ScriptSnippets.indented(snippet.body(), indent),
                    SuggestionKind.SNIPPET, snippet.detail(), score++));
        }
        rebuildVisibleSuggestions();
        suggestionReplaceStart = editor.cursor;
        suggestionReplaceEnd = editor.cursor;
        suggestionsVisible = !suggestions.isEmpty();
        suggestionSelected = 0;
        suggestionScroll = 0;
        outputText = "Snippets: Up/Down to choose, Enter to insert, Esc to close.";
        return true;
    }

    private String currentLineIndent() {
        int lineStart = editor.text.lastIndexOf('\n', Math.max(0, editor.cursor - 1)) + 1;
        if (editor.cursor == 0) {
            lineStart = 0;
        }
        int i = lineStart;
        while (i < editor.text.length() && (editor.text.charAt(i) == ' ' || editor.text.charAt(i) == '\t')) {
            i++;
        }
        return editor.text.substring(lineStart, i);
    }

    /** Ctrl+Shift+F: re-indents the whole script from its brackets, keeping the cursor on the same line. */
    private boolean formatCode() {
        String before = editor.text;
        String formatted = me.m0dii.modules.scripting.ScriptFormatter.reindent(before, "    ");
        if (formatted.equals(before)) {
            outputText = "Already formatted.";
            return true;
        }
        int line = countLines(before.substring(0, Math.clamp(editor.cursor, 0, before.length())));
        saveUndo();
        editor.text = formatted;
        int offset = 0;
        for (int i = 0; i < line && offset >= 0; i++) {
            offset = formatted.indexOf('\n', offset) + 1;
            if (offset == 0) {
                offset = formatted.length();
                break;
            }
        }
        int lineEnd = formatted.indexOf('\n', offset);
        editor.cursor = lineEnd < 0 ? formatted.length() : lineEnd;
        editor.selectionAnchor = -1;
        markEdited();
        clampEditor();
        outputText = "Formatted (Ctrl+Z to undo).";
        return true;
    }

    /** Ctrl+Shift+R: runs only the selected code (handy for trying a line or two). */
    private boolean runSelection() {
        if (!hasSelection()) {
            outputText = "Select some code first (Ctrl+Shift+R runs the selection).";
            return true;
        }
        String selection = selectedTextOrAll();
        ScriptManager manager = ScriptTypes.managerFor(currentScriptName);
        return startRun(currentScriptName + " (selection)", manager, selection, ScriptEnvironment.defaultContext(),
                scriptRunsAsync(editor.text));
    }

    private boolean toggleScriptAsync() {
        saveUndo();
        boolean next = !scriptRunsAsync(editor.text);
        editor.text = withAsyncDirective(editor.text, next);
        editor.cursor = Math.clamp(editor.cursor, 0, editor.text.length());
        editor.selectionAnchor = -1;
        markEdited();
        outputText = "Per-script async: " + (next ? "ON" : "OFF");
        return true;
    }

    private boolean validateNow() {
        diagnostics.clear();
        diagnostics.addAll(validateSyntax(editor.text, inferLanguage(currentScriptName), true));
        markStrictValidationComplete();
        outputText = diagnostics.isEmpty() ? "No syntax issues found." : "Found " + diagnostics.size() + " problem(s).";
        return true;
    }

    private List<Diagnostic> validateSyntax(String source, Language language, boolean strict) {
        List<Diagnostic> out = new ArrayList<>(lightweightValidation(source, language));
        if (!strict) {
            return dedupeDiagnostics(out);
        }
        if (language == Language.GROOVY) {
            try {
                new GroovyShell().parse(source == null ? "" : source);
            } catch (Exception e) {
                int line = parseIntAfter("line", e.getMessage(), 1);
                out.add(new Diagnostic("ERROR", currentScriptName, line, 1, safeMessage(e.getMessage(), "Groovy parse error")));
            }
        } else if (language == Language.KOTLIN) {
            out.addAll(validateKotlinScript(source));
        } else {
            out.addAll(validateJavaScriptScript(source));
        }
        return dedupeDiagnostics(out);
    }

    private List<Diagnostic> validateKotlinScript(String source) {
        List<Diagnostic> out = new ArrayList<>();
        if (!KotlinAddon.isInstalled()) {
            KotlinAddonPrompt.prompt();
            out.add(new Diagnostic("ERROR", currentScriptName, 1, 1, KotlinAddon.MISSING_MESSAGE));
            return out;
        }
        try {
            ScriptEngine engine = new ScriptEngineManager().getEngineByExtension("kts");
            if (engine == null) {
                out.add(new Diagnostic("ERROR", currentScriptName, 1, 1, "Kotlin script engine not found."));
                return out;
            }
            if (!(engine instanceof Compilable compilable)) {
                out.add(new Diagnostic("ERROR", currentScriptName, 1, 1, "Kotlin script engine does not support compilation diagnostics."));
                return out;
            }
            KotlinValidationSource wrapped = wrapKotlinValidationSource(source);
            compilable.compile(wrapped.source());
        } catch (ScriptException e) {
            int line = e.getLineNumber() > 0 ? e.getLineNumber() : parseIntAfter("line", e.getMessage(), 1);
            int col = e.getColumnNumber() > 0 ? e.getColumnNumber() : parseIntAfter("column", e.getMessage(), 1);
            line = unwrapKotlinValidationLine(source, line);
            out.add(new Diagnostic("ERROR", currentScriptName, line, col, cleanupCompilerMessage(safeMessage(e.getMessage(), "Kotlin parse error"))));
        } catch (Exception e) {
            out.add(new Diagnostic("ERROR", currentScriptName, 1, 1, safeMessage(e.getMessage(), "Kotlin validation failed")));
        }
        return out;
    }

    private List<Diagnostic> validateJavaScriptScript(String source) {
        List<Diagnostic> out = new ArrayList<>();
        try {
            JavaScriptScriptManager.findSyntaxProblem(source).ifPresent(problem -> out.add(new Diagnostic("ERROR",
                    currentScriptName, problem.line(), problem.column(),
                    cleanupCompilerMessage(safeMessage(problem.message(), "JavaScript parse error")))));
        } catch (Exception e) {
            out.add(new Diagnostic("ERROR", currentScriptName, 1, 1, safeMessage(e.getMessage(), "JavaScript validation failed")));
        }
        return out;
    }

    private void jumpToDiagnostic(Diagnostic d) {
        int line = Math.max(1, d.line());
        int col = Math.max(1, d.column());
        List<String> lines = splitLines(editor.text);
        int targetLine = Math.clamp(line - 1L, 0, Math.max(0, lines.size() - 1));
        int index = 0;
        for (int i = 0; i < targetLine; i++) index += lines.get(i).length() + 1;
        int inLine = Math.clamp(col - 1L, 0, lines.get(targetLine).length());
        editor.cursor = index + inLine;
        editor.selectionAnchor = -1;
        editor.focused = true;
        clampEditor();
    }

    private void copyDiagnosticToClipboard(Diagnostic diagnostic) {
        if (minecraft == null || diagnostic == null) {
            return;
        }
        minecraft.keyboardHandler.setClipboard(diagnostic.rowText());
        outputText = diagnostic.rowText();
    }

    private int diagnosticIndexAt(double mouseY) {
        Rect panel = diagnosticsRect();
        int row = (int) ((mouseY - (panel.y + 16)) / DIAG_ROW_H);
        int idx = diagnosticsScroll + row;
        return idx < diagnostics.size() ? idx : -1;
    }

    private int suggestionIndexAt(double mouseY) {
        Rect drop = suggestionsRect();
        int row = (int) ((mouseY - (drop.y + 11)) / SUGGESTION_ROW_H);
        int idx = suggestionScroll + row;
        return idx >= 0 && idx < visibleSuggestions.size() ? idx : -1;
    }

    private void rebuildDocs() {
        docsLines.clear();
        docsLines.add("[Files]");
        docsLines.add("- Files open in tabs above the editor; ● = unsaved. Click × or middle-click to close, Ctrl+W closes,");
        docsLines.add("  Ctrl+Tab / Ctrl+Shift+Tab switch. Open files and unsaved edits stay until you quit the game.");
        docsLines.add("- Ctrl+N new script, Ctrl+S save, Ctrl+Shift+S save all");
        docsLines.add("");
        docsLines.add("[Run]");
        docsLines.add("- F5 or Ctrl+R run, Shift+F5 stop all scripts, Ctrl+Shift+R run the selection only");
        docsLines.add("- First line '// @async on' runs the script in the background (stop: Shift+F5 or /runscript stop)");
        docsLines.add("- The bottom panel has Problems and Console tabs; click a console line to copy it, 'Clear' empties it");
        docsLines.add("");
        docsLines.add("[Navigate]");
        docsLines.add("- Ctrl+F find, Ctrl+H replace, Enter/Shift+Enter (or F3/Shift+F3) next/previous,");
        docsLines.add("  Alt+C match case, Alt+W whole word, Tab switches to the replace field, Ctrl+Enter replaces all");
        docsLines.add("- Ctrl+G go to line (line or line:column), Ctrl+O go to a function/class/value");
        docsLines.add("- Ctrl+E recent files (Ctrl+E, Enter switches back to the previous file)");
        docsLines.add("- Ctrl+Left/Right move by word, Home jumps to the first character, Ctrl+Home/End to the file start/end");
        docsLines.add("- Hover a red line number to see its problem");
        docsLines.add("");
        docsLines.add("[Edit]");
        docsLines.add("- Ctrl+/ comment or uncomment lines, Ctrl+D duplicate, Alt+Up/Down move lines, Ctrl+Shift+K delete line");
        docsLines.add("- Ctrl+X with nothing selected cuts the line, Ctrl+Backspace/Delete removes a word");
        docsLines.add("- Brackets and quotes close themselves; typing one with a selection wraps it");
        docsLines.add("- Ctrl+J snippet palette, Ctrl+Shift+F re-indent the script");
        docsLines.add("");
        docsLines.add("[m0 helper: output and flow]");
        docsLines.add("- m0.print(x)            line in the Console tab; m0.log(x) writes to the game log");
        docsLines.add("- m0.message(x)          chat line only you see; m0.actionbar(x) for the action bar");
        docsLines.add("- m0.chat(x), m0.command(\"time set day\")   send to the server ('/' optional)");
        docsLines.add("- m0.placeholders(\"{player.x}\")   expand placeholders; m0.macro(\"id\") runs a macro");
        docsLines.add("- m0.sleep(ms)           async scripts only (add '// @async on' as the first line)");
        docsLines.add("- m0.sync { ... } / m0.call { ... }   run on the game thread from async scripts");
        docsLines.add("- m0.checkCancelled()    call in long loops so timeouts and stop work; m0.isCancelled()");
        docsLines.add("- m0.scriptName(), m0.isAsync(), m0.client(), m0.player(), m0.world()");
        docsLines.add("");
        docsLines.add("[Hooks and timers]  (keep running after the script ends)");
        docsLines.add("- m0.on(\"chat\") { e -> ... }     e is a map of the event's fields: e.message");
        docsLines.add("  events: chat, tick, move, join, leave, death, health, food, level, key, time, item_gained,");
        docsLines.add("  item_lost, entity_nearby, variable_changed (and any other automation event name)");
        docsLines.add("- m0.every(20) { ... }    run every 20 ticks (1 second); m0.after(100) { ... } runs once");
        docsLines.add("- Each returns an id: m0.cancel(id); m0.clearHooks() stops all hooks of this script");
        docsLines.add("- /runscript hooks lists every hook, /runscript hooks clear stops them all");
        docsLines.add("- Handlers run on the game thread; one that fails 5 times in a row is removed");
        docsLines.add("- Kotlin: m0.on(\"chat\") { e -> ... }   JavaScript: m0.on(\"chat\", e => m0.print(e.get(\"message\")))");
        docsLines.add("");
        docsLines.add("[Saved variables]  (m0.vars; shared with rules, macros and the HUD as {var.name})");
        docsLines.add("- get(name), get(name, fallback), number(name, fallback), has(name), keys(), all()");
        docsLines.add("- set(name, value), add(name, delta), toggle(name), remove(name)");
        docsLines.add("- Values are text and survive restarts. Also: /var list, /var set <name> <value>");
        docsLines.add("");
        docsLines.add("[Modules]  (m0.modules)");
        docsLines.add("- list(), exists(id), isEnabled(id), enable(id), disable(id), toggle(id) -> true when on now");
        docsLines.add("");
        docsLines.add("[Inventory]  (m0.inventory)");
        docsLines.add("- count(item), find(item) first slot or -1, held(), selectedSlot(), select(0-8)");
        docsLines.add("- selectItem(item) selects the hotbar slot with it; slots() lists {slot, item, name, count}");
        docsLines.add("");
        docsLines.add("[World]");
        docsLines.add("- m0.blockAt(x, y, z)       block id, e.g. minecraft:stone");
        docsLines.add("- m0.lookingAt()            {type, id, name, x, y, z} of the block or entity under the crosshair");
        docsLines.add("- m0.nearbyEntities(r)      entities within r blocks (max 64), nearest first");
        docsLines.add("- For anything else use player / world / client directly (Minecraft classes)");
        docsLines.add("");
        docsLines.add("[Files, web and clipboard]");
        docsLines.add("- m0.fs.read(name), write(name, text), append(name, text), exists, delete, list()");
        docsLines.add("  files live in config/m0-dev-tools/script-data (letters, digits, _ . - only; 1 MB each)");
        docsLines.add("- m0.http.get(url), m0.http.post(url, json) -> {status, body, ok()}; '// @async on' scripts only");
        docsLines.add("- m0.clipboard (read) and m0.setClipboard(text)");
        docsLines.add("");
        docsLines.add("[Debugging]");
        docsLines.add("- Failures show in Console and Problems; /runscript errors lists the last ones with line numbers");
        docsLines.add("- m0.print(x) for values, try { ... } catch (e) { m0.print(e.message) } to keep going");
        docsLines.add("- /runscript running lists background scripts; /runscript stop stops them (Shift+F5)");
        docsLines.add("");
        docsLines.add("[Scripts in automation]");
        docsLines.add("- A rule's Run script action starts the file with the same variables, plus 'event' (a map of");
        docsLines.add("  the event's fields: event.message, event.toItemId, ...). Placeholders work in the target");
        docsLines.add("- Rules can set variables (Set variable action) that a script reads with m0.vars");
        docsLines.add("");
        docsLines.add("[Folders and sharing code]");
        docsLines.add("- Scripts can live in folders: modules/lib/utils.js. Paths always use / and start at the scripts folder");
        docsLines.add("- m0.run(\"examples/modules/lib/report.groovy\", args) runs another script (any language), `args` is visible there");
        docsLines.add("  and the last expression comes back as the result. Scripts that call each other in a loop stop with an error");
        docsLines.add("- JavaScript: export function f() {}, export const x = 1, export default ...; in another script");
        docsLines.add("  import { f } from \"./utils\"; import * as u from \"lib/utils\"; \"./\" is relative to the importing file");
        docsLines.add("- Groovy: def utils = m0.load(\"./lib/utils\") runs it once and gives you its methods: utils.greet(\"you\")");
        docsLines.add("- Imports are same-language only. See the examples/modules folder for working samples");
        docsLines.add("");
        docsLines.add("[Placeholders]");
        docsLines.add("- The Placeholders tab in the sidebar lists every {token}, with live values; click one to copy it");
        docsLines.add("- Functions: {round(player.x,1)}, {calc(hp/max_hp*100)}, {if(hp<10,LOW,ok)}, {time(HH:mm)}");
        docsLines.add("- Your own: m0.definePlaceholder(\"name\", \"template\") or /var define <name> <template> makes {name}");
        docsLines.add("  m0.removePlaceholder(name) removes it; {var.name} reads a saved variable");
        docsLines.add("- Placeholder suggestions trigger after '{' in the editor");
        docsLines.add("");
        docsLines.add("[Editor keys]");
        docsLines.add("- Ctrl+Z undo, Ctrl+Y / Ctrl+Shift+Z redo (per file); Tab/Shift+Tab indent and unindent");
        docsLines.add("- Ctrl+J snippet palette: ready-made code for hooks, timers, variables, inventory, files, web...");
        docsLines.add("- Supported extensions: .groovy, .kts, .js");
        docsLines.add("");
        docsLines.add("[Bindings]");
        docsLines.add("client, source, player, world, options, server (server is null on a multiplayer server)");
        docsLines.add("The Examples in the Scripts tab cover every feature above; each exists in Groovy, Kotlin and JS");
    }

    private void updateClickCount(int cursorIdx) {
        long now = System.currentTimeMillis();
        if (cursorIdx == editor.lastClickCursor && (now - editor.lastClickAt) < 320L) {
            editor.clickCount++;
            if (editor.clickCount > 3) {
                editor.clickCount = 1;
            }
        } else {
            editor.clickCount = 1;
        }
        editor.lastClickCursor = cursorIdx;
        editor.lastClickAt = now;
    }

    private void selectWordAt(int index) {
        int c = Math.clamp(index, 0, editor.text.length());
        int start = c;
        int end = c;
        while (start > 0 && isWord(editor.text.charAt(start - 1))) start--;
        while (end < editor.text.length() && isWord(editor.text.charAt(end))) end++;
        editor.selectionAnchor = start;
        editor.cursor = end;
    }

    private void selectLineAt(int index) {
        int start = lineStart(index);
        int end = lineEnd(index);
        editor.selectionAnchor = start;
        editor.cursor = end;
    }

    private boolean hasSelection() {
        return editor.selectionAnchor >= 0 && editor.selectionAnchor != editor.cursor;
    }

    private String selectedTextOrAll() {
        if (!hasSelection()) {
            return editor.text;
        }
        int start = Math.min(editor.selectionAnchor, editor.cursor);
        int end = Math.max(editor.selectionAnchor, editor.cursor);
        return editor.text.substring(start, end);
    }

    private void replaceSelectionOrInsert(String insert, boolean saveHistory) {
        if (insert == null || insert.isEmpty()) {
            return;
        }
        if (saveHistory) {
            saveUndo();
        }
        String value = normalize(insert);
        if (hasSelection()) {
            int start = Math.min(editor.selectionAnchor, editor.cursor);
            int end = Math.max(editor.selectionAnchor, editor.cursor);
            editor.text = editor.text.substring(0, start) + value + editor.text.substring(end);
            editor.cursor = start + value.length();
            editor.selectionAnchor = -1;
        } else {
            editor.text = editor.text.substring(0, editor.cursor) + value + editor.text.substring(editor.cursor);
            editor.cursor += value.length();
        }
        markEdited();
        clampEditor();
    }

    private void deleteSelection(boolean saveHistory) {
        if (!hasSelection()) {
            return;
        }
        if (saveHistory) {
            saveUndo();
        }
        int start = Math.min(editor.selectionAnchor, editor.cursor);
        int end = Math.max(editor.selectionAnchor, editor.cursor);
        editor.text = editor.text.substring(0, start) + editor.text.substring(end);
        editor.cursor = start;
        editor.selectionAnchor = -1;
        markEdited();
        clampEditor();
    }

    private void insertNewlineWithAutoIndent() {
        saveUndo();
        int startOfLine = lineStart(editor.cursor);
        int endOfLine = lineEnd(editor.cursor);
        String line = editor.text.substring(startOfLine, endOfLine);
        String indent = leadingIndent(line);
        String beforeCursor = editor.text.substring(startOfLine, editor.cursor).trim();
        boolean opens = beforeCursor.endsWith("{") || beforeCursor.endsWith("(") || beforeCursor.endsWith("[");
        char next = editor.cursor < editor.text.length() ? editor.text.charAt(editor.cursor) : 0;
        if (opens && (next == '}' || next == ')' || next == ']') && !hasSelection()) {
            // Between a bracket pair: put the closer on its own line and the cursor on an indented line between.
            String inner = "\n" + indent + "    ";
            replaceSelectionOrInsert(inner + "\n" + indent, false);
            editor.cursor -= indent.length() + 1;
            clampEditor();
            return;
        }
        if (opens) {
            indent += "    ";
        }
        replaceSelectionOrInsert("\n" + indent, false);
    }

    private void indentSelectionOrInsert() {
        if (!hasSelection()) {
            replaceSelectionOrInsert("    ", true);
            return;
        }
        saveUndo();
        int start = Math.min(editor.selectionAnchor, editor.cursor);
        int end = Math.max(editor.selectionAnchor, editor.cursor);
        int lineStart = lineStart(start);
        int lineEnd = lineEnd(end);
        String block = editor.text.substring(lineStart, lineEnd);
        String indented = "    " + block.replace("\n", "\n    ");
        editor.text = editor.text.substring(0, lineStart) + indented + editor.text.substring(lineEnd);
        editor.selectionAnchor = lineStart;
        editor.cursor = lineStart + indented.length();
        markEdited();
        clampEditor();
    }

    private void unindentSelectionOrLine() {
        saveUndo();
        int start = hasSelection() ? Math.min(editor.selectionAnchor, editor.cursor) : lineStart(editor.cursor);
        int end = hasSelection() ? Math.max(editor.selectionAnchor, editor.cursor) : lineEnd(editor.cursor);
        int blockStart = lineStart(start);
        int blockEnd = lineEnd(end);
        String block = editor.text.substring(blockStart, blockEnd);
        String[] lines = block.split("\\n", -1);
        for (int i = 0; i < lines.length; i++) {
            if (lines[i].startsWith("    ")) {
                lines[i] = lines[i].substring(4);
            } else if (lines[i].startsWith("\t")) {
                lines[i] = lines[i].substring(1);
            }
        }
        String joined = String.join("\n", lines);
        editor.text = editor.text.substring(0, blockStart) + joined + editor.text.substring(blockEnd);
        editor.selectionAnchor = hasSelection() ? blockStart : -1;
        editor.cursor = hasSelection() ? blockStart + joined.length() : Math.max(blockStart, editor.cursor - 4);
        markEdited();
        clampEditor();
    }

    private static String leadingIndent(String line) {
        if (line == null || line.isEmpty()) {
            return "";
        }
        int i = 0;
        while (i < line.length() && (line.charAt(i) == ' ' || line.charAt(i) == '\t')) i++;
        return line.substring(0, i);
    }

    private void moveCursor(int next, boolean shift) {
        int old = editor.cursor;
        editor.cursor = Math.clamp(next, 0, editor.text.length());
        if (shift) {
            editor.selectionAnchor = editor.selectionAnchor < 0 ? old : editor.selectionAnchor;
        } else {
            editor.selectionAnchor = -1;
        }
        clampEditor();
    }

    private int lineStart(int index) {
        int i = Math.clamp(index, 0, editor.text.length());
        while (i > 0 && editor.text.charAt(i - 1) != '\n') i--;
        return i;
    }

    private int lineEnd(int index) {
        int i = Math.clamp(index, 0, editor.text.length());
        while (i < editor.text.length() && editor.text.charAt(i) != '\n') i++;
        return i;
    }

    private int verticalMove(int index, int direction) {
        List<String> lines = splitLines(editor.text);
        int remain = Math.clamp(index, 0, editor.text.length());
        int line = 0;
        int col = 0;
        for (int i = 0; i < lines.size(); i++) {
            int len = lines.get(i).length();
            if (remain <= len) {
                line = i;
                col = remain;
                break;
            }
            remain -= len + 1;
            line = i + 1;
        }
        if (editor.preferredColumn < 0) {
            editor.preferredColumn = col;
        }
        int targetLine = Math.clamp(line + direction, 0, lines.size() - 1);
        int targetCol = Math.min(lines.get(targetLine).length(), editor.preferredColumn);
        int out = 0;
        for (int i = 0; i < targetLine; i++) out += lines.get(i).length() + 1;
        return out + targetCol;
    }

    private void clampEditor() {
        editor.cursor = Math.clamp(editor.cursor, 0, editor.text.length());
        if (editor.selectionAnchor > editor.text.length()) {
            editor.selectionAnchor = editor.text.length();
        }
        if (editor.selectionAnchor < -1) {
            editor.selectionAnchor = -1;
        }
        ensureCursorVisible();
    }

    private void ensureCursorVisible() {
        Rect code = codeTextRect();
        int[] pixel = cursorPixel(code, editor.cursor);
        int top = code.y + 2;
        int bottom = code.y + code.h - CODE_LINE_H;
        if (pixel[1] < top) {
            editor.scrollLine = Math.max(0, editor.scrollLine - Math.max(1, (top - pixel[1]) / CODE_LINE_H));
        } else if (pixel[1] > bottom) {
            editor.scrollLine += Math.max(1, (pixel[1] - bottom) / CODE_LINE_H);
        }
        int left = code.x + 4;
        int right = code.x + code.w - 6;
        if (pixel[0] < left) {
            editor.viewLeft = Math.max(0, editor.viewLeft - (left - pixel[0]));
        } else if (pixel[0] > right) {
            editor.viewLeft += (pixel[0] - right);
        }
    }

    private int indexFromMouse(int mouseX, int mouseY, Rect code) {
        List<String> lines = splitLines(editor.text);
        int line = Math.clamp(((mouseY - (code.y + 3)) / CODE_LINE_H) + editor.scrollLine, 0, lines.size() - 1);
        String textLine = lines.get(line);
        int localX = Math.max(0, mouseX - (code.x + 4) + editor.viewLeft);
        int col = textLine.length();
        for (int i = 0; i <= textLine.length(); i++) {
            if (font.width(textLine.substring(0, i)) >= localX) {
                col = i;
                break;
            }
        }
        int idx = 0;
        for (int i = 0; i < line; i++) idx += lines.get(i).length() + 1;
        return Math.clamp(idx + col, 0, editor.text.length());
    }

    private int[] cursorPixel(Rect code, int index) {
        List<String> lines = splitLines(editor.text);
        int remaining = Math.clamp(index, 0, editor.text.length());
        int line = 0;
        for (int i = 0; i < lines.size(); i++) {
            int len = lines.get(i).length();
            if (remaining <= len) {
                line = i;
                break;
            }
            remaining -= len + 1;
            line = i + 1;
        }
        String current = lines.get(Math.clamp(line, 0, lines.size() - 1));
        int x = code.x + 4 + font.width(current.substring(0, Math.min(remaining, current.length()))) - editor.viewLeft;
        int y = code.y + 3 + (line - editor.scrollLine) * CODE_LINE_H;
        return new int[]{x, y};
    }

    private void drawSelection(GuiGraphicsExtractor context, Rect code, List<String> lines) {
        if (!hasSelection()) {
            return;
        }
        int start = Math.min(editor.selectionAnchor, editor.cursor);
        int end = Math.max(editor.selectionAnchor, editor.cursor);
        int y = code.y + 3;
        int offset = 0;
        for (int i = 0; i < lines.size(); i++) {
            String line = lines.get(i);
            int lineStart = offset;
            int lineEnd = lineStart + line.length();
            if (i >= editor.scrollLine) {
                if (y > code.y + code.h - CODE_LINE_H) {
                    break;
                }
                int s = Math.max(start, lineStart);
                int e = Math.min(end, lineEnd);
                if (e > s) {
                    int sx = code.x + 4 + font.width(line.substring(0, s - lineStart)) - editor.viewLeft;
                    int ex = code.x + 4 + font.width(line.substring(0, e - lineStart)) - editor.viewLeft;
                    context.fill(sx, y, ex, y + 9, SELECTION);
                }
                y += CODE_LINE_H;
            }
            offset = lineEnd + 1;
        }
    }

    private void drawCurrentLineHighlight(GuiGraphicsExtractor context, Rect code) {
        int line = lineNumberOfCursor();
        int y = code.y + 3 + (line - editor.scrollLine) * CODE_LINE_H;
        if (y >= code.y && y <= code.y + code.h - CODE_LINE_H) {
            context.fill(code.x + 1, y, code.x + code.w - 1, y + CODE_LINE_H, CURRENT_LINE);
        }
    }

    private int lineNumberOfCursor() {
        int line = 0;
        for (int i = 0; i < Math.min(editor.cursor, editor.text.length()); i++) {
            if (editor.text.charAt(i) == '\n') {
                line++;
            }
        }
        return line;
    }

    private void highlightErrorSpans(GuiGraphicsExtractor context, Rect code) {
        for (Diagnostic d : diagnostics) {
            int line = Math.max(1, d.line()) - 1;
            int col = Math.max(1, d.column()) - 1;
            int y = code.y + 3 + (line - editor.scrollLine) * CODE_LINE_H;
            if (y < code.y || y > code.y + code.h - CODE_LINE_H) {
                continue;
            }
            context.fill(code.x + 1, y + 8, code.x + code.w - 1, y + 9, 0x90FF5555);
            String lineText = lineTextAt(line);
            int x1 = code.x + 4 + font.width(lineText.substring(0, Math.min(col, lineText.length()))) - editor.viewLeft;
            int x2 = x1 + Math.max(2, font.width(lineText.substring(Math.min(col, lineText.length()), Math.min(col + 1, lineText.length()))));
            context.fill(x1, y + 8, x2, y + 9, 0xFFFF7070);
        }
    }

    private String lineTextAt(int zeroBased) {
        List<String> lines = splitLines(editor.text);
        if (zeroBased < 0 || zeroBased >= lines.size()) {
            return "";
        }
        return lines.get(zeroBased);
    }

    private void highlightMatchingBracket(GuiGraphicsExtractor context, Rect code) {
        int leftIdx = editor.cursor > 0 ? editor.cursor - 1 : -1;
        if (leftIdx < 0 || leftIdx >= editor.text.length()) {
            return;
        }
        char c = editor.text.charAt(leftIdx);
        int match = findMatchingBracket(leftIdx, c);
        if (match < 0) {
            return;
        }
        drawBracketMarker(context, code, leftIdx, 0xFF8FD7FF);
        drawBracketMarker(context, code, match, 0xFF8FD7FF);
    }

    private int findMatchingBracket(int pos, char c) {
        char open;
        char close;
        int dir;
        if (c == '(') {
            open = '(';
            close = ')';
            dir = 1;
        } else if (c == '{') {
            open = '{';
            close = '}';
            dir = 1;
        } else if (c == '[') {
            open = '[';
            close = ']';
            dir = 1;
        } else if (c == ')') {
            open = '(';
            close = ')';
            dir = -1;
        } else if (c == '}') {
            open = '{';
            close = '}';
            dir = -1;
        } else if (c == ']') {
            open = '[';
            close = ']';
            dir = -1;
        } else {
            return -1;
        }

        int depth = 0;
        for (int i = pos; i >= 0 && i < editor.text.length(); i += dir) {
            char v = editor.text.charAt(i);
            if (v == open) {
                depth += dir > 0 ? 1 : -1;
            }
            if (v == close) {
                depth += dir > 0 ? -1 : 1;
            }
            if (depth == 0) {
                return i;
            }
        }
        return -1;
    }

    private void drawBracketMarker(GuiGraphicsExtractor context, Rect code, int idx, int color) {
        int[] p = cursorPixel(code, idx);
        if (p[1] < code.y || p[1] > code.y + code.h - CODE_LINE_H) {
            return;
        }
        int charW = font.width("(");
        context.fill(p[0], p[1], p[0] + Math.max(2, charW), p[1] + 1, color);
        context.fill(p[0], p[1] + 8, p[0] + Math.max(2, charW), p[1] + 9, color);
    }

    private void refreshSuggestions() {
        CodeCompletionContext codeContext = codeCompletionContext(editor.text, editor.cursor);
        if (codeContext != null) {
            List<Suggestion> codeSuggestions = resolveCodeSuggestions(codeContext);
            if (!codeSuggestions.isEmpty()) {
                suggestions.clear();
                suggestions.addAll(codeSuggestions);
                rebuildVisibleSuggestions();
                suggestionReplaceStart = codeContext.replaceStart();
                suggestionReplaceEnd = codeContext.replaceEnd();
                suggestionsVisible = true;
                suggestionSelected = 0;
                suggestionScroll = 0;
                return;
            }
        }

        if (!placeholderSuggestionsInScripts) {
            hideSuggestions();
            return;
        }

        PlaceholderCtx ctx = placeholderContext(editor.text, editor.cursor);
        if (ctx == null) {
            hideSuggestions();
            return;
        }
        suggestions.clear();
        suggestionReplaceStart = ctx.replaceStart();
        suggestionReplaceEnd = editor.cursor;
        suggestions.addAll(matchSuggestions(ctx.prefix()));
        rebuildVisibleSuggestions();
        suggestionsVisible = !suggestions.isEmpty();
        suggestionSelected = 0;
        suggestionScroll = 0;
    }

    private void hideSuggestions() {
        suggestionsVisible = false;
        suggestions.clear();
        visibleSuggestions.clear();
        suggestionReplaceStart = -1;
        suggestionReplaceEnd = -1;
    }

    private void acceptSuggestion() {
        if (!suggestionsVisible || suggestionSelected < 0 || suggestionSelected >= visibleSuggestions.size()) {
            return;
        }
        DisplaySuggestion ds = visibleSuggestions.get(suggestionSelected);
        Suggestion s = ds.suggestion();
        if (ds.groupHeader() && ds.hiddenOverloads() > 0) {
            toggleMethodGroup(ds.groupKey());
            return;
        }
        int start = Math.max(0, suggestionReplaceStart);
        int end = Math.clamp(suggestionReplaceEnd, start, editor.text.length());
        saveUndo();
        String before = editor.text.substring(0, start);
        String after = editor.text.substring(end);
        String insert = s.insertText() == null ? s.token() : s.insertText();
        if (placeholderSuggestionsInScripts && !after.isEmpty() && !after.startsWith("}")
                && insert.equals(s.token()) && !insert.endsWith("}")) {
            insert = insert + "}";
        }
        editor.text = before + insert + after;
        editor.cursor = before.length() + insert.length();
        editor.selectionAnchor = -1;
        markEdited();
        hideSuggestions();
    }

    private void rebuildVisibleSuggestions() {
        visibleSuggestions.clear();
        LinkedHashMap<String, List<Suggestion>> groupedMethods = new LinkedHashMap<>();

        for (Suggestion suggestion : suggestions) {
            if (suggestion.kind() == SuggestionKind.METHOD) {
                String groupKey = methodGroupKey(suggestion);
                groupedMethods.computeIfAbsent(groupKey, ignored -> new ArrayList<>()).add(suggestion);
            } else {
                visibleSuggestions.add(new DisplaySuggestion(suggestion, false, "", 0));
            }
        }

        for (Map.Entry<String, List<Suggestion>> entry : groupedMethods.entrySet()) {
            String key = entry.getKey();
            List<Suggestion> methods = entry.getValue();
            methods.sort(Comparator.comparingInt(Suggestion::score).thenComparing(Suggestion::token));
            Suggestion best = methods.getFirst();
            int hidden = Math.max(0, methods.size() - 1);
            boolean expanded = Boolean.TRUE.equals(expandedMethodGroups.get(key));
            visibleSuggestions.add(new DisplaySuggestion(best, true, key, hidden));
            if (expanded && methods.size() > 1) {
                for (int i = 1; i < methods.size(); i++) {
                    visibleSuggestions.add(new DisplaySuggestion(methods.get(i), false, key, 0));
                }
            }
        }

        visibleSuggestions.sort(Comparator
                .comparingInt((DisplaySuggestion d) -> d.suggestion().score())
                .thenComparing(d -> d.suggestion().token().toLowerCase(Locale.ROOT)));
    }

    private void toggleMethodGroup(String key) {
        if (key == null || key.isBlank()) {
            return;
        }
        boolean next = !Boolean.TRUE.equals(expandedMethodGroups.get(key));
        expandedMethodGroups.put(key, next);
        rebuildVisibleSuggestions();
        suggestionSelected = Math.clamp(suggestionSelected, 0, Math.max(0, visibleSuggestions.size() - 1));
        ensureSuggestionVisible();
    }

    private String suggestionBreadcrumb() {
        CodeCompletionContext ctx = codeCompletionContext(editor.text, editor.cursor);
        if (ctx == null) {
            return "scope: global";
        }
        String q = ctx.qualifier();
        if (q == null || q.isBlank()) {
            return "scope: global";
        }
        String typeKey = resolveQualifierType(q);
        if (typeKey == null) {
            return q + " => ?";
        }
        int lastDot = typeKey.lastIndexOf('.');
        String shortType = lastDot < 0 ? typeKey : typeKey.substring(lastDot + 1);
        return q + " => " + shortType;
    }

    private void saveUndo() {
        undo.push(snapshot());
        redo.clear();
        while (undo.size() > historyLimit()) {
            undo.removeLast();
        }
    }

    private boolean undoEdit() {
        if (undo.isEmpty()) {
            return false;
        }
        redo.push(snapshot());
        restore(undo.pop());
        markEdited();
        return true;
    }

    private boolean redoEdit() {
        if (redo.isEmpty()) {
            return false;
        }
        undo.push(snapshot());
        restore(redo.pop());
        markEdited();
        return true;
    }

    private int historyLimit() {
        return editor.text.length() > 250_000 ? 60 : HISTORY_LIMIT;
    }

    private Snapshot snapshot() {
        return new Snapshot(editor.text, editor.cursor, editor.selectionAnchor, editor.scrollLine, editor.viewLeft);
    }

    private void restore(Snapshot snapshot) {
        editor.text = snapshot.text;
        editor.cursor = snapshot.cursor;
        editor.selectionAnchor = snapshot.anchor;
        editor.scrollLine = snapshot.scrollLine;
        editor.viewLeft = snapshot.viewLeft;
        clampEditor();
    }

    private void markEdited() {
        lastEditAt = System.currentTimeMillis();
        editVersion++;
        globalEdits++;
        pendingClose = null;
    }

    private void markStrictValidationComplete() {
        lastValidationAt = System.currentTimeMillis();
        lastStrictValidatedEditVersion = editVersion;
        lastAutoValidatedEditVersion = editVersion;
    }

    private String trimToWidth(String raw, int maxWidth) {
        String text = raw == null ? "" : raw;
        if (maxWidth <= 0 || font.width(text) <= maxWidth) {
            return text;
        }
        final String ellipsis = "...";
        int keep = text.length();
        while (keep > 0 && font.width(text.substring(0, keep) + ellipsis) > maxWidth) {
            keep--;
        }
        return keep <= 0 ? ellipsis : text.substring(0, keep) + ellipsis;
    }

    private boolean blinkOn() {
        return (System.currentTimeMillis() / 500L) % 2L == 0L;
    }

    private boolean isCtrlDown() {
        if (minecraft == null) {
            return false;
        }
        var w = minecraft.getWindow();
        return InputConstants.isKeyDown(InputConstants.KEY_LCONTROL) || InputConstants.isKeyDown(InputConstants.KEY_RCONTROL);
    }

    private boolean isShiftDown() {
        if (minecraft == null) {
            return false;
        }
        var w = minecraft.getWindow();
        return InputConstants.isKeyDown(InputConstants.KEY_LSHIFT) || InputConstants.isKeyDown(InputConstants.KEY_RSHIFT);
    }

    /** Tabs shown in the strip: the hosted editor only has the editor and the docs. */
    private UiTab[] visibleTabs() {
        return UiTab.values();
    }

    private Rect tabsArea() {
        return new Rect(ox, oy, tabW() * visibleTabs().length, TAB_H);
    }

    /** The hosted editor's "back to the script list" button, at the right end of the tab strip. */
    private Rect backButton() {
        int w = Math.min(110, font.width("◀ Script list") + 16);
        return new Rect(ox + rw - w, oy, w, TAB_H);
    }

    /** Tab width: the full size when there is room, narrower on a small window so the back button still fits. */
    private int tabW() {
        int room = rw - backButton().w - 4;
        return Math.clamp(room / 2, 44, TAB_W);
    }

    private Rect mainHeaderRect() {
        return new Rect(ox, oy + TAB_H + 4, rw, 22);
    }

    private Rect docsRect() {
        return new Rect(ox, oy + TAB_H + 4, rw, rh - (TAB_H + 4));
    }

    private Rect editorRect() {
        int top = oy + TAB_H + 4;
        int bottom = diagnosticsRect().y - 6;
        int left = editorColumnLeft();
        int right = editorColumnRight();
        if (tab == UiTab.MAIN) {
            top += 24;
        }
        top += FILE_TAB_H;
        bottom -= STATUS_H;
        return new Rect(left, top, Math.max(120, right - left), Math.max(90, bottom - top));
    }

    /** The tallest the bottom panel may get while the editor keeps a usable height. */
    private int maxPanelH() {
        return Math.max(PANEL_MIN_H, rh - (TAB_H + 4) - 24 - FILE_TAB_H - STATUS_H - 90 - SPLIT_H);
    }

    private Rect diagnosticsRect() {
        int left = editorColumnLeft();
        int right = editorColumnRight();
        int h = Math.clamp(panelH, PANEL_MIN_H, maxPanelH());
        return new Rect(left, oy + rh - h, Math.max(120, right - left), h);
    }

    /** The drag handle between the editor and the bottom panel. */
    private Rect splitRect() {
        Rect d = diagnosticsRect();
        return new Rect(d.x, d.y - SPLIT_H, d.w, SPLIT_H);
    }

    private void renderSplit(GuiGraphicsExtractor context, int mouseX, int mouseY) {
        Rect r = splitRect();
        boolean hot = resizingPanel || r.contains(mouseX, mouseY);
        context.fill(r.x, r.y + 2, r.x + r.w, r.y + 4, hot ? Theme.ACCENT : Theme.DIVIDER);
        if (hot) {
            int cx = r.x + r.w / 2;
            context.fill(cx - 12, r.y + 1, cx + 12, r.y + 5, Theme.TEXT_DIM);
        }
    }

    private void pollResize() {
        if (!resizingPanel) {
            return;
        }
        if (!me.m0dii.gui.local.ScrollbarDrag.leftDown()) {
            resizingPanel = false;
            return;
        }
        panelH = Math.clamp(oy + rh - (int) me.m0dii.gui.local.ScrollbarDrag.mouseY() - resizeGrab, PANEL_MIN_H, maxPanelH());
    }

    private int editorColumnLeft() {
        return ox;
    }

    private int editorColumnRight() {
        return ox + rw;
    }

    private Rect gutterRect(Rect code) {
        int lines = Math.max(1, splitLines(editor.text).size());
        int digits = Integer.toString(lines).length();
        int gutterW = 8 + digits * 6;
        return new Rect(code.x, code.y, gutterW, code.h);
    }

    private Rect codeTextRect() {
        Rect panel = editorRect();
        return codeTextRect(panel, gutterRect(panel));
    }

    private Rect codeTextRect(Rect panel, Rect gutter) {
        int left = gutter.x + gutter.w + 5;
        int textW = Math.max(40, panel.x + panel.w - left - 2);
        return new Rect(left, panel.y, textW, panel.h);
    }


    /**
     * The header buttons, right to left: Async, Validate, Run, Save. Widths follow the labels, and buttons that do
     * not fit next to a readable file name are left out (Validate first, then Async); a hidden one is a zero-size rect.
     */
    private Rect[] headerButtons() {
        Rect h = mainHeaderRect();
        String[] labels = {"Save", "▶ Run", "Validate", "Async:" + (scriptRunsAsync(editor.text) ? "ON" : "OFF")};
        int[] order = {3, 2, 1, 0};
        boolean[] droppable = {true, true, false, false};
        Rect[] out = new Rect[4];
        for (int i = 0; i < 4; i++) {
            out[i] = new Rect(h.x, h.y, 0, 0);
        }
        int right = h.x + h.w - 4;
        int minLabel = 70;
        for (int k = 0; k < 4; k++) {
            int i = order[k];
            int w = font.width(labels[i]) + 12;
            if (right - w < h.x + minLabel && droppable[k]) {
                continue;
            }
            out[i] = new Rect(right - w, h.y + 2, w, 18);
            right -= w + 4;
        }
        return out;
    }

    private Rect mainBtnSave() {
        return headerButtons()[0];
    }

    private Rect mainBtnRun() {
        return headerButtons()[1];
    }

    private Rect mainBtnValidate() {
        return headerButtons()[2];
    }

    private Rect mainBtnAsync() {
        return headerButtons()[3];
    }

    private Rect suggestionsRect() {
        int[] p = cursorPixel(codeTextRect(), editor.cursor);
        int x = Math.clamp(p[0], ox, Math.max(ox, ox + rw - 360));
        int y = Math.min(oy + rh - 138, p[1] + 12);
        return new Rect(x, y, 350, 110);
    }

    private void drawPrimaryButton(GuiGraphicsExtractor context, Rect rect, String label, int mouseX, int mouseY) {
        boolean hot = rect.contains(mouseX, mouseY);
        me.m0dii.gui.theme.ThemeDraw.box(context, rect.x, rect.y, rect.w, rect.h, hot ? Theme.ACCENT_HOVER : Theme.ACCENT);
        me.m0dii.gui.theme.ThemeDraw.textCentered(context, font, label, rect.x, rect.y, rect.w, rect.h, Theme.TEXT);
    }

    private void drawButton(GuiGraphicsExtractor context, Rect rect, String label, int mouseX, int mouseY) {
        GuiSystem.drawButton(context, font, rect.x, rect.y, rect.w, rect.h, label, rect.contains(mouseX, mouseY), true);
    }

    @Override
    public void removed() {
        if (minecraft != null) {
            minecraft.textInputManager().stopTextInput(inputOwner);
        }
        super.removed();
    }

    @Override
    public void onClose() {
        int unsaved = dirtyCount();
        if (unsaved > 0 && closeWarnedAtEdit != globalEdits) {
            // Unsaved files stay open for this game session; say so once before leaving.
            closeWarnedAtEdit = globalEdits;
            outputText = unsaved + " file(s) have unsaved changes. They stay open until you quit the game."
                    + " Ctrl+Shift+S saves all; Esc again closes.";
            return;
        }
        onExit.run();
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

}

