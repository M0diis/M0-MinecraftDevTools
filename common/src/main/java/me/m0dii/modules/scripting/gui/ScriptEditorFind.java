package me.m0dii.modules.scripting.gui;

import me.m0dii.modules.scripting.gui.ScriptEditorScreen.Rect;
import me.m0dii.modules.scripting.gui.ScriptEditorScreen.FindMode;
import me.m0dii.modules.scripting.gui.ScriptEditorScreen.Buffer;
import net.minecraft.client.Minecraft;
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

/** Split out of {@link ScriptEditorScreen}. */
final class ScriptEditorFind {
    private final ScriptEditorScreen owner;

    ScriptEditorFind(ScriptEditorScreen owner) {
        this.owner = owner;
    }

    private static boolean sessionCaseSensitive;
    private static boolean sessionWholeWord;
    private List<TextSearch.Match> findMatches = List.of();
    private int findCurrent = -1;
    private Object findMatchesBuffer;
    private int outlineSelected;
    private List<ScriptOutline.Symbol> outlineItems = List.of();
    /** The outline popup lists recent files (Ctrl+E) instead of symbols (Ctrl+O). */
    private boolean recentMode;

    void openFind(FindMode mode) {
        owner.findMode = mode;
        owner.findFocused = true;
        owner.replaceFocused = false;
        owner.outlineVisible = false;
        owner.assist.hideSuggestions();
        if (mode == FindMode.GOTO) {
            owner.gotoText = "";
            owner.outputText = "Go to line: type a number (line or line:column), Enter to jump, Esc to cancel.";
            return;
        }
        if (owner.textOps.hasSelection()) {
            String selected = owner.textOps.selectedTextOrAll();
            if (!selected.contains("\n") && !selected.isBlank()) {
                owner.findQuery = selected;
            }
        }
        owner.findMatchesVersion = -1;
        refreshFindMatches();
        owner.outputText = "Enter/Shift+Enter: next/previous · Tab: replace field · Alt+C case · Alt+W whole word · Esc closes";
    }

    private void closeFind() {
        owner.findMode = FindMode.NONE;
        owner.findFocused = false;
        owner.replaceFocused = false;
        owner.editor.focused = true;
    }

    private void refreshFindMatches() {
        if (owner.findMatchesVersion == owner.editVersion && findMatchesBuffer == owner.active) {
            return;
        }
        findMatches = TextSearch.findAll(owner.editor.text, owner.findQuery, sessionCaseSensitive, sessionWholeWord);
        owner.findMatchesVersion = owner.editVersion;
        findMatchesBuffer = owner.active;
        if (findCurrent >= findMatches.size()) {
            findCurrent = findMatches.isEmpty() ? -1 : 0;
        }
    }

    void jumpToFirstMatchFrom(int from) {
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
        owner.editor.selectionAnchor = match.start();
        owner.editor.cursor = match.end();
        owner.editor.preferredColumn = -1;
        owner.textOps.clampEditor();
    }

    private void findStep(boolean backwards) {
        refreshFindMatches();
        if (findMatches.isEmpty()) {
            return;
        }
        int from = backwards ? Math.min(owner.editor.cursor, owner.editor.selectionAnchor < 0 ? owner.editor.cursor : owner.editor.selectionAnchor)
                : owner.editor.cursor;
        selectMatch(TextSearch.nextIndex(findMatches, from, backwards));
    }

    private void replaceCurrent() {
        refreshFindMatches();
        int start = Math.min(owner.editor.cursor, owner.editor.selectionAnchor < 0 ? owner.editor.cursor : owner.editor.selectionAnchor);
        int end = Math.max(owner.editor.cursor, owner.editor.selectionAnchor);
        if (TextSearch.indexAt(findMatches, start, end) < 0) {
            findStep(false);
            return;
        }
        owner.textOps.saveUndo();
        owner.editor.text = owner.editor.text.substring(0, start) + owner.replaceText + owner.editor.text.substring(end);
        owner.editor.cursor = start + owner.replaceText.length();
        owner.editor.selectionAnchor = -1;
        owner.markEdited();
        owner.textOps.clampEditor();
        refreshFindMatches();
        findStep(false);
    }

    private void replaceAllMatches() {
        TextSearch.Replaced result = TextSearch.replaceAll(owner.editor.text, owner.findQuery, owner.replaceText, sessionCaseSensitive, sessionWholeWord);
        if (result.count() == 0) {
            owner.outputText = "No matches to replace.";
            return;
        }
        owner.textOps.saveUndo();
        owner.editor.text = result.text();
        owner.editor.selectionAnchor = -1;
        owner.markEdited();
        owner.textOps.clampEditor();
        refreshFindMatches();
        owner.outputText = "Replaced " + result.count() + " match(es). Ctrl+Z undoes.";
    }

    private void goToLine() {
        String[] parts = owner.gotoText.split(":");
        try {
            int line = Integer.parseInt(parts[0].trim());
            int col = parts.length > 1 && !parts[1].isBlank() ? Integer.parseInt(parts[1].trim()) : 1;
            owner.jumpToDiagnostic(new Diagnostic("INFO", owner.currentScriptName, line, col, ""));
            closeFind();
        } catch (NumberFormatException e) {
            owner.outputText = "Type a line number.";
        }
    }

    boolean handleFindKey(int key, boolean ctrl, boolean shift, boolean alt) {
        if (key == InputConstants.KEY_ESCAPE) {
            closeFind();
            return true;
        }
        if (owner.findMode == FindMode.GOTO) {
            if (key == InputConstants.KEY_BACKSPACE && !owner.gotoText.isEmpty()) {
                owner.gotoText = owner.gotoText.substring(0, owner.gotoText.length() - 1);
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
            owner.findMatchesVersion = -1;
            refreshFindMatches();
            return true;
        }
        if (alt && key == InputConstants.KEY_W) {
            sessionWholeWord = !sessionWholeWord;
            owner.findMatchesVersion = -1;
            refreshFindMatches();
            return true;
        }
        if (key == InputConstants.KEY_TAB) {
            if (owner.findMode == FindMode.FIND) {
                owner.findMode = FindMode.REPLACE;
            }
            owner.replaceFocused = !owner.replaceFocused;
            return true;
        }
        if (key == InputConstants.KEY_BACKSPACE) {
            if (owner.replaceFocused) {
                owner.replaceText = owner.replaceText.isEmpty() ? "" : owner.replaceText.substring(0, owner.replaceText.length() - 1);
            } else if (!owner.findQuery.isEmpty()) {
                owner.findQuery = owner.findQuery.substring(0, owner.findQuery.length() - 1);
                owner.findMatchesVersion = -1;
                refreshFindMatches();
            }
            return true;
        }
        if (key == InputConstants.KEY_RETURN || key == InputConstants.KEY_NUMPADENTER) {
            if (owner.replaceFocused) {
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
        if (ctrl && key == InputConstants.KEY_V && Minecraft.getInstance() != null) {
            String clip = Minecraft.getInstance().keyboardHandler.getClipboard().replace("\n", " ");
            if (owner.replaceFocused) {
                owner.replaceText += clip;
            } else {
                owner.findQuery += clip;
                owner.findMatchesVersion = -1;
                jumpToFirstMatchFrom(owner.editor.cursor);
            }
            return true;
        }
        if (key == InputConstants.KEY_F3) {
            findStep(shift);
            return true;
        }
        return false;
    }

    /** Ctrl+E: recently opened scripts, newest first; type to filter, Enter to open. */
    void openRecent() {
        owner.outlineVisible = true;
        recentMode = true;
        owner.outlineQuery = "";
        outlineSelected = 0;
        owner.findFocused = false;
        owner.assist.hideSuggestions();
        refreshOutline();
        // The current file is first; preselect the previous one so Ctrl+E, Enter flips between two files.
        if (outlineItems.size() > 1 && outlineItems.getFirst().name().equals(owner.currentScriptName)) {
            outlineSelected = 1;
        }
        if (outlineItems.isEmpty()) {
            owner.outputText = "No recent scripts yet.";
        }
    }

    void openOutline() {
        recentMode = false;
        owner.outlineVisible = true;
        owner.outlineQuery = "";
        outlineSelected = 0;
        owner.findFocused = false;
        owner.assist.hideSuggestions();
        refreshOutline();
        if (outlineItems.isEmpty()) {
            owner.outputText = "No functions, classes or top-level values found.";
        }
    }

    void refreshOutline() {
        if (recentMode) {
            String q = owner.outlineQuery.toLowerCase(Locale.ROOT);
            List<ScriptOutline.Symbol> files = new ArrayList<>();
            for (String name : ScriptEditorScreen.RECENT.list(name -> ScriptStorage.exists(name) || owner.findBuffer(name) != null)) {
                if (q.isEmpty() || name.toLowerCase(Locale.ROOT).contains(q)) {
                    Buffer open = owner.findBuffer(name);
                    files.add(new ScriptOutline.Symbol(name, open != null && open.dirty() ? "●" : open != null ? "open" : "", -1, 0));
                }
            }
            outlineItems = files;
            outlineSelected = Math.clamp(outlineSelected, 0, Math.max(0, files.size() - 1));
            return;
        }
        String language = inferLanguage(owner.currentScriptName).name();
        List<ScriptOutline.Symbol> all = ScriptOutline.symbols(owner.editor.text, language);
        String q = owner.outlineQuery.toLowerCase(Locale.ROOT);
        List<ScriptOutline.Symbol> filtered = new ArrayList<>();
        for (ScriptOutline.Symbol symbol : all) {
            if (q.isEmpty() || symbol.name().toLowerCase(Locale.ROOT).contains(q)) {
                filtered.add(symbol);
            }
        }
        outlineItems = filtered;
        outlineSelected = Math.clamp(outlineSelected, 0, Math.max(0, filtered.size() - 1));
    }

    boolean handleOutlineKey(int key) {
        switch (key) {
            case InputConstants.KEY_ESCAPE -> owner.outlineVisible = false;
            case InputConstants.KEY_UP -> outlineSelected = Math.max(0, outlineSelected - 1);
            case InputConstants.KEY_DOWN -> outlineSelected = Math.min(Math.max(0, outlineItems.size() - 1), outlineSelected + 1);
            case InputConstants.KEY_BACKSPACE -> {
                if (!owner.outlineQuery.isEmpty()) {
                    owner.outlineQuery = owner.outlineQuery.substring(0, owner.outlineQuery.length() - 1);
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
            owner.outlineVisible = false;
            return;
        }
        ScriptOutline.Symbol symbol = outlineItems.get(index);
        owner.outlineVisible = false;
        if (recentMode) {
            owner.openScriptByName(symbol.name());
            return;
        }
        owner.jumpToDiagnostic(new Diagnostic("INFO", owner.currentScriptName, symbol.line() + 1, symbol.column() + 1, ""));
        // Put the symbol near the top of the view.
        owner.editor.scrollLine = Math.max(0, symbol.line() - 3);
        owner.textOps.clampEditor();
    }

    private Rect findBarRect() {
        Rect code = owner.codeTextRect();
        int w = Math.min(360, code.w() - 8);
        int h = owner.findMode == FindMode.REPLACE ? 30 : 16;
        return new Rect(code.x() + code.w() - w - 4, code.y() + 2, w, h);
    }

    private Rect findButton(int index, int row) {
        Rect bar = findBarRect();
        int bw = 18;
        return new Rect(bar.x() + bar.w() - (index + 1) * (bw + 2) - 2, bar.y() + 2 + row * 14, bw, 12);
    }

    void renderFindBar(GuiGraphicsExtractor context, int mouseX, int mouseY) {
        Rect bar = findBarRect();
        context.fill(bar.x() - 1, bar.y() - 1, bar.x() + bar.w() + 1, bar.y() + bar.h() + 1, Theme.BORDER_STRONG);
        context.fill(bar.x(), bar.y(), bar.x() + bar.w(), bar.y() + bar.h(), Theme.SURFACE_RAISED);
        if (owner.findMode == FindMode.GOTO) {
            String text = "Go to line: " + owner.gotoText + (owner.blinkOn() ? "_" : "");
            context.text(owner.getFont(), text, bar.x() + 4, bar.y() + 4, Theme.TEXT, false);
            return;
        }
        refreshFindMatches();
        String count = owner.findQuery.isEmpty() ? "" : findMatches.isEmpty() ? "No results"
                : (findCurrent >= 0 ? (findCurrent + 1) + "/" : "") + findMatches.size();
        int fieldRight = findButton(4, 0).x() - 4;
        String query = "Find: " + owner.findQuery + (owner.findFocused && !owner.replaceFocused && owner.blinkOn() ? "_" : "");
        context.fill(bar.x() + 2, bar.y() + 2, fieldRight, bar.y() + 14, !owner.replaceFocused && owner.findFocused ? Theme.SURFACE_PRESSED : Theme.INPUT);
        context.text(owner.getFont(), owner.trimToWidth(query, fieldRight - bar.x() - 50), bar.x() + 4, bar.y() + 4, Theme.TEXT, false);
        context.text(owner.getFont(), count, fieldRight - owner.getFont().width(count) - 2, bar.y() + 4, findMatches.isEmpty() && !owner.findQuery.isEmpty() ? Theme.DANGER : Theme.TEXT_MUTED, false);
        drawFindToggle(context, findButton(4, 0), "Aa", sessionCaseSensitive, mouseX, mouseY);
        drawFindToggle(context, findButton(3, 0), "W", sessionWholeWord, mouseX, mouseY);
        drawFindToggle(context, findButton(2, 0), "↑", false, mouseX, mouseY);
        drawFindToggle(context, findButton(1, 0), "↓", false, mouseX, mouseY);
        drawFindToggle(context, findButton(0, 0), "×", false, mouseX, mouseY);
        if (owner.findMode == FindMode.REPLACE) {
            int replaceRight = findButton(1, 1).x() - 4;
            String replace = "Replace: " + owner.replaceText + (owner.findFocused && owner.replaceFocused && owner.blinkOn() ? "_" : "");
            context.fill(bar.x() + 2, bar.y() + 16, replaceRight, bar.y() + 28, owner.replaceFocused ? Theme.SURFACE_PRESSED : Theme.INPUT);
            context.text(owner.getFont(), owner.trimToWidth(replace, replaceRight - bar.x() - 6), bar.x() + 4, bar.y() + 18, Theme.TEXT, false);
            drawFindToggle(context, findButton(1, 1), "1", false, mouseX, mouseY);
            drawFindToggle(context, findButton(0, 1), "All", false, mouseX, mouseY);
        }
    }

    private void drawFindToggle(GuiGraphicsExtractor context, Rect r, String label, boolean on, int mouseX, int mouseY) {
        boolean hover = r.contains(mouseX, mouseY);
        context.fill(r.x(), r.y(), r.x() + r.w(), r.y() + r.h(), on ? Theme.ACCENT_PRESSED : hover ? Theme.SURFACE_HOVER : Theme.SURFACE_RAISED);
        context.text(owner.getFont(), label, r.x() + (r.w() - owner.getFont().width(label)) / 2, r.y() + 2, Theme.TEXT, false);
    }

    boolean handleFindBarClick(double mx, double my) {
        Rect bar = findBarRect();
        if (!bar.contains(mx, my)) {
            return false;
        }
        owner.findFocused = true;
        if (owner.findMode == FindMode.GOTO) {
            return true;
        }
        if (findButton(4, 0).contains(mx, my)) {
            sessionCaseSensitive = !sessionCaseSensitive;
            owner.findMatchesVersion = -1;
        } else if (findButton(3, 0).contains(mx, my)) {
            sessionWholeWord = !sessionWholeWord;
            owner.findMatchesVersion = -1;
        } else if (findButton(2, 0).contains(mx, my)) {
            findStep(true);
        } else if (findButton(1, 0).contains(mx, my)) {
            findStep(false);
        } else if (findButton(0, 0).contains(mx, my)) {
            closeFind();
        } else if (owner.findMode == FindMode.REPLACE && findButton(1, 1).contains(mx, my)) {
            replaceCurrent();
        } else if (owner.findMode == FindMode.REPLACE && findButton(0, 1).contains(mx, my)) {
            replaceAllMatches();
        } else {
            owner.replaceFocused = owner.findMode == FindMode.REPLACE && my >= bar.y() + 15;
        }
        return true;
    }

    private Rect outlineRect() {
        Rect code = owner.codeTextRect();
        int w = Math.min(300, code.w() - 20);
        int rows = Math.clamp(outlineItems.size(), 1, 12);
        return new Rect(code.x() + (code.w() - w) / 2, code.y() + 6, w, 16 + rows * ScriptEditorScreen.SUGGESTION_ROW_H + 4);
    }

    void renderOutline(GuiGraphicsExtractor context, int mouseX, int mouseY) {
        Rect r = outlineRect();
        context.fill(r.x() - 1, r.y() - 1, r.x() + r.w() + 1, r.y() + r.h() + 1, Theme.BORDER_STRONG);
        context.fill(r.x(), r.y(), r.x() + r.w(), r.y() + r.h(), Theme.SURFACE_RAISED);
        context.text(owner.getFont(), (recentMode ? "Recent files: " : "Go to symbol: ") + owner.outlineQuery + (owner.blinkOn() ? "_" : ""), r.x() + 4, r.y() + 4, Theme.TEXT, false);
        if (outlineItems.isEmpty()) {
            context.text(owner.getFont(), "Nothing found", r.x() + 4, r.y() + 18, Theme.TEXT_DIM, false);
            return;
        }
        int rows = Math.clamp(outlineItems.size(), 1, 12);
        int first = Math.clamp(outlineSelected - rows + 1, 0, Math.max(0, outlineItems.size() - rows));
        for (int i = 0; i < rows && first + i < outlineItems.size(); i++) {
            ScriptOutline.Symbol symbol = outlineItems.get(first + i);
            int y = r.y() + 16 + i * ScriptEditorScreen.SUGGESTION_ROW_H;
            boolean selected = first + i == outlineSelected;
            boolean hover = mouseX >= r.x() && mouseX < r.x() + r.w() && mouseY >= y && mouseY < y + ScriptEditorScreen.SUGGESTION_ROW_H;
            if (selected || hover) {
                context.fill(r.x() + 1, y, r.x() + r.w() - 1, y + ScriptEditorScreen.SUGGESTION_ROW_H, selected ? ScriptEditorScreen.SELECTION : Theme.SURFACE_HOVER);
            }
            if (recentMode) {
                context.text(owner.getFont(), symbol.name(), r.x() + 4, y + 1, symbol.name().equals(owner.currentScriptName) ? Theme.ACCENT_TEXT : Theme.TEXT, false);
                context.text(owner.getFont(), symbol.kind(), r.x() + r.w() - owner.getFont().width(symbol.kind()) - 4, y + 1, Theme.TEXT_DIM, false);
                continue;
            }
            context.text(owner.getFont(), symbol.kind(), r.x() + 4, y + 1, ScriptSyntax.color(ScriptSyntax.Kind.KEYWORD), false);
            context.text(owner.getFont(), symbol.name(), r.x() + 8 + owner.getFont().width("const val"), y + 1, ScriptSyntax.color(ScriptSyntax.Kind.FUNCTION), false);
            String line = ":" + (symbol.line() + 1);
            context.text(owner.getFont(), line, r.x() + r.w() - owner.getFont().width(line) - 4, y + 1, Theme.TEXT_DIM, false);
        }
    }

    boolean handleOutlineClick(double mx, double my) {
        Rect r = outlineRect();
        if (!r.contains(mx, my)) {
            owner.outlineVisible = false;
            return false;
        }
        int rows = Math.clamp(outlineItems.size(), 1, 12);
        int first = Math.clamp(outlineSelected - rows + 1, 0, Math.max(0, outlineItems.size() - rows));
        int row = (int) ((my - (r.y() + 16)) / ScriptEditorScreen.SUGGESTION_ROW_H);
        if (row >= 0 && row < rows) {
            jumpToOutlineItem(first + row);
        }
        return true;
    }

    void drawFindMatches(GuiGraphicsExtractor context, Rect code, List<String> lines) {
        if (owner.findMode == FindMode.NONE || owner.findMode == FindMode.GOTO || owner.findQuery.isEmpty()) {
            return;
        }
        refreshFindMatches();
        if (findMatches.isEmpty()) {
            return;
        }
        int firstVisible = owner.editor.scrollLine;
        int lastVisible = firstVisible + Math.max(1, (code.h() - 6) / ScriptEditorScreen.CODE_LINE_H);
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
                    int y = code.y() + 3 + (lineIdx - owner.editor.scrollLine) * ScriptEditorScreen.CODE_LINE_H;
                    int sx = code.x() + 4 + owner.getFont().width(line.substring(0, s)) - owner.editor.viewLeft;
                    int ex = code.x() + 4 + owner.getFont().width(line.substring(0, e)) - owner.editor.viewLeft;
                    context.fill(sx, y, Math.max(sx + 2, ex), y + 9, matchIdx == findCurrent ? 0x90E5A00D : 0x50E5C07B);
                }
                matchIdx++;
            }
            offset = lineEndOffset + 1;
            lineIdx++;
        }
    }
}
