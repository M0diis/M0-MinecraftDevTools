package me.m0dii.modules.scripting.gui;

import me.m0dii.modules.scripting.gui.ScriptEditorScreen.UsageHit;
import me.m0dii.modules.scripting.gui.ScriptEditorScreen.TermLine;
import me.m0dii.modules.scripting.gui.ScriptEditorScreen.Rect;
import me.m0dii.modules.scripting.gui.ScriptEditorScreen.ConsoleRow;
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
final class ScriptEditorConsole {
    private final ScriptEditorScreen owner;

    ScriptEditorConsole(ScriptEditorScreen owner) {
        this.owner = owner;
    }

    private static final int CHAT_INPUT_H = 14;
    private static final List<String> SENT_HISTORY = new ArrayList<>();
    // Tab completion for /commands, from the same command tree the vanilla chat box uses.
    private java.util.concurrent.CompletableFuture<com.mojang.brigadier.suggestion.Suggestions> chatSuggestFuture;
    private String chatSuggestFor = "";
    private List<String> chatSuggestions = List.of();
    private int chatSuggestStart;
    private int chatSuggestEnd;
    private int chatSuggestIndex = -1;
    /** What the input was before the last Tab, so repeated Tab cycles through the same list. */
    private String chatSuggestBase = "";
    private long consoleRowsVersion = -1;
    private int consoleRowsKind = -1;
    private int consoleRowsWidth = -1;
    private long consoleSeenVersion = -1;

    String consoleLabel() {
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
            int indent = line.timeMs() < 0 ? owner.getFont().width("    ") : owner.getFont().width(prefix);
            boolean first = true;
            for (String paragraph : line.text().split("\\R", -1)) {
                String rest = paragraph;
                do {
                    String part = owner.getFont().plainSubstrByWidth(rest, Math.max(20, width - indent));
                    if (part.isEmpty() && !rest.isEmpty()) {
                        part = rest.substring(0, 1);
                    }
                    rows.add(new ConsoleRow(i, first ? prefix + part : part, color, first));
                    first = false;
                    rest = rest.substring(part.length());
                } while (!rest.isEmpty());
            }
        }
        owner.consoleRows = rows;
    }

    void renderConsole(GuiGraphicsExtractor context, Rect panel) {
        int rows = Math.max(1, (listH(panel)) / ScriptEditorScreen.DIAG_ROW_H);
        int textW = panel.w() - 12 - 8;
        int kind = owner.usagesTab ? 2 : owner.chatTab ? 1 : 0;
        long version = owner.usagesTab ? owner.usagesVersion : owner.chatTab ? ChatTerminalLog.version() : ScriptConsole.version();
        if (version != consoleRowsVersion || textW != consoleRowsWidth || kind != consoleRowsKind) {
            owner.termLines = owner.usagesTab ? usageTermLines() : owner.chatTab ? chatTermLines() : consoleTermLines();
            rebuildConsoleRows(owner.termLines, textW);
            consoleRowsVersion = version;
            consoleRowsWidth = textW;
            consoleRowsKind = kind;
            consoleSeenVersion = -1; // follow the newest line after switching tab or resizing
        }
        List<TermLine> lines = owner.termLines;
        int maxScroll = Math.max(0, owner.consoleRows.size() - rows);
        if (version != consoleSeenVersion) {
            consoleSeenVersion = version;
            owner.consoleScroll = maxScroll; // follow new output
        }
        owner.consoleScroll = Math.clamp(owner.consoleScroll, 0, maxScroll);
        int indent = owner.usagesTab ? owner.getFont().width("    ") : owner.getFont().width("00:00:00  ");
        owner.consoleScroll = owner.consoleBar.drag(panel.y() + 16, listH(panel), barThumbH(rows, owner.consoleRows.size(), listH(panel)), maxScroll, owner.consoleScroll);
        if (lines.isEmpty()) {
            String hint = owner.usagesTab ? "Shift+F12 on a name lists where it is used. F12 or Ctrl+click jumps to its definition."
                    : owner.chatTab ? "Chat and commands show here. Type below and press Enter; start with / for a command."
                    : "m0.print(...) output, run results and script errors appear here. Ctrl+Shift+R runs the selection.";
            context.text(owner.getFont(), owner.trimToWidth(hint, panel.w() - 12), panel.x() + 6, panel.y() + 18, Theme.TEXT_DIM, false);
            if (owner.chatTab) {
                renderChatInput(context, panel);
            }
            return;
        }
        for (int i = 0; i < rows && owner.consoleScroll + i < owner.consoleRows.size(); i++) {
            ConsoleRow row = owner.consoleRows.get(owner.consoleScroll + i);
            int x = panel.x() + 6 + (row.first() ? 0 : indent);
            context.text(owner.getFont(), row.text(), x, panel.y() + 16 + i * ScriptEditorScreen.DIAG_ROW_H + 1, row.color(), false);
        }
        drawPanelBar(context, panel, rows, owner.consoleRows.size(), owner.consoleScroll, owner.consoleBar);
        if (owner.chatTab) {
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
        for (UsageHit hit : owner.usageHits) {
            out.add(new TermLine(-1, hit.file() + ":" + hit.line() + "  " + hit.text().strip(), Theme.TEXT));
        }
        return out;
    }

    private List<TermLine> chatTermLines() {
        List<TermLine> out = new ArrayList<>();
        for (ChatTerminalLog.Line line : ChatTerminalLog.lines()) {
            out.add(new TermLine(line.timeMs(), line.text(),
                    line.kind() == ChatTerminalLog.Kind.SENT ? Theme.ACCENT_TEXT : Theme.TEXT));
        }
        return out;
    }

    Rect chatInputRect(Rect panel) {
        return new Rect(panel.x() + 4, panel.y() + panel.h() - CHAT_INPUT_H - 1, panel.w() - 8, CHAT_INPUT_H);
    }

    /** Starts (or collects) the completion request for the input line while it is a command. */
    private void updateChatSuggestions() {
        if (!owner.chatFocused || !owner.chatInput.startsWith("/") || Minecraft.getInstance() == null || Minecraft.getInstance().player == null) {
            chatSuggestions = List.of();
            chatSuggestFuture = null;
            chatSuggestFor = "";
            return;
        }
        if (!owner.chatInput.equals(chatSuggestFor) && !(chatSuggestIndex >= 0 && !chatSuggestBase.isEmpty() && chatSuggestionApplied())) {
            try {
                var connection = Minecraft.getInstance().player.connection;
                var dispatcher = connection.getCommands();
                com.mojang.brigadier.StringReader reader = new com.mojang.brigadier.StringReader(owner.chatInput);
                reader.skip(); // the leading '/'
                var parse = dispatcher.parse(reader, connection.getSuggestionsProvider());
                chatSuggestFuture = dispatcher.getCompletionSuggestions(parse, owner.chatInput.length());
            } catch (RuntimeException e) {
                chatSuggestFuture = null;
            }
            chatSuggestFor = owner.chatInput;
            chatSuggestions = List.of();
            chatSuggestIndex = -1;
            chatSuggestBase = owner.chatInput;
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
                && owner.chatInput.equals(chatSuggestBase.substring(0, chatSuggestStart) + chatSuggestions.get(chatSuggestIndex)
                + chatSuggestBase.substring(Math.min(chatSuggestEnd, chatSuggestBase.length())));
    }

    private void cycleChatSuggestion(boolean backwards) {
        if (chatSuggestions.isEmpty()) {
            return;
        }
        int size = chatSuggestions.size();
        chatSuggestIndex = chatSuggestIndex < 0 ? (backwards ? size - 1 : 0) : Math.floorMod(chatSuggestIndex + (backwards ? -1 : 1), size);
        String base = chatSuggestBase;
        owner.chatInput = base.substring(0, Math.min(chatSuggestStart, base.length())) + chatSuggestions.get(chatSuggestIndex)
                + base.substring(Math.min(chatSuggestEnd, base.length()));
    }

    private void renderChatInput(GuiGraphicsExtractor context, Rect panel) {
        updateChatSuggestions();
        Rect r = chatInputRect(panel);
        if (!chatSuggestions.isEmpty() && owner.chatFocused) {
            // A strip of the candidates just above the input line; the Tab-selected one is bright.
            int y = r.y() - 12;
            context.fill(r.x(), y, r.x() + r.w(), y + 11, 0xF0181E2A);
            int x = r.x() + 4;
            for (int i = 0; i < chatSuggestions.size(); i++) {
                String text = chatSuggestions.get(i);
                int w = owner.getFont().width(text);
                if (x + w > r.x() + r.w() - 8) {
                    context.text(owner.getFont(), "…", x, y + 2, Theme.TEXT_DIM, false);
                    break;
                }
                context.text(owner.getFont(), text, x, y + 2, i == chatSuggestIndex ? Theme.ACCENT_TEXT : Theme.TEXT_MUTED, false);
                x += w + 8;
            }
        }
        context.fill(r.x(), r.y(), r.x() + r.w(), r.y() + r.h(), owner.chatFocused ? Theme.SURFACE_PRESSED : Theme.INPUT);
        String shown = owner.chatInput.isEmpty() && !owner.chatFocused ? "Click to chat or run a /command" : owner.chatInput;
        String prompt = "> ";
        String fitted = owner.getFont().plainSubstrByWidth(shown, Math.max(20, r.w() - 12 - owner.getFont().width(prompt)), true);
        context.text(owner.getFont(), prompt + fitted, r.x() + 4, r.y() + 3, owner.chatInput.isEmpty() ? Theme.TEXT_DIM : Theme.TEXT, false);
        if (owner.chatFocused && owner.blinkOn()) {
            int cx = r.x() + 4 + owner.getFont().width(prompt + fitted);
            context.fill(cx, r.y() + 2, cx + 1, r.y() + r.h() - 2, Theme.TEXT);
        }
    }

    private void sendChatInput() {
        String text = owner.chatInput.strip();
        if (text.isEmpty()) {
            return;
        }
        ChatTerminalLog.send(Minecraft.getInstance(), text);
        if (SENT_HISTORY.isEmpty() || !SENT_HISTORY.getLast().equals(text)) {
            SENT_HISTORY.add(text);
            if (SENT_HISTORY.size() > 100) {
                SENT_HISTORY.removeFirst();
            }
        }
        owner.chatInput = "";
        owner.chatHistoryIndex = -1;
        chatSuggestions = List.of();
        chatSuggestFor = "";
        chatSuggestIndex = -1;
    }

    /** Typing into the Chat tab's input line; true when the key was used. */
    boolean handleChatKey(int key, boolean ctrl) {
        if (key == InputConstants.KEY_ESCAPE) {
            owner.chatFocused = false;
            return true;
        }
        if (key == InputConstants.KEY_RETURN || key == InputConstants.KEY_NUMPADENTER) {
            sendChatInput();
            return true;
        }
        if (key == InputConstants.KEY_TAB) {
            cycleChatSuggestion(owner.isShiftDown());
            return true;
        }
        if (key == InputConstants.KEY_BACKSPACE) {
            if (!owner.chatInput.isEmpty()) {
                owner.chatInput = owner.chatInput.substring(0, owner.chatInput.length() - 1);
            }
            return true;
        }
        if (key == InputConstants.KEY_UP || key == InputConstants.KEY_DOWN) {
            if (!SENT_HISTORY.isEmpty()) {
                int next = owner.chatHistoryIndex < 0 ? SENT_HISTORY.size() : owner.chatHistoryIndex;
                next = Math.clamp(next + (key == InputConstants.KEY_UP ? -1 : 1), 0, SENT_HISTORY.size());
                owner.chatHistoryIndex = next == SENT_HISTORY.size() ? -1 : next;
                owner.chatInput = owner.chatHistoryIndex < 0 ? "" : SENT_HISTORY.get(owner.chatHistoryIndex);
            }
            return true;
        }
        if (ctrl && key == InputConstants.KEY_V && Minecraft.getInstance() != null) {
            owner.chatInput += Minecraft.getInstance().keyboardHandler.getClipboard().replace('\n', ' ');
            return true;
        }
        // Everything else is swallowed so the editor does not act on keys meant for the input line.
        return !ctrl;
    }

    /** Height of the panel's list: the Chat tab keeps a row at the bottom for the input line. */
    int listH(Rect panel) {
        return panel.h() - 18 - (owner.chatTab ? CHAT_INPUT_H : 0);
    }

    static int barThumbH(int visible, int total, int trackH) {
        return Math.max(10, trackH * visible / Math.max(1, total));
    }

    /** The scrollbar of the Problems/Console list, drawn inside the panel's right edge. */
    void drawPanelBar(GuiGraphicsExtractor context, Rect panel, int visible, int total, int scroll, me.m0dii.gui.local.ScrollbarDrag drag) {
        if (total <= visible) {
            return;
        }
        int trackY = panel.y() + 16;
        int trackH = listH(panel);
        int thumbH = barThumbH(visible, total, trackH);
        int thumbY = trackY + (trackH - thumbH) * scroll / Math.max(1, total - visible);
        int x = panel.x() + panel.w() - 6;
        context.fill(x, trackY, x + 3, trackY + trackH, Theme.DIVIDER);
        context.fill(x, thumbY, x + 3, thumbY + thumbH, me.m0dii.gui.local.ScrollbarDrag.thumbColor(drag.active(), x, thumbY, 3, thumbH));
    }
}
