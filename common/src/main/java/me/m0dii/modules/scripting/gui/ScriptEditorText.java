package me.m0dii.modules.scripting.gui;

import me.m0dii.modules.scripting.gui.ScriptEditorScreen.Snapshot;
import me.m0dii.modules.scripting.gui.ScriptEditorScreen.Rect;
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
final class ScriptEditorText {
    private final ScriptEditorScreen owner;

    ScriptEditorText(ScriptEditorScreen owner) {
        this.owner = owner;
    }

    private static final int CURRENT_LINE = 0x144C8BF5;
    private static final int HISTORY_LIMIT = 180;

    void updateClickCount(int cursorIdx) {
        long now = System.currentTimeMillis();
        if (cursorIdx == owner.editor.lastClickCursor && (now - owner.editor.lastClickAt) < 320L) {
            owner.editor.clickCount++;
            if (owner.editor.clickCount > 3) {
                owner.editor.clickCount = 1;
            }
        } else {
            owner.editor.clickCount = 1;
        }
        owner.editor.lastClickCursor = cursorIdx;
        owner.editor.lastClickAt = now;
    }

    void selectWordAt(int index) {
        int c = Math.clamp(index, 0, owner.editor.text.length());
        int start = c;
        int end = c;
        while (start > 0 && isWord(owner.editor.text.charAt(start - 1))) start--;
        while (end < owner.editor.text.length() && isWord(owner.editor.text.charAt(end))) end++;
        owner.editor.selectionAnchor = start;
        owner.editor.cursor = end;
    }

    void selectLineAt(int index) {
        int start = lineStart(index);
        int end = lineEnd(index);
        owner.editor.selectionAnchor = start;
        owner.editor.cursor = end;
    }

    boolean hasSelection() {
        return owner.editor.selectionAnchor >= 0 && owner.editor.selectionAnchor != owner.editor.cursor;
    }

    String selectedTextOrAll() {
        if (!hasSelection()) {
            return owner.editor.text;
        }
        int start = Math.min(owner.editor.selectionAnchor, owner.editor.cursor);
        int end = Math.max(owner.editor.selectionAnchor, owner.editor.cursor);
        return owner.editor.text.substring(start, end);
    }

    void replaceSelectionOrInsert(String insert, boolean saveHistory) {
        if (insert == null || insert.isEmpty()) {
            return;
        }
        if (saveHistory) {
            saveUndo();
        }
        String value = normalize(insert);
        if (hasSelection()) {
            int start = Math.min(owner.editor.selectionAnchor, owner.editor.cursor);
            int end = Math.max(owner.editor.selectionAnchor, owner.editor.cursor);
            owner.editor.text = owner.editor.text.substring(0, start) + value + owner.editor.text.substring(end);
            owner.editor.cursor = start + value.length();
            owner.editor.selectionAnchor = -1;
        } else {
            owner.editor.text = owner.editor.text.substring(0, owner.editor.cursor) + value + owner.editor.text.substring(owner.editor.cursor);
            owner.editor.cursor += value.length();
        }
        owner.markEdited();
        clampEditor();
    }

    void deleteSelection(boolean saveHistory) {
        if (!hasSelection()) {
            return;
        }
        if (saveHistory) {
            saveUndo();
        }
        int start = Math.min(owner.editor.selectionAnchor, owner.editor.cursor);
        int end = Math.max(owner.editor.selectionAnchor, owner.editor.cursor);
        owner.editor.text = owner.editor.text.substring(0, start) + owner.editor.text.substring(end);
        owner.editor.cursor = start;
        owner.editor.selectionAnchor = -1;
        owner.markEdited();
        clampEditor();
    }

    void insertNewlineWithAutoIndent() {
        saveUndo();
        int startOfLine = lineStart(owner.editor.cursor);
        int endOfLine = lineEnd(owner.editor.cursor);
        String line = owner.editor.text.substring(startOfLine, endOfLine);
        String indent = leadingIndent(line);
        String beforeCursor = owner.editor.text.substring(startOfLine, owner.editor.cursor).trim();
        boolean opens = beforeCursor.endsWith("{") || beforeCursor.endsWith("(") || beforeCursor.endsWith("[");
        char next = owner.editor.cursor < owner.editor.text.length() ? owner.editor.text.charAt(owner.editor.cursor) : 0;
        if (opens && (next == '}' || next == ')' || next == ']') && !hasSelection()) {
            // Between a bracket pair: put the closer on its own line and the cursor on an indented line between.
            String inner = "\n" + indent + "    ";
            replaceSelectionOrInsert(inner + "\n" + indent, false);
            owner.editor.cursor -= indent.length() + 1;
            clampEditor();
            return;
        }
        if (opens) {
            indent += "    ";
        }
        replaceSelectionOrInsert("\n" + indent, false);
    }

    void indentSelectionOrInsert() {
        if (!hasSelection()) {
            replaceSelectionOrInsert("    ", true);
            return;
        }
        saveUndo();
        int start = Math.min(owner.editor.selectionAnchor, owner.editor.cursor);
        int end = Math.max(owner.editor.selectionAnchor, owner.editor.cursor);
        int lineStart = lineStart(start);
        int lineEnd = lineEnd(end);
        String block = owner.editor.text.substring(lineStart, lineEnd);
        String indented = "    " + block.replace("\n", "\n    ");
        owner.editor.text = owner.editor.text.substring(0, lineStart) + indented + owner.editor.text.substring(lineEnd);
        owner.editor.selectionAnchor = lineStart;
        owner.editor.cursor = lineStart + indented.length();
        owner.markEdited();
        clampEditor();
    }

    void unindentSelectionOrLine() {
        saveUndo();
        int start = hasSelection() ? Math.min(owner.editor.selectionAnchor, owner.editor.cursor) : lineStart(owner.editor.cursor);
        int end = hasSelection() ? Math.max(owner.editor.selectionAnchor, owner.editor.cursor) : lineEnd(owner.editor.cursor);
        int blockStart = lineStart(start);
        int blockEnd = lineEnd(end);
        String block = owner.editor.text.substring(blockStart, blockEnd);
        String[] lines = block.split("\\n", -1);
        for (int i = 0; i < lines.length; i++) {
            if (lines[i].startsWith("    ")) {
                lines[i] = lines[i].substring(4);
            } else if (lines[i].startsWith("\t")) {
                lines[i] = lines[i].substring(1);
            }
        }
        String joined = String.join("\n", lines);
        owner.editor.text = owner.editor.text.substring(0, blockStart) + joined + owner.editor.text.substring(blockEnd);
        owner.editor.selectionAnchor = hasSelection() ? blockStart : -1;
        owner.editor.cursor = hasSelection() ? blockStart + joined.length() : Math.max(blockStart, owner.editor.cursor - 4);
        owner.markEdited();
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

    void moveCursor(int next, boolean shift) {
        int old = owner.editor.cursor;
        owner.editor.cursor = Math.clamp(next, 0, owner.editor.text.length());
        if (shift) {
            owner.editor.selectionAnchor = owner.editor.selectionAnchor < 0 ? old : owner.editor.selectionAnchor;
        } else {
            owner.editor.selectionAnchor = -1;
        }
        clampEditor();
    }

    int lineStart(int index) {
        int i = Math.clamp(index, 0, owner.editor.text.length());
        while (i > 0 && owner.editor.text.charAt(i - 1) != '\n') i--;
        return i;
    }

    int lineEnd(int index) {
        int i = Math.clamp(index, 0, owner.editor.text.length());
        while (i < owner.editor.text.length() && owner.editor.text.charAt(i) != '\n') i++;
        return i;
    }

    int verticalMove(int index, int direction) {
        List<String> lines = splitLines(owner.editor.text);
        int remain = Math.clamp(index, 0, owner.editor.text.length());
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
        if (owner.editor.preferredColumn < 0) {
            owner.editor.preferredColumn = col;
        }
        int targetLine = Math.clamp(line + direction, 0, lines.size() - 1);
        int targetCol = Math.min(lines.get(targetLine).length(), owner.editor.preferredColumn);
        int out = 0;
        for (int i = 0; i < targetLine; i++) out += lines.get(i).length() + 1;
        return out + targetCol;
    }

    void clampEditor() {
        owner.editor.cursor = Math.clamp(owner.editor.cursor, 0, owner.editor.text.length());
        if (owner.editor.selectionAnchor > owner.editor.text.length()) {
            owner.editor.selectionAnchor = owner.editor.text.length();
        }
        if (owner.editor.selectionAnchor < -1) {
            owner.editor.selectionAnchor = -1;
        }
        ensureCursorVisible();
    }

    private void ensureCursorVisible() {
        Rect code = owner.codeTextRect();
        int[] pixel = cursorPixel(code, owner.editor.cursor);
        int top = code.y() + 2;
        int bottom = code.y() + code.h() - ScriptEditorScreen.CODE_LINE_H;
        if (pixel[1] < top) {
            owner.editor.scrollLine = Math.max(0, owner.editor.scrollLine - Math.max(1, (top - pixel[1]) / ScriptEditorScreen.CODE_LINE_H));
        } else if (pixel[1] > bottom) {
            owner.editor.scrollLine += Math.max(1, (pixel[1] - bottom) / ScriptEditorScreen.CODE_LINE_H);
        }
        int left = code.x() + 4;
        int right = code.x() + code.w() - 6;
        if (pixel[0] < left) {
            owner.editor.viewLeft = Math.max(0, owner.editor.viewLeft - (left - pixel[0]));
        } else if (pixel[0] > right) {
            owner.editor.viewLeft += (pixel[0] - right);
        }
    }

    int indexFromMouse(int mouseX, int mouseY, Rect code) {
        List<String> lines = splitLines(owner.editor.text);
        int line = Math.clamp(((mouseY - (code.y() + 3)) / ScriptEditorScreen.CODE_LINE_H) + owner.editor.scrollLine, 0, lines.size() - 1);
        String textLine = lines.get(line);
        int localX = Math.max(0, mouseX - (code.x() + 4) + owner.editor.viewLeft);
        int col = textLine.length();
        for (int i = 0; i <= textLine.length(); i++) {
            if (owner.getFont().width(textLine.substring(0, i)) >= localX) {
                col = i;
                break;
            }
        }
        int idx = 0;
        for (int i = 0; i < line; i++) idx += lines.get(i).length() + 1;
        return Math.clamp(idx + col, 0, owner.editor.text.length());
    }

    int[] cursorPixel(Rect code, int index) {
        List<String> lines = splitLines(owner.editor.text);
        int remaining = Math.clamp(index, 0, owner.editor.text.length());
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
        int x = code.x() + 4 + owner.getFont().width(current.substring(0, Math.min(remaining, current.length()))) - owner.editor.viewLeft;
        int y = code.y() + 3 + (line - owner.editor.scrollLine) * ScriptEditorScreen.CODE_LINE_H;
        return new int[]{x, y};
    }

    void drawSelection(GuiGraphicsExtractor context, Rect code, List<String> lines) {
        if (!hasSelection()) {
            return;
        }
        int start = Math.min(owner.editor.selectionAnchor, owner.editor.cursor);
        int end = Math.max(owner.editor.selectionAnchor, owner.editor.cursor);
        int y = code.y() + 3;
        int offset = 0;
        for (int i = 0; i < lines.size(); i++) {
            String line = lines.get(i);
            int lineStart = offset;
            int lineEnd = lineStart + line.length();
            if (i >= owner.editor.scrollLine) {
                if (y > code.y() + code.h() - ScriptEditorScreen.CODE_LINE_H) {
                    break;
                }
                int s = Math.max(start, lineStart);
                int e = Math.min(end, lineEnd);
                if (e > s) {
                    int sx = code.x() + 4 + owner.getFont().width(line.substring(0, s - lineStart)) - owner.editor.viewLeft;
                    int ex = code.x() + 4 + owner.getFont().width(line.substring(0, e - lineStart)) - owner.editor.viewLeft;
                    context.fill(sx, y, ex, y + 9, ScriptEditorScreen.SELECTION);
                }
                y += ScriptEditorScreen.CODE_LINE_H;
            }
            offset = lineEnd + 1;
        }
    }

    void drawCurrentLineHighlight(GuiGraphicsExtractor context, Rect code) {
        int line = lineNumberOfCursor();
        int y = code.y() + 3 + (line - owner.editor.scrollLine) * ScriptEditorScreen.CODE_LINE_H;
        if (y >= code.y() && y <= code.y() + code.h() - ScriptEditorScreen.CODE_LINE_H) {
            context.fill(code.x() + 1, y, code.x() + code.w() - 1, y + ScriptEditorScreen.CODE_LINE_H, CURRENT_LINE);
        }
    }

    int lineNumberOfCursor() {
        int line = 0;
        for (int i = 0; i < Math.min(owner.editor.cursor, owner.editor.text.length()); i++) {
            if (owner.editor.text.charAt(i) == '\n') {
                line++;
            }
        }
        return line;
    }

    void highlightErrorSpans(GuiGraphicsExtractor context, Rect code) {
        for (Diagnostic d : owner.diagnostics) {
            int line = Math.max(1, d.line()) - 1;
            int col = Math.max(1, d.column()) - 1;
            int y = code.y() + 3 + (line - owner.editor.scrollLine) * ScriptEditorScreen.CODE_LINE_H;
            if (y < code.y() || y > code.y() + code.h() - ScriptEditorScreen.CODE_LINE_H) {
                continue;
            }
            context.fill(code.x() + 1, y + 8, code.x() + code.w() - 1, y + 9, 0x90FF5555);
            String lineText = lineTextAt(line);
            int x1 = code.x() + 4 + owner.getFont().width(lineText.substring(0, Math.min(col, lineText.length()))) - owner.editor.viewLeft;
            int x2 = x1 + Math.max(2, owner.getFont().width(lineText.substring(Math.min(col, lineText.length()), Math.min(col + 1, lineText.length()))));
            context.fill(x1, y + 8, x2, y + 9, 0xFFFF7070);
        }
    }

    private String lineTextAt(int zeroBased) {
        List<String> lines = splitLines(owner.editor.text);
        if (zeroBased < 0 || zeroBased >= lines.size()) {
            return "";
        }
        return lines.get(zeroBased);
    }

    void highlightMatchingBracket(GuiGraphicsExtractor context, Rect code) {
        int leftIdx = owner.editor.cursor > 0 ? owner.editor.cursor - 1 : -1;
        if (leftIdx < 0 || leftIdx >= owner.editor.text.length()) {
            return;
        }
        char c = owner.editor.text.charAt(leftIdx);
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
        for (int i = pos; i >= 0 && i < owner.editor.text.length(); i += dir) {
            char v = owner.editor.text.charAt(i);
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
        if (p[1] < code.y() || p[1] > code.y() + code.h() - ScriptEditorScreen.CODE_LINE_H) {
            return;
        }
        int charW = owner.getFont().width("(");
        context.fill(p[0], p[1], p[0] + Math.max(2, charW), p[1] + 1, color);
        context.fill(p[0], p[1] + 8, p[0] + Math.max(2, charW), p[1] + 9, color);
    }

    void saveUndo() {
        owner.undo.push(snapshot());
        owner.redo.clear();
        while (owner.undo.size() > historyLimit()) {
            owner.undo.removeLast();
        }
    }

    boolean undoEdit() {
        if (owner.undo.isEmpty()) {
            return false;
        }
        owner.redo.push(snapshot());
        restore(owner.undo.pop());
        owner.markEdited();
        return true;
    }

    boolean redoEdit() {
        if (owner.redo.isEmpty()) {
            return false;
        }
        owner.undo.push(snapshot());
        restore(owner.redo.pop());
        owner.markEdited();
        return true;
    }

    private int historyLimit() {
        return owner.editor.text.length() > 250_000 ? 60 : HISTORY_LIMIT;
    }

    private Snapshot snapshot() {
        return new Snapshot(owner.editor.text, owner.editor.cursor, owner.editor.selectionAnchor, owner.editor.scrollLine, owner.editor.viewLeft);
    }

    private void restore(Snapshot snapshot) {
        owner.editor.text = snapshot.text();
        owner.editor.cursor = snapshot.cursor();
        owner.editor.selectionAnchor = snapshot.anchor();
        owner.editor.scrollLine = snapshot.scrollLine();
        owner.editor.viewLeft = snapshot.viewLeft();
        clampEditor();
    }
}
