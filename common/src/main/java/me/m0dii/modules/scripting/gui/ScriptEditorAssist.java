package me.m0dii.modules.scripting.gui;

import me.m0dii.modules.scripting.gui.ScriptEditorScreen.UiTab;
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
final class ScriptEditorAssist {
    private final ScriptEditorScreen owner;

    ScriptEditorAssist(ScriptEditorScreen owner) {
        this.owner = owner;
    }

    private final List<String> docsLines = new ArrayList<>();
    private final Map<String, Boolean> expandedMethodGroups = new LinkedHashMap<>();
    private final boolean placeholderSuggestionsInScripts = false;

    void renderDocs(GuiGraphicsExtractor context) {
        Rect body = owner.docsRect();
        context.fill(body.x(), body.y(), body.x() + body.w(), body.y() + body.h(), Theme.SURFACE);
        int rows = Math.max(1, (body.h() - 12) / ScriptEditorScreen.CODE_LINE_H);
        int maxScroll = Math.max(0, docsLines.size() - rows);
        owner.docsScroll = Math.clamp(owner.docsScroll, 0, maxScroll);

        int y = body.y() + 4;
        for (int i = owner.docsScroll; i < docsLines.size(); i++) {
            if (y > body.y() + body.h() - ScriptEditorScreen.CODE_LINE_H) {
                break;
            }
            String line = docsLines.get(i);
            int color = line.startsWith("[") ? Theme.ACCENT_TEXT : Theme.TEXT;
            context.text(owner.getFont(), owner.getFont().plainSubstrByWidth(line, body.w() - 16), body.x() + 8, y, color, false);
            y += ScriptEditorScreen.CODE_LINE_H;
        }
    }

    /** Tabs that show a read-only list instead of the editor. */
    boolean readingTab() {
        return owner.tab == UiTab.DOCS;
    }

    void renderSuggestions(GuiGraphicsExtractor context, int mouseX, int mouseY) {
        Rect drop = owner.suggestionsRect();
        int breadcrumbH = 11;
        int visible = Math.clamp(owner.visibleSuggestions.size(), 1, 8);
        int maxScroll = Math.max(0, owner.visibleSuggestions.size() - visible);
        owner.suggestionScroll = Math.clamp(owner.suggestionScroll, 0, maxScroll);
        context.fill(drop.x(), drop.y(), drop.x() + drop.w(), drop.y() + breadcrumbH + visible * ScriptEditorScreen.SUGGESTION_ROW_H, Theme.SURFACE_RAISED);
        String breadcrumb = suggestionBreadcrumb();
        context.text(owner.getFont(), breadcrumb, drop.x() + 4, drop.y() + 1, Theme.ACCENT_TEXT, false);

        for (int i = 0; i < visible; i++) {
            int idx = owner.suggestionScroll + i;
            if (idx >= owner.visibleSuggestions.size()) {
                break;
            }
            int y = drop.y() + breadcrumbH + i * ScriptEditorScreen.SUGGESTION_ROW_H;
            if (idx == owner.suggestionSelected) {
                context.fill(drop.x() + 1, y, drop.x() + drop.w() - 1, y + ScriptEditorScreen.SUGGESTION_ROW_H, ScriptEditorScreen.SELECTION);
            }
            boolean hover = mouseX >= drop.x() && mouseX < drop.x() + drop.w() && mouseY >= y && mouseY < y + ScriptEditorScreen.SUGGESTION_ROW_H;
            DisplaySuggestion ds = owner.visibleSuggestions.get(idx);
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
            context.text(owner.getFont(), label, drop.x() + 4, y + 1, color, false);
        }
    }

    void rebuildDocs() {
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

    void refreshSuggestions() {
        CodeCompletionContext codeContext = codeCompletionContext(owner.editor.text, owner.editor.cursor);
        if (codeContext != null) {
            List<Suggestion> codeSuggestions = resolveCodeSuggestions(codeContext);
            if (!codeSuggestions.isEmpty()) {
                owner.suggestions.clear();
                owner.suggestions.addAll(codeSuggestions);
                rebuildVisibleSuggestions();
                owner.suggestionReplaceStart = codeContext.replaceStart();
                owner.suggestionReplaceEnd = codeContext.replaceEnd();
                owner.suggestionsVisible = true;
                owner.suggestionSelected = 0;
                owner.suggestionScroll = 0;
                return;
            }
        }

        if (!placeholderSuggestionsInScripts) {
            hideSuggestions();
            return;
        }

        PlaceholderCtx ctx = placeholderContext(owner.editor.text, owner.editor.cursor);
        if (ctx == null) {
            hideSuggestions();
            return;
        }
        owner.suggestions.clear();
        owner.suggestionReplaceStart = ctx.replaceStart();
        owner.suggestionReplaceEnd = owner.editor.cursor;
        owner.suggestions.addAll(matchSuggestions(ctx.prefix()));
        rebuildVisibleSuggestions();
        owner.suggestionsVisible = !owner.suggestions.isEmpty();
        owner.suggestionSelected = 0;
        owner.suggestionScroll = 0;
    }

    void hideSuggestions() {
        owner.suggestionsVisible = false;
        owner.suggestions.clear();
        owner.visibleSuggestions.clear();
        owner.suggestionReplaceStart = -1;
        owner.suggestionReplaceEnd = -1;
    }

    void acceptSuggestion() {
        if (!owner.suggestionsVisible || owner.suggestionSelected < 0 || owner.suggestionSelected >= owner.visibleSuggestions.size()) {
            return;
        }
        DisplaySuggestion ds = owner.visibleSuggestions.get(owner.suggestionSelected);
        Suggestion s = ds.suggestion();
        if (ds.groupHeader() && ds.hiddenOverloads() > 0) {
            toggleMethodGroup(ds.groupKey());
            return;
        }
        int start = Math.max(0, owner.suggestionReplaceStart);
        int end = Math.clamp(owner.suggestionReplaceEnd, start, owner.editor.text.length());
        owner.textOps.saveUndo();
        String before = owner.editor.text.substring(0, start);
        String after = owner.editor.text.substring(end);
        String insert = s.insertText() == null ? s.token() : s.insertText();
        if (placeholderSuggestionsInScripts && !after.isEmpty() && !after.startsWith("}")
                && insert.equals(s.token()) && !insert.endsWith("}")) {
            insert = insert + "}";
        }
        owner.editor.text = before + insert + after;
        owner.editor.cursor = before.length() + insert.length();
        owner.editor.selectionAnchor = -1;
        owner.markEdited();
        hideSuggestions();
    }

    void rebuildVisibleSuggestions() {
        owner.visibleSuggestions.clear();
        LinkedHashMap<String, List<Suggestion>> groupedMethods = new LinkedHashMap<>();

        for (Suggestion suggestion : owner.suggestions) {
            if (suggestion.kind() == SuggestionKind.METHOD) {
                String groupKey = methodGroupKey(suggestion);
                groupedMethods.computeIfAbsent(groupKey, ignored -> new ArrayList<>()).add(suggestion);
            } else {
                owner.visibleSuggestions.add(new DisplaySuggestion(suggestion, false, "", 0));
            }
        }

        for (Map.Entry<String, List<Suggestion>> entry : groupedMethods.entrySet()) {
            String key = entry.getKey();
            List<Suggestion> methods = entry.getValue();
            methods.sort(Comparator.comparingInt(Suggestion::score).thenComparing(Suggestion::token));
            Suggestion best = methods.getFirst();
            int hidden = Math.max(0, methods.size() - 1);
            boolean expanded = Boolean.TRUE.equals(expandedMethodGroups.get(key));
            owner.visibleSuggestions.add(new DisplaySuggestion(best, true, key, hidden));
            if (expanded && methods.size() > 1) {
                for (int i = 1; i < methods.size(); i++) {
                    owner.visibleSuggestions.add(new DisplaySuggestion(methods.get(i), false, key, 0));
                }
            }
        }

        owner.visibleSuggestions.sort(Comparator
                .comparingInt((DisplaySuggestion d) -> d.suggestion().score())
                .thenComparing(d -> d.suggestion().token().toLowerCase(Locale.ROOT)));
    }

    void toggleMethodGroup(String key) {
        if (key == null || key.isBlank()) {
            return;
        }
        boolean next = !Boolean.TRUE.equals(expandedMethodGroups.get(key));
        expandedMethodGroups.put(key, next);
        rebuildVisibleSuggestions();
        owner.suggestionSelected = Math.clamp(owner.suggestionSelected, 0, Math.max(0, owner.visibleSuggestions.size() - 1));
        owner.ensureSuggestionVisible();
    }

    private String suggestionBreadcrumb() {
        CodeCompletionContext ctx = codeCompletionContext(owner.editor.text, owner.editor.cursor);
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
}
