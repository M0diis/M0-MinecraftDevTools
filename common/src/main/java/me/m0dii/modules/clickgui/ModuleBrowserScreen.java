package me.m0dii.modules.clickgui;

import me.m0dii.gui.theme.NavIcons;
import me.m0dii.gui.theme.Motion;
import net.minecraft.client.gui.components.Button;
import com.mojang.blaze3d.platform.InputConstants;
import me.m0dii.gui.theme.Theme;
import me.m0dii.gui.theme.ThemeDraw;
import me.m0dii.gui.theme.ThemedScreen;
import me.m0dii.modules.Module;
import me.m0dii.modules.NumericSetting;
import me.m0dii.modules.state.ModuleStateStore;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import org.jetbrains.annotations.Nullable;

import java.util.*;

/**
 * Searchable list of every module with a mouse-friendly settings panel.
 * Type to filter; click the switch (or press Enter) to toggle, click the star to favourite, click a row to show its
 * settings (description, keybind and options). Narrow windows show the list and the settings one at a time.
 */
public class ModuleBrowserScreen extends Screen implements ThemedScreen {
    private static final int ROW_H = 18;
    private static final int TOP = 48;
    private static final int STAR_W = 16;
    private static final int HEADER_BUTTON_W = 52;
    private static final int SWITCH_W = 20;
    private static final int SWITCH_H = 10;
    private static final int LINE_H = 10;
    private static final int VALUE_BOX_W = 46;
    /** Below this width the list and the settings are shown one at a time. */
    private static final int SPLIT_MIN_WIDTH = 520;
    /** From this width the filters are a sidebar; below it they are one button next to the search box. */
    private static final int SIDEBAR_MIN_WIDTH = 640;
    private static final int SIDEBAR_W = 122;
    private static final int FILTER_BUTTON_W = 90;
    private static final int TOOLTIP_DELAY_MS = 450;

    private static final String ALL = "All";
    private static final String ENABLED = "Enabled";
    private static final String FAVOURITES = "Favourites";

    /** Where the player left off, so reopening the screen returns there. */
    private static String sessionFilter = ALL;
    private static @Nullable String sessionModule;

    /** The "open module browser" key, so other UI can show what it is bound to. */
    public static KeyMapping openKey;

    private final Screen parent;
    private final Map<Module, String> categoryOf = new HashMap<>();
    private final List<String> filters = new ArrayList<>(List.of(ALL, ENABLED, FAVOURITES));
    private EditBox searchBox;
    private List<Module> shown = List.of();
    /** Modules listed only because one of their settings matched the query, with that setting's text. */
    private final Map<Module, String> matchedSetting = new HashMap<>();
    private String lastQuery = null;
    private String filter = sessionFilter;
    private int selected = 0;
    private int scroll = 0;
    private int settingsScroll = 0;
    /** Narrow windows only: the settings of the selected module replace the list. */
    private boolean detail;
    private @Nullable Module initialModule;
    private long flashUntil;
    private int flashSetting = -1;
    /** Slider being dragged, and the number setting whose value is being typed. */
    private @Nullable NumericSetting dragging;
    private @Nullable NumericSetting editing;
    private String editText = "";
    private boolean draggingList;
    /** Key mapping waiting for its new key. */
    private @Nullable KeyMapping capturing;
    private long swallowCharsUntil;
    private String status = "";
    private int statusColor;
    private long statusUntil;
    private long resetArmedUntil;
    private @Nullable Module hovered;
    private long hoveredSince;

    /**
     * One visible settings row: its index in getSettingsDisplay() (negative for key rows) and, for number settings,
     * the slider, or for key rows the key mapping.
     */
    private record SettingRow(int index, SettingLine line, @Nullable NumericSetting numeric,
                              @Nullable KeyMapping keybind) {
    }

    public ModuleBrowserScreen(Screen parent) {
        this(parent, null);
    }

    /** @param focus module to select first (for example the one highlighted in ClickHUD) */
    public ModuleBrowserScreen(Screen parent, @Nullable Module focus) {
        super(Component.literal("Modules"));
        this.parent = parent;
        for (ModuleCategory category : ModuleRegistry.getCategories()) {
            filters.add(category.getName());
            for (Module module : category.getModules()) {
                if (module != null) {
                    categoryOf.putIfAbsent(module, category.getName());
                }
            }
        }
        if (focus != null) {
            filter = ALL;
            this.initialModule = focus;
        } else if (sessionModule != null) {
            this.initialModule = ModuleRegistry.findModuleById(sessionModule);
        }
        if (!filters.contains(filter)) {
            filter = ALL;
        }
    }

    @Override
    protected void init() {
        super.init();
        int searchRight = sidebar() ? listRight() : listRight() - FILTER_BUTTON_W - 4;
        this.addRenderableWidget(headerButton("Guide", this.width - 12 - HEADER_BUTTON_W,
                () -> this.minecraft.gui.setScreen(new me.m0dii.modules.guide.GuideScreen(this))));
        this.addRenderableWidget(headerButton("Settings", this.width - 16 - 2 * HEADER_BUTTON_W,
                () -> this.minecraft.gui.setScreen(me.m0dii.modules.macros.gui.MacroWorkbenchScreen.create(this,
                        me.m0dii.modules.macros.gui.MacroWorkbenchScreen.Tab.CONFIGURATION))));
        searchBox = new EditBox(this.font, listLeft(), 22, searchRight - listLeft(), 18, Component.literal("Search"));
        searchBox.setMaxLength(64);
        searchBox.setHint(Component.literal("Search modules and settings"));
        if (lastQuery != null) {
            searchBox.setValue(lastQuery);
        }
        this.addRenderableWidget(searchBox);
        if (split()) {
            detail = false;
        }
        searchBox.visible = !detail;
        this.setFocused(detail ? null : searchBox);
        refresh(true);
        if (initialModule != null) {
            int index = shown.indexOf(initialModule);
            if (index >= 0) {
                selected = index;
                scroll = Math.clamp(index - visibleRows() / 2, 0, Math.max(0, shown.size() - visibleRows()));
            }
            initialModule = null;
        }
        ModuleStateStore.markBrowserSeen();
    }

    private String query() {
        return searchBox == null ? "" : searchBox.getValue();
    }

    private void refresh(boolean force) {
        String query = query();
        if (!force && query.equals(lastQuery)) {
            return;
        }
        Module previous = selectedModule();
        boolean queryChanged = !query.equals(lastQuery);
        lastQuery = query;
        // A search looks everywhere; the filter only narrows the unsearched list.
        List<Module> candidates = query.isBlank()
                ? ModuleRegistry.allModules().stream().filter(this::inFilter).toList()
                : ModuleRegistry.allModules();
        shown = ModuleSearch.rank(candidates, query,
                ModuleStateStore::isFavorite,
                module -> categoryOf.getOrDefault(module, ""),
                this::searchTexts);
        matchedSetting.clear();
        String[] words = query.trim().toLowerCase(Locale.ROOT).split("\\s+");
        for (Module module : shown) {
            if (ModuleSearch.score(module.getDisplayName(), module.getId(), categoryOf.getOrDefault(module, ""), words) >= 0) {
                continue; // matched by the module itself
            }
            String label = ModuleSearch.matchingSetting(searchTexts(module), words);
            if (label != null) {
                matchedSetting.put(module, label);
            }
        }
        int keep = previous == null || queryChanged && !query.isBlank() ? -1 : shown.indexOf(previous);
        selected = keep >= 0 ? keep : 0;
        scroll = Math.clamp(selected - visibleRows() / 2, 0, Math.max(0, shown.size() - visibleRows()));
        selectionChanged();
    }

    private boolean inFilter(Module module) {
        return switch (filter) {
            case ALL -> true;
            case ENABLED -> module.isEnabled();
            case FAVOURITES -> ModuleStateStore.isFavorite(module);
            default -> filter.equals(categoryOf.get(module));
        };
    }

    private void setFilter(String next) {
        filter = next;
        searchBox.setValue("");
        selected = 0;
        lastQuery = null;
        refresh(true);
    }

    private static String description(Module module) {
        String key = "module.m0-dev-tools." + module.getId() + ".description";
        String text = I18n.get(key);
        return text.equals(key) || text.isEmpty() ? "" : Character.toUpperCase(text.charAt(0)) + text.substring(1);
    }

    /** What a search can match besides the module's name, id and category: its settings and its description. */
    private List<String> searchTexts(Module module) {
        List<String> texts = new ArrayList<>();
        if (module.hasSettings()) {
            for (SettingRow row : settingRows(module)) {
                SettingLine line = row.line();
                texts.add(line.value().isEmpty() ? line.label() : line.label() + ": " + line.value());
            }
        }
        String description = description(module);
        if (!description.isEmpty()) {
            texts.add(description);
        }
        return texts;
    }

    private @Nullable Module selectedModule() {
        return selected >= 0 && selected < shown.size() ? shown.get(selected) : null;
    }

    /** Resets per-module panel state and scrolls to the setting that matched the search, if one did. */
    private void selectionChanged() {
        settingsScroll = 0;
        resetArmedUntil = 0;
        capturing = null;
        Module module = selectedModule();
        String match = module == null ? null : matchedSetting.get(module);
        if (match == null) {
            return;
        }
        List<SettingRow> rows = settingRows(module);
        for (int i = 0; i < rows.size(); i++) {
            if (match.startsWith(rows.get(i).line().label())) {
                settingsScroll = i;
                flash(rows.get(i).index(), 1400);
                return;
            }
        }
    }

    private void flash(int settingIndex, int millis) {
        flashSetting = settingIndex;
        flashUntil = System.currentTimeMillis() + millis;
    }

    private void showStatus(String message, int color) {
        status = message;
        statusColor = color;
        statusUntil = System.currentTimeMillis() + 3000;
    }

    // ---- layout ----------------------------------------------------------------------------------------------

    private boolean split() {
        return this.width >= SPLIT_MIN_WIDTH;
    }

    private boolean sidebar() {
        return this.width >= SIDEBAR_MIN_WIDTH;
    }

    private int visibleRows() {
        return Math.max(1, (this.height - TOP - 28) / ROW_H);
    }

    private int panelBottom() {
        return TOP + visibleRows() * ROW_H;
    }

    private int listLeft() {
        if (sidebar()) {
            return 12 + SIDEBAR_W + 8;
        }
        return split() ? 12 : Math.max(10, this.width / 2 - 210);
    }

    private int listRight() {
        if (sidebar()) {
            return listLeft() + Math.clamp((this.width - listLeft() - 12) * 45L / 100, 220, 300);
        }
        return split() ? Math.min(this.width / 2 + 40, 12 + 360) : Math.min(this.width - 10, this.width / 2 + 210);
    }

    private int settingsLeft() {
        return split() ? listRight() + 10 : listLeft();
    }

    private int settingsRight() {
        return split() ? this.width - 12 : listRight();
    }

    private int filterRowH() {
        return Math.clamp((panelBottom() - TOP) / filters.size(), 10, 16);
    }

    private List<FormattedCharSequence> descriptionLines(Module module) {
        String description = description(module);
        if (description.isEmpty()) {
            return List.of();
        }
        List<FormattedCharSequence> lines = this.font.split(Component.literal(description),
                settingsRight() - settingsLeft() - 12);
        return lines.subList(0, Math.min(3, lines.size()));
    }

    /** A warning under the description, or null. */
    private @Nullable String note(Module module) {
        if (module.requiresServerSideOptIn() && !module.hasRequiredServerSideOptIn()) {
            return "Locked: this server has not opted in";
        }
        return ModuleStateStore.isRemembered(module) ? null : "On/off is not remembered between sessions";
    }

    private Button headerButton(String label, int x, Runnable action) {
        return Button.builder(Component.literal(label), pressed -> action.run())
                .bounds(x, 4, HEADER_BUTTON_W, 16)
                .build();
    }

    private int openLeft(Module module) {
        return (ModuleStateStore.isModified(module) ? resetLeft() : switchLeft()) - 8 - this.font.width("Open") - 6;
    }

    private boolean overOpen(Module module, double x, double y) {
        return module.screen() != null && y >= TOP && y < TOP + ROW_H
                && x >= openLeft(module) && x < openLeft(module) + this.font.width("Open") + 6;
    }

    /** Top of the first settings row, below the header, description and note. */
    private int settingsTop(Module module) {
        int text = descriptionLines(module).size() * LINE_H + (note(module) == null ? 0 : LINE_H);
        return TOP + ROW_H + (text == 0 ? 0 : text + 6);
    }

    private int settingsCapacity(Module module) {
        return Math.max(1, (panelBottom() - settingsTop(module)) / ROW_H);
    }

    // ---- rendering -------------------------------------------------------------------------------------------

    @Override
    public void extractRenderState(GuiGraphicsExtractor context, int mouseX, int mouseY, float delta) {
        refresh(false);
        this.extractBackground(context, mouseX, mouseY, delta);
        context.text(this.font, detail ? "‹ Back" : "Modules", listLeft(), 8, detail ? Theme.ACCENT_TEXT : Theme.TEXT, false);
        long enabled = ModuleRegistry.allModules().stream().filter(Module::isEnabled).count();
        String count = enabled + " on · " + shown.size() + " shown";
        int countRight = Math.min(listRight(), this.width - 20 - 2 * HEADER_BUTTON_W);
        context.text(this.font, count, countRight - this.font.width(count), 8, Theme.TEXT_DIM, false);

        Module tooltip = null;
        if (!detail) {
            if (sidebar()) {
                renderSidebar(context, mouseX, mouseY);
            } else {
                renderFilterButton(context, mouseX, mouseY);
            }
            tooltip = renderList(context, mouseX, mouseY);
        }
        if (split() || detail) {
            renderSettings(context, mouseX, mouseY);
        }

        boolean showStatus = System.currentTimeMillis() < statusUntil;
        String help = detail
                ? "Esc / ←: back · click a setting · right-click the key to reset it"
                : split()
                ? "Type to search · Enter / switch: toggle · ★: favourite · Esc: clear / close"
                : "Type to search · Enter: toggle · click or → : settings · Esc: close";
        context.text(this.font, ThemeDraw.fit(this.font, showStatus ? status : help, this.width - 24), 12,
                this.height - 14, showStatus ? statusColor : Theme.TEXT_DIM, false);
        super.extractRenderState(context, mouseX, mouseY, delta);
        renderTooltip(context, tooltip, mouseX, mouseY);
    }

    private void renderTooltip(GuiGraphicsExtractor context, @Nullable Module module, int mouseX, int mouseY) {
        if (module != hovered) {
            hovered = module;
            hoveredSince = System.currentTimeMillis();
        }
        if (module == null || System.currentTimeMillis() - hoveredSince < TOOLTIP_DELAY_MS) {
            return;
        }
        String description = description(module);
        if (!description.isEmpty()) {
            context.setTooltipForNextFrame(this.font.split(Component.literal(description), 190), mouseX, mouseY);
        }
    }

    private void renderSidebar(GuiGraphicsExtractor context, int mouseX, int mouseY) {
        int rowH = filterRowH();
        ThemeDraw.card(context, 10, TOP - 2, SIDEBAR_W + 4, visibleRows() * ROW_H + 4);
        boolean searching = !query().isBlank();
        for (int i = 0; i < filters.size(); i++) {
            int y = TOP + i * rowH;
            if (y + rowH > panelBottom()) {
                return;
            }
            boolean active = filters.get(i).equals(searching ? ALL : filter);
            boolean hover = mouseX >= 12 && mouseX < 12 + SIDEBAR_W && mouseY >= y && mouseY < y + rowH;
            if (active) {
                context.fill(12, y, 12 + SIDEBAR_W, y + rowH, Theme.SURFACE_PRESSED);
                context.fill(12, y + 2, 14, y + rowH - 2, Theme.ACCENT);
            }
            float tint = Motion.to(this, filters.get(i), hover && !active ? 1 : 0, Motion.FAST);
            if (tint > 0 && !active) {
                context.fill(12, y, 12 + SIDEBAR_W, y + rowH, hoverTint(tint));
            }
            if (rowH >= NavIcons.SIZE) {
                NavIcons.draw(context, "category:" + filters.get(i), 18, y + (rowH - NavIcons.SIZE) / 2,
                        active ? Theme.ACCENT_TEXT : Theme.TEXT_DIM);
            }
            context.text(this.font, ThemeDraw.fit(this.font, filters.get(i), SIDEBAR_W - 24), 32, y + (rowH - 8) / 2,
                    active ? Theme.TEXT : Theme.TEXT_MUTED, false);
        }
    }

    private void renderFilterButton(GuiGraphicsExtractor context, int mouseX, int mouseY) {
        int x = listRight() - FILTER_BUTTON_W;
        boolean hover = mouseX >= x && mouseX < listRight() && mouseY >= 22 && mouseY < 40;
        ThemeDraw.box(context, x, 22, FILTER_BUTTON_W, 18, hover ? Theme.SURFACE_HOVER : Theme.SURFACE_PRESSED);
        context.text(this.font, ThemeDraw.fit(this.font, filter + " ›", FILTER_BUTTON_W - 10), x + 6, 27, Theme.TEXT, false);
    }

    private String emptyText() {
        if (!query().isBlank()) {
            return "Nothing matches \"" + query().strip() + "\".";
        }
        return switch (filter) {
            case ENABLED -> "No modules are on yet.";
            case FAVOURITES -> "Click ☆ next to a module to add it.";
            default -> "No modules here.";
        };
    }

    /** Draws the module list; returns the module under the mouse, for its tooltip. */
    private @Nullable Module renderList(GuiGraphicsExtractor context, int mouseX, int mouseY) {
        int left = listLeft();
        int right = listRight();
        int rows = visibleRows();
        Module under = null;
        ThemeDraw.card(context, left - 2, TOP - 2, right - left + 4, rows * ROW_H + 4);
        if (shown.isEmpty()) {
            context.text(this.font, ThemeDraw.fit(this.font, emptyText(), right - left - 16), left + 8, TOP + 6,
                    Theme.TEXT_MUTED, false);
            return null;
        }
        float at = Motion.to(this, "scroll", scroll, Motion.SMOOTH);
        int first = (int) at;
        int shift = Math.round((at - first) * ROW_H);
        context.enableScissor(left - 1, TOP, right, TOP + rows * ROW_H);
        for (int i = 0; i <= rows && first + i < shown.size(); i++) {
            int index = first + i;
            Module module = shown.get(index);
            int y = TOP + i * ROW_H - shift;
            boolean hover = mouseX >= left && mouseX <= right && mouseY >= Math.max(TOP, y)
                    && mouseY < Math.min(TOP + rows * ROW_H, y + ROW_H);
            if (hover) {
                under = module;
            }
            if (index == selected) {
                context.fill(left, y, right, y + ROW_H, Theme.SURFACE_PRESSED);
                context.fill(left, y + 3, left + 2, y + ROW_H - 3, Theme.ACCENT);
            }
            float tint = Motion.to(this, module, hover && index != selected ? 1 : 0, Motion.FAST);
            if (tint > 0 && index != selected) {
                context.fill(left, y, right, y + ROW_H, hoverTint(tint));
            }

            boolean favorite = ModuleStateStore.isFavorite(module);
            boolean starHover = hover && mouseX < left + STAR_W + 2;
            context.text(this.font, favorite ? "★" : "☆", left + 5, y + 5,
                    favorite ? Theme.WARNING : (starHover ? Theme.TEXT_MUTED : Theme.TEXT_DIM), false);

            int switchX = right - SWITCH_W - 6;
            boolean locked = !module.isEnabled() && !module.hasRequiredServerSideOptIn();
            ThemeDraw.toggle(context, switchX, y + (ROW_H - SWITCH_H) / 2, SWITCH_W, SWITCH_H, module.isEnabled(), !locked,
                    this, module.getDisplayName());

            int textX = left + STAR_W + 6;
            String name = module.getDisplayName();
            String category = categoryOf.getOrDefault(module, "");
            String detailText = category;
            String viaSetting = matchedSetting.get(module);
            if (viaSetting != null) {
                detailText = category + " › " + viaSetting;
            }
            int room = switchX - 8 - textX;
            String shownName = ThemeDraw.fit(this.font, name, room);
            context.text(this.font, shownName, textX, y + 5, module.isEnabled() ? Theme.TEXT : Theme.TEXT_MUTED, false);
            int detailX = textX + this.font.width(shownName) + 8;
            if (detailX < switchX - 20) {
                context.text(this.font, ThemeDraw.fit(this.font, detailText, switchX - 8 - detailX), detailX, y + 5, Theme.TEXT_DIM, false);
            }
        }
        context.disableScissor();
        if (shown.size() > rows) {
            int trackH = rows * ROW_H;
            int thumbH = Math.max(10, trackH * rows / shown.size());
            int thumbY = TOP + (trackH - thumbH) * scroll / Math.max(1, shown.size() - rows);
            context.fill(right + 1, thumbY, right + 3, thumbY + thumbH, draggingList ? Theme.ACCENT : Theme.BORDER_STRONG);
        }
        return under;
    }

    private static int hoverTint(float amount) {
        return ThemeDraw.mix(Theme.SURFACE_HOVER & 0xFFFFFF, Theme.SURFACE_HOVER, amount);
    }

    private int switchLeft() {
        return settingsRight() - SWITCH_W - 6;
    }

    private String resetLabel() {
        return System.currentTimeMillis() < resetArmedUntil ? "Sure?" : "Reset";
    }

    private int resetLeft() {
        return switchLeft() - 8 - this.font.width(resetLabel()) - 6;
    }

    private void renderSettings(GuiGraphicsExtractor context, int mouseX, int mouseY) {
        int left = settingsLeft();
        int right = settingsRight();
        ThemeDraw.card(context, left - 2, TOP - 2, right - left + 4, visibleRows() * ROW_H + 4);
        Module module = selectedModule();
        if (module == null) {
            return;
        }
        context.fill(left, TOP, right, TOP + ROW_H, Theme.SURFACE_RAISED);
        boolean modified = ModuleStateStore.isModified(module);
        int nameRight = module.screen() != null ? openLeft(module) : modified ? resetLeft() : switchLeft();
        if (module.screen() != null) {
            ThemeDraw.box(context, openLeft(module), TOP + 3, this.font.width("Open") + 6, ROW_H - 6,
                    overOpen(module, mouseX, mouseY) ? Theme.SURFACE_HOVER : Theme.SURFACE_PRESSED);
            context.text(this.font, "Open", openLeft(module) + 3, TOP + 5, Theme.ACCENT_TEXT, false);
        }
        context.text(this.font, ThemeDraw.fit(this.font, module.getDisplayName(), nameRight - left - 12), left + 6, TOP + 5, Theme.TEXT, false);
        boolean locked = !module.isEnabled() && !module.hasRequiredServerSideOptIn();
        ThemeDraw.toggle(context, switchLeft(), TOP + (ROW_H - SWITCH_H) / 2, SWITCH_W, SWITCH_H, module.isEnabled(), !locked);
        if (modified) {
            boolean armed = System.currentTimeMillis() < resetArmedUntil;
            boolean hover = mouseX >= resetLeft() && mouseX < switchLeft() - 8 && mouseY >= TOP && mouseY < TOP + ROW_H;
            ThemeDraw.box(context, resetLeft(), TOP + 3, switchLeft() - 8 - resetLeft(), ROW_H - 6,
                    hover ? Theme.SURFACE_HOVER : Theme.SURFACE_PRESSED);
            context.text(this.font, resetLabel(), resetLeft() + 3, TOP + 5, armed ? Theme.WARNING : Theme.TEXT_MUTED, false);
        }

        int textY = TOP + ROW_H + 4;
        for (FormattedCharSequence line : descriptionLines(module)) {
            context.text(this.font, line, left + 6, textY, Theme.TEXT_DIM, false);
            textY += LINE_H;
        }
        String note = note(module);
        if (note != null) {
            context.text(this.font, ThemeDraw.fit(this.font, note, right - left - 12), left + 6, textY, Theme.WARNING, false);
        }

        int top = settingsTop(module);
        List<SettingRow> settings = settingRows(module);
        if (settings.isEmpty()) {
            context.text(this.font, "No settings.", left + 6, top + 5, Theme.TEXT_DIM, false);
            return;
        }
        int capacity = settingsCapacity(module);
        settingsScroll = Math.clamp(settingsScroll, 0, Math.max(0, settings.size() - capacity));
        for (int i = 0; i < capacity && settingsScroll + i < settings.size(); i++) {
            renderSettingRow(context, settings.get(settingsScroll + i), top + i * ROW_H, mouseX, mouseY);
        }
        if (settings.size() > capacity) {
            int trackH = capacity * ROW_H;
            int thumbH = Math.max(10, trackH * capacity / settings.size());
            int thumbY = top + (trackH - thumbH) * settingsScroll / Math.max(1, settings.size() - capacity);
            context.fill(right, thumbY, right + 2, thumbY + thumbH, Theme.BORDER_STRONG);
        }
    }

    private void renderSettingRow(GuiGraphicsExtractor context, SettingRow row, int y, int mouseX, int mouseY) {
        int left = settingsLeft();
        int right = settingsRight();
        SettingLine line = row.line();
        boolean hover = mouseX >= left && mouseX <= right && mouseY >= y && mouseY < y + ROW_H;
        if (row.index() == flashSetting && System.currentTimeMillis() < flashUntil) {
            context.fill(left, y, right, y + ROW_H, Theme.ACCENT_SOFT);
        } else if (hover) {
            context.fill(left, y, right, y + ROW_H, Theme.SURFACE_HOVER);
        }
        if (row.numeric() != null) {
            renderSlider(context, row.numeric(), left, right, y, mouseX, mouseY, hover);
            return;
        }
        int valueRight = right - 6;
        int valueW;
        if (row.keybind() != null) {
            valueW = renderKeybind(context, row.keybind(), valueRight, y, hover, mouseX, mouseY);
        } else if (line.kind() == SettingLine.Kind.ACTION) {
            valueW = this.font.width("Run");
            ThemeDraw.box(context, valueRight - valueW - 6, y + 3, valueW + 6, ROW_H - 6, hover ? Theme.ACCENT : Theme.SURFACE_PRESSED);
            context.text(this.font, "Run", valueRight - valueW - 3, y + 5, Theme.TEXT, false);
            valueW += 6;
        } else if (line.isToggle()) {
            valueW = SWITCH_W;
            ThemeDraw.toggle(context, valueRight - SWITCH_W, y + (ROW_H - SWITCH_H) / 2, SWITCH_W, SWITCH_H,
                    line.kind() == SettingLine.Kind.ON, true);
        } else {
            String value = ThemeDraw.fit(this.font, line.value(), (right - left) / 2);
            valueW = this.font.width(value);
            context.text(this.font, value, valueRight - valueW, y + 5, line.valueColor(), false);
        }
        context.text(this.font, ThemeDraw.fit(this.font, line.label(), valueRight - valueW - 8 - (left + 6)), left + 6, y + 5,
                hover ? Theme.TEXT : Theme.TEXT_MUTED, false);
    }

    private int renderKeybind(GuiGraphicsExtractor context, KeyMapping mapping, int valueRight, int y, boolean hover,
                              int mouseX, int mouseY) {
        boolean waiting = capturing == mapping;
        List<String> conflicts = conflicts(mapping);
        String text = waiting ? "Press a key…"
                : mapping.isUnbound() ? "Not bound" : mapping.getTranslatedKeyMessage().getString();
        int textW = this.font.width(text) + 8;
        ThemeDraw.box(context, valueRight - textW, y + 3, textW, ROW_H - 6,
                waiting ? Theme.ACCENT : hover ? Theme.SURFACE_RAISED : Theme.SURFACE_PRESSED);
        context.text(this.font, text, valueRight - textW + 4, y + 5,
                !waiting && !conflicts.isEmpty() ? Theme.WARNING : Theme.TEXT, false);
        if (hover && !waiting && !conflicts.isEmpty()) {
            context.setTooltipForNextFrame(this.font.split(
                    Component.literal("Also used by: " + String.join(", ", conflicts)), 190), mouseX, mouseY);
        }
        return textW;
    }

    /** Names of the other actions on the same key. */
    private List<String> conflicts(KeyMapping mapping) {
        if (mapping.isUnbound() || this.minecraft == null) {
            return List.of();
        }
        List<String> names = new ArrayList<>();
        for (KeyMapping other : this.minecraft.options.keyMappings) {
            if (other != mapping && mapping.same(other)) {
                names.add(I18n.get(other.getName()));
            }
        }
        return names;
    }

    private void bind(KeyMapping mapping, InputConstants.Key key) {
        mapping.setKey(key);
        KeyMapping.resetMapping();
        this.minecraft.options.save();
        capturing = null;
        List<String> conflicts = conflicts(mapping);
        if (conflicts.isEmpty()) {
            showStatus("Key saved.", Theme.SUCCESS);
        } else {
            showStatus("Key saved, but also used by: " + String.join(", ", conflicts), Theme.WARNING);
        }
    }

    /**
     * Settings rows to show: the module's keys first, then its settings. Number settings become sliders and their
     * +/- rows are hidden; the generic "Key" and "Toggle" rows are covered by the key rows and the header switch.
     */
    private List<SettingRow> settingRows(Module module) {
        List<String> lines = module.hasSettings() ? module.getSettingsDisplay() : List.of();
        Map<Integer, NumericSetting> numeric = new HashMap<>();
        Set<Integer> hidden = new HashSet<>();
        if (module instanceof NumericSetting.Provider provider) {
            for (NumericSetting setting : provider.numericSettings()) {
                numeric.put(setting.row(), setting);
                hidden.addAll(setting.hiddenRows());
            }
        }
        List<SettingRow> rows = new ArrayList<>();
        for (KeyMapping mapping : module.getKeyMappings()) {
            String key = mapping.isUnbound() ? "Not bound" : mapping.getTranslatedKeyMessage().getString();
            rows.add(new SettingRow(-2 - rows.size(),
                    new SettingLine(I18n.get(mapping.getName()), key, SettingLine.Kind.TEXT), null, mapping));
        }
        for (int i = 0; i < lines.size(); i++) {
            if (hidden.contains(i)) {
                continue;
            }
            SettingLine line = SettingLine.parse(lines.get(i));
            if (i == 0 && line.label().equals("Key") || i == 1 && line.label().equals("Toggle")) {
                continue;
            }
            rows.add(new SettingRow(i, line, numeric.get(i), null));
        }
        return rows;
    }

    private int trackLeft(int left, int right) {
        return left + (right - left) * 2 / 5;
    }

    private int trackRight(int right) {
        return right - 6 - VALUE_BOX_W - 8;
    }

    private void renderSlider(GuiGraphicsExtractor context, NumericSetting setting, int left, int right, int y,
                              int mouseX, int mouseY, boolean hover) {
        int trackL = trackLeft(left, right);
        int trackR = trackRight(right);
        context.text(this.font, ThemeDraw.fit(this.font, setting.label(), trackL - 8 - (left + 6)), left + 6, y + 5,
                hover ? Theme.TEXT : Theme.TEXT_MUTED, false);
        int mid = y + ROW_H / 2;
        if (trackR > trackL + 10) {
            int knob = trackL + (int) Math.round((trackR - trackL) * setting.fraction());
            context.fill(trackL, mid - 1, trackR, mid + 1, Theme.BORDER_STRONG);
            context.fill(trackL, mid - 1, knob, mid + 1, Theme.ACCENT);
            boolean active = same(dragging, setting) || hover && mouseX >= trackL - 3 && mouseX <= trackR + 3;
            context.fill(knob - 2, mid - 5, knob + 2, mid + 5, active ? Theme.ACCENT_TEXT : Theme.TEXT);
        }
        int boxX = right - 6 - VALUE_BOX_W;
        boolean typing = same(editing, setting);
        ThemeDraw.box(context, boxX, y + 2, VALUE_BOX_W, ROW_H - 4, typing ? Theme.INPUT : Theme.SURFACE_PRESSED);
        String text = typing ? editText + ((System.currentTimeMillis() / 500) % 2 == 0 ? "_" : "") : setting.format(setting.value());
        context.text(this.font, ThemeDraw.fit(this.font, text, VALUE_BOX_W - 6), boxX + 4, y + 5,
                typing ? Theme.TEXT : Theme.ACCENT_TEXT, false);
    }

    /** Providers build new setting objects each call, so rows are compared by position. */
    private static boolean same(@Nullable NumericSetting a, @Nullable NumericSetting b) {
        return a != null && b != null && a.row() == b.row();
    }

    private void applyNumeric(Module module, NumericSetting setting, double value) {
        setting.set(value);
        ModuleStateStore.onSettingsChanged(module);
    }

    private void startEdit(NumericSetting setting) {
        editing = setting;
        editText = setting.format(setting.value());
        // Typed characters only arrive while text input is on, and the search box may be hidden.
        this.minecraft.textInputManager().startTextInput(this);
    }

    private void endEdit() {
        editing = null;
        this.minecraft.textInputManager().stopTextInput(this);
        if (!detail) {
            this.setFocused(null);
            this.setFocused(searchBox);
        }
    }

    private void commitEdit() {
        NumericSetting setting = editing;
        if (setting == null) {
            return;
        }
        Module module = selectedModule();
        Double value = NumericSetting.parse(editText);
        if (module != null && value != null) {
            applyNumeric(module, setting, value);
        } else if (value == null) {
            showStatus("\"" + editText + "\" is not a number.", Theme.WARNING);
        }
        endEdit();
    }

    /** The settings row under a mouse y position, or null. */
    private @Nullable SettingRow settingRowAt(double y) {
        Module module = selectedModule();
        if (module == null) {
            return null;
        }
        int top = settingsTop(module);
        int row = (int) ((y - top) / ROW_H);
        if (y < top || row >= settingsCapacity(module)) {
            return null;
        }
        List<SettingRow> rows = settingRows(module);
        int index = settingsScroll + row;
        return index < rows.size() ? rows.get(index) : null;
    }

    /** Display name of the key that opens this screen, e.g. "N". */
    public static String openKeyName() {
        return openKey == null || openKey.isUnbound() ? "unbound" : openKey.getTranslatedKeyMessage().getString();
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor context, int mouseX, int mouseY, float delta) {
        context.fill(0, 0, this.width, this.height, Theme.SCRIM);
    }

    // ---- input -----------------------------------------------------------------------------------------------

    private void openDetail() {
        if (selectedModule() == null) {
            return;
        }
        detail = true;
        searchBox.visible = false;
        this.setFocused(null);
    }

    private void closeDetail() {
        detail = false;
        capturing = null;
        searchBox.visible = true;
        this.setFocused(searchBox);
    }

    @Override
    public boolean keyPressed(KeyEvent input) {
        int key = input.input();
        if (capturing != null) {
            swallowCharsUntil = System.currentTimeMillis() + 150;
            if (key == InputConstants.KEY_ESCAPE) {
                capturing = null;
            } else if (key == InputConstants.KEY_DELETE || key == InputConstants.KEY_BACKSPACE) {
                bind(capturing, InputConstants.UNKNOWN);
            } else {
                bind(capturing, InputConstants.getKey(input));
            }
            return true;
        }
        if (editing != null) {
            if (key == InputConstants.KEY_RETURN || key == InputConstants.KEY_NUMPADENTER || key == InputConstants.KEY_TAB) {
                commitEdit();
            } else if (key == InputConstants.KEY_ESCAPE) {
                endEdit();
            } else if (key == InputConstants.KEY_BACKSPACE && !editText.isEmpty()) {
                editText = editText.substring(0, editText.length() - 1);
            }
            return true;
        }
        if (key == InputConstants.KEY_ESCAPE) {
            if (detail) {
                closeDetail();
                return true;
            }
            if (!query().isEmpty()) {
                searchBox.setValue("");
                return true;
            }
        }
        if (detail && key == InputConstants.KEY_LEFT) {
            closeDetail();
            return true;
        }
        if (!split() && !detail && key == InputConstants.KEY_RIGHT && searchBox.getCursorPosition() == query().length()) {
            openDetail();
            return true;
        }
        if (!detail) {
            if (key == InputConstants.KEY_DOWN) {
                moveSelection(1);
                return true;
            }
            if (key == InputConstants.KEY_UP) {
                moveSelection(-1);
                return true;
            }
            if (key == InputConstants.KEY_PAGEDOWN) {
                moveSelection(visibleRows());
                return true;
            }
            if (key == InputConstants.KEY_PAGEUP) {
                moveSelection(-visibleRows());
                return true;
            }
        }
        if (key == InputConstants.KEY_RETURN || key == InputConstants.KEY_NUMPADENTER) {
            toggle(selectedModule());
            return true;
        }
        return super.keyPressed(input);
    }

    @Override
    public boolean charTyped(CharacterEvent input) {
        if (capturing != null || System.currentTimeMillis() < swallowCharsUntil) {
            return true;
        }
        if (editing != null) {
            int c = input.codepoint();
            if ((Character.isDigit(c) || c == '.' || c == ',' || c == '-') && editText.length() < 12) {
                editText += (char) c;
            }
            return true;
        }
        return super.charTyped(input);
    }

    private void moveSelection(int delta) {
        if (shown.isEmpty()) {
            return;
        }
        selected = Math.clamp(selected + delta, 0, shown.size() - 1);
        selectionChanged();
        int rows = visibleRows();
        if (selected < scroll) {
            scroll = selected;
        } else if (selected >= scroll + rows) {
            scroll = selected - rows + 1;
        }
    }

    private void toggle(@Nullable Module module) {
        if (module == null) {
            return;
        }
        boolean wasEnabled = module.isEnabled();
        module.toggleEnabled();
        if (module.isEnabled() != wasEnabled) {
            showStatus(module.getDisplayName() + (module.isEnabled() ? " enabled" : " disabled"),
                    module.isEnabled() ? Theme.SUCCESS : Theme.TEXT_MUTED);
        } else {
            showStatus(module.getDisplayName() + " can't be switched " + (wasEnabled ? "off" : "on")
                    + (module.hasRequiredServerSideOptIn() ? " right now." : ": the server has not opted in."), Theme.WARNING);
        }
    }

    private void scrollListTo(double y) {
        int rows = visibleRows();
        int max = Math.max(0, shown.size() - rows);
        scroll = Math.clamp(Math.round((y - TOP) / (rows * ROW_H) * max), 0, max);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent click, boolean doubled) {
        if (capturing != null) {
            // Side and middle buttons can be bound; left click cancels.
            if (click.button() == InputConstants.MOUSE_BUTTON_LEFT) {
                capturing = null;
            } else {
                bind(capturing, InputConstants.Type.MOUSE.getOrCreate(click.button()));
            }
            return true;
        }
        if (editing != null) {
            commitEdit();
        }
        if (super.mouseClicked(click, doubled)) {
            return true;
        }
        double x = click.x();
        double y = click.y();
        boolean handled = handleClick(click.button(), x, y, doubled);
        if (!detail) {
            this.setFocused(searchBox);
        }
        return handled;
    }

    private boolean handleClick(int button, double x, double y, boolean doubled) {
        if (!detail && !sidebar() && x >= listRight() - FILTER_BUTTON_W && x < listRight() && y >= 22 && y < 40) {
            int step = button == InputConstants.MOUSE_BUTTON_RIGHT ? -1 : 1;
            setFilter(filters.get(Math.floorMod(filters.indexOf(filter) + step, filters.size())));
            return true;
        }
        if (detail && button == InputConstants.MOUSE_BUTTON_LEFT && y < 20 && x >= listLeft() && x < listLeft() + 48) {
            closeDetail();
            return true;
        }
        if ((split() || detail) && x >= settingsLeft() && x <= settingsRight() && y >= TOP) {
            return clickSettings(button, x, y);
        }
        if (detail || button != InputConstants.MOUSE_BUTTON_LEFT || y < TOP || y >= panelBottom()) {
            return false;
        }
        if (sidebar() && x >= 12 && x < 12 + SIDEBAR_W) {
            int index = (int) ((y - TOP) / filterRowH());
            if (index < filters.size()) {
                setFilter(filters.get(index));
            }
            return true;
        }
        if (x > listRight() && x <= listRight() + 5 && shown.size() > visibleRows()) {
            draggingList = true;
            scrollListTo(y);
            return true;
        }
        if (x >= listLeft() && x <= listRight()) {
            int index = scroll + (int) ((y - TOP) / ROW_H);
            if (index >= shown.size()) {
                return false;
            }
            if (index != selected) {
                selected = index;
                selectionChanged();
            }
            Module module = shown.get(index);
            if (x < listLeft() + STAR_W + 2) {
                ModuleStateStore.toggleFavorite(module);
            } else if (x >= listRight() - SWITCH_W - 10 || split() && doubled) {
                toggle(module);
            } else if (!split()) {
                openDetail();
            }
            return true;
        }
        return false;
    }

    private boolean clickSettings(int button, double x, double y) {
        Module module = selectedModule();
        if (module == null) {
            return false;
        }
        boolean left = button == InputConstants.MOUSE_BUTTON_LEFT;
        if (y < TOP + ROW_H) {
            if (left && overOpen(module, x, y)) {
                this.minecraft.gui.setScreen(module.screen().apply(this));
            } else if (left && x >= switchLeft()) {
                toggle(module);
            } else if (left && ModuleStateStore.isModified(module) && x >= resetLeft() && x < switchLeft() - 8) {
                if (System.currentTimeMillis() < resetArmedUntil) {
                    ModuleStateStore.resetSettings(module);
                    resetArmedUntil = 0;
                    showStatus(module.getDisplayName() + " settings reset.", Theme.SUCCESS);
                } else {
                    resetArmedUntil = System.currentTimeMillis() + 3000;
                }
            }
            return true;
        }
        SettingRow settingRow = settingRowAt(y);
        if (settingRow == null) {
            return false;
        }
        KeyMapping mapping = settingRow.keybind();
        if (mapping != null) {
            if (left) {
                capturing = mapping;
            } else if (button == InputConstants.MOUSE_BUTTON_RIGHT) {
                bind(mapping, mapping.getDefaultKey());
            }
            return true;
        }
        if (!left) {
            return false;
        }
        NumericSetting numeric = settingRow.numeric();
        if (numeric != null) {
            int right = settingsRight();
            int trackL = trackLeft(settingsLeft(), right);
            int trackR = trackRight(right);
            if (x >= right - 6 - VALUE_BOX_W) {
                startEdit(numeric);
            } else if (x >= trackL - 4 && x <= trackR + 4 && trackR > trackL) {
                dragging = numeric;
                applyNumeric(module, numeric, numeric.valueAt((x - trackL) / (double) (trackR - trackL)));
            }
            return true;
        }
        module.onSettingSelected(settingRow.index());
        ModuleStateStore.onSettingsChanged(module);
        flash(settingRow.index(), 300);
        return true;
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent click, double deltaX, double deltaY) {
        if (draggingList) {
            scrollListTo(click.y());
            return true;
        }
        Module module = selectedModule();
        if (dragging != null && module != null) {
            int trackL = trackLeft(settingsLeft(), settingsRight());
            int trackR = trackRight(settingsRight());
            if (trackR > trackL) {
                applyNumeric(module, dragging, dragging.valueAt((click.x() - trackL) / (double) (trackR - trackL)));
            }
            return true;
        }
        return super.mouseDragged(click, deltaX, deltaY);
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent click) {
        if (draggingList || dragging != null) {
            draggingList = false;
            dragging = null;
            return true;
        }
        return super.mouseReleased(click);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount) {
        int step = (int) Math.signum(verticalAmount) * 3;
        if (detail || split() && mouseX >= settingsLeft()) {
            SettingRow settingRow = settingRowAt(mouseY);
            Module module = selectedModule();
            if (settingRow != null && settingRow.numeric() != null && module != null
                    && mouseX >= trackLeft(settingsLeft(), settingsRight()) - 4) {
                NumericSetting numeric = settingRow.numeric();
                double amount = numeric.step() * Math.signum(verticalAmount) * (hasShiftDownCompat() ? 10 : 1);
                applyNumeric(module, numeric, numeric.value() + amount);
                return true;
            }
            settingsScroll = Math.max(0, settingsScroll - step);
            return true;
        }
        int maxScroll = Math.max(0, shown.size() - visibleRows());
        scroll = Math.clamp(scroll - step, 0, maxScroll);
        return true;
    }

    private boolean hasShiftDownCompat() {
        return this.minecraft != null && (InputConstants.isKeyDown(InputConstants.KEY_LSHIFT)
                || InputConstants.isKeyDown(InputConstants.KEY_RSHIFT));
    }

    @Override
    public void removed() {
        commitEdit();
        ModuleStateStore.flush();
        sessionFilter = filter;
        Module module = selectedModule();
        sessionModule = module == null ? null : module.getId();
        super.removed();
    }

    @Override
    public void onClose() {
        if (this.minecraft != null) {
            this.minecraft.gui.setScreen(parent);
        }
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
