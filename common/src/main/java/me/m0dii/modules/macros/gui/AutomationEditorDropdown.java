package me.m0dii.modules.macros.gui;

import me.m0dii.modules.macros.gui.AutomationEditorScreen.Suggestions;
import me.m0dii.modules.macros.gui.AutomationEditorScreen.Spec;
import me.m0dii.modules.macros.gui.AutomationEditorScreen.Opt;
import com.mojang.blaze3d.platform.InputConstants;
import me.m0dii.gui.theme.SidebarNavButton;
import me.m0dii.gui.theme.Theme;
import me.m0dii.gui.theme.ThemeDraw;
import me.m0dii.gui.theme.ThemedScreen;
import me.m0dii.gui.theme.ThemedWidgets;
import me.m0dii.modules.Module;
import me.m0dii.modules.automation.AutomationActionType;
import me.m0dii.modules.automation.AutomationCron;
import me.m0dii.modules.automation.AutomationEngine;
import me.m0dii.modules.automation.AutomationEvent;
import me.m0dii.modules.automation.AutomationEventType;
import me.m0dii.modules.automation.AutomationFieldCatalog;
import me.m0dii.modules.automation.AutomationModule;
import me.m0dii.modules.automation.AutomationRegex;
import me.m0dii.modules.automation.AutomationRule;
import me.m0dii.modules.automation.AutomationTemplates;
import me.m0dii.modules.automation.EventBus;
import me.m0dii.modules.clickgui.ModuleRegistry;
import me.m0dii.modules.macros.MacroDataHandler;
import me.m0dii.modules.macros.MacroPlaceholders;
import me.m0dii.modules.macros.PlaceholderAssist;
import me.m0dii.modules.scripting.ScriptStorage;
import me.m0dii.modules.variables.UserVariables;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.IntSupplier;
import java.util.function.Supplier;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

import static me.m0dii.modules.macros.gui.MacroWorkbenchAutomationSupport.safe;

/** Split out of {@link AutomationEditorScreen}. */
final class AutomationEditorDropdown {
    private final AutomationEditorScreen owner;

    AutomationEditorDropdown(AutomationEditorScreen owner) {
        this.owner = owner;
    }

    private static final int SUGGEST_ROWS = 8;
    private static final int SUGGEST_ROW_H = 12;
    private static final int DD_MAX_ROWS = 10;
    private List<Opt> ddAll = List.of();
    private String ddCurrent = "";
    private Consumer<String> ddPick;
    private String sugKey = "";

    void openDropdown(AbstractWidget anchor, List<Opt> options, String current, Consumer<String> onPick) {
        closeDropdown();
        if (options == null || options.isEmpty()) {
            owner.flash("Nothing to pick here, type the value instead.", Theme.TEXT_MUTED);
            return;
        }
        this.ddAll = options;
        this.ddCurrent = safe(current);
        this.ddPick = onPick;
        owner.ddW = Math.clamp(Math.max(anchor.getWidth(), 300), 200, Math.max(200, owner.width - 16));
        owner.ddX = Math.clamp(anchor.getX(), 8, Math.max(8, owner.width - owner.ddW - 8));
        int rows = Math.min(DD_MAX_ROWS, options.size());
        int h = 22 + rows * AutomationEditorScreen.DD_ROW_H + 4;
        int below = anchor.getY() + anchor.getHeight() + 1;
        owner.ddY = below + h > owner.height - 4 ? Math.max(4, anchor.getY() - h - 1) : below;
        owner.ddFilter = new EditBox(owner.getFont(), owner.ddX + 3, owner.ddY + 3, owner.ddW - 6, 16, Component.empty());
        owner.ddFilter.setHint(Component.literal("type to search..."));
        owner.ddFilter.setResponder(v -> refilterDropdown());
        owner.addWidget(owner.ddFilter);
        owner.ddOpen = true;
        owner.ddScroll = 0;
        owner.ddHover = 0;
        refilterDropdown();
        owner.setFocused(owner.ddFilter);
        owner.ddFilter.setFocused(true);
    }

    void closeDropdown() {
        if (owner.ddFilter != null) {
            owner.removeWidget(owner.ddFilter);
            owner.ddFilter = null;
        }
        owner.ddOpen = false;
    }

    private void refilterDropdown() {
        String q = owner.ddFilter == null ? "" : owner.ddFilter.getValue().trim().toLowerCase(Locale.ROOT);
        owner.ddShown = rank(this.ddAll, q, Integer.MAX_VALUE);
        owner.ddScroll = 0;
        owner.ddHover = 0;
    }

    int ddVisibleRows() {
        return Math.min(DD_MAX_ROWS, Math.max(1, owner.ddShown.size()));
    }

    void pickDropdown(int index) {
        if (index < 0 || index >= owner.ddShown.size()) {
            return;
        }
        String value = owner.ddShown.get(index).value();
        Consumer<String> pick = this.ddPick;
        closeDropdown();
        if (pick != null) {
            pick.accept(value);
        }
    }

    void drawDropdown(GuiGraphicsExtractor context, int mouseX, int mouseY, float delta) {
        int rows = ddVisibleRows();
        int h = 22 + rows * AutomationEditorScreen.DD_ROW_H + 4;
        context.fill(owner.ddX - 1, owner.ddY - 1, owner.ddX + owner.ddW + 1, owner.ddY + h + 1, Theme.BORDER_STRONG);
        context.fill(owner.ddX, owner.ddY, owner.ddX + owner.ddW, owner.ddY + h, Theme.SURFACE);
        owner.ddFilter.extractRenderState(context, mouseX, mouseY, delta);
        int top = owner.ddY + 22;
        if (owner.ddShown.isEmpty()) {
            context.text(owner.getFont(), "No matches", owner.ddX + 6, top + 3, Theme.TEXT_DIM, false);
            return;
        }
        for (int i = 0; i < rows; i++) {
            int index = owner.ddScroll + i;
            if (index >= owner.ddShown.size()) {
                break;
            }
            Opt opt = owner.ddShown.get(index);
            int ry = top + i * AutomationEditorScreen.DD_ROW_H;
            boolean hover = mouseX >= owner.ddX && mouseX < owner.ddX + owner.ddW && mouseY >= ry && mouseY < ry + AutomationEditorScreen.DD_ROW_H;
            if (hover) {
                owner.ddHover = index;
            }
            if (index == owner.ddHover) {
                context.fill(owner.ddX + 1, ry, owner.ddX + owner.ddW - 1, ry + AutomationEditorScreen.DD_ROW_H, Theme.SURFACE_HOVER);
            }
            boolean current = opt.value().equals(this.ddCurrent);
            String label = owner.fit(opt.label(), owner.ddW - 12);
            context.text(owner.getFont(), label, owner.ddX + 6, ry + 3, current ? Theme.ACCENT_TEXT : Theme.TEXT, false);
            if (!opt.hint().isEmpty()) {
                int used = owner.getFont().width(label) + 16;
                int room = owner.ddW - used - 8;
                if (room > 40) {
                    String hint = owner.fit(opt.hint(), room);
                    context.text(owner.getFont(), hint, owner.ddX + owner.ddW - 6 - owner.getFont().width(hint), ry + 3, Theme.TEXT_DIM, false);
                }
            }
        }
        if (owner.ddShown.size() > rows) {
            int trackH = rows * AutomationEditorScreen.DD_ROW_H;
            int barH = Math.max(10, trackH * rows / owner.ddShown.size());
            int barY = top + (trackH - barH) * owner.ddScroll / Math.max(1, owner.ddShown.size() - rows);
            context.fill(owner.ddX + owner.ddW - 4, top, owner.ddX + owner.ddW - 1, top + trackH, Theme.DIVIDER);
            context.fill(owner.ddX + owner.ddW - 4, barY, owner.ddX + owner.ddW - 1, barY + barH, Theme.BORDER_STRONG);
        }
    }

    /** Matches starting with the query first, then those that merely contain it. */
    private static List<Opt> rank(List<Opt> all, String q, int limit) {
        if (q.isEmpty()) {
            return all.size() > limit ? all.subList(0, limit) : all;
        }
        List<Opt> starts = new ArrayList<>();
        List<Opt> contains = new ArrayList<>();
        for (Opt o : all) {
            String v = o.value().toLowerCase(Locale.ROOT);
            String path = v.substring(v.indexOf(':') + 1);
            String l = o.label().toLowerCase(Locale.ROOT);
            if (v.startsWith(q) || path.startsWith(q)) {
                starts.add(o);
            } else if (v.contains(q) || l.contains(q) || o.hint().toLowerCase(Locale.ROOT).contains(q)) {
                contains.add(o);
            }
            if (starts.size() >= limit) {
                break;
            }
        }
        starts.addAll(contains);
        return starts.size() > limit ? starts.subList(0, limit) : starts;
    }

    EditBox focusedSuggestBox() {
        for (Map.Entry<EditBox, Spec> e : owner.specs.entrySet()) {
            EditBox box = e.getKey();
            if (box.isFocused() && box.visible) {
                return box;
            }
        }
        return null;
    }

    Suggestions suggestionsFor(EditBox box) {
        Spec spec = owner.specs.get(box);
        if (spec == null) {
            return Suggestions.NONE;
        }
        String value = box.getValue();
        int cursor = Math.clamp(box.getCursorPosition(), 0, value.length());
        if (spec.placeholders()) {
            String fragment = me.m0dii.modules.macros.ChatPlaceholders.openFragment(value.substring(0, cursor));
            if (fragment != null) {
                List<Opt> tokens = new ArrayList<>();
                for (String t : spec.extraTokens()) {
                    tokens.add(Opt.of(t));
                }
                for (String t : MacroPlaceholders.getKnownPlaceholderTokens()) {
                    if (t.indexOf('{') < 0) {
                        tokens.add(Opt.of(t));
                    }
                }
                List<Opt> ranked = rank(tokens, fragment.toLowerCase(Locale.ROOT), SUGGEST_ROWS);
                ranked = ranked.stream().filter(o -> !o.value().equalsIgnoreCase(fragment)).toList();
                int open = value.lastIndexOf('{', Math.max(0, cursor - 1));
                int close = cursor < value.length() && value.charAt(cursor) == '}' ? cursor + 1 : cursor;
                if (!ranked.isEmpty() && open >= 0) {
                    return new Suggestions(ranked, open, close, true);
                }
                return Suggestions.NONE;
            }
        }
        if (spec.values() != null) {
            List<Opt> all = spec.values().get();
            if (all == null || all.isEmpty()) {
                return Suggestions.NONE;
            }
            int start = 0;
            String query = value;
            if (spec.commaList()) {
                start = value.lastIndexOf(',') + 1;
                query = value.substring(start).stripLeading();
                start = value.length() - query.length();
            }
            List<Opt> ranked = rank(all, query.toLowerCase(Locale.ROOT), SUGGEST_ROWS);
            if (ranked.size() == 1 && ranked.getFirst().value().equalsIgnoreCase(query)) {
                return Suggestions.NONE;
            }
            if (!ranked.isEmpty()) {
                return new Suggestions(ranked, start, value.length(), false);
            }
        }
        return Suggestions.NONE;
    }

    void acceptSuggestion(EditBox box, Suggestions s, int index) {
        String value = box.getValue();
        Opt opt = s.items().get(Math.clamp(index, 0, s.items().size() - 1));
        String insert = s.placeholder() ? "{" + opt.value() + "}" : opt.value();
        box.setValue(value.substring(0, s.start()) + insert + value.substring(Math.min(s.end(), value.length())));
        box.moveCursorTo(s.start() + insert.length(), false);
        owner.sugIndex = 0;
    }

    void drawSuggestions(GuiGraphicsExtractor context) {
        EditBox box = focusedSuggestBox();
        if (box == null || owner.ddOpen) {
            return;
        }
        Suggestions s = suggestionsFor(box);
        String key = System.identityHashCode(box) + ":" + box.getValue();
        if (!key.equals(this.sugKey)) {
            this.sugKey = key;
            owner.sugIndex = 0;
            owner.sugHiddenFor = null;
        }
        if (s.items().isEmpty() || key.equals(owner.sugHiddenFor)) {
            return;
        }
        owner.sugIndex = Math.clamp(owner.sugIndex, 0, s.items().size() - 1);
        int width = 0;
        for (Opt o : s.items()) {
            width = Math.max(width, owner.getFont().width(o.label()) + (o.hint().isEmpty() ? 0 : owner.getFont().width(o.hint()) + 16));
        }
        width = Math.clamp(width + 16, 140, Math.max(140, owner.width - 16));
        int total = s.items().size() * SUGGEST_ROW_H + 16;
        int x = Math.clamp(box.getX(), 6, Math.max(6, owner.width - width - 6));
        int y = box.getY() + box.getHeight() + 2;
        if (y + total > owner.height - 4) {
            y = box.getY() - total - 2;
        }
        context.fill(x - 1, y - 1, x + width + 1, y + total + 1, Theme.BORDER_STRONG);
        context.fill(x, y, x + width, y + total, Theme.SURFACE);
        for (int i = 0; i < s.items().size(); i++) {
            Opt o = s.items().get(i);
            int ry = y + 2 + i * SUGGEST_ROW_H;
            if (i == owner.sugIndex) {
                context.fill(x + 1, ry, x + width - 1, ry + SUGGEST_ROW_H, Theme.ACCENT_SOFT);
            }
            context.text(owner.getFont(), owner.fit(o.label(), width - 12), x + 6, ry + 2, i == owner.sugIndex ? Theme.TEXT : Theme.ACCENT_TEXT, false);
            if (!o.hint().isEmpty()) {
                int room = width - owner.getFont().width(o.label()) - 24;
                if (room > 30) {
                    String hint = owner.fit(o.hint(), room);
                    context.text(owner.getFont(), hint, x + width - 6 - owner.getFont().width(hint), ry + 2, Theme.TEXT_DIM, false);
                }
            }
        }
        context.text(owner.getFont(), "Tab: complete   Up/Down: choose   Esc: hide", x + 6, y + total - 11, Theme.TEXT_DIM, false);
    }

    boolean clickSuggestion(double mx, double my) {
        EditBox box = focusedSuggestBox();
        if (box == null || owner.ddOpen) {
            return false;
        }
        Suggestions s = suggestionsFor(box);
        String key = System.identityHashCode(box) + ":" + box.getValue();
        if (s.items().isEmpty() || key.equals(owner.sugHiddenFor)) {
            return false;
        }
        int width = 0;
        for (Opt o : s.items()) {
            width = Math.max(width, owner.getFont().width(o.label()) + (o.hint().isEmpty() ? 0 : owner.getFont().width(o.hint()) + 16));
        }
        width = Math.clamp(width + 16, 140, Math.max(140, owner.width - 16));
        int total = s.items().size() * SUGGEST_ROW_H + 16;
        int x = Math.clamp(box.getX(), 6, Math.max(6, owner.width - width - 6));
        int y = box.getY() + box.getHeight() + 2;
        if (y + total > owner.height - 4) {
            y = box.getY() - total - 2;
        }
        if (mx >= x && mx < x + width && my >= y + 2 && my < y + 2 + s.items().size() * SUGGEST_ROW_H) {
            acceptSuggestion(box, s, (int) ((my - y - 2) / SUGGEST_ROW_H));
            return true;
        }
        return false;
    }
}
