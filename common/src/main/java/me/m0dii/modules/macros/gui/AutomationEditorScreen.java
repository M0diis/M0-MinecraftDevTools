package me.m0dii.modules.macros.gui;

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

/**
 * Rule editor laid out like a sentence: WHEN something happens, ONLY IF it matches, AND these conditions hold
 * (freely nested AND / OR / NOT groups), THEN do things. Everything is picked from dropdowns or completed with
 * Tab suggestions, so nothing has to be remembered.
 */
public final class AutomationEditorScreen extends Screen implements ThemedScreen {
    private static final int RIGHT_PAD = Theme.GAP_L;
    private static final int TOP = MacroWorkbenchScreen.HEADER_H + Theme.GAP_M;
    private static final int FOOTER_H = 30;
    private static final int ROW_H = 22;
    private static final int LIST_ROW_H = 26;
    private static final int INDENT = 16;
    private static final int SUGGEST_ROWS = 8;
    private static final int SUGGEST_ROW_H = 12;
    private static final int DD_ROW_H = 14;
    private static final int DD_MAX_ROWS = 10;
    private static final long TICK_MS = 50L;

    private record Placed(AbstractWidget widget, int rx, int ry) {
    }

    private record Label(String text, int rx, int ry, int color) {
    }

    private record DynLabel(int rx, int ry, int maxW, int lines, Supplier<String> text, IntSupplier color) {
    }

    private record Bar(int rx, int ry1, int ry2, int color) {
    }

    /** One selectable entry of a dropdown or suggestion list. */
    private record Opt(String value, String label, String hint) {
        static Opt of(String value) {
            return new Opt(value, value, "");
        }
    }

    /** How a text box completes: placeholder tokens after "{" and/or a list of values. */
    private record Spec(boolean placeholders, List<String> extraTokens, Supplier<List<Opt>> values, boolean commaList) {
    }

    private record Suggestions(List<Opt> items, int start, int end, boolean placeholder) {
        static final Suggestions NONE = new Suggestions(List.of(), 0, 0, false);
    }

    private final Screen parent;
    private final List<AutomationRule> rules = new ArrayList<>();
    private final List<Placed> placed = new ArrayList<>();
    private final List<Label> labels = new ArrayList<>();
    private final List<DynLabel> dynLabels = new ArrayList<>();
    private final List<Bar> bars = new ArrayList<>();
    private final Map<EditBox, Spec> specs = new IdentityHashMap<>();
    private final Map<Object, String> regexSamples = new IdentityHashMap<>();

    private String selectedId;
    private int scroll;
    private final me.m0dii.gui.local.ScrollbarDrag paneDrag = new me.m0dii.gui.local.ScrollbarDrag();
    private int listScroll;
    private int contentH;
    private boolean dirty;
    private boolean escWarned;
    private boolean testedInMemory;
    private String status = "";
    private int statusColor = Theme.TEXT_MUTED;

    private static final int NAV_TOP = 30;
    private static final int NAV_BAR_W = 3;
    private final List<SidebarNavButton> navItems = new ArrayList<>();
    private int sidebarW;
    private int left;
    private int leftW;
    private int rightX;
    private int rightW;
    private int paneTop;
    private int paneBottom;

    // dropdown overlay
    private boolean ddOpen;
    private List<Opt> ddAll = List.of();
    private List<Opt> ddShown = List.of();
    private String ddCurrent = "";
    private Consumer<String> ddPick;
    private EditBox ddFilter;
    private int ddX;
    private int ddY;
    private int ddW;
    private int ddScroll;
    private int ddHover;

    // tab-completion popup
    private int sugIndex;
    private String sugKey = "";
    private String sugHiddenFor;

    // dry-run report
    private List<String> report;
    private String reportTitle = "";
    private int dragIndex = -1;

    public AutomationEditorScreen(Screen parent) {
        super(Component.literal("Automation Rules"));
        this.parent = parent;
        this.rules.addAll(AutomationModule.INSTANCE.engine().getRules());
        this.rules.sort((a, b) -> Integer.compare(b.priority, a.priority));
        if (!this.rules.isEmpty()) {
            this.selectedId = this.rules.getFirst().id;
        }
    }

    // ---- Layout ------------------------------------------------------------------------------------------------

    // ---- Sidebar scrolling (same rules as the workbench) -----------------------------------------------------

    private int navItemHeight() {
        int available = this.height - NAV_TOP - Theme.CONTROL_H - Theme.GAP_S * 2;
        return Math.clamp(available / MacroWorkbenchScreen.Tab.values().length - 1, 14, 20);
    }

    private int navPitch() {
        return navItemHeight() + 1;
    }

    private int navVisibleCount() {
        int area = this.height - NAV_TOP - Theme.CONTROL_H - Theme.GAP_S * 2;
        return Math.clamp(area / navPitch(), 1, MacroWorkbenchScreen.Tab.values().length);
    }

    private boolean navScrollable() {
        return navVisibleCount() < MacroWorkbenchScreen.Tab.values().length;
    }

    private void revealNavTab() {
        int index = MacroWorkbenchScreen.Tab.AUTOMATION.ordinal();
        int visible = navVisibleCount();
        if (index < MacroWorkbenchScreen.navScroll) {
            MacroWorkbenchScreen.navScroll = index;
        } else if (index >= MacroWorkbenchScreen.navScroll + visible) {
            MacroWorkbenchScreen.navScroll = index - visible + 1;
        }
    }

    private void layoutNav() {
        int visible = navVisibleCount();
        MacroWorkbenchScreen.navScroll = Math.clamp(MacroWorkbenchScreen.navScroll, 0, MacroWorkbenchScreen.Tab.values().length - visible);
        for (int i = 0; i < this.navItems.size(); i++) {
            SidebarNavButton button = this.navItems.get(i);
            boolean in = i >= MacroWorkbenchScreen.navScroll && i < MacroWorkbenchScreen.navScroll + visible;
            button.setY(NAV_TOP + (i - MacroWorkbenchScreen.navScroll) * navPitch());
            button.visible = in;
            button.active = in;
        }
    }

    private int navBarX() {
        return this.sidebarW - NAV_BAR_W - 2;
    }

    private void drawNavBar(GuiGraphicsExtractor context) {
        if (!navScrollable()) {
            return;
        }
        int total = MacroWorkbenchScreen.Tab.values().length;
        int visible = navVisibleCount();
        int trackH = visible * navPitch();
        int thumbH = Math.max(10, trackH * visible / total);
        if (this.navDrag.active()) {
            int next = this.navDrag.drag(NAV_TOP, trackH, thumbH, total - visible, MacroWorkbenchScreen.navScroll);
            if (next != MacroWorkbenchScreen.navScroll) {
                MacroWorkbenchScreen.navScroll = next;
                layoutNav();
            }
        }
        int thumbY = NAV_TOP + (trackH - thumbH) * MacroWorkbenchScreen.navScroll / Math.max(1, total - visible);
        context.fill(navBarX(), NAV_TOP, navBarX() + NAV_BAR_W, NAV_TOP + trackH, Theme.DIVIDER);
        context.fill(navBarX(), thumbY, navBarX() + NAV_BAR_W, thumbY + thumbH,
                me.m0dii.gui.local.ScrollbarDrag.thumbColor(this.navDrag.active(), navBarX(), thumbY, NAV_BAR_W, thumbH));
    }

    private boolean clickNavBar(double mx, double my) {
        if (!navScrollable() || mx < navBarX() - 2 || mx >= this.sidebarW || my < NAV_TOP || my >= NAV_TOP + navVisibleCount() * navPitch()) {
            return false;
        }
        int total = MacroWorkbenchScreen.Tab.values().length;
        int visible = navVisibleCount();
        int trackH = visible * navPitch();
        int thumbH = Math.max(10, trackH * visible / total);
        int thumbY = NAV_TOP + (trackH - thumbH) * MacroWorkbenchScreen.navScroll / Math.max(1, total - visible);
        MacroWorkbenchScreen.navScroll = this.navDrag.pressAndScroll(my, NAV_TOP, trackH, thumbH, thumbY, total - visible);
        layoutNav();
        return true;
    }

    private final me.m0dii.gui.local.ScrollbarDrag navDrag = new me.m0dii.gui.local.ScrollbarDrag();

    private int listTop() {
        return TOP + (Theme.CONTROL_H + 4) * 2 + 2;
    }

    @Override
    protected void init() {
        this.ddOpen = false;
        this.sidebarW = MacroWorkbenchScreen.sidebarWidthFor(this.width);
        this.left = this.sidebarW + Theme.GAP_L;
        this.leftW = Math.clamp((this.width - this.left - RIGHT_PAD) / 4, 130, 210);
        this.rightX = this.left + this.leftW + Theme.GAP_L;
        this.rightW = this.width - this.rightX - RIGHT_PAD;
        this.paneTop = TOP + 4;
        this.paneBottom = this.height - FOOTER_H - 4;

        // Same sidebar as the workbench: pick another page and the workbench opens on it.
        this.navItems.clear();
        int navX = this.sidebarW < 48 ? Theme.GAP_XS : Theme.GAP_M;
        int navW = this.sidebarW - navX * 2;
        int navH = navItemHeight();
        if (navScrollable()) {
            navW -= NAV_BAR_W + 2;
        }
        for (MacroWorkbenchScreen.Tab tab : MacroWorkbenchScreen.Tab.values()) {
            SidebarNavButton item = new SidebarNavButton(navX, NAV_TOP, navW, navH, tab.icon, tab.navLabel,
                    () -> tab == MacroWorkbenchScreen.Tab.AUTOMATION, () -> openPage(tab));
            this.navItems.add(item);
            addRenderableWidget(item);
        }
        revealNavTab();
        layoutNav();
        boolean rail = this.sidebarW < 48;
        Button collapse = Button.builder(Component.literal(rail ? "»" : "«"), b -> {
            MacroWorkbenchScreen.SIDEBAR_COLLAPSED_PREF = !MacroWorkbenchScreen.SIDEBAR_COLLAPSED_PREF;
            this.rebuildWidgets();
        }).bounds(navX, this.height - Theme.CONTROL_H - Theme.GAP_S, this.sidebarW - navX * 2, Theme.CONTROL_H).build();
        collapse.setTooltip(net.minecraft.client.gui.components.Tooltip.create(
                Component.literal(rail ? "Expand sidebar" : "Collapse sidebar")));
        addRenderableWidget(collapse);

        int hw = 56;
        int doneX = this.width - Theme.GAP_L - hw;
        int hy = (MacroWorkbenchScreen.HEADER_H - Theme.CONTROL_H) / 2;
        Button save = Button.builder(Component.literal("Save"), b -> save(false))
                .bounds(doneX - Theme.GAP_S - hw, hy, hw, Theme.CONTROL_H).build();
        ThemedWidgets.icon(save, "save");
        ThemedWidgets.iconTint(save, () -> this.dirty ? Theme.WARNING : 0);
        addRenderableWidget(save);
        Button done = ThemedWidgets.primary(Button.builder(Component.literal("Done"), b -> save(true))
                .bounds(doneX, hy, hw, Theme.CONTROL_H).build());
        ThemedWidgets.icon(done, "exit");
        addRenderableWidget(done);

        int by = this.height - FOOTER_H + 4;
        int bw = Math.clamp((this.width - this.left - RIGHT_PAD - 12) / 3, 52, 84);
        int x = this.width - RIGHT_PAD - bw;
        addRenderableWidget(Button.builder(Component.literal("Test fire"), b -> testFire())
                .bounds(x, by, bw, Theme.CONTROL_H).build());
        x -= bw + 4;
        addRenderableWidget(Button.builder(Component.literal("History"), b -> showHistory())
                .bounds(x, by, bw, Theme.CONTROL_H).build());
        x -= bw + 4;
        addRenderableWidget(Button.builder(Component.literal("Dry run"), b -> dryRun())
                .bounds(x, by, bw, Theme.CONTROL_H).build());

        int half = (this.leftW - 4) / 2;
        int row2 = TOP + Theme.CONTROL_H + 4;
        addRenderableWidget(ThemedWidgets.primary(Button.builder(Component.literal("+ New"), b -> newRule())
                .bounds(this.left, TOP, half, Theme.CONTROL_H).build()));
        addRenderableWidget(Button.builder(Component.literal("Template"), b -> openTemplates(b))
                .bounds(this.left + half + 4, TOP, half, Theme.CONTROL_H).build());
        addRenderableWidget(Button.builder(Component.literal("Copy"), b -> copyRule())
                .bounds(this.left, row2, half, Theme.CONTROL_H).build());
        addRenderableWidget(ThemedWidgets.danger(Button.builder(Component.literal("Delete"), b -> deleteRule())
                .bounds(this.left + half + 4, row2, half, Theme.CONTROL_H).build()));

        rebuildRight();
    }

    private AutomationRule selected() {
        for (AutomationRule rule : this.rules) {
            if (rule.id.equals(this.selectedId)) {
                return rule;
            }
        }
        return null;
    }

    private int innerW() {
        return Math.max(200, this.rightW - 14);
    }

    // ---- Building the page for the selected rule --------------------------------------------------------------

    private void rebuildRight() {
        for (Placed p : this.placed) {
            removeWidget(p.widget());
        }
        this.placed.clear();
        this.labels.clear();
        this.dynLabels.clear();
        this.bars.clear();
        this.specs.clear();
        AutomationRule rule = selected();
        if (rule == null) {
            this.contentH = 0;
            return;
        }
        if (rule.eventFilters == null) {
            rule.eventFilters = new ArrayList<>();
        }
        if (rule.conditions == null) {
            rule.conditions = new ArrayList<>();
        }
        if (rule.actions == null) {
            rule.actions = new ArrayList<>();
        }
        if (rule.conditionMode == null) {
            rule.conditionMode = AutomationRule.GroupMode.ALL;
        }
        int w = innerW();
        int y = 0;

        // Name + enabled
        EditBox name = edit(safe(rule.name), w - 96, 64, "Rule name", v -> {
            rule.name = v;
            touch();
        });
        put(name, 0, y);
        put(button(rule.enabled ? "Enabled" : "Disabled", 92, () -> {
            rule.enabled = !rule.enabled;
            touch();
            rebuildRight();
        }), w - 92, y);
        y += ROW_H + 4;

        // Settings, always visible
        y = settingsBlock(rule, w, y);

        // WHEN
        label("WHEN", 0, y, Theme.ACCENT_TEXT);
        y += 12;
        put(drop(pretty(rule.eventType), w, eventOptions(), rule.eventType.name(), v -> {
            AutomationEventType next = AutomationEventType.valueOf(v);
            if (next != rule.eventType) {
                rule.eventType = next;
                // Keep the filters whose fields still exist for the new event.
                List<AutomationFieldCatalog.FieldOption> fields = AutomationFieldCatalog.eventFilterFields(next);
                rule.eventFilters.removeIf(f -> !f.isGroup() && fields.stream().noneMatch(o -> o.key().equals(f.field)));
                touch();
                rebuildRight();
            }
        }), 0, y);
        y += ROW_H;
        String hint = eventHint(rule.eventType);
        boolean twoLines = this.font.width(hint) > w;
        this.dynLabels.add(new DynLabel(0, y, w, 2, () -> hint, () -> Theme.TEXT_DIM));
        y += twoLines ? 26 : 16;
        if (rule.eventType == AutomationEventType.AT_TIME) {
            y = scheduleRow(rule, w, y);
        }

        // ONLY IF: event filters (groups work like the conditions below)
        label("ONLY IF the event matches   (nest groups for OR / NOT)", 0, y, Theme.ACCENT_TEXT);
        y += 12;
        y = filterTree(rule, w, y);
        y += 8;

        // AND: conditions with groups
        label("AND these conditions hold   (player, world, placeholders; nest groups for OR / NOT)", 0, y, Theme.ACCENT_TEXT);
        y += 12;
        y = conditionTree(rule, w, y);
        y += 6;

        // THEN
        label("THEN do   (top to bottom)", 0, y, Theme.ACCENT_TEXT);
        y += 12;
        if (rule.actions.isEmpty()) {
            label("No action yet: the rule would do nothing.", 0, y + 5, Theme.WARNING);
            y += ROW_H;
        }
        for (int i = 0; i < rule.actions.size(); i++) {
            y = actionRow(rule, i, w, y);
        }
        put(button("+ Add action", 110, () -> {
            rule.actions.add(AutomationRule.Action.message("Automation fired", ""));
            touch();
            rebuildRight();
        }), 0, y);
        label(fit("Type {  in a message to complete placeholders such as {event.message}.", w - 118), 118, y + 5, Theme.TEXT_DIM);
        y += ROW_H + 10;

        this.contentH = y + 8;
        layoutRight();
    }

    /** Priority, cooldown, debounce and rate limit, right under the name. */
    private int settingsBlock(AutomationRule rule, int w, int y) {
        boolean tick = rule.eventType == AutomationEventType.TICK_INTERVAL;
        label("SETTINGS", 0, y, Theme.ACCENT_TEXT);
        y += 12;
        int gap = 6;
        int perRow = w >= 330 ? 5 : 3;
        int fw = Math.max(40, (w - (perRow - 1) * gap) / perRow);
        String[] names = {"Priority", tick ? "Every N ticks" : "Cooldown ms", "Debounce ms", "Max runs", "Per ms"};
        String[] values = {Integer.toString(rule.priority),
                tick ? Long.toString(Math.max(1L, Math.round(Math.max(0L, rule.cooldownMs) / (double) TICK_MS))) : Long.toString(rule.cooldownMs),
                Long.toString(rule.debounceMs), Integer.toString(rule.rateLimitCount), Long.toString(rule.rateLimitWindowMs)};
        for (int i = 0; i < 5; i++) {
            int field = i;
            int x = (i % perRow) * (fw + gap);
            int ry = y + (i / perRow) * (11 + ROW_H);
            label(names[i], x, ry, Theme.TEXT_MUTED);
            put(edit(values[i], fw, 10, names[i], v -> advanced(rule, field, v, tick)), x, ry + 11);
        }
        y += ((4 / perRow) + 1) * (11 + ROW_H);
        this.dynLabels.add(new DynLabel(0, y - 2, w, 2, () -> limitsSummary(rule, tick),
                () -> rule.cooldownMs > 0 || rule.debounceMs > 0 || rule.rateLimitCount > 0 ? Theme.WARNING : Theme.TEXT_DIM));
        return y + 26;
    }

    /** Spells out what the limits mean right now, so a forgotten cooldown does not look like lag. */
    private static String limitsSummary(AutomationRule rule, boolean tick) {
        List<String> parts = new ArrayList<>();
        if (rule.cooldownMs > 0) {
            parts.add(tick ? "runs every " + Math.max(1L, Math.round(rule.cooldownMs / (double) TICK_MS)) + " tick(s)"
                    : "at most once every " + String.format(Locale.ROOT, "%.1f", rule.cooldownMs / 1000.0) + " s (cooldown)");
        }
        if (rule.debounceMs > 0) {
            parts.add("waits " + rule.debounceMs + " ms of quiet first (debounce)");
        }
        if (rule.rateLimitCount > 0 && rule.rateLimitWindowMs > 0) {
            parts.add("max " + rule.rateLimitCount + " runs per " + rule.rateLimitWindowMs + " ms");
        }
        if (parts.isEmpty()) {
            return "No limits: runs on every matching event. Higher priority rules run first.";
        }
        return "Limited: " + String.join(", ", parts) + ".";
    }

    // ---- Condition tree ---------------------------------------------------------------------------------------

    private record Btn(String text, int width, boolean danger, Runnable action) {
    }

    /**
     * The header of a group: a mode dropdown and a few buttons. The dropdown takes what the buttons leave; when
     * that is too little the buttons move to a second row, so nothing runs past the pane.
     */
    private int headerRow(int x, int w, int y, String fullLabel, String shortLabel, List<Opt> options, String current,
                          Consumer<String> pick, Btn... buttons) {
        int total = 0;
        for (Btn b : buttons) {
            total += b.width() + 2;
        }
        int free = w - x - total;
        boolean split = free < 84;
        int dropW = split ? Math.clamp(w - x, 84, 230) : Math.clamp(free, 84, 230);
        put(drop(dropW >= 190 ? fullLabel : shortLabel, dropW, options, current, pick), x, y);
        int bx = split ? x : x + dropW + 2;
        int by = split ? y + ROW_H : y;
        for (Btn b : buttons) {
            Button button = button(b.text(), b.width(), b.action());
            put(b.danger() ? ThemedWidgets.danger(button) : button, bx, by);
            bx += b.width() + 2;
        }
        return y + (split ? 2 : 1) * ROW_H;
    }

    private static String modeShort(AutomationRule.GroupMode mode) {
        return switch (mode == null ? AutomationRule.GroupMode.ALL : mode) {
            case ALL -> "ALL (AND)";
            case ANY -> "ANY (OR)";
            case NONE -> "NONE (NOT)";
        };
    }

    private int conditionTree(AutomationRule rule, int w, int y) {
        // Root header: how the top-level rows combine.
        y = headerRow(0, w, y, modeLabel(rule.conditionMode), modeShort(rule.conditionMode), modeOptions(), rule.conditionMode.name(), v -> {
            rule.conditionMode = AutomationRule.GroupMode.valueOf(v);
            touch();
            rebuildRight();
        }, new Btn("+ Condition", 86, false, () -> {
            rule.conditions.add(newCondition(rule));
            touch();
            rebuildRight();
        }), new Btn("+ Group", 70, false, () -> {
            AutomationRule.Condition g = AutomationRule.Condition.group(AutomationRule.GroupMode.ANY);
            g.children.add(newCondition(rule));
            rule.conditions.add(g);
            touch();
            rebuildRight();
        }));
        if (rule.conditions.isEmpty()) {
            label("No conditions: only the event filters decide.", 0, y + 4, Theme.TEXT_DIM);
            y += ROW_H;
        } else {
            y = conditionList(rule, rule.conditions, 1, w, y);
            int top = y;
            this.dynLabels.add(new DynLabel(0, top, w, 2, () -> "Reads as:  " + expression(rule.conditions, rule.conditionMode, true),
                    () -> Theme.TEXT_DIM));
            y += 26;
        }
        return y;
    }

    private AutomationRule.Condition newCondition(AutomationRule rule) {
        AutomationRule.Condition c = new AutomationRule.Condition();
        c.source = AutomationRule.ConditionSource.PLAYER;
        c.field = "health";
        c.operator = AutomationRule.Operator.LESS_THAN;
        c.value = "10";
        return c;
    }

    private int conditionList(AutomationRule rule, List<AutomationRule.Condition> list, int depth, int w, int y) {
        for (int i = 0; i < list.size(); i++) {
            AutomationRule.Condition c = list.get(i);
            int index = i;
            if (c.isGroup()) {
                y = groupBlock(rule, list, c, index, depth, w, y);
            } else {
                y = leafRow(rule, c, null, w, y, depth * INDENT, () -> list.remove(index));
            }
        }
        return y;
    }

    private int groupBlock(AutomationRule rule, List<AutomationRule.Condition> parentList, AutomationRule.Condition group,
                           int index, int depth, int w, int y) {
        int x = depth * INDENT;
        int barTop = y;
        y = headerRow(x, w, y, modeLabel(group.mode), modeShort(group.mode), modeOptions(), group.mode.name(), v -> {
            group.mode = AutomationRule.GroupMode.valueOf(v);
            touch();
            rebuildRight();
        }, new Btn("+ Cond", 54, false, () -> {
            group.children.add(newCondition(rule));
            touch();
            rebuildRight();
        }), new Btn("+ Group", 56, false, () -> {
            AutomationRule.Condition g = AutomationRule.Condition.group(AutomationRule.GroupMode.ALL);
            g.children.add(newCondition(rule));
            group.children.add(g);
            touch();
            rebuildRight();
        }), new Btn("x", 20, true, () -> {
            parentList.remove(index);
            touch();
            rebuildRight();
        }));
        if (group.children.isEmpty()) {
            label("(empty group, add a condition)", x + INDENT, y + 4, Theme.WARNING);
            y += ROW_H;
        } else {
            y = conditionList(rule, group.children, depth + 1, w, y);
        }
        this.bars.add(new Bar(x + 6, barTop + 2, y - 2, groupColor(group.mode)));
        return y;
    }

    private static int groupColor(AutomationRule.GroupMode mode) {
        return switch (mode) {
            case ALL -> Theme.ACCENT;
            case ANY -> Theme.WARNING;
            case NONE -> Theme.DANGER;
        };
    }

    // ---- A filter or condition row ---------------------------------------------------------------------------

    /**
     * One test row. Pass either {@code cond} (a condition, with a source) or {@code filter} (an event filter);
     * returns the next y.
     */
    private int leafRow(AutomationRule rule, AutomationRule.Condition cond, AutomationRule.EventFilter filter,
                        int w, int y, int indent, Runnable remover) {
        boolean isCond = cond != null;
        int avail = w - indent;
        int x = indent;

        Supplier<List<AutomationFieldCatalog.FieldOption>> fieldCatalog = isCond
                ? () -> AutomationFieldCatalog.conditionFields(cond.source, rule.eventType)
                : () -> AutomationFieldCatalog.eventFilterFields(rule.eventType);

        boolean compact = avail < 400;   // narrow pane: source + field on one row, operator + value on the next
        int srcW = isCond ? (compact ? 66 : Math.max(58, avail * 12 / 100)) : 0;
        int opW = compact ? 100 : Math.max(92, avail * 17 / 100);
        int closeW = 20;
        int fieldW = compact
                ? Math.max(50, avail - (isCond ? srcW + 2 : 0) - 44)
                : Math.max(70, avail * (isCond ? 22 : 28) / 100);

        if (isCond) {
            put(drop(pretty(cond.source), srcW, sourceOptions(), cond.source.name(), v -> {
                AutomationRule.ConditionSource next = AutomationRule.ConditionSource.valueOf(v);
                if (next != cond.source) {
                    cond.source = next;
                    cond.field = "";
                    touch();
                    rebuildRight();
                }
            }), x, y);
            x += srcW + 2;
        }

        String field = isCond ? cond.field : filter.field;
        AutomationRule.Operator op = isCond ? cond.operator : filter.operator;
        String value = isCond ? cond.value : filter.value;

        EditBox fieldBox = edit(safe(field), fieldW, 128, "field", v -> {
            if (isCond) {
                cond.field = v.trim();
            } else {
                filter.field = v.trim();
            }
            touch();
        });
        put(fieldBox, x, y);
        this.specs.put(fieldBox, new Spec(false, List.of(), () -> fieldOptions(fieldCatalog.get(), isCond && cond.source == AutomationRule.ConditionSource.PLACEHOLDER), false));
        x += fieldW + 2;
        put(button("v", 18, () -> openDropdown(fieldBox, fieldOptions(fieldCatalog.get(), isCond && cond.source == AutomationRule.ConditionSource.PLACEHOLDER),
                isCond ? cond.field : filter.field, v -> {
                    if (isCond) {
                        cond.field = v;
                    } else {
                        filter.field = v;
                    }
                    touch();
                    rebuildRight();
                })), x, y);
        x += 20;
        Runnable removeRow = () -> {
            remover.run();
            touch();
            rebuildRight();
        };
        if (compact) {
            put(ThemedWidgets.danger(button("x", closeW, removeRow)), x, y);
            y += ROW_H;
            x = indent;
        }

        put(drop(operatorLabel(op), opW, operatorOptions(), op.name(), v -> {
            AutomationRule.Operator next = AutomationRule.Operator.valueOf(v);
            if (isCond) {
                cond.operator = next;
            } else {
                filter.operator = next;
            }
            touch();
            rebuildRight();
        }), x, y);
        x += opW + 2;

        boolean needsValue = op != AutomationRule.Operator.EXISTS && op != AutomationRule.Operator.NOT_EXISTS;
        List<Opt> valueOpts = valueOptions(rule, fieldCatalog.get(), field, isCond ? cond.source : AutomationRule.ConditionSource.EVENT);
        boolean picker = needsValue && !valueOpts.isEmpty() && op != AutomationRule.Operator.REGEX;
        int valueW = Math.max(50, avail - (x - indent) - (compact ? 0 : closeW + 2) - (picker ? 20 : 0));
        EditBox valueBox = edit(needsValue ? safe(value) : "", valueW, 256, needsValue ? (op == AutomationRule.Operator.REGEX ? "pattern" : "value") : "", v -> {
            if (isCond) {
                cond.value = v;
            } else {
                filter.value = v;
            }
            touch();
        });
        valueBox.setEditable(needsValue);
        put(valueBox, x, y);
        if (picker) {
            this.specs.put(valueBox, new Spec(false, List.of(), () -> valueOpts, op == AutomationRule.Operator.IN_LIST));
            x += valueW + 2;
            put(button("v", 18, () -> openDropdown(valueBox, valueOpts, isCond ? cond.value : filter.value, v -> {
                if (isCond) {
                    cond.value = v;
                } else {
                    filter.value = v;
                }
                touch();
                rebuildRight();
            })), x, y);
            x += 20;
        } else {
            x += valueW + 2;
        }
        if (!compact) {
            put(ThemedWidgets.danger(button("x", closeW, removeRow)), x, y);
        }
        y += ROW_H;

        if (op == AutomationRule.Operator.REGEX) {
            y = regexTester(rule, isCond ? (Object) cond : filter, valueBox, isCond ? () -> cond.ignoreCase : () -> filter.ignoreCase,
                    flag -> {
                        if (isCond) {
                            cond.ignoreCase = flag;
                        } else {
                            filter.ignoreCase = flag;
                        }
                    }, indent, avail, y);
        }
        return y;
    }

    /** Live regex check under a regex row: sample text, case toggle, snippets and the result. */
    private int regexTester(AutomationRule rule, Object key, EditBox patternBox, Supplier<Boolean> ignoreCase,
                            Consumer<Boolean> setIgnoreCase, int x0, int avail, int y) {
        label("Test", x0, y + 6, Theme.TEXT_MUTED);
        boolean narrow = avail < 360;
        int sampleW = narrow ? Math.max(50, avail - 28) : Math.max(60, avail - 28 - 2 - 70 - 2 - 76);
        EditBox sample = edit(this.regexSamples.computeIfAbsent(key, k -> defaultSample(rule.eventType)), sampleW, 256, "sample text to test against", v -> this.regexSamples.put(key, v));
        put(sample, x0 + 28, y);
        int x = narrow ? x0 + 28 : x0 + 28 + sampleW + 2;
        if (narrow) {
            y += ROW_H;
        }
        put(button(ignoreCase.get() ? "Aa: ignore" : "Aa: exact", 70, () -> {
            setIgnoreCase.accept(!ignoreCase.get());
            touch();
            rebuildRight();
        }), x, y);
        x += 72;
        put(drop("Snippets", 76, regexSnippets(rule), "", v -> {
            patternBox.setValue(patternBox.getValue() + v);
            touch();
            rebuildRight();
        }), x, y);
        y += ROW_H - 2;
        dynLabels.add(new DynLabel(x0 + 28, y, avail - 28, 1,
                () -> regexResult(patternBox.getValue(), this.regexSamples.getOrDefault(key, ""), ignoreCase.get()),
                () -> {
                    String r = regexResult(patternBox.getValue(), this.regexSamples.getOrDefault(key, ""), ignoreCase.get());
                    return r.startsWith("MATCH") ? Theme.SUCCESS : r.startsWith("Type") ? Theme.TEXT_DIM : Theme.DANGER;
                }));
        return y + 16;
    }

    private static String defaultSample(AutomationEventType type) {
        return type == AutomationEventType.CHAT_RECEIVED_REGEX ? "<Steve> hello, anyone online?" : "sample text";
    }

    private static String regexResult(String pattern, String sample, boolean ignoreCase) {
        if (pattern == null || pattern.isEmpty()) {
            return "Type a pattern to test it against the sample.";
        }
        try {
            Pattern.compile(pattern);
        } catch (PatternSyntaxException e) {
            return "INVALID: " + e.getDescription() + (e.getIndex() >= 0 ? " (at position " + e.getIndex() + ")" : "");
        }
        AutomationRegex.Result result = AutomationRegex.match(pattern, sample, ignoreCase);
        if (result.error() != null) {
            return "ERROR: " + result.error();
        }
        if (!result.matched()) {
            return "NO MATCH on this sample";
        }
        StringBuilder sb = new StringBuilder("MATCH");
        for (Map.Entry<String, Object> group : result.groups().entrySet()) {
            if (group.getKey().equals("group0")) {
                continue;
            }
            sb.append("   ").append(group.getKey().replace("group.", "")).append("='").append(group.getValue()).append("'");
        }
        return sb.toString();
    }

    private List<Opt> regexSnippets(AutomationRule rule) {
        List<Opt> list = new ArrayList<>();
        String me = Minecraft.getInstance().player == null ? "Name" : Minecraft.getInstance().player.getName().getString();
        list.add(new Opt("^", "^   start of text", ""));
        list.add(new Opt("$", "$   end of text", ""));
        list.add(new Opt("(.*)", "(.*)   capture anything", "becomes {event.group1}"));
        list.add(new Opt("(\\d+)", "(\\d+)   capture a number", "becomes {event.group1}"));
        list.add(new Opt("(\\w+)", "(\\w+)   capture a word", "becomes {event.group1}"));
        list.add(new Opt("\\d+", "\\d+   digits", ""));
        list.add(new Opt("\\w+", "\\w+   word characters", ""));
        list.add(new Opt("\\s+", "\\s+   whitespace", ""));
        list.add(new Opt(".*", ".*   anything", ""));
        list.add(new Opt("(a|b)", "(a|b)   either a or b", ""));
        list.add(new Opt("(?<!\\w)" + Pattern.quote(me) + "(?!\\w)", "your name as a whole word", me));
        list.add(new Opt("(?<name>\\w+)", "(?<name>\\w+)   named capture", "{event.group.name}"));
        return list;
    }

    // ---- Action rows ------------------------------------------------------------------------------------------

    private int actionRow(AutomationRule rule, int index, int w, int y) {
        AutomationRule.Action a = rule.actions.get(index);
        boolean compact = w < 430;   // narrow pane: type + tools on one row, target + option on the next
        int typeW = compact ? Math.max(70, w - 30 - 4 * 22) : Math.max(96, w * 17 / 100);
        boolean usesArg = a.type != AutomationActionType.RUN_MACRO && a.type != AutomationActionType.RUN_SCRIPT
                && a.type != AutomationActionType.SEND_CLIENT_COMMAND && a.type != AutomationActionType.WAIT_TICKS && a.type != AutomationActionType.RUN_RULE;
        boolean wideArg = a.type == AutomationActionType.WEBHOOK || a.type == AutomationActionType.LOG_FILE || a.type == AutomationActionType.SET_VARIABLE || a.type == AutomationActionType.SHOW_TITLE;
        int argW = usesArg ? (wideArg ? Math.max(120, w * 36 / 100) : Math.max(70, w * 16 / 100)) : 0;
        if (compact && usesArg) {
            argW = Math.clamp(argW, 60, (w - 30) / 2);
        }
        int rowY2 = compact ? y + ROW_H : y;
        int x = 0;
        put(button(a.enabled ? "on" : "off", 28, () -> {
            a.enabled = !a.enabled;
            touch();
            rebuildRight();
        }), x, y);
        x += 30;
        put(drop(actionLabel(a.type), typeW, actionOptions(), a.type.name(), v -> {
            AutomationActionType next = AutomationActionType.valueOf(v);
            if (next != a.type) {
                a.type = next;
                if (next == AutomationActionType.WAIT_TICKS && parseLong(a.target, -1L) < 0L) {
                    a.target = "20";
                }
                touch();
                rebuildRight();
            }
        }), x, y);
        x += typeW + 2;
        int toolsX = x;
        if (compact) {
            x = 30;
        }
        int targetW = compact ? Math.max(50, w - 30 - (usesArg ? argW + 2 : 0)) : Math.max(60, w - x - (usesArg ? argW + 2 : 0) - 4 * 22);
        EditBox target = edit(safe(a.target), targetW, 512, targetHint(a.type), v -> {
            a.target = v;
            touch();
        });
        put(target, x, rowY2);
        boolean text = a.type == AutomationActionType.SHOW_MESSAGE || a.type == AutomationActionType.SEND_CLIENT_COMMAND || a.type == AutomationActionType.SHOW_TITLE;
        List<String> eventTokens = new ArrayList<>();
        for (AutomationFieldCatalog.FieldOption f : AutomationFieldCatalog.eventFilterFields(rule.eventType)) {
            eventTokens.add("event." + f.key());
        }
        this.specs.put(target, new Spec(text, eventTokens, targetValues(a.type, rule), false));
        if (text) {
            new PlaceholderAssist(target);
        }
        x += targetW + 2;
        if (usesArg) {
            EditBox arg = edit(safe(a.argument), argW, 128, argumentHint(a.type), v -> {
                a.argument = v;
                touch();
            });
            put(arg, x, rowY2);
            List<Opt> argOpts = argumentOptions(a.type);
            boolean argText = wideArg;
            if (!argOpts.isEmpty() || argText) {
                this.specs.put(arg, new Spec(argText, eventTokens, argOpts.isEmpty() ? null : () -> argOpts, false));
            }
            if (argText) {
                new PlaceholderAssist(arg);
            }
            x += argW + 2;
        }
        if (compact) {
            x = toolsX;
        }
        boolean guarded = a.onlyIf != null && !a.onlyIf.isEmpty();
        put(button(guarded ? "if*" : "if", 20, () -> {
            if (a.onlyIf == null || a.onlyIf.isEmpty()) {
                a.onlyIf = new ArrayList<>();
                a.onlyIf.add(newCondition(rule));
                a.onlyIfMode = AutomationRule.GroupMode.ALL;
                touch();
                rebuildRight();
            } else {
                flash("This action already has a condition; edit it below or remove it with x.", Theme.TEXT_MUTED);
            }
        }), x, y);
        x += 22;
        put(button("^", 20, () -> move(rule, index, -1)), x, y);
        x += 22;
        put(button("v", 20, () -> move(rule, index, 1)), x, y);
        x += 22;
        put(ThemedWidgets.danger(button("x", 20, () -> {
            rule.actions.remove(index);
            touch();
            rebuildRight();
        })), x, y);
        y = rowY2 + ROW_H;
        if (guarded) {
            y = guardBlock(rule, a, w, y);
        }
        return y;
    }

    /** The "only run this action if ..." conditions under an action, indented and with a colored bar. */
    private int guardBlock(AutomationRule rule, AutomationRule.Action a, int w, int y) {
        int x = INDENT;
        int barTop = y;
        y = headerRow(x, w, y, guardLabel(a.onlyIfMode), guardShort(a.onlyIfMode), guardOptions(), a.onlyIfMode.name(), v -> {
            a.onlyIfMode = AutomationRule.GroupMode.valueOf(v);
            touch();
            rebuildRight();
        }, new Btn("+ Cond", 54, false, () -> {
            a.onlyIf.add(newCondition(rule));
            touch();
            rebuildRight();
        }), new Btn("+ Group", 56, false, () -> {
            AutomationRule.Condition g = AutomationRule.Condition.group(AutomationRule.GroupMode.ANY);
            g.children.add(newCondition(rule));
            a.onlyIf.add(g);
            touch();
            rebuildRight();
        }), new Btn("x", 20, true, () -> {
            a.onlyIf = null;
            touch();
            rebuildRight();
        }));
        y = conditionList(rule, a.onlyIf, 2, w, y);
        this.bars.add(new Bar(x + 6, barTop + 2, y - 2, groupColor(a.onlyIfMode)));
        return y + 2;
    }

    private static List<Opt> guardOptions() {
        return List.of(
                new Opt("ALL", "Only run if ALL are true  (AND)", ""),
                new Opt("ANY", "Only run if ANY is true  (OR)", ""),
                new Opt("NONE", "Only run if NONE are true  (NOT)", ""));
    }

    private static String guardShort(AutomationRule.GroupMode mode) {
        return switch (mode == null ? AutomationRule.GroupMode.ALL : mode) {
            case ALL -> "Only if ALL (AND)";
            case ANY -> "Only if ANY (OR)";
            case NONE -> "Only if NONE (NOT)";
        };
    }

    private static String guardLabel(AutomationRule.GroupMode mode) {
        return switch (mode == null ? AutomationRule.GroupMode.ALL : mode) {
            case ALL -> "Only run if ALL are true  (AND)";
            case ANY -> "Only run if ANY is true  (OR)";
            case NONE -> "Only run if NONE are true  (NOT)";
        };
    }

    // ---- Schedule ---------------------------------------------------------------------------------------------

    private String cronKey = "";
    private String cronText = "";
    private long cronAt;

    private int scheduleRow(AutomationRule rule, int w, int y) {
        label("Schedule", 0, y + 5, Theme.TEXT_MUTED);
        int dropW = 84;
        int boxW = Math.max(100, w - 62 - dropW - 4);
        EditBox cron = edit(safe(rule.schedule), boxW, 64, "min hour day month weekday   e.g. */5 * * * *", v -> {
            rule.schedule = v;
            touch();
        });
        put(cron, 62, y);
        put(drop("Presets", dropW, cronPresets(), "", v -> {
            rule.schedule = v;
            touch();
            rebuildRight();
        }), 62 + boxW + 4, y);
        y += ROW_H;
        this.dynLabels.add(new DynLabel(62, y - 2, w - 62, 2, () -> cronSummary(rule.schedule), () -> {
            String err = AutomationCron.validate(rule.schedule);
            return err == null ? Theme.SUCCESS : Theme.DANGER;
        }));
        return y + 26;
    }

    private static List<Opt> cronPresets() {
        return List.of(
                new Opt("* * * * *", "Every minute", "* * * * *"),
                new Opt("*/5 * * * *", "Every 5 minutes", "*/5 * * * *"),
                new Opt("0 * * * *", "Every hour", "0 * * * *"),
                new Opt("0 8 * * *", "Every day at 08:00", "0 8 * * *"),
                new Opt("0 0 * * *", "Every day at midnight", "0 0 * * *"),
                new Opt("0 12 * * mon-fri", "Weekdays at noon", "0 12 * * mon-fri"),
                new Opt("*/30 * * * * *", "Every 30 seconds", "6 fields: seconds first"),
                new Opt("*/10 * * * * *", "Every 10 seconds", "6 fields: seconds first"));
    }

    /** Validity and the next firing times; recomputed only when the text changes or every few seconds. */
    private String cronSummary(String schedule) {
        long now = System.currentTimeMillis();
        String key = safe(schedule);
        if (!key.equals(this.cronKey) || now - this.cronAt > 5000L) {
            this.cronKey = key;
            this.cronAt = now;
            String err = AutomationCron.validate(key);
            if (err != null) {
                this.cronText = "Invalid: " + err + "  (fields: minute hour day month weekday)";
            } else {
                java.time.format.DateTimeFormatter fmt = java.time.format.DateTimeFormatter.ofPattern("EEE d MMM HH:mm:ss", Locale.ENGLISH);
                List<String> next = new ArrayList<>();
                for (java.time.ZonedDateTime t : AutomationCron.parse(key).next(java.time.ZonedDateTime.now(), 3)) {
                    next.add(fmt.format(t));
                }
                this.cronText = next.isEmpty() ? "Valid, but it does not fire within a year." : "Next: " + String.join("  |  ", next);
            }
        }
        return this.cronText;
    }

    // ---- Filter tree ------------------------------------------------------------------------------------------

    private int filterTree(AutomationRule rule, int w, int y) {
        y = headerRow(0, w, y, modeLabel(rule.filterMode), modeShort(rule.filterMode), modeOptions(), rule.filterMode.name(), v -> {
            rule.filterMode = AutomationRule.GroupMode.valueOf(v);
            touch();
            rebuildRight();
        }, new Btn("+ Filter", 70, false, () -> {
            rule.eventFilters.add(newFilter(rule));
            touch();
            rebuildRight();
        }), new Btn("+ Group", 70, false, () -> {
            AutomationRule.EventFilter g = AutomationRule.EventFilter.group(AutomationRule.GroupMode.ANY);
            g.children.add(newFilter(rule));
            rule.eventFilters.add(g);
            touch();
            rebuildRight();
        }));
        if (rule.eventFilters.isEmpty()) {
            label("No filter: it reacts to every event of this kind.", 0, y + 4, Theme.TEXT_DIM);
            return y + ROW_H;
        }
        y = filterList(rule, rule.eventFilters, 1, w, y);
        this.dynLabels.add(new DynLabel(0, y, w, 2, () -> "Reads as:  " + filterExpression(rule.eventFilters, rule.filterMode, true),
                () -> Theme.TEXT_DIM));
        return y + 26;
    }

    private AutomationRule.EventFilter newFilter(AutomationRule rule) {
        AutomationRule.EventFilter f = new AutomationRule.EventFilter();
        List<AutomationFieldCatalog.FieldOption> fields = AutomationFieldCatalog.eventFilterFields(rule.eventType);
        f.field = fields.size() > 3 ? fields.get(3).key() : fields.isEmpty() ? "" : fields.getLast().key();
        return f;
    }

    private int filterList(AutomationRule rule, List<AutomationRule.EventFilter> list, int depth, int w, int y) {
        for (int i = 0; i < list.size(); i++) {
            AutomationRule.EventFilter f = list.get(i);
            int index = i;
            if (f.isGroup()) {
                y = filterGroupBlock(rule, list, f, index, depth, w, y);
            } else {
                y = leafRow(rule, null, f, w, y, depth * INDENT, () -> list.remove(index));
            }
        }
        return y;
    }

    private int filterGroupBlock(AutomationRule rule, List<AutomationRule.EventFilter> parentList, AutomationRule.EventFilter group,
                                 int index, int depth, int w, int y) {
        int x = depth * INDENT;
        int barTop = y;
        y = headerRow(x, w, y, modeLabel(group.mode), modeShort(group.mode), modeOptions(), group.mode.name(), v -> {
            group.mode = AutomationRule.GroupMode.valueOf(v);
            touch();
            rebuildRight();
        }, new Btn("+ Filter", 62, false, () -> {
            group.children.add(newFilter(rule));
            touch();
            rebuildRight();
        }), new Btn("+ Group", 56, false, () -> {
            AutomationRule.EventFilter g = AutomationRule.EventFilter.group(AutomationRule.GroupMode.ALL);
            g.children.add(newFilter(rule));
            group.children.add(g);
            touch();
            rebuildRight();
        }), new Btn("x", 20, true, () -> {
            parentList.remove(index);
            touch();
            rebuildRight();
        }));
        if (group.children.isEmpty()) {
            label("(empty group, add a filter)", x + INDENT, y + 4, Theme.WARNING);
            y += ROW_H;
        } else {
            y = filterList(rule, group.children, depth + 1, w, y);
        }
        this.bars.add(new Bar(x + 6, barTop + 2, y - 2, groupColor(group.mode)));
        return y;
    }

    private String filterExpression(List<AutomationRule.EventFilter> list, AutomationRule.GroupMode mode, boolean top) {
        List<String> parts = new ArrayList<>();
        for (AutomationRule.EventFilter f : list) {
            if (f == null) {
                continue;
            }
            if (f.isGroup()) {
                parts.add(filterExpression(f.children, f.mode, false));
            } else {
                boolean noValue = f.operator == AutomationRule.Operator.EXISTS || f.operator == AutomationRule.Operator.NOT_EXISTS;
                parts.add((safe(f.field).isBlank() ? "?" : f.field) + " " + operatorLabel(f.operator) + (noValue ? "" : " '" + safe(f.value) + "'"));
            }
        }
        if (parts.isEmpty()) {
            return "(empty)";
        }
        AutomationRule.GroupMode m = mode == null ? AutomationRule.GroupMode.ALL : mode;
        String joined = String.join(m == AutomationRule.GroupMode.ALL ? " AND " : " OR ", parts);
        if (m == AutomationRule.GroupMode.NONE) {
            return "NOT (" + joined + ")";
        }
        return top || parts.size() == 1 ? joined : "(" + joined + ")";
    }

    private void move(AutomationRule rule, int index, int delta) {
        int target = index + delta;
        if (target < 0 || target >= rule.actions.size()) {
            return;
        }
        AutomationRule.Action a = rule.actions.remove(index);
        rule.actions.add(target, a);
        touch();
        rebuildRight();
    }

    private void advanced(AutomationRule rule, int field, String raw, boolean tick) {
        long value = parseLong(raw, 0L);
        switch (field) {
            case 0 -> rule.priority = (int) Math.clamp(value, -1000, 1000);
            case 1 -> rule.cooldownMs = tick ? Math.max(1L, value) * TICK_MS : Math.max(0L, value);
            case 2 -> rule.debounceMs = Math.max(0L, value);
            case 3 -> rule.rateLimitCount = (int) Math.clamp(value, 0, 100_000);
            default -> rule.rateLimitWindowMs = Math.max(0L, value);
        }
        touch();
    }

    // ---- Option lists -----------------------------------------------------------------------------------------

    private List<Opt> eventOptions() {
        List<Opt> list = new ArrayList<>();
        for (AutomationEventType t : AutomationEventType.values()) {
            list.add(new Opt(t.name(), pretty(t), eventHint(t)));
        }
        return list;
    }

    private static List<Opt> modeOptions() {
        return List.of(
                new Opt("ALL", "ALL of these are true  (AND)", "every row must pass"),
                new Opt("ANY", "ANY of these is true  (OR)", "at least one row passes"),
                new Opt("NONE", "NONE of these are true  (NOT)", "no row may pass"));
    }

    private static String modeLabel(AutomationRule.GroupMode mode) {
        return switch (mode == null ? AutomationRule.GroupMode.ALL : mode) {
            case ALL -> "ALL of these are true  (AND)";
            case ANY -> "ANY of these is true  (OR)";
            case NONE -> "NONE of these are true  (NOT)";
        };
    }

    private static List<Opt> sourceOptions() {
        return List.of(
                new Opt("EVENT", "Event", "values carried by the event itself"),
                new Opt("PLAYER", "Player", "health, position, held item, block below..."),
                new Opt("WORLD", "World", "dimension, time, weather"),
                new Opt("CLIENT", "Client", "screen, paused, connected"),
                new Opt("PLACEHOLDER", "Placeholder", "any {placeholder} of the mod"));
    }

    private static List<Opt> operatorOptions() {
        List<Opt> list = new ArrayList<>();
        for (AutomationRule.Operator op : AutomationRule.Operator.values()) {
            list.add(new Opt(op.name(), operatorLabel(op), operatorHint(op)));
        }
        return list;
    }

    private static List<Opt> actionOptions() {
        List<Opt> list = new ArrayList<>();
        for (AutomationActionType t : AutomationActionType.values()) {
            list.add(new Opt(t.name(), actionLabel(t), switch (t) {
                case RUN_MACRO -> "run one of your macros";
                case RUN_SCRIPT -> "run a script from the scripts folder";
                case SEND_CLIENT_COMMAND -> "send a chat / client command";
                case TOGGLE_MODULE -> "turn a module on, off or toggle it";
                case SHOW_MESSAGE -> "show a message only you can see";
                case WAIT_TICKS -> "pause the actions below for N ticks (20 = 1 s)";
                case SET_VARIABLE -> "save a value: {var.name}, counters, toggles";
                case PLAY_SOUND -> "play a sound only you hear";
                case SHOW_TITLE -> "big title text in the middle of the screen";
                case RUN_RULE -> "run another rule's actions";
                case WEBHOOK -> "post a message to Discord or any webhook";
                case LOG_FILE -> "append a line to a file in automation-logs";
            }));
        }
        return list;
    }

    private List<Opt> fieldOptions(List<AutomationFieldCatalog.FieldOption> fields, boolean placeholders) {
        List<Opt> list = new ArrayList<>();
        if (placeholders) {
            for (String token : MacroPlaceholders.getKnownPlaceholderTokens()) {
                if (token.indexOf('{') < 0) {
                    list.add(Opt.of(token));
                }
            }
            return list;
        }
        for (AutomationFieldCatalog.FieldOption f : fields) {
            list.add(new Opt(f.key(), f.key() + "   " + f.label(), f.description()));
        }
        return list;
    }

    private static List<String> blockIds;
    private static List<String> itemIds;

    private static List<String> blockIds() {
        if (blockIds == null) {
            blockIds = BuiltInRegistries.BLOCK.keySet().stream().map(Object::toString).sorted().toList();
        }
        return blockIds;
    }

    private static List<String> itemIds() {
        if (itemIds == null) {
            itemIds = BuiltInRegistries.ITEM.keySet().stream().map(Object::toString).sorted().toList();
        }
        return itemIds;
    }

    /** Suggested values for a field, or empty when any text is fine. */
    private List<Opt> valueOptions(AutomationRule rule, List<AutomationFieldCatalog.FieldOption> fields, String field,
                                   AutomationRule.ConditionSource source) {
        String key = safe(field).trim();
        String lower = key.toLowerCase(Locale.ROOT);
        if (lower.isEmpty() || source == AutomationRule.ConditionSource.PLACEHOLDER) {
            return source == AutomationRule.ConditionSource.PLACEHOLDER
                    ? List.of(Opt.of("true"), Opt.of("false"))
                    : List.of();
        }
        if (lower.endsWith("block") || lower.equals("blockbelow") || lower.equals("blockatfeet") || lower.equals("lookingatblock")) {
            return blockIds().stream().map(Opt::of).toList();
        }
        if (lower.equals("entitytype")) {
            return BuiltInRegistries.ENTITY_TYPE.keySet().stream().map(Object::toString).sorted().map(Opt::of).toList();
        }
        if (lower.equals("key") && rule.eventType == AutomationEventType.KEY_PRESSED) {
            return me.m0dii.modules.automation.AutomationPollers.keyNames().stream().map(Opt::of).toList();
        }
        if (lower.equals("name") && rule.eventType == AutomationEventType.VARIABLE_CHANGED) {
            return UserVariables.all().keySet().stream().map(Opt::of).toList();
        }
        if (lower.endsWith("itemid")) {
            return itemIds().stream().map(Opt::of).toList();
        }
        if (lower.contains("dimension")) {
            return List.of(Opt.of("minecraft:overworld"), Opt.of("minecraft:the_nether"), Opt.of("minecraft:the_end"));
        }
        if (lower.equals("type")) {
            List<Opt> types = new ArrayList<>();
            for (AutomationEventType t : AutomationEventType.values()) {
                types.add(Opt.of(t.name()));
            }
            return types;
        }
        for (AutomationFieldCatalog.FieldOption f : fields) {
            if (f.key().equals(key) && f.description().startsWith("True")) {
                return List.of(Opt.of("true"), Opt.of("false"));
            }
        }
        return List.of();
    }

    private Supplier<List<Opt>> targetValues(AutomationActionType type, AutomationRule current) {
        return switch (type) {
            case RUN_MACRO -> () -> MacroDataHandler.getAllMacros().keySet().stream().sorted().map(Opt::of).toList();
            case RUN_SCRIPT -> () -> ScriptStorage.listScripts().stream().map(Opt::of).toList();
            case TOGGLE_MODULE -> () -> ModuleRegistry.allModules().stream().map(Module::getId).sorted().map(Opt::of).toList();
            case SET_VARIABLE -> () -> UserVariables.all().entrySet().stream()
                    .map(e -> new Opt(e.getKey(), e.getKey(), "= " + e.getValue())).toList();
            case RUN_RULE -> () -> this.rules.stream().filter(r -> !r.id.equals(current.id))
                    .map(r -> new Opt(r.id, r.id, r.displayName())).toList();
            case PLAY_SOUND -> () -> BuiltInRegistries.SOUND_EVENT.keySet().stream().map(Object::toString).sorted().map(Opt::of).toList();
            default -> null;
        };
    }

    private static List<Opt> argumentOptions(AutomationActionType type) {
        return switch (type) {
            case SHOW_MESSAGE -> List.of(new Opt("actionbar", "actionbar", "show above the hotbar"),
                    new Opt("ping", "ping", "play a sound"), new Opt("actionbar ping", "actionbar ping", "both"));
            case TOGGLE_MODULE -> List.of(new Opt("on", "on", "enable"), new Opt("off", "off", "disable"), new Opt("toggle", "toggle", "flip"));
            case SET_VARIABLE -> List.of(new Opt("+=1", "+=1", "add one"), new Opt("-=1", "-=1", "subtract one"),
                    new Opt("toggle", "toggle", "true / false"), new Opt("delete", "delete", "remove the variable"),
                    new Opt("0", "0", "reset to zero"), new Opt("{event.message}", "{event.message}", "a value from the event"));
            case PLAY_SOUND -> List.of(new Opt("1 1", "1 1", "normal"), new Opt("1 1.5", "1 1.5", "higher"), new Opt("0.6 0.8", "0.6 0.8", "quiet and low"));
            default -> List.of();
        };
    }

    private static String targetHint(AutomationActionType type) {
        return switch (type) {
            case RUN_MACRO -> "macro name (Tab to pick)";
            case RUN_SCRIPT -> "script file (Tab to pick)";
            case SEND_CLIENT_COMMAND -> "/command  or chat text";
            case TOGGLE_MODULE -> "module id (Tab to pick)";
            case SHOW_MESSAGE -> "message  ({ for placeholders)";
            case WAIT_TICKS -> "ticks to wait (20 = 1 second)";
            case SET_VARIABLE -> "variable name (Tab to pick)";
            case PLAY_SOUND -> "sound id (Tab to pick)";
            case SHOW_TITLE -> "title text  ({ for placeholders})";
            case RUN_RULE -> "rule id (Tab to pick)";
            case WEBHOOK -> "https://discord.com/api/webhooks/...";
            case LOG_FILE -> "file name, e.g. deaths";
        };
    }

    private static String argumentHint(AutomationActionType type) {
        return switch (type) {
            case SHOW_MESSAGE -> "options";
            case TOGGLE_MODULE -> "on / off";
            case SET_VARIABLE -> "value, +=1, -=1, toggle, delete";
            case PLAY_SOUND -> "volume pitch";
            case SHOW_TITLE -> "subtitle";
            case WEBHOOK -> "message  ({ for placeholders})";
            case LOG_FILE -> "line of text  ({ for placeholders})";
            default -> "option";
        };
    }

    // ---- Widget helpers ---------------------------------------------------------------------------------------

    private EditBox edit(String value, int width, int maxLength, String hint, Consumer<String> onChange) {
        EditBox box = new EditBox(this.font, 0, 0, width, Theme.CONTROL_H, Component.empty());
        box.setMaxLength(maxLength);
        box.setValue(value);
        if (hint != null && !hint.isEmpty()) {
            box.setHint(Component.literal(hint));
        }
        box.setResponder(onChange);
        return box;
    }

    private Button button(String text, int width, Runnable action) {
        return Button.builder(Component.literal(text), b -> action.run()).bounds(0, 0, width, Theme.CONTROL_H).build();
    }

    /** A button that opens a searchable dropdown; its label shows the current choice. */
    private Button drop(String text, int width, List<Opt> options, String current, Consumer<String> onPick) {
        Button[] self = new Button[1];
        self[0] = Button.builder(Component.literal(fit(text, width - 16) + " v"), b -> openDropdown(self[0], options, current, onPick))
                .bounds(0, 0, width, Theme.CONTROL_H).build();
        return self[0];
    }

    private void put(AbstractWidget widget, int rx, int ry) {
        addRenderableWidget(widget);
        this.placed.add(new Placed(widget, rx, ry));
    }

    /** Cuts text to {@code width} pixels, ending in "..." when something was dropped. */
    private String fit(String text, int width) {
        if (this.font.width(text) <= width) {
            return text;
        }
        return this.font.plainSubstrByWidth(text, Math.max(0, width - this.font.width("..."))) + "...";
    }

    private void label(String text, int rx, int ry, int color) {
        this.labels.add(new Label(fit(text, Math.max(24, innerW() - rx)), rx, ry, color));
    }

    /** Moves every page widget to its scrolled position; those not fully inside the pane are hidden. */
    private void layoutRight() {
        int max = Math.max(0, this.contentH - (this.paneBottom - this.paneTop));
        this.scroll = Math.clamp(this.scroll, 0, max);
        for (Placed p : this.placed) {
            int y = this.paneTop + p.ry() - this.scroll;
            boolean inView = y >= this.paneTop && y + p.widget().getHeight() <= this.paneBottom;
            p.widget().visible = inView;
            p.widget().active = inView;
            p.widget().setPosition(this.rightX + p.rx(), y);
        }
    }

    // ---- Dropdown ---------------------------------------------------------------------------------------------

    private void openDropdown(AbstractWidget anchor, List<Opt> options, String current, Consumer<String> onPick) {
        closeDropdown();
        if (options == null || options.isEmpty()) {
            flash("Nothing to pick here, type the value instead.", Theme.TEXT_MUTED);
            return;
        }
        this.ddAll = options;
        this.ddCurrent = safe(current);
        this.ddPick = onPick;
        this.ddW = Math.clamp(Math.max(anchor.getWidth(), 300), 200, Math.max(200, this.width - 16));
        this.ddX = Math.clamp(anchor.getX(), 8, Math.max(8, this.width - this.ddW - 8));
        int rows = Math.min(DD_MAX_ROWS, options.size());
        int h = 22 + rows * DD_ROW_H + 4;
        int below = anchor.getY() + anchor.getHeight() + 1;
        this.ddY = below + h > this.height - 4 ? Math.max(4, anchor.getY() - h - 1) : below;
        this.ddFilter = new EditBox(this.font, this.ddX + 3, this.ddY + 3, this.ddW - 6, 16, Component.empty());
        this.ddFilter.setHint(Component.literal("type to search..."));
        this.ddFilter.setResponder(v -> refilterDropdown());
        addWidget(this.ddFilter);
        this.ddOpen = true;
        this.ddScroll = 0;
        this.ddHover = 0;
        refilterDropdown();
        setFocused(this.ddFilter);
        this.ddFilter.setFocused(true);
    }

    private void closeDropdown() {
        if (this.ddFilter != null) {
            removeWidget(this.ddFilter);
            this.ddFilter = null;
        }
        this.ddOpen = false;
    }

    private void refilterDropdown() {
        String q = this.ddFilter == null ? "" : this.ddFilter.getValue().trim().toLowerCase(Locale.ROOT);
        this.ddShown = rank(this.ddAll, q, Integer.MAX_VALUE);
        this.ddScroll = 0;
        this.ddHover = 0;
    }

    private int ddVisibleRows() {
        return Math.min(DD_MAX_ROWS, Math.max(1, this.ddShown.size()));
    }

    private void pickDropdown(int index) {
        if (index < 0 || index >= this.ddShown.size()) {
            return;
        }
        String value = this.ddShown.get(index).value();
        Consumer<String> pick = this.ddPick;
        closeDropdown();
        if (pick != null) {
            pick.accept(value);
        }
    }

    private void drawDropdown(GuiGraphicsExtractor context, int mouseX, int mouseY, float delta) {
        int rows = ddVisibleRows();
        int h = 22 + rows * DD_ROW_H + 4;
        context.fill(this.ddX - 1, this.ddY - 1, this.ddX + this.ddW + 1, this.ddY + h + 1, Theme.BORDER_STRONG);
        context.fill(this.ddX, this.ddY, this.ddX + this.ddW, this.ddY + h, Theme.SURFACE);
        this.ddFilter.extractRenderState(context, mouseX, mouseY, delta);
        int top = this.ddY + 22;
        if (this.ddShown.isEmpty()) {
            context.text(this.font, "No matches", this.ddX + 6, top + 3, Theme.TEXT_DIM, false);
            return;
        }
        for (int i = 0; i < rows; i++) {
            int index = this.ddScroll + i;
            if (index >= this.ddShown.size()) {
                break;
            }
            Opt opt = this.ddShown.get(index);
            int ry = top + i * DD_ROW_H;
            boolean hover = mouseX >= this.ddX && mouseX < this.ddX + this.ddW && mouseY >= ry && mouseY < ry + DD_ROW_H;
            if (hover) {
                this.ddHover = index;
            }
            if (index == this.ddHover) {
                context.fill(this.ddX + 1, ry, this.ddX + this.ddW - 1, ry + DD_ROW_H, Theme.SURFACE_HOVER);
            }
            boolean current = opt.value().equals(this.ddCurrent);
            String label = fit(opt.label(), this.ddW - 12);
            context.text(this.font, label, this.ddX + 6, ry + 3, current ? Theme.ACCENT_TEXT : Theme.TEXT, false);
            if (!opt.hint().isEmpty()) {
                int used = this.font.width(label) + 16;
                int room = this.ddW - used - 8;
                if (room > 40) {
                    String hint = fit(opt.hint(), room);
                    context.text(this.font, hint, this.ddX + this.ddW - 6 - this.font.width(hint), ry + 3, Theme.TEXT_DIM, false);
                }
            }
        }
        if (this.ddShown.size() > rows) {
            int trackH = rows * DD_ROW_H;
            int barH = Math.max(10, trackH * rows / this.ddShown.size());
            int barY = top + (trackH - barH) * this.ddScroll / Math.max(1, this.ddShown.size() - rows);
            context.fill(this.ddX + this.ddW - 4, top, this.ddX + this.ddW - 1, top + trackH, Theme.DIVIDER);
            context.fill(this.ddX + this.ddW - 4, barY, this.ddX + this.ddW - 1, barY + barH, Theme.BORDER_STRONG);
        }
    }

    // ---- Tab completion ---------------------------------------------------------------------------------------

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

    private EditBox focusedSuggestBox() {
        for (Map.Entry<EditBox, Spec> e : this.specs.entrySet()) {
            EditBox box = e.getKey();
            if (box.isFocused() && box.visible) {
                return box;
            }
        }
        return null;
    }

    private Suggestions suggestionsFor(EditBox box) {
        Spec spec = this.specs.get(box);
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

    private void acceptSuggestion(EditBox box, Suggestions s, int index) {
        String value = box.getValue();
        Opt opt = s.items().get(Math.clamp(index, 0, s.items().size() - 1));
        String insert = s.placeholder() ? "{" + opt.value() + "}" : opt.value();
        box.setValue(value.substring(0, s.start()) + insert + value.substring(Math.min(s.end(), value.length())));
        box.moveCursorTo(s.start() + insert.length(), false);
        this.sugIndex = 0;
    }

    private void drawSuggestions(GuiGraphicsExtractor context) {
        EditBox box = focusedSuggestBox();
        if (box == null || this.ddOpen) {
            return;
        }
        Suggestions s = suggestionsFor(box);
        String key = System.identityHashCode(box) + ":" + box.getValue();
        if (!key.equals(this.sugKey)) {
            this.sugKey = key;
            this.sugIndex = 0;
            this.sugHiddenFor = null;
        }
        if (s.items().isEmpty() || key.equals(this.sugHiddenFor)) {
            return;
        }
        this.sugIndex = Math.clamp(this.sugIndex, 0, s.items().size() - 1);
        int width = 0;
        for (Opt o : s.items()) {
            width = Math.max(width, this.font.width(o.label()) + (o.hint().isEmpty() ? 0 : this.font.width(o.hint()) + 16));
        }
        width = Math.clamp(width + 16, 140, Math.max(140, this.width - 16));
        int total = s.items().size() * SUGGEST_ROW_H + 16;
        int x = Math.clamp(box.getX(), 6, Math.max(6, this.width - width - 6));
        int y = box.getY() + box.getHeight() + 2;
        if (y + total > this.height - 4) {
            y = box.getY() - total - 2;
        }
        context.fill(x - 1, y - 1, x + width + 1, y + total + 1, Theme.BORDER_STRONG);
        context.fill(x, y, x + width, y + total, Theme.SURFACE);
        for (int i = 0; i < s.items().size(); i++) {
            Opt o = s.items().get(i);
            int ry = y + 2 + i * SUGGEST_ROW_H;
            if (i == this.sugIndex) {
                context.fill(x + 1, ry, x + width - 1, ry + SUGGEST_ROW_H, Theme.ACCENT_SOFT);
            }
            context.text(this.font, fit(o.label(), width - 12), x + 6, ry + 2, i == this.sugIndex ? Theme.TEXT : Theme.ACCENT_TEXT, false);
            if (!o.hint().isEmpty()) {
                int room = width - this.font.width(o.label()) - 24;
                if (room > 30) {
                    String hint = fit(o.hint(), room);
                    context.text(this.font, hint, x + width - 6 - this.font.width(hint), ry + 2, Theme.TEXT_DIM, false);
                }
            }
        }
        context.text(this.font, "Tab: complete   Up/Down: choose   Esc: hide", x + 6, y + total - 11, Theme.TEXT_DIM, false);
    }

    private boolean clickSuggestion(double mx, double my) {
        EditBox box = focusedSuggestBox();
        if (box == null || this.ddOpen) {
            return false;
        }
        Suggestions s = suggestionsFor(box);
        String key = System.identityHashCode(box) + ":" + box.getValue();
        if (s.items().isEmpty() || key.equals(this.sugHiddenFor)) {
            return false;
        }
        int width = 0;
        for (Opt o : s.items()) {
            width = Math.max(width, this.font.width(o.label()) + (o.hint().isEmpty() ? 0 : this.font.width(o.hint()) + 16));
        }
        width = Math.clamp(width + 16, 140, Math.max(140, this.width - 16));
        int total = s.items().size() * SUGGEST_ROW_H + 16;
        int x = Math.clamp(box.getX(), 6, Math.max(6, this.width - width - 6));
        int y = box.getY() + box.getHeight() + 2;
        if (y + total > this.height - 4) {
            y = box.getY() - total - 2;
        }
        if (mx >= x && mx < x + width && my >= y + 2 && my < y + 2 + s.items().size() * SUGGEST_ROW_H) {
            acceptSuggestion(box, s, (int) ((my - y - 2) / SUGGEST_ROW_H));
            return true;
        }
        return false;
    }

    // ---- Actions ----------------------------------------------------------------------------------------------

    private void touch() {
        this.dirty = true;
        this.escWarned = false;
    }

    private void flash(String text, int color) {
        this.status = text;
        this.statusColor = color;
    }

    private void newRule() {
        AutomationRule rule = new AutomationRule();
        rule.id = AutomationRule.newId();
        rule.name = "New rule";
        rule.eventType = AutomationEventType.CHAT_RECEIVED_REGEX;
        rule.eventFilters = new ArrayList<>();
        rule.conditions = new ArrayList<>();
        rule.actions = new ArrayList<>();
        rule.actions.add(AutomationRule.Action.message("Automation fired", ""));
        addAndSelect(rule);
        flash("New rule added. Pick an event, then what to do.", Theme.SUCCESS);
    }

    private void copyRule() {
        AutomationRule rule = selected();
        if (rule == null) {
            return;
        }
        AutomationRule copy = rule.copy();
        copy.id = AutomationRule.newId();
        copy.name = rule.displayName() + " Copy";
        addAndSelect(copy);
        flash("Copied '" + rule.displayName() + "'.", Theme.SUCCESS);
    }

    private void openTemplates(Button anchor) {
        List<Opt> list = new ArrayList<>();
        for (AutomationTemplates.Template t : AutomationTemplates.ALL) {
            list.add(new Opt(t.id(), t.title(), ""));
        }
        openDropdown(anchor, list, "", id -> {
            for (AutomationTemplates.Template t : AutomationTemplates.ALL) {
                if (t.id().equals(id)) {
                    addTemplate(t);
                    return;
                }
            }
        });
    }

    private void addAndSelect(AutomationRule rule) {
        this.rules.add(rule);
        this.selectedId = rule.id;
        this.scroll = 0;
        touch();
        rebuildRight();
    }

    private void deleteRule() {
        AutomationRule rule = selected();
        if (rule == null) {
            return;
        }
        int index = this.rules.indexOf(rule);
        this.rules.remove(rule);
        this.selectedId = this.rules.isEmpty() ? null : this.rules.get(Math.min(index, this.rules.size() - 1)).id;
        touch();
        rebuildRight();
        flash("Deleted '" + rule.displayName() + "'. Save to keep the change.", Theme.WARNING);
    }

    private void addTemplate(AutomationTemplates.Template template) {
        net.minecraft.client.player.LocalPlayer player = Minecraft.getInstance().player;
        String playerName = player == null ? null : player.getGameProfile().name();
        AutomationRule rule = AutomationTemplates.create(template, new AutomationTemplates.Context(playerName), this.rules);
        addAndSelect(rule);
        flash("Added '" + template.title() + "'.", Theme.SUCCESS);
    }

    private void save(boolean close) {
        AutomationModule.INSTANCE.engine().setRules(this.rules);
        this.dirty = false;
        this.testedInMemory = false;
        flash("Saved " + this.rules.size() + " rule(s).", Theme.SUCCESS);
        if (close) {
            Minecraft.getInstance().gui.setScreen(this.parent);
        }
    }

    private void openPage(MacroWorkbenchScreen.Tab tab) {
        if (tab == MacroWorkbenchScreen.Tab.AUTOMATION) {
            return;
        }
        if (this.dirty) {
            flash("Unsaved changes. Save first, or press Esc twice to discard them.", Theme.WARNING);
            return;
        }
        discardTestRules();
        if (this.parent instanceof MacroWorkbenchScreen workbench) {
            workbench.openTab(tab);
        } else {
            Minecraft.getInstance().gui.setScreen(MacroWorkbenchScreen.create(this.parent, tab));
        }
    }

    private void discardTestRules() {
        if (this.testedInMemory) {
            AutomationModule.INSTANCE.engine().reload();
            this.testedInMemory = false;
        }
    }

    private void cancel() {
        if (this.testedInMemory) {
            AutomationModule.INSTANCE.engine().reload();
        }
        Minecraft.getInstance().gui.setScreen(this.parent);
    }

    private void testFire() {
        AutomationRule rule = selected();
        if (rule == null) {
            return;
        }
        // Run the rules as they are on screen, without saving them.
        AutomationModule.INSTANCE.engine().setRulesInMemory(this.rules);
        this.testedInMemory = true;
        EventBus.getInstance().post(AutomationModule.INSTANCE.sampleEvent(rule.eventType, null));
        AutomationEngine.RuleRuntimeSnapshot snapshot = AutomationModule.INSTANCE.engine().getRuntimeSnapshot(rule.id);
        AutomationEngine.ExecutionRecord last = snapshot.lastExecution();
        if (last == null) {
            flash("Test event sent: '" + rule.displayName() + "' did not run (its filters or conditions did not match).", Theme.WARNING);
        } else {
            flash((last.success() ? "Ran: " : "Failed: ") + last.message(), last.success() ? Theme.SUCCESS : Theme.DANGER);
        }
    }

    /** The last runs of the selected rule, newest first. */
    private void showHistory() {
        AutomationRule rule = selected();
        if (rule == null) {
            return;
        }
        List<String> lines = new ArrayList<>();
        java.time.format.DateTimeFormatter fmt = java.time.format.DateTimeFormatter.ofPattern("HH:mm:ss");
        for (AutomationEngine.ExecutionRecord r : AutomationModule.INSTANCE.engine().history(rule.id)) {
            String at = fmt.format(java.time.Instant.ofEpochMilli(r.timestampMs()).atZone(java.time.ZoneId.systemDefault()));
            lines.add((r.success() ? "✔ " : "✘ ") + at + "  " + r.message() + "   <- " + r.eventSummary() + "  (" + r.durationMs() + " ms)");
        }
        if (lines.isEmpty()) {
            lines.add("This rule has not run since the game started (Test fire runs it once).");
        }
        this.report = lines;
        this.reportTitle = "Last runs of '" + rule.displayName() + "', newest first";
    }

    /** Explains, test by test, how the rule treats a sample event, without running any action. */
    private void dryRun() {
        AutomationRule rule = selected();
        if (rule == null) {
            return;
        }
        try {
            AutomationEvent event = AutomationModule.INSTANCE.sampleEvent(rule.eventType, null);
            List<String> lines = new ArrayList<>(AutomationModule.INSTANCE.engine().explain(rule, event));
            this.report = lines;
            this.reportTitle = "Dry run on a sample event (nothing was executed)";
        } catch (RuntimeException e) {
            flash("Dry run failed: " + e.getMessage(), Theme.DANGER);
        }
    }

    // ---- Rendering --------------------------------------------------------------------------------------------

    @Override
    public void extractRenderState(GuiGraphicsExtractor context, int mouseX, int mouseY, float delta) {
        context.fill(0, 0, this.width, this.height, Theme.SURFACE);
        context.fill(0, 0, this.sidebarW, this.height, Theme.SIDEBAR);
        ThemeDraw.vDivider(context, this.sidebarW, 0, this.height);
        drawNavBar(context);
        if (this.sidebarW < 48) {
            context.text(this.font, "M0", (this.sidebarW - this.font.width("M0")) / 2, 11, Theme.ACCENT, false);
        } else {
            context.text(this.font, "M0", Theme.GAP_M + 8, 11, Theme.ACCENT, false);
            context.text(this.font, "DevTools", Theme.GAP_M + 8 + this.font.width("M0 "), 11, Theme.TEXT, false);
        }
        int titleRight = this.width - Theme.GAP_L - 56 * 2 - Theme.GAP_S - Theme.GAP_M;
        context.text(this.font, "Automation", this.left, 7, Theme.TEXT, false);
        String subtitle = this.dirty ? "Unsaved changes" : "Rules that react to game events";
        context.text(this.font, ThemeDraw.fit(this.font, subtitle, titleRight - this.left), this.left, 19,
                this.dirty ? Theme.WARNING : Theme.TEXT_MUTED, false);
        ThemeDraw.hDivider(context, this.sidebarW + 1, MacroWorkbenchScreen.HEADER_H, this.width - this.sidebarW - 1);

        drawRuleList(context, mouseX, mouseY);

        // right pane
        ThemeDraw.card(context, this.rightX - 4, this.paneTop - 4, this.rightW + 4, this.paneBottom - this.paneTop + 6);
        AutomationRule rule = selected();
        if (rule == null) {
            context.text(this.font, "No rule selected. Click + New or Template.", this.rightX + 8, this.paneTop + 8, Theme.TEXT_MUTED, false);
        }
        layoutRight();
        context.enableScissor(this.rightX - 4, this.paneTop, this.rightX + this.rightW, this.paneBottom);
        for (Bar b : this.bars) {
            int y1 = this.paneTop + b.ry1() - this.scroll;
            int y2 = this.paneTop + b.ry2() - this.scroll;
            context.fill(this.rightX + b.rx(), y1, this.rightX + b.rx() + 2, y2, b.color());
        }
        for (Label l : this.labels) {
            int y = this.paneTop + l.ry() - this.scroll;
            if (y >= this.paneTop - 10 && y < this.paneBottom) {
                context.text(this.font, l.text(), this.rightX + l.rx(), y, l.color(), false);
            }
        }
        for (DynLabel d : this.dynLabels) {
            int y = this.paneTop + d.ry() - this.scroll;
            if (y >= this.paneTop - 14 && y < this.paneBottom) {
                drawWrapped(context, d.text().get(), this.rightX + d.rx(), y, d.maxW(), d.lines(), d.color().getAsInt());
            }
        }
        context.disableScissor();
        drawScrollbar(context);

        // status + footer text
        if (!this.status.isEmpty()) {
            context.text(this.font, this.font.plainSubstrByWidth(this.status, this.width - this.left - 3 * Math.clamp((this.width - this.left - RIGHT_PAD - 12) / 3, 52, 84) - 24),
                    this.left, this.height - FOOTER_H + 9, this.statusColor, false);
        }
        super.extractRenderState(context, mouseX, mouseY, delta);

        drawSuggestions(context);
        if (this.report != null) {
            drawReport(context);
        }
        if (this.ddOpen && this.ddFilter != null) {
            drawDropdown(context, mouseX, mouseY, delta);
        }
    }

    private void drawWrapped(GuiGraphicsExtractor context, String text, int x, int y, int maxW, int maxLines, int color) {
        String rest = text;
        for (int i = 0; i < maxLines && !rest.isEmpty(); i++) {
            boolean last = i == maxLines - 1;
            String line = this.font.plainSubstrByWidth(rest, maxW);
            if (!last && line.length() < rest.length()) {
                int cut = line.lastIndexOf(' ');
                if (cut > line.length() / 2) {
                    line = line.substring(0, cut);
                }
            }
            int consumed = line.length();
            if (last && consumed < rest.length()) {
                line = fit(rest, maxW);
            }
            context.text(this.font, line, x, y + i * 11, color, false);
            rest = rest.substring(consumed).stripLeading();
        }
    }

    private void drawReport(GuiGraphicsExtractor context) {
        int w = Math.min(this.width - 40, 520);
        int lines = Math.min(this.report.size(), 18);
        int h = 30 + lines * 11;
        int x = (this.width - w) / 2;
        int y = Math.max(20, (this.height - h) / 2);
        context.fill(x - 1, y - 1, x + w + 1, y + h + 1, Theme.BORDER_STRONG);
        context.fill(x, y, x + w, y + h, Theme.SURFACE);
        context.text(this.font, this.reportTitle + "   -   click or Esc to close", x + 8, y + 7, Theme.ACCENT_TEXT, false);
        for (int i = 0; i < lines; i++) {
            String line = this.report.get(i);
            int color = line.trim().startsWith("✔") ? Theme.SUCCESS : line.trim().startsWith("✘") ? Theme.DANGER : Theme.TEXT_MUTED;
            context.text(this.font, fit(line, w - 16), x + 8, y + 22 + i * 11, color, false);
        }
    }

    private void drawRuleList(GuiGraphicsExtractor context, int mouseX, int mouseY) {
        int top = listTop();
        int bottom = this.paneBottom + 2;
        ThemeDraw.card(context, this.left, top, this.leftW, bottom - top);
        context.enableScissor(this.left, top, this.left + this.leftW, bottom);
        int y = top + 2 - this.listScroll;
        for (AutomationRule rule : this.rules) {
            boolean selected = rule.id.equals(this.selectedId);
            boolean hover = !this.ddOpen && mouseX >= this.left && mouseX < this.left + this.leftW && mouseY >= y && mouseY < y + LIST_ROW_H;
            if (selected) {
                context.fill(this.left, y, this.left + this.leftW, y + LIST_ROW_H, Theme.ACCENT_SOFT);
            } else if (hover) {
                context.fill(this.left, y, this.left + this.leftW, y + LIST_ROW_H, Theme.SURFACE_HOVER);
            }
            // on/off switch
            context.fill(this.left + 6, y + 8, this.left + 22, y + 18, rule.enabled ? Theme.SUCCESS : Theme.SWITCH_OFF);
            int knob = rule.enabled ? this.left + 15 : this.left + 6;
            context.fill(knob, y + 9, knob + 7, y + 17, Theme.KNOB);
            String name = this.font.plainSubstrByWidth(rule.displayName(), this.leftW - 36);
            context.text(this.font, name, this.left + 28, y + 3, rule.enabled ? Theme.TEXT : Theme.TEXT_DIM, false);
            context.text(this.font, this.font.plainSubstrByWidth(ruleStatus(rule), this.leftW - 36), this.left + 28, y + 14,
                    Theme.TEXT_MUTED, false);
            y += LIST_ROW_H;
        }
        context.disableScissor();
    }

    private String ruleStatus(AutomationRule rule) {
        String text = pretty(rule.eventType);
        try {
            long fired = AutomationModule.INSTANCE.engine().fireCount(rule.id);
            AutomationEngine.ExecutionRecord last = AutomationModule.INSTANCE.engine().getRuntimeSnapshot(rule.id).lastExecution();
            if (fired > 0 && last != null) {
                text += "  " + (last.success() ? "ok" : "ERR") + " x" + fired;
            }
        } catch (RuntimeException ignored) {
            // engine not ready
        }
        return text;
    }

    private boolean pressPaneBar(double mx, double my) {
        int view = this.paneBottom - this.paneTop;
        int trackX = this.rightX + this.rightW - 5;
        if (this.contentH <= view || mx < trackX - 3 || mx >= trackX + 6 || my < this.paneTop || my >= this.paneBottom) {
            return false;
        }
        int barH = Math.max(16, view * view / this.contentH);
        int max = this.contentH - view;
        int barY = this.paneTop + (view - barH) * this.scroll / max;
        this.scroll = this.paneDrag.pressAndScroll(my, this.paneTop, view, barH, barY, max);
        return true;
    }

    private void drawScrollbar(GuiGraphicsExtractor context) {
        int view = this.paneBottom - this.paneTop;
        if (this.contentH <= view) {
            return;
        }
        int trackX = this.rightX + this.rightW - 5;
        int barH = Math.max(16, view * view / this.contentH);
        int max = this.contentH - view;
        this.scroll = this.paneDrag.drag(this.paneTop, view, barH, max, this.scroll);
        int barY = this.paneTop + (view - barH) * this.scroll / max;
        context.fill(trackX, this.paneTop, trackX + 3, this.paneBottom, Theme.DIVIDER);
        context.fill(trackX, barY, trackX + 3, barY + barH,
                me.m0dii.gui.local.ScrollbarDrag.thumbColor(this.paneDrag.active(), trackX, barY, 3, barH));
    }

    // ---- Input ------------------------------------------------------------------------------------------------

    @Override
    public boolean mouseClicked(MouseButtonEvent click, boolean doubled) {
        double mx = click.x();
        double my = click.y();
        if (click.button() == InputConstants.MOUSE_BUTTON_LEFT && this.report == null && !this.ddOpen && pressPaneBar(mx, my)) {
            return true;
        }
        if (this.report != null) {
            this.report = null;
            return true;
        }
        if (this.ddOpen) {
            int rows = ddVisibleRows();
            int h = 22 + rows * DD_ROW_H + 4;
            boolean inside = mx >= this.ddX && mx < this.ddX + this.ddW && my >= this.ddY && my < this.ddY + h;
            if (inside) {
                int top = this.ddY + 22;
                if (my >= top && click.button() == InputConstants.MOUSE_BUTTON_LEFT) {
                    pickDropdown(this.ddScroll + (int) ((my - top) / DD_ROW_H));
                    return true;
                }
                return super.mouseClicked(click, doubled);
            }
            closeDropdown();
            return true;
        }
        if (click.button() == InputConstants.MOUSE_BUTTON_LEFT) {
            if (clickNavBar(mx, my)) {
                return true;
            }
            if (clickSuggestion(mx, my)) {
                return true;
            }
            int top = listTop();
            if (mx >= this.left && mx < this.left + this.leftW && my >= top && my < this.paneBottom + 2) {
                int index = (int) ((my - top - 2 + this.listScroll) / LIST_ROW_H);
                if (index >= 0 && index < this.rules.size()) {
                    AutomationRule rule = this.rules.get(index);
                    if (mx < this.left + 26) {
                        rule.enabled = !rule.enabled;
                        touch();
                        if (rule.id.equals(this.selectedId)) {
                            rebuildRight();
                        }
                    } else {
                        this.dragIndex = index;
                        if (!rule.id.equals(this.selectedId)) {
                            this.selectedId = rule.id;
                            this.scroll = 0;
                            rebuildRight();
                        }
                    }
                    return true;
                }
            }
        }
        return super.mouseClicked(click, doubled);
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent click, double dx, double dy) {
        if (this.dragIndex >= 0 && !this.ddOpen) {
            int target = (int) ((click.y() - listTop() - 2 + this.listScroll) / LIST_ROW_H);
            target = Math.clamp(target, 0, this.rules.size() - 1);
            if (target != this.dragIndex && this.dragIndex < this.rules.size()) {
                AutomationRule moved = this.rules.remove(this.dragIndex);
                this.rules.add(target, moved);
                this.dragIndex = target;
                touch();
            }
            return true;
        }
        return super.mouseDragged(click, dx, dy);
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent click) {
        if (this.dragIndex >= 0) {
            this.dragIndex = -1;
            return true;
        }
        return super.mouseReleased(click);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount) {
        if (this.ddOpen) {
            int max = Math.max(0, this.ddShown.size() - ddVisibleRows());
            this.ddScroll = Math.clamp(this.ddScroll - (int) Math.signum(verticalAmount) * 2, 0, max);
            return true;
        }
        if (mouseX < this.sidebarW && navScrollable()) {
            MacroWorkbenchScreen.navScroll -= verticalAmount > 0 ? 1 : -1;
            layoutNav();
            return true;
        }
        int step = (int) Math.signum(verticalAmount) * -24;
        if (mouseX < this.left + this.leftW + 4) {
            int visible = this.paneBottom - listTop();
            int max = Math.max(0, this.rules.size() * LIST_ROW_H + 4 - visible);
            this.listScroll = Math.clamp(this.listScroll + step, 0, max);
            return true;
        }
        this.scroll += step;
        layoutRight();
        return true;
    }

    @Override
    public boolean keyPressed(KeyEvent input) {
        int key = input.input();
        if (this.report != null) {
            if (key == InputConstants.KEY_ESCAPE) {
                this.report = null;
            }
            return true;
        }
        if (this.ddOpen) {
            if (key == InputConstants.KEY_ESCAPE) {
                closeDropdown();
                return true;
            }
            if (key == InputConstants.KEY_DOWN || key == InputConstants.KEY_UP) {
                int n = this.ddShown.size();
                if (n > 0) {
                    this.ddHover = Math.clamp(this.ddHover + (key == InputConstants.KEY_DOWN ? 1 : -1), 0, n - 1);
                    int rows = ddVisibleRows();
                    if (this.ddHover < this.ddScroll) {
                        this.ddScroll = this.ddHover;
                    } else if (this.ddHover >= this.ddScroll + rows) {
                        this.ddScroll = this.ddHover - rows + 1;
                    }
                }
                return true;
            }
            if (key == InputConstants.KEY_RETURN || key == InputConstants.KEY_NUMPADENTER) {
                pickDropdown(this.ddHover);
                return true;
            }
            return super.keyPressed(input);
        }
        EditBox box = focusedSuggestBox();
        if (box != null) {
            Suggestions s = suggestionsFor(box);
            String sk = System.identityHashCode(box) + ":" + box.getValue();
            boolean showing = !s.items().isEmpty() && !sk.equals(this.sugHiddenFor);
            if (showing) {
                if (key == InputConstants.KEY_TAB) {
                    acceptSuggestion(box, s, this.sugIndex);
                    return true;
                }
                if (key == InputConstants.KEY_DOWN) {
                    this.sugIndex = (this.sugIndex + 1) % s.items().size();
                    return true;
                }
                if (key == InputConstants.KEY_UP) {
                    this.sugIndex = (this.sugIndex + s.items().size() - 1) % s.items().size();
                    return true;
                }
                if (key == InputConstants.KEY_ESCAPE) {
                    this.sugHiddenFor = sk;
                    return true;
                }
            }
        }
        if (key == InputConstants.KEY_ESCAPE) {
            if (this.dirty && !this.escWarned) {
                this.escWarned = true;
                flash("Unsaved changes. Press Esc again to discard them, or Save.", Theme.WARNING);
                return true;
            }
            cancel();
            return true;
        }
        return super.keyPressed(input);
    }

    @Override
    public void onClose() {
        cancel();
    }

    // ---- Text helpers -----------------------------------------------------------------------------------------

    private String expression(List<AutomationRule.Condition> list, AutomationRule.GroupMode mode, boolean top) {
        List<String> parts = new ArrayList<>();
        for (AutomationRule.Condition c : list) {
            if (c == null) {
                continue;
            }
            if (c.isGroup()) {
                parts.add(expression(c.children, c.mode, false));
            } else {
                parts.add(leafText(c));
            }
        }
        if (parts.isEmpty()) {
            return "(empty)";
        }
        AutomationRule.GroupMode m = mode == null ? AutomationRule.GroupMode.ALL : mode;
        String sep = m == AutomationRule.GroupMode.ALL ? " AND " : " OR ";
        String joined = String.join(sep, parts);
        if (m == AutomationRule.GroupMode.NONE) {
            return "NOT (" + joined + ")";
        }
        return top || parts.size() == 1 ? joined : "(" + joined + ")";
    }

    private static String leafText(AutomationRule.Condition c) {
        String field = safe(c.field).isBlank() ? "?" : c.field;
        String op = operatorLabel(c.operator);
        boolean noValue = c.operator == AutomationRule.Operator.EXISTS || c.operator == AutomationRule.Operator.NOT_EXISTS;
        return c.source.name().toLowerCase(Locale.ROOT) + "." + field + " " + op + (noValue ? "" : " '" + safe(c.value) + "'");
    }

    private static String pretty(Enum<?> value) {
        String text = value.name().toLowerCase(Locale.ROOT).replace('_', ' ');
        return Character.toUpperCase(text.charAt(0)) + text.substring(1);
    }

    private static String actionLabel(AutomationActionType type) {
        return switch (type) {
            case RUN_MACRO -> "Run macro";
            case RUN_SCRIPT -> "Run script";
            case SEND_CLIENT_COMMAND -> "Command";
            case TOGGLE_MODULE -> "Toggle module";
            case SHOW_MESSAGE -> "Show message";
            case WAIT_TICKS -> "Wait ticks";
            case SET_VARIABLE -> "Set variable";
            case PLAY_SOUND -> "Play sound";
            case SHOW_TITLE -> "Show title";
            case RUN_RULE -> "Run rule";
            case WEBHOOK -> "Webhook";
            case LOG_FILE -> "Log to file";
        };
    }

    private static String operatorLabel(AutomationRule.Operator op) {
        return switch (op == null ? AutomationRule.Operator.EQUALS : op) {
            case EQUALS -> "is";
            case NOT_EQUALS -> "is not";
            case CONTAINS -> "contains";
            case STARTS_WITH -> "starts with";
            case ENDS_WITH -> "ends with";
            case REGEX -> "matches regex";
            case GREATER_THAN -> ">";
            case GREATER_OR_EQUAL -> ">=";
            case LESS_THAN -> "<";
            case LESS_OR_EQUAL -> "<=";
            case EXISTS -> "exists";
            case NOT_EXISTS -> "is missing";
            case IN_LIST -> "is one of";
        };
    }

    private static String operatorHint(AutomationRule.Operator op) {
        return switch (op) {
            case EQUALS -> "same text or number";
            case NOT_EQUALS -> "anything but this";
            case CONTAINS -> "text includes this";
            case STARTS_WITH -> "text begins with this";
            case ENDS_WITH -> "text ends with this";
            case REGEX -> "pattern, with a live tester";
            case GREATER_THAN, GREATER_OR_EQUAL, LESS_THAN, LESS_OR_EQUAL -> "number comparison";
            case EXISTS -> "the field has a value";
            case NOT_EXISTS -> "the field has no value";
            case IN_LIST -> "one of a comma separated list";
        };
    }

    private static String eventHint(AutomationEventType type) {
        return switch (type) {
            case TICK_INTERVAL -> "Fires every game tick (20 per second); slow it down with 'Every N ticks' above.";
            case PLAYER_MOVE -> "Fires when you move.";
            case WORLD_JOIN -> "Fires when you join a world or server.";
            case WORLD_LEAVE -> "Fires when you leave a world or server.";
            case DIMENSION_CHANGE -> "Fires when you change dimension.";
            case CHAT_RECEIVED_REGEX -> "Fires for each chat message you receive (field: message).";
            case SCREEN_CHANGED -> "Fires when a screen opens or closes.";
            case WEATHER_CHANGED -> "Fires when rain or thunder starts or stops.";
            case HOTBAR_SLOT_CHANGED -> "Fires when you switch hotbar slot.";
            case HELD_ITEM_CHANGED -> "Fires when the item in your hand changes.";
            case PLAYER_LEVEL_CHANGED -> "Fires when your experience level changes.";
            case PLAYER_HEALTH_CHANGED -> "Fires when your health changes.";
            case PLAYER_FOOD_CHANGED -> "Fires when your hunger changes.";
            case PLAYER_DEATH -> "Fires when you die.";
            case AT_TIME -> "Fires at real-world times from a cron schedule, e.g. 30 8 * * * = 08:30 every day.";
            case VARIABLE_CHANGED -> "Fires when a saved variable is set, changed or removed (fields: name, oldValue, value).";
            case ITEM_GAINED -> "Fires when the inventory holds more of an item (picked up, crafted, taken from a chest).";
            case ITEM_LOST -> "Fires when the inventory holds less of an item (dropped, used up, placed).";
            case ENTITY_NEARBY -> "Fires once when an entity comes within 32 blocks; filter on type, hostile or distance.";
            case KEY_PRESSED -> "Fires when a key goes down while no screen is open; filter on the key name.";
        };
    }

    private static long parseLong(String raw, long fallback) {
        try {
            return Long.parseLong(raw.trim());
        } catch (NumberFormatException e) {
            return fallback;
        }
    }
}
