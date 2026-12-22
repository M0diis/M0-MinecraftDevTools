package me.m0dii.modules.macros.gui;

import me.m0dii.modules.macros.gui.MacroWorkbenchScreen.LegendHit;
import me.m0dii.modules.macros.gui.MacroWorkbenchScreen.GameBindHit;
import net.minecraft.client.Minecraft;
import me.m0dii.utils.ModConfig;
import com.mojang.blaze3d.platform.InputConstants;
import me.m0dii.gui.GuiSystem;
import me.m0dii.gui.local.FormPanels;
import me.m0dii.gui.local.GuiTextEditingUtils;
import me.m0dii.gui.local.UiFlexLayout;
import me.m0dii.gui.local.UiRect;
import me.m0dii.gui.theme.*;
import me.m0dii.mixin.InGameHudAccessor;
import me.m0dii.mixin.PlayerListHudAccessor;
import me.m0dii.modules.chat.SecondaryChatSettings;
import me.m0dii.modules.commandhistory.CommandHistoryManager;
import me.m0dii.modules.entityradar.EntityRadarModule;
import me.m0dii.modules.hudcanvas.HudCanvasDataHandler;
import me.m0dii.modules.hudtweaks.HudTweaksSettings;
import me.m0dii.modules.hungertweaks.HungerTweaksTextureHelper;
import me.m0dii.modules.macros.CommandMacros;
import me.m0dii.modules.macros.MacroDataHandler;
import me.m0dii.modules.macros.MacroPlaceholders;
import me.m0dii.modules.macros.gui.MacroWorkbenchModels.*;
import me.m0dii.modules.macros.hud.HudEntityModelRenderer;
import me.m0dii.modules.macros.hud.HudElementUtils;
import me.m0dii.modules.macros.hud.MacroHudDataHandler;
import me.m0dii.modules.macros.hud.MacroHudRuntime;
import me.m0dii.modules.macros.hud.MacroInventoryWidgetSupport;
import me.m0dii.modules.messagehistory.MessageHistoryManager;
import me.m0dii.modules.nbthud.NBTInfoHudModule;
import me.m0dii.M0DevToolsClient;
import me.m0dii.modules.macros.gui.inspector.ElementInspectorModel;
import me.m0dii.modules.macros.gui.inspector.InspectorPanel;
import me.m0dii.modules.map.MapTracker;
import me.m0dii.modules.map.MinimapModule;
import me.m0dii.modules.map.MinimapRenderer;
import me.m0dii.modules.pickup.ItemPickupNotifierModule;
import me.m0dii.utils.*;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.numbers.StyledFormat;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.AgeableMob;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.scores.*;
import net.minecraft.world.scores.criteria.ObjectiveCriteria;

import java.util.*;
import java.util.function.Consumer;

import static me.m0dii.modules.macros.gui.MacroWorkbenchExternalProxies.*;
import static me.m0dii.modules.macros.gui.MacroWorkbenchVanillaHud.*;
import me.m0dii.utils.NumberText;

/** Split out of {@link MacroWorkbenchScreen}. */
final class MacroWorkbenchKeyboardTab {
    private final MacroWorkbenchScreen owner;

    MacroWorkbenchKeyboardTab(MacroWorkbenchScreen owner) {
        this.owner = owner;
    }

    private final List<KeyCell> cells = new ArrayList<>();
    private final Map<Integer, List<String>> macroBindingNames = new HashMap<>();
    private final Map<Integer, List<String>> macroBindingIds = new HashMap<>();
    private final Map<Integer, List<String>> gameBindingNames = new HashMap<>();
    private final Map<Integer, List<me.m0dii.utils.KeybindCommands.Bind>> gameBindList = new HashMap<>();
    private final List<GameBindHit> gameBindHits = new ArrayList<>();
    /** What the legend filters the keyboard to: null, "macro", "conflict" or "cat:<category label>". */
    private String kbFilter;
    private final List<LegendHit> legendHits = new ArrayList<>();
    private final Map<String, Integer> kbCategoryColors = new LinkedHashMap<>();
    private boolean kbCardLeft = false;
    private Consumer<List<String>> commandListApplyConsumer;
    private static final int KB_LEGEND_H = Theme.CONTROL_H + 4;
    private static final int KB_ROW_H = 14;
    private static final int KEY_MACRO_BORDER = 0xFF3FB950;
    private static final int KEY_GAME_TEXT = 0xFF9CB8F0;
    private static final int KEY_CONFLICT = 0xFFFF5555;

    void renderKeyboardTab(GuiGraphicsExtractor context, int rawMouseX, int rawMouseY) {
        gameBindHits.clear();
        KbLayout kb = keyboardLayout();
        // The floating key editor sits above the keys: they must not react to the mouse through it.
        boolean underPanel = kb.wide() && owner.kbPanelOpen
                && MacroWorkbenchScreen.containsBox(rawMouseX, rawMouseY, kb.cardX(), kb.cardY(), kb.cardW(), kb.cardH());
        int mouseX = underPanel ? Integer.MIN_VALUE / 2 : rawMouseX;
        int mouseY = underPanel ? Integer.MIN_VALUE / 2 : rawMouseY;

        // Legend chips filter the keyboard; the search box on the right finds keys by action name.
        legendHits.clear();
        placeKeyboardPanelWidgets();
        owner.kbBindButton.active = owner.selectedKey >= 0;
        int legendY = kb.kbY() + (KB_LEGEND_H - 8) / 2;
        int legendX = kb.kbX();
        int legendMax = Math.min(owner.kbSearchField.getX(), kb.wide() ? kb.game().x() : Integer.MAX_VALUE) - Theme.GAP_M;
        legendX = drawFilterChip(context, legendX, legendY, legendMax, KEY_MACRO_BORDER, "Macro", "macro", mouseX, mouseY);
        if (owner.showGameKeybinds) {
            int hidden = 0;
            for (Map.Entry<String, Integer> category : kbCategoryColors.entrySet()) {
                int next = drawFilterChip(context, legendX, legendY, legendMax, category.getValue(), category.getKey(),
                        "cat:" + category.getKey(), mouseX, mouseY);
                if (next < 0) {
                    hidden++;
                } else {
                    legendX = next;
                }
            }
            if (hidden > 0 && legendX + 20 < legendMax) {
                context.text(owner.getFont(), "+" + hidden, legendX, legendY, Theme.TEXT_DIM, false);
                legendX += owner.getFont().width("+" + hidden) + Theme.GAP_M;
            }
        }
        int conflictX = drawFilterChip(context, legendX, legendY, legendMax, KEY_CONFLICT, "Conflict", "conflict", mouseX, mouseY);
        if (conflictX >= 0) {
            legendX = conflictX;
        }

        String query = owner.kbSearchField.getValue().strip().toLowerCase(Locale.ROOT);
        for (KeyCell cell : cells) {
            List<me.m0dii.utils.KeybindCommands.Bind> binds = owner.showGameKeybinds
                    ? gameBindList.getOrDefault(cell.keyCode(), List.of()) : List.of();
            List<String> macroNames = macroBindingNames.getOrDefault(cell.keyCode(), List.of());
            boolean macroBound = macroBindingIds.containsKey(cell.keyCode());
            boolean gameBound = !binds.isEmpty();
            boolean selectedCell = cell.keyCode() == owner.selectedKey;
            boolean hovered = MacroWorkbenchScreen.containsBox(mouseX, mouseY, cell.x(), cell.y(), cell.w(), cell.h());
            List<Integer> categoryColors = new ArrayList<>();
            for (me.m0dii.utils.KeybindCommands.Bind bind : binds) {
                int color = MacroWorkbenchScreen.categoryColor(MacroWorkbenchScreen.categoryLabelOf(bind));
                if (!categoryColors.contains(color)) {
                    categoryColors.add(color);
                }
            }

            int bg = Theme.SURFACE_RAISED;
            int border = Theme.BORDER;
            int text = Theme.TEXT_MUTED;
            if (gameBound) {
                bg = MacroWorkbenchScreen.mix(Theme.SURFACE_RAISED, categoryColors.get(0), 0.55f);
                border = MacroWorkbenchScreen.mix(Theme.BORDER, categoryColors.get(0), 0.9f);
                text = Theme.TEXT;
            }
            if (macroBound) {
                bg = gameBound ? MacroWorkbenchScreen.mix(bg, KEY_MACRO_BORDER, 0.30f) : MacroWorkbenchScreen.mix(Theme.SURFACE_RAISED, KEY_MACRO_BORDER, 0.45f);
                border = KEY_MACRO_BORDER;
                text = Theme.TEXT;
            }
            if (hovered) {
                bg = MacroWorkbenchScreen.mix(bg, 0xFFFFFFFF, 0.10f);
            }
            if (selectedCell) {
                bg = Theme.ACCENT_SOFT;
                border = Theme.ACCENT;
                text = Theme.TEXT;
            }
            roundedKey(context, cell.x(), cell.y(), cell.w(), cell.h(), bg, border);
            // The lower edge is darker, so a key reads as a raised cap.
            context.fill(cell.x() + 2, cell.y() + cell.h() - 3, cell.x() + cell.w() - 2, cell.y() + cell.h() - 1, MacroWorkbenchScreen.mix(bg, 0xFF000000, 0.40f));
            if (!categoryColors.isEmpty() && cell.w() > 12) {
                int segmentW = (cell.w() - 4) / categoryColors.size();
                for (int i = 0; i < categoryColors.size(); i++) {
                    context.fill(cell.x() + 2 + i * segmentW, cell.y() + 1,
                            cell.x() + 2 + (i + 1) * segmentW, cell.y() + 3, categoryColors.get(i));
                }
            }
            ThemeDraw.textCenteredScaled(context, owner.getFont(), cell.label(), cell.x(), cell.y(), cell.w(), cell.h(), text);

            // One pip per binding: its category colour for a game action, green for a macro.
            int pips = Math.min(4, binds.size() + macroNames.size());
            if (pips > 0 && cell.h() >= 16) {
                int pipX = cell.x() + (cell.w() - (pips * 3 + (pips - 1) * 2)) / 2;
                int pipY = cell.y() + cell.h() - 6;
                for (int i = 0; i < pips; i++) {
                    int color = i < binds.size() ? MacroWorkbenchScreen.categoryColor(MacroWorkbenchScreen.categoryLabelOf(binds.get(i))) : KEY_MACRO_BORDER;
                    context.fill(pipX, pipY, pipX + 3, pipY + 3, color);
                    pipX += 5;
                }
            }
            if (keyConflicts(cell.keyCode())) {
                int cx = cell.x() + cell.w() - 4;
                context.fill(cx, cell.y() + 1, cx + 3, cell.y() + 4, KEY_CONFLICT);
            }

            boolean filtered = kbFilter != null || !query.isEmpty();
            if (filtered) {
                boolean matches = keyMatchesView(cell, binds, macroNames, macroBound, query);
                if (matches) {
                    ThemeDraw.outline(context, cell.x() - 1, cell.y() - 1, cell.w() + 2, cell.h() + 2, Theme.ACCENT_TEXT);
                } else {
                    context.fill(cell.x(), cell.y(), cell.x() + cell.w(), cell.y() + cell.h(), 0xB30F1318);
                }
            }
        }
        for (KeyCell cell : cells) {
            if (MacroWorkbenchScreen.containsBox(mouseX, mouseY, cell.x(), cell.y(), cell.w(), cell.h())) {
                keyTooltip(context, cell, mouseX, mouseY);
                break;
            }
        }

        if (kb.wide() && !owner.kbPanelOpen) {
            return;
        }
        if (kb.wide()) {
            // Floating editor: a soft shadow lifts it off the keys underneath.
            for (int i = 4; i >= 1; i--) {
                context.fill(kb.cardX() - i, kb.cardY() - i, kb.cardX() + kb.cardW() + i, kb.cardY() + kb.cardH() + i,
                        (0x14 * (5 - i)) << 24);
            }
        }
        ThemeDraw.card(context, kb.cardX(), kb.cardY(), kb.cardW(), kb.cardH());
        int pad = Theme.GAP_M;
        int textX = kb.cardX() + pad;
        List<String> ids = macroBindingIds.getOrDefault(owner.selectedKey, List.of());
        List<String> names = macroBindingNames.getOrDefault(owner.selectedKey, List.of());
        String keyName = owner.selectedKey < 0 ? "No key selected" : "Key " + MacroWorkbenchCanvasUtils.keyLabel(owner.selectedKey);
        if (owner.selectedKey >= 0 && keyConflicts(owner.selectedKey)) {
            keyName += "  ·  conflict: hover the key";
        }
        int titleW = (kb.wide() ? owner.kbBindButton.getX() : kb.game().x() - 54) - Theme.GAP_S * 2 - textX;

        if (!kb.wide()) {
            String macroName = "";
            if (owner.selectedMacroId != null) {
                int index = ids.indexOf(owner.selectedMacroId);
                String name = index >= 0 && index < names.size() ? names.get(index) : owner.selectedMacroId;
                macroName = "  \u00b7  " + name + (ids.size() > 1 ? "  (" + (index + 1) + "/" + ids.size() + ", click key for next)" : "");
            } else if (owner.selectedKey >= 0) {
                macroName = ids.isEmpty() ? "  \u00b7  no macro, + New to add one" : "";
            }
            int titleY = kb.game().y() + (kb.game().height() - 8) / 2;
            context.text(owner.getFont(), ThemeDraw.fit(owner.getFont(), keyName + macroName, titleW), textX, titleY, Theme.TEXT, false);
            return;
        }

        int y = kb.cardY() + pad;
        context.text(owner.getFont(), ThemeDraw.fit(owner.getFont(), keyName, titleW), textX, y + 4, Theme.TEXT, false);
        y = kb.listTop();
        ThemeDraw.sectionLabel(context, owner.getFont(), "Macros on this key", textX, y - 11, kb.cardW() - pad * 2);
        int rowW = kb.cardW() - pad * 2;
        if (ids.isEmpty()) {
            context.text(owner.getFont(), ThemeDraw.fit(owner.getFont(), owner.selectedKey < 0 ? "Click a key to see its bindings." : "None yet \u2014 + New binds one.", rowW), textX, y + 2, Theme.TEXT_DIM, false);
        } else {
            for (int i = 0; i < ids.size() && y + KB_ROW_H <= kb.listBottom(); i++) {
                String id = ids.get(i);
                String name = i < names.size() ? names.get(i) : id;
                boolean isSelected = id.equals(owner.selectedMacroId);
                boolean hovered = MacroWorkbenchScreen.containsBox(rawMouseX, rawMouseY, textX, y, rowW, KB_ROW_H - 1);
                if (isSelected) {
                    ThemeDraw.box(context, textX, y, rowW, KB_ROW_H - 1, Theme.ACCENT_SOFT);
                    context.fill(textX, y + 2, textX + 2, y + KB_ROW_H - 3, Theme.ACCENT);
                } else if (hovered) {
                    ThemeDraw.box(context, textX, y, rowW, KB_ROW_H - 1, Theme.SURFACE_HOVER);
                }
                context.text(owner.getFont(), ThemeDraw.fit(owner.getFont(), name, rowW - 12), textX + 6, y + (KB_ROW_H - 9) / 2, isSelected ? Theme.TEXT : Theme.TEXT_MUTED, false);
                y += KB_ROW_H;
            }
        }

        if (owner.showGameKeybinds) {
            List<String> binds = gameBindingNames.getOrDefault(owner.selectedKey, List.of());
            List<me.m0dii.utils.KeybindCommands.Bind> bindList = gameBindList.getOrDefault(owner.selectedKey, List.of());
            int gameY = Math.max(y + Theme.GAP_M, kb.listTop());
            gameBindHits.clear();
            if (!binds.isEmpty() && gameY + 20 <= kb.listBottom()) {
                ThemeDraw.sectionLabel(context, owner.getFont(), keyConflicts(owner.selectedKey) ? "Game binds (conflict)" : "Game binds",
                        textX, gameY, rowW);
                gameY += 11;
                for (int i = 0; i < binds.size(); i++) {
                    if (gameY + 9 > kb.listBottom()) {
                        break;
                    }
                    boolean removable = i < bindList.size();
                    int labelW = removable ? rowW - 12 : rowW;
                    context.text(owner.getFont(), ThemeDraw.fit(owner.getFont(), binds.get(i), labelW), textX, gameY, KEY_GAME_TEXT, false);
                    if (removable) {
                        int hx = textX + rowW - 9;
                        boolean over = MacroWorkbenchScreen.containsBox(rawMouseX, rawMouseY, hx - 2, gameY - 1, 11, 10);
                        context.text(owner.getFont(), "x", hx, gameY, over ? 0xFFFF8080 : KEY_CONFLICT, false);
                        gameBindHits.add(new GameBindHit(hx - 2, gameY - 1, 11, 10, bindList.get(i)));
                        if (over) {
                            context.setTooltipForNextFrame(owner.getFont(), Component.literal(bindList.get(i).extra()
                                    ? "Remove this extra key" : "Unbind this action (frees the key)"), rawMouseX, rawMouseY);
                        }
                    }
                    gameY += 10;
                }
            }
        }

        ThemeDraw.hDivider(context, kb.cardX() + 1, kb.listBottom() + Theme.GAP_S, kb.cardW() - 2);
        ThemeDraw.sectionLabel(context, owner.getFont(), "Name", textX, kb.name().y() - 10, rowW);
        ThemeDraw.sectionLabel(context, owner.getFont(), "Commands", textX, kb.commands().y() - 10, rowW);
        ThemeDraw.sectionLabel(context, owner.getFont(), "Delay (ticks)", textX, kb.delay().y() - 10, kb.delay().width());
    }

    /** A key cap: edged flat rectangle. */
    /** A key cap with its four corner pixels cut, so it reads as rounded. */
    private static void roundedKey(GuiGraphicsExtractor context, int x, int y, int w, int h, int bg, int border) {
        me.m0dii.gui.theme.ThemeDraw.frame(context, x, y, w, h, bg, border);
    }

    /** A legend chip that filters the keyboard when clicked; returns the next x, or -1 when it does not fit. */
    private int drawFilterChip(GuiGraphicsExtractor context, int x, int y, int maxX, int color, String label,
                               String filter, int mouseX, int mouseY) {
        int w = 10 + owner.getFont().width(label);
        if (x + w > maxX) {
            return -1;
        }
        boolean active = filter.equals(kbFilter);
        boolean hovered = MacroWorkbenchScreen.containsBox(mouseX, mouseY, x - 2, y - 2, w + 4, 12);
        if (active) {
            ThemeDraw.box(context, x - 3, y - 3, w + 6, 13, Theme.ACCENT_SOFT);
        } else if (hovered) {
            ThemeDraw.box(context, x - 3, y - 3, w + 6, 13, Theme.SURFACE_HOVER);
        }
        ThemeDraw.box(context, x, y + 1, 7, 7, color);
        context.text(owner.getFont(), label, x + 10, y, active || hovered ? Theme.TEXT : Theme.TEXT_MUTED, false);
        legendHits.add(new LegendHit(x - 3, y - 3, w + 6, 13, filter));
        return x + w + Theme.GAP_L;
    }

    private boolean keyMatchesView(KeyCell cell, List<me.m0dii.utils.KeybindCommands.Bind> binds, List<String> macroNames,
                                   boolean macroBound, String query) {
        boolean filterOk = true;
        if (kbFilter != null) {
            if (kbFilter.equals("macro")) {
                filterOk = macroBound;
            } else if (kbFilter.equals("conflict")) {
                filterOk = keyConflicts(cell.keyCode());
            } else if (kbFilter.startsWith("cat:")) {
                String wanted = kbFilter.substring(4);
                filterOk = binds.stream().anyMatch(b -> MacroWorkbenchScreen.categoryLabelOf(b).equals(wanted));
            }
        }
        if (!filterOk) {
            return false;
        }
        if (query.isEmpty()) {
            return true;
        }
        if (cell.label().toLowerCase(Locale.ROOT).equals(query)) {
            return true;
        }
        for (me.m0dii.utils.KeybindCommands.Bind bind : binds) {
            if (Component.translatable(bind.mapping().getName()).getString().toLowerCase(Locale.ROOT).contains(query)
                    || MacroWorkbenchScreen.categoryLabelOf(bind).toLowerCase(Locale.ROOT).contains(query)) {
                return true;
            }
        }
        for (String name : macroNames) {
            if (name.toLowerCase(Locale.ROOT).contains(query)) {
                return true;
            }
        }
        return false;
    }

    private int drawLegendChip(GuiGraphicsExtractor context, int x, int y, int color, String label) {
        ThemeDraw.box(context, x, y + 1, 7, 7, color);
        context.text(owner.getFont(), label, x + 10, y, Theme.TEXT_MUTED, false);
        return x + 10 + owner.getFont().width(label) + Theme.GAP_L;
    }

    boolean onKeyboardClick(double x, double y) {
        for (LegendHit hit : legendHits) {
            if (x >= hit.x() && x <= hit.x() + hit.w() && y >= hit.y() && y <= hit.y() + hit.h()) {
                kbFilter = hit.filter().equals(kbFilter) ? null : hit.filter();
                return true;
            }
        }
        for (GameBindHit hit : gameBindHits) {
            if (x >= hit.x() && x <= hit.x() + hit.w() && y >= hit.y() && y <= hit.y() + hit.h()) {
                if (hit.bind().extra()) {
                    for (var extraKey : me.m0dii.utils.KeybindExtras.keysOf(hit.bind().mapping())) {
                        if (cellCodeOf(extraKey) == owner.selectedKey) {
                            me.m0dii.utils.KeybindExtras.remove(hit.bind().mapping(), extraKey);
                        }
                    }
                } else {
                    me.m0dii.utils.KeybindExtras.unbind(hit.bind().mapping());
                }
                rebuildBindingMaps();
                return true;
            }
        }
        KbLayout floating = keyboardLayout();
        boolean overPanel = floating.wide() && owner.kbPanelOpen
                && MacroWorkbenchScreen.containsBox(x, y, floating.cardX(), floating.cardY(), floating.cardW(), floating.cardH());
        if (overPanel) {
            return onKeyboardPanelClick(x, y);
        }
        for (KeyCell cell : cells) {
            if (x >= cell.x() && x <= cell.x() + cell.w() && y >= cell.y() && y <= cell.y() + cell.h()) {
                List<String> ids = macroBindingIds.getOrDefault(cell.keyCode(), List.of());
                owner.kbPanelOpen = true;
                this.kbCardLeft = cell.x() + cell.w() / 2 > floating.kbX() + floating.kbW() / 2;
                owner.refreshTabWidgetVisibility();
                if (cell.keyCode() == owner.selectedKey && !ids.isEmpty()) {
                    // Clicking the selected key again cycles through its macros.
                    int next = (ids.indexOf(owner.selectedMacroId) + 1) % ids.size();
                    owner.selectedMacroId = ids.get(next);
                } else {
                    owner.selectedKey = cell.keyCode();
                    owner.selectedMacroId = ids.isEmpty() ? null : ids.get(0);
                }
                syncKeyboardFields();
                return true;
            }
        }

        return false;
    }

    private boolean onKeyboardPanelClick(double x, double y) {
        KbLayout kb = keyboardLayout();
        int rowX = kb.cardX() + Theme.GAP_M;
        int rowW = kb.cardW() - Theme.GAP_M * 2;
        int lineY = kb.listTop();
        for (String id : macroBindingIds.getOrDefault(owner.selectedKey, List.of())) {
            if (lineY + KB_ROW_H > kb.listBottom()) {
                break;
            }
            if (x >= rowX && x <= rowX + rowW && y >= lineY && y < lineY + KB_ROW_H) {
                owner.selectedMacroId = id;
                syncKeyboardFields();
                return true;
            }
            lineY += KB_ROW_H;
        }
        return true;
    }

    void openKeyboardCommandsModal() {
        if (owner.selectedMacroId == null) {
            return;
        }
        MacroDataHandler.MacroEntry macro = MacroDataHandler.getMacro(owner.selectedMacroId);
        if (macro == null) {
            return;
        }
        openCommandListEditor(macro.commands, commands -> {
            if (owner.selectedMacroId == null) {
                return;
            }
            MacroDataHandler.MacroEntry existing = MacroDataHandler.getMacro(owner.selectedMacroId);
            if (existing == null) {
                return;
            }

            MacroDataHandler.updateMacro(
                    owner.selectedMacroId,
                    StringUtils.safe(owner.kbNameField.getValue()),
                    commands,
                    existing.keyCode,
                    existing.modifierKey,
                    parseDelayOrDefault(existing.delayTicks),
                    existing.showInOverlay
            );

            owner.kbCommandsField.setValue(String.join(";", commands));
            CommandMacros.refreshKeybindings();
            rebuildBindingMaps();
        });
    }

    void closeKeyboardCommandsModal() {
        owner.kbCommandsModalOpen = false;
        owner.kbCommandsFocused = false;
        this.commandListApplyConsumer = null;
        owner.activeDragSelectionField = ModalDragSelectionField.NONE;
        owner.modalDragStartMouseX = Integer.MIN_VALUE;
        owner.modalDragStartMouseY = Integer.MIN_VALUE;
        owner.modalDragSelectionStarted = false;
    }

    void openCommandListEditor(List<String> initialCommands, Consumer<List<String>> applyConsumer) {
        owner.commandBuilder = new CommandBuilder(owner.getFont(), initialCommands, applyConsumer, () -> owner.commandBuilder = null);
        if (owner.commandBuilder != null) {
            return;
        }
        owner.kbCommandsModalOpen = true;
        owner.kbCommandsFocused = true;
        this.commandListApplyConsumer = applyConsumer;
        owner.kbCommandsText = initialCommands == null ? "" : String.join("\n", initialCommands);
        owner.kbCommandsCursor = owner.kbCommandsText.length();
        owner.kbCommandsSelectionAnchor = -1;
    }

    void renderKeyboardCommandsModal(GuiGraphicsExtractor context, int mouseX, int mouseY) {
        int modalW = owner.modalWidth();
        int modalH = owner.modalHeight();
        int boxX = owner.width / 2 - (modalW / 2);
        int boxY = owner.height / 2 - (modalH / 2);
        int textX = boxX + 12;
        int textY = boxY + 34;
        int textW = modalW - 24;
        int textH = Math.max(96, modalH - 68);

        context.fill(0, 0, owner.width, owner.height, 0x88000000);
        GuiSystem.drawPanel(context, boxX, boxY, modalW, modalH);

        context.text(owner.getFont(), "Edit Commands", boxX + 12, boxY + 12, 0xFFFFFFFF);
        context.text(owner.getFont(), "One command per line", boxX + 12, boxY + 22, 0xFFB0B0B0);

        context.fill(textX, textY, textX + textW, textY + textH, owner.kbCommandsFocused ? 0xFF0F0F0F : 0xFF141414);
        context.fill(textX, textY, textX + textW, textY + 1, 0x60FFFFFF);
        owner.drawMultilineSelection(context, textX + 4, textY + 4, textY + textH - 12, owner.kbCommandsText, owner.kbCommandsSelectionAnchor, owner.kbCommandsCursor, 9);

        List<String> lines = MacroWorkbenchScreen.splitLinesRaw(owner.kbCommandsText);
        int yy = textY + 4;
        for (String line : lines) {
            if (yy > textY + textH - 12) {
                break;
            }
            context.text(owner.getFont(), line, textX + 4, yy, 0xFFEAEAEA);
            yy += 9;
        }

        if (owner.kbCommandsFocused && (System.currentTimeMillis() / 500L) % 2L == 0L) {
            int[] cursor = cursorPixel(textX + 4, textY + 4, owner.kbCommandsText, owner.kbCommandsCursor);
            context.fill(cursor[0], cursor[1], cursor[0] + 1, cursor[1] + 9, 0xFFFFFFFF);
        }

        owner.drawModalButton(context, boxX + modalW - 122, boxY + modalH - 22, 54, 18, "Apply", MacroWorkbenchScreen.containsBox(mouseX, mouseY, boxX + modalW - 122, boxY + modalH - 22, 54, 18));
        owner.drawModalButton(context, boxX + modalW - 64, boxY + modalH - 22, 54, 18, "Cancel", MacroWorkbenchScreen.containsBox(mouseX, mouseY, boxX + modalW - 64, boxY + modalH - 22, 54, 18));
    }

    boolean onKeyboardCommandsModalClick(MouseButtonEvent click) {
        if (click.button() != InputConstants.MOUSE_BUTTON_LEFT) {
            return true;
        }

        owner.activeDragSelectionField = ModalDragSelectionField.NONE;

        int modalW = owner.modalWidth();
        int modalH = owner.modalHeight();
        int boxX = owner.width / 2 - (modalW / 2);
        int boxY = owner.height / 2 - (modalH / 2);
        int textX = boxX + 12;
        int textY = boxY + 34;
        int textW = modalW - 24;
        int textH = Math.max(96, modalH - 68);

        if (MacroWorkbenchScreen.containsBox(click.x(), click.y(), boxX + modalW - 122, boxY + modalH - 22, 54, 18)) {
            applyKeyboardCommandsModal();
            return true;
        }
        if (MacroWorkbenchScreen.containsBox(click.x(), click.y(), boxX + modalW - 64, boxY + modalH - 22, 54, 18)) {
            closeKeyboardCommandsModal();
            return true;
        }

        owner.kbCommandsFocused = MacroWorkbenchScreen.containsBox(click.x(), click.y(), textX, textY, textW, textH);
        if (owner.kbCommandsFocused) {
            owner.kbCommandsCursor = owner.cursorIndexFromPoint(owner.kbCommandsText, (int) (click.x() - (textX + 4)), (int) (click.y() - (textY + 4)), 9);
            owner.kbCommandsSelectionAnchor = -1;
            owner.beginModalSelectionDrag(ModalDragSelectionField.KB_COMMANDS);
        }
        return true;
    }

    boolean handleKeyboardCommandsKey(int keyCode) {
        if (owner.isCtrlDown() && keyCode == InputConstants.KEY_A) {
            owner.kbCommandsSelectionAnchor = 0;
            owner.kbCommandsCursor = owner.kbCommandsText.length();
            return true;
        }
        if (keyCode == InputConstants.KEY_BACKSPACE) {
            if (MacroWorkbenchScreen.hasSelection(owner.kbCommandsSelectionAnchor, owner.kbCommandsCursor)) {
                int start = MacroWorkbenchScreen.selectionStart(owner.kbCommandsSelectionAnchor, owner.kbCommandsCursor);
                int end = MacroWorkbenchScreen.selectionEnd(owner.kbCommandsSelectionAnchor, owner.kbCommandsCursor);
                owner.kbCommandsText = owner.kbCommandsText.substring(0, start) + owner.kbCommandsText.substring(end);
                owner.kbCommandsCursor = start;
                owner.kbCommandsSelectionAnchor = -1;
                return true;
            }
            if (owner.kbCommandsCursor > 0) {
                owner.kbCommandsText = owner.kbCommandsText.substring(0, owner.kbCommandsCursor - 1) + owner.kbCommandsText.substring(owner.kbCommandsCursor);
                owner.kbCommandsCursor--;
            }
            owner.kbCommandsSelectionAnchor = -1;
            return true;
        }
        if (keyCode == InputConstants.KEY_DELETE) {
            if (MacroWorkbenchScreen.hasSelection(owner.kbCommandsSelectionAnchor, owner.kbCommandsCursor)) {
                int start = MacroWorkbenchScreen.selectionStart(owner.kbCommandsSelectionAnchor, owner.kbCommandsCursor);
                int end = MacroWorkbenchScreen.selectionEnd(owner.kbCommandsSelectionAnchor, owner.kbCommandsCursor);
                owner.kbCommandsText = owner.kbCommandsText.substring(0, start) + owner.kbCommandsText.substring(end);
                owner.kbCommandsCursor = start;
                owner.kbCommandsSelectionAnchor = -1;
                return true;
            }
            if (owner.kbCommandsCursor < owner.kbCommandsText.length()) {
                owner.kbCommandsText = owner.kbCommandsText.substring(0, owner.kbCommandsCursor) + owner.kbCommandsText.substring(owner.kbCommandsCursor + 1);
            }
            owner.kbCommandsSelectionAnchor = -1;
            return true;
        }
        if (keyCode == InputConstants.KEY_LEFT) {
            int old = owner.kbCommandsCursor;
            owner.kbCommandsCursor = Math.max(0, owner.kbCommandsCursor - 1);
            owner.kbCommandsSelectionAnchor = MacroWorkbenchScreen.updateSelectionAnchor(owner.kbCommandsSelectionAnchor, old, owner.kbCommandsCursor, owner.isShiftDown());
            return true;
        }
        if (keyCode == InputConstants.KEY_RIGHT) {
            int old = owner.kbCommandsCursor;
            owner.kbCommandsCursor = Math.min(owner.kbCommandsText.length(), owner.kbCommandsCursor + 1);
            owner.kbCommandsSelectionAnchor = MacroWorkbenchScreen.updateSelectionAnchor(owner.kbCommandsSelectionAnchor, old, owner.kbCommandsCursor, owner.isShiftDown());
            return true;
        }
        if (keyCode == InputConstants.KEY_UP) {
            int old = owner.kbCommandsCursor;
            owner.kbCommandsCursor = MacroWorkbenchScreen.moveCursorVertical(owner.kbCommandsText, owner.kbCommandsCursor, -1);
            owner.kbCommandsSelectionAnchor = MacroWorkbenchScreen.updateSelectionAnchor(owner.kbCommandsSelectionAnchor, old, owner.kbCommandsCursor, owner.isShiftDown());
            return true;
        }
        if (keyCode == InputConstants.KEY_DOWN) {
            int old = owner.kbCommandsCursor;
            owner.kbCommandsCursor = MacroWorkbenchScreen.moveCursorVertical(owner.kbCommandsText, owner.kbCommandsCursor, 1);
            owner.kbCommandsSelectionAnchor = MacroWorkbenchScreen.updateSelectionAnchor(owner.kbCommandsSelectionAnchor, old, owner.kbCommandsCursor, owner.isShiftDown());
            return true;
        }
        if (keyCode == InputConstants.KEY_HOME) {
            int old = owner.kbCommandsCursor;
            owner.kbCommandsCursor = MacroWorkbenchScreen.lineStart(owner.kbCommandsText, owner.kbCommandsCursor);
            owner.kbCommandsSelectionAnchor = MacroWorkbenchScreen.updateSelectionAnchor(owner.kbCommandsSelectionAnchor, old, owner.kbCommandsCursor, owner.isShiftDown());
            return true;
        }
        if (keyCode == InputConstants.KEY_END) {
            int old = owner.kbCommandsCursor;
            owner.kbCommandsCursor = MacroWorkbenchScreen.lineEnd(owner.kbCommandsText, owner.kbCommandsCursor);
            owner.kbCommandsSelectionAnchor = MacroWorkbenchScreen.updateSelectionAnchor(owner.kbCommandsSelectionAnchor, old, owner.kbCommandsCursor, owner.isShiftDown());
            return true;
        }
        if (keyCode == InputConstants.KEY_RETURN || keyCode == InputConstants.KEY_NUMPADENTER) {
            insertAtKeyboardCommandsCursor("\n");
            return true;
        }
        if (owner.isCtrlDown() && keyCode == InputConstants.KEY_V && Minecraft.getInstance() != null) {
            insertAtKeyboardCommandsCursor(Minecraft.getInstance().keyboardHandler.getClipboard());
            return true;
        }
        if (owner.isCtrlDown() && keyCode == InputConstants.KEY_C && Minecraft.getInstance() != null) {
            Minecraft.getInstance().keyboardHandler.setClipboard(MacroWorkbenchScreen.hasSelection(owner.kbCommandsSelectionAnchor, owner.kbCommandsCursor)
                    ? MacroWorkbenchScreen.selectedText(owner.kbCommandsText, owner.kbCommandsSelectionAnchor, owner.kbCommandsCursor)
                    : owner.kbCommandsText);
            return true;
        }
        if (owner.isCtrlDown() && keyCode == InputConstants.KEY_X && Minecraft.getInstance() != null) {
            Minecraft.getInstance().keyboardHandler.setClipboard(MacroWorkbenchScreen.hasSelection(owner.kbCommandsSelectionAnchor, owner.kbCommandsCursor)
                    ? MacroWorkbenchScreen.selectedText(owner.kbCommandsText, owner.kbCommandsSelectionAnchor, owner.kbCommandsCursor)
                    : owner.kbCommandsText);
            if (MacroWorkbenchScreen.hasSelection(owner.kbCommandsSelectionAnchor, owner.kbCommandsCursor)) {
                int start = MacroWorkbenchScreen.selectionStart(owner.kbCommandsSelectionAnchor, owner.kbCommandsCursor);
                int end = MacroWorkbenchScreen.selectionEnd(owner.kbCommandsSelectionAnchor, owner.kbCommandsCursor);
                owner.kbCommandsText = owner.kbCommandsText.substring(0, start) + owner.kbCommandsText.substring(end);
                owner.kbCommandsCursor = start;
            } else {
                owner.kbCommandsText = "";
                owner.kbCommandsCursor = 0;
            }
            owner.kbCommandsSelectionAnchor = -1;
            return true;
        }
        if (keyCode == InputConstants.KEY_ESCAPE) {
            closeKeyboardCommandsModal();
            return true;
        }
        return false;
    }

    void insertAtKeyboardCommandsCursor(String s) {
        if (s == null || s.isEmpty()) {
            return;
        }
        if (MacroWorkbenchScreen.hasSelection(owner.kbCommandsSelectionAnchor, owner.kbCommandsCursor)) {
            int start = MacroWorkbenchScreen.selectionStart(owner.kbCommandsSelectionAnchor, owner.kbCommandsCursor);
            int end = MacroWorkbenchScreen.selectionEnd(owner.kbCommandsSelectionAnchor, owner.kbCommandsCursor);
            owner.kbCommandsText = owner.kbCommandsText.substring(0, start) + owner.kbCommandsText.substring(end);
            owner.kbCommandsCursor = start;
        }
        owner.kbCommandsText = owner.kbCommandsText.substring(0, owner.kbCommandsCursor) + s + owner.kbCommandsText.substring(owner.kbCommandsCursor);
        owner.kbCommandsCursor += s.length();
        owner.kbCommandsSelectionAnchor = -1;
    }

    private void applyKeyboardCommandsModal() {
        List<String> commands = new ArrayList<>();
        String raw = owner.kbCommandsText == null ? "" : owner.kbCommandsText.trim();
        if (!raw.isBlank()) {
            for (String part : raw.split("[;\\n]+")) {
                String t = part.trim();
                if (!t.isEmpty()) {
                    commands.add(t);
                }
            }
        }
        if (this.commandListApplyConsumer != null) {
            this.commandListApplyConsumer.accept(commands);
        }
        closeKeyboardCommandsModal();
    }

    private int parseDelayOrDefault(int fallback) {
        try {
            if (owner.kbDelayField.getValue() != null && !owner.kbDelayField.getValue().isBlank()) {
                return Math.max(0, Integer.parseInt(owner.kbDelayField.getValue().trim()));
            }
        } catch (Exception ignored) {
        }
        return fallback;
    }

    private int[] cursorPixel(int x, int y, String text, int cursorIndex) {
        return GuiTextEditingUtils.cursorPixel(owner.getFont(), x, y, text, cursorIndex);
    }

    void rebuildBindingMaps() {
        macroBindingNames.clear();
        macroBindingIds.clear();
        gameBindingNames.clear();
        gameBindList.clear();

        for (Map.Entry<String, MacroDataHandler.MacroEntry> entry : MacroDataHandler.getAllMacros().entrySet()) {
            String id = entry.getKey();
            MacroDataHandler.MacroEntry m = entry.getValue();
            if (m == null || m.keyCode < 0) {
                continue;
            }
            String name = m.name == null || m.name.isBlank() ? id : m.name;
            macroBindingIds.computeIfAbsent(m.keyCode, k -> new ArrayList<>()).add(id);
            macroBindingNames.computeIfAbsent(m.keyCode, k -> new ArrayList<>()).add(name);
        }

        if (Minecraft.getInstance() != null && Minecraft.getInstance().options != null) {
            for (KeyMapping kb : Minecraft.getInstance().options.keyMappings) {
                if (kb == null) {
                    continue;
                }
                String translation = kb.saveString();
                var key = InputConstants.getKey(translation);
                if (key == null) {
                    continue;
                }
                int code = key.getValue();
                if (code < 0) {
                    continue;
                }
                if (key.getType() == InputConstants.Type.MOUSE) {
                    code = MacroWorkbenchCanvasUtils.mouseCell(code);
                }
                gameBindingNames.computeIfAbsent(code, k -> new ArrayList<>())
                        .add(ReflectionUtils.getGameKeybindDisplayName(kb, Minecraft.getInstance().options));
                gameBindList.computeIfAbsent(code, k -> new ArrayList<>())
                        .add(new me.m0dii.utils.KeybindCommands.Bind(kb, false));
            }
            me.m0dii.utils.KeybindExtras.all().forEach((mapping, keys) -> {
                for (var extraKey : keys) {
                    int code = cellCodeOf(extraKey);
                    if (code < 0) {
                        continue;
                    }
                    gameBindingNames.computeIfAbsent(code, k -> new ArrayList<>())
                            .add(ReflectionUtils.getGameKeybindDisplayName(mapping, Minecraft.getInstance().options) + " (extra key)");
                    gameBindList.computeIfAbsent(code, k -> new ArrayList<>())
                            .add(new me.m0dii.utils.KeybindCommands.Bind(mapping, true));
                }
            });
        }
        rebuildCategoryColors();
    }

    private void rebuildCategoryColors() {
        kbCategoryColors.clear();
        for (List<me.m0dii.utils.KeybindCommands.Bind> binds : gameBindList.values()) {
            for (me.m0dii.utils.KeybindCommands.Bind bind : binds) {
                String label = MacroWorkbenchScreen.categoryLabelOf(bind);
                kbCategoryColors.putIfAbsent(label, MacroWorkbenchScreen.categoryColor(label));
            }
        }
        if (kbFilter != null && kbFilter.startsWith("cat:") && !kbCategoryColors.containsKey(kbFilter.substring(4))) {
            kbFilter = null;
        }
    }

    /** The cell of the keyboard that shows this key, or -1. */
    private static int cellCodeOf(InputConstants.Key key) {
        int code = key.getValue();
        if (code < 0) {
            return -1;
        }
        return key.getType() == InputConstants.Type.MOUSE ? MacroWorkbenchCanvasUtils.mouseCell(code) : code;
    }

    /** Whether a key triggers several game actions, or a game action and a macro. */
    private boolean keyConflicts(int code) {
        int game = gameBindingNames.getOrDefault(code, List.of()).size();
        int macros = macroBindingIds.getOrDefault(code, List.of()).size();
        return game >= 2 || (game >= 1 && macros >= 1);
    }

    private void keyTooltip(GuiGraphicsExtractor context, KeyCell cell, int mouseX, int mouseY) {
        List<Component> lines = new ArrayList<>();
        lines.add(Component.literal("Key " + cell.label()).withStyle(net.minecraft.ChatFormatting.WHITE, net.minecraft.ChatFormatting.BOLD));
        List<String> game = gameBindingNames.getOrDefault(cell.keyCode(), List.of());
        List<String> macros = macroBindingNames.getOrDefault(cell.keyCode(), List.of());
        List<me.m0dii.utils.KeybindCommands.Bind> gameBinds = gameBindList.getOrDefault(cell.keyCode(), List.of());
        for (int i = 0; i < game.size(); i++) {
            String category = i < gameBinds.size() ? "  (" + MacroWorkbenchScreen.categoryLabelOf(gameBinds.get(i)) + ")" : "";
            lines.add(Component.literal("Game: " + game.get(i) + category).withStyle(net.minecraft.ChatFormatting.BLUE));
        }
        for (String name : macros) {
            lines.add(Component.literal("Macro: " + name).withStyle(net.minecraft.ChatFormatting.GREEN));
        }
        if (game.isEmpty() && macros.isEmpty()) {
            lines.add(Component.literal("Nothing bound").withStyle(net.minecraft.ChatFormatting.GRAY));
        }
        if (keyConflicts(cell.keyCode())) {
            lines.add(Component.literal("Conflict: " + (game.size() + macros.size()) + " things share this key")
                    .withStyle(net.minecraft.ChatFormatting.RED));
            lines.add(Component.literal("Select the key to free one of them, or /keybind conflicts")
                    .withStyle(net.minecraft.ChatFormatting.DARK_GRAY));
        }
        context.setComponentTooltipForNextFrame(owner.getFont(), lines, mouseX, mouseY);
    }

    void rebuildKeyboardGrid() {
        cells.clear();
        buildKeyboardGrid();
        if (cells.isEmpty()) {
            return;
        }
        KbLayout kb = keyboardLayout();
        int minX = Integer.MAX_VALUE;
        int maxX = Integer.MIN_VALUE;
        int maxY = Integer.MIN_VALUE;
        for (KeyCell cell : cells) {
            minX = Math.min(minX, cell.x());
            maxX = Math.max(maxX, cell.x() + cell.w());
            maxY = Math.max(maxY, cell.y() + cell.h());
        }
        int dx = Math.max(0, (kb.kbX() + kb.kbW() - maxX - (minX - kb.kbX())) / 2);
        int areaBottom = kb.kbY() + kb.kbH();
        int dy = Math.max(0, (areaBottom - maxY) / 2);
        List<KeyCell> centered = new ArrayList<>(cells.size());
        for (KeyCell cell : cells) {
            centered.add(new KeyCell(cell.keyCode(), cell.label(), cell.x() + dx, cell.y() + dy, cell.w(), cell.h()));
        }
        cells.clear();
        cells.addAll(centered);
    }

    private void buildKeyboardGrid() {

        KbLayout kb = keyboardLayout();
        int availableW = kb.kbW();
        int x0 = kb.kbX();
        int y0 = kb.kbY() + KB_LEGEND_H;
        int availableH = kb.kbH() - KB_LEGEND_H;
        int gap = Math.clamp(availableW / 180, 2, 5);

        int[] rowFn = {
                InputConstants.KEY_ESCAPE,
                InputConstants.KEY_F1, InputConstants.KEY_F2, InputConstants.KEY_F3, InputConstants.KEY_F4,
                InputConstants.KEY_F5, InputConstants.KEY_F6, InputConstants.KEY_F7, InputConstants.KEY_F8,
                InputConstants.KEY_F9, InputConstants.KEY_F10, InputConstants.KEY_F11, InputConstants.KEY_F12
        };
        int[] rowDigits = {
                InputConstants.KEY_GRAVE,
                InputConstants.KEY_1, InputConstants.KEY_2, InputConstants.KEY_3, InputConstants.KEY_4, InputConstants.KEY_5,
                InputConstants.KEY_6, InputConstants.KEY_7, InputConstants.KEY_8, InputConstants.KEY_9, InputConstants.KEY_0,
                InputConstants.KEY_MINUS, InputConstants.KEY_EQUALS, InputConstants.KEY_BACKSPACE
        };
        int[] rowTab = {
                InputConstants.KEY_TAB,
                InputConstants.KEY_Q, InputConstants.KEY_W, InputConstants.KEY_E, InputConstants.KEY_R, InputConstants.KEY_T,
                InputConstants.KEY_Y, InputConstants.KEY_U, InputConstants.KEY_I, InputConstants.KEY_O, InputConstants.KEY_P,
                InputConstants.KEY_LBRACKET, InputConstants.KEY_RBRACKET, InputConstants.KEY_BACKSLASH
        };
        int[] rowCaps = {
                InputConstants.KEY_CAPSLOCK,
                InputConstants.KEY_A, InputConstants.KEY_S, InputConstants.KEY_D, InputConstants.KEY_F, InputConstants.KEY_G,
                InputConstants.KEY_H, InputConstants.KEY_J, InputConstants.KEY_K, InputConstants.KEY_L,
                InputConstants.KEY_SEMICOLON, InputConstants.KEY_APOSTROPHE, InputConstants.KEY_RETURN
        };
        int[] rowShift = {
                InputConstants.KEY_LSHIFT,
                InputConstants.KEY_Z, InputConstants.KEY_X, InputConstants.KEY_C, InputConstants.KEY_V, InputConstants.KEY_B,
                InputConstants.KEY_N, InputConstants.KEY_M, InputConstants.KEY_COMMA, InputConstants.KEY_PERIOD,
                InputConstants.KEY_SLASH, InputConstants.KEY_RSHIFT
        };

        int kw = 52;
        while (kw > 18 && keyboardMainWidth(kw, gap, rowDigits, rowTab, rowCaps, rowShift) > availableW) {
            kw--;
        }
        while (gap > 2 && keyboardMainWidth(kw, gap, rowDigits, rowTab, rowCaps, rowShift) > availableW) {
            gap--;
        }
        int kh = Math.clamp(Math.round(kw * 0.9f), 12, 30);
        int rowGap = Math.max(2, gap);
        // Seven rows must fit the available height.
        while (kh > 11 && (kh + rowGap) * 7 - rowGap > availableH) {
            kh--;
        }
        int rowStep = kh + rowGap;

        addRow(x0, y0, kw, kh, gap, rowFn);
        addRow(x0, y0 + rowStep, kw, kh, gap, rowDigits);
        addRow(x0, y0 + rowStep * 2, kw, kh, gap, rowTab);
        addRow(x0, y0 + rowStep * 3, kw, kh, gap, rowCaps);
        addRow(x0, y0 + rowStep * 4, kw, kh, gap, rowShift);
        addRow(x0, y0 + rowStep * 5, kw, kh, gap,
                InputConstants.KEY_LCONTROL, InputConstants.KEY_LALT, InputConstants.KEY_SPACE,
                InputConstants.KEY_RALT, InputConstants.KEY_RCONTROL,
                InputConstants.KEY_UP, InputConstants.KEY_LEFT, InputConstants.KEY_DOWN, InputConstants.KEY_RIGHT);
        addRow(x0, y0 + rowStep * 6, kw, kh, gap,
                InputConstants.KEY_HOME, InputConstants.KEY_END, InputConstants.KEY_PAGEUP, InputConstants.KEY_PAGEDOWN,
                InputConstants.KEY_INSERT, InputConstants.KEY_DELETE);
        addRow(x0 + 7 * (kw + gap), y0 + rowStep * 6, kw, kh, gap,
                MacroWorkbenchCanvasUtils.mouseCell(InputConstants.MOUSE_BUTTON_LEFT),
                MacroWorkbenchCanvasUtils.mouseCell(InputConstants.MOUSE_BUTTON_RIGHT),
                MacroWorkbenchCanvasUtils.mouseCell(InputConstants.MOUSE_BUTTON_MIDDLE),
                MacroWorkbenchCanvasUtils.mouseCell(InputConstants.MOUSE_BUTTON_4),
                MacroWorkbenchCanvasUtils.mouseCell(InputConstants.MOUSE_BUTTON_5));

        int numpadWidth = rowPixelWidth(kw, gap, InputConstants.KEY_NUMPAD7, InputConstants.KEY_NUMPAD8, InputConstants.KEY_NUMPAD9, InputConstants.KEY_ADD);
        int mainWidth = keyboardMainWidth(kw, gap, rowDigits, rowTab, rowCaps, rowShift);
        boolean placeNumpadRight = availableW >= mainWidth + (gap * 6) + numpadWidth;
        boolean placeNumpadBelow = !placeNumpadRight && rowStep * 12 + 8 <= availableH;
        if (!placeNumpadRight && !placeNumpadBelow) {
            return;
        }
        int numpadX = placeNumpadRight
                ? x0 + availableW - numpadWidth
                : x0 + Math.max(0, (mainWidth - numpadWidth) / 2);
        int numpadY = placeNumpadRight ? (y0 + rowStep * 2) : (y0 + rowStep * 7 + 8);
        addRow(numpadX, numpadY, kw, kh, gap, org.lwjgl.sdl.SDLScancode.SDL_SCANCODE_KP_DIVIDE, InputConstants.KEY_MULTIPLY, org.lwjgl.sdl.SDLScancode.SDL_SCANCODE_KP_MINUS);
        addRow(numpadX, numpadY + rowStep, kw, kh, gap, InputConstants.KEY_NUMPAD7, InputConstants.KEY_NUMPAD8, InputConstants.KEY_NUMPAD9, InputConstants.KEY_ADD);
        addRow(numpadX, numpadY + rowStep * 2, kw, kh, gap, InputConstants.KEY_NUMPAD4, InputConstants.KEY_NUMPAD5, InputConstants.KEY_NUMPAD6);
        addRow(numpadX, numpadY + rowStep * 3, kw, kh, gap, InputConstants.KEY_NUMPAD1, InputConstants.KEY_NUMPAD2, InputConstants.KEY_NUMPAD3, InputConstants.KEY_NUMPADENTER);
        addRow(numpadX, numpadY + rowStep * 4, kw, kh, gap, InputConstants.KEY_NUMPAD0, org.lwjgl.sdl.SDLScancode.SDL_SCANCODE_KP_PERIOD);
    }

    /** The editor floats only on wide layouts; the narrow layout keeps it docked below the keys. */
    boolean keyboardPanelVisible() {
        return !keyboardLayout().wide() || owner.kbPanelOpen;
    }

    private void placeKeyboardPanelWidgets() {
        if (owner.kbNameField == null) {
            return;
        }
        KbLayout kb = keyboardLayout();
        int pad = Theme.GAP_M;
        move(owner.kbNameField, kb.name());
        move(owner.kbCommandsField, kb.commands());
        move(owner.kbDelayField, kb.delay());
        for (AbstractWidget w : owner.kbPanelWidgets) {
            if (w instanceof Button b && b != owner.kbBindButton && b != owner.kbCloseButton) {
                String m = b.getMessage().getString();
                UiRect r = m.startsWith("Build") ? kb.edit() : m.equals("Save") ? kb.save() : m.equals("Delete") ? kb.delete() : kb.add();
                move(b, r);
            }
        }
        if (kb.wide()) {
            owner.kbCloseButton.setX(kb.cardX() + kb.cardW() - pad - 14);
            owner.kbCloseButton.setY(kb.cardY() + pad);
            owner.kbBindButton.setX(kb.cardX() + kb.cardW() - pad - 14 - Theme.GAP_S - 54);
            owner.kbBindButton.setY(kb.cardY() + pad);
            owner.kbCloseButton.visible = owner.kbPanelOpen;
        } else {
            owner.kbBindButton.setX(kb.game().x() - Theme.GAP_S - 54);
            owner.kbBindButton.setY(kb.game().y());
            owner.kbCloseButton.visible = false;
        }
        UiRect game = kb.game();
        if (owner.keyboardGameToggleButton != null) {
            move(owner.keyboardGameToggleButton, game);
        }
    }

    private static void move(AbstractWidget w, UiRect r) {
        w.setX(r.x());
        w.setY(r.y());
        w.setWidth(r.width());
        w.setHeight(r.height());
    }

    KbLayout keyboardLayout() {
        int left = owner.contentLeft();
        int top = owner.contentTop();
        int right = owner.contentRight();
        int bottom = owner.contentBottom();
        int pad = Theme.GAP_M;
        int h = Theme.CONTROL_H;
        int gap = Theme.GAP_S;
        boolean wide = owner.contentWidth() >= 480;

        if (wide) {
            int cardW = Math.clamp(Math.round(owner.contentWidth() * 0.30f), 190, 270);
            int cardX = this.kbCardLeft ? left : right - cardW;
            int cardTop = top + KB_LEGEND_H + Theme.GAP_S;
            int innerX = cardX + pad;
            int innerW = cardW - pad * 2;
            int buttonsY = bottom - pad - h;
            int delayY = buttonsY - gap - h - 10;
            int commandsY = delayY - 10 - h - gap;
            int nameY = commandsY - 10 - h - gap;
            int third = (innerW - gap * 2) / 3;
            int delayW = Math.max(48, innerW / 3);
            int gameW = Math.min(96, innerW / 2);
            int searchX = right - 130;
            int toolbarGameW = 74;
            return new KbLayout(true, left, top, right - left, bottom - top,
                    cardX, cardTop, cardW, bottom - cardTop, cardTop + pad + 18 + 14, nameY - 10 - gap * 2,
                    new UiRect(searchX - Theme.GAP_S - toolbarGameW, top, toolbarGameW, h),
                    new UiRect(innerX, nameY, innerW, h),
                    new UiRect(innerX, commandsY, innerW, h),
                    new UiRect(innerX + delayW + gap, delayY, innerW - delayW - gap, h),
                    new UiRect(innerX, delayY, delayW, h),
                    new UiRect(innerX + (third + gap) * 2, buttonsY, innerW - (third + gap) * 2, h),
                    new UiRect(innerX, buttonsY, third, h),
                    new UiRect(innerX + third + gap, buttonsY, third, h));
        }

        int cardH = pad + h + gap + h + gap + h + pad - 2;
        int cardY = bottom - cardH;
        int innerX = left + pad;
        int innerW = owner.contentWidth() - pad * 2;
        int row1 = cardY + pad - 1;
        int row2 = row1 + h + gap;
        int row3 = row2 + h + gap;
        int gameW = Math.min(90, innerW / 3);
        int nameW = Math.round(innerW * 0.34f);
        int editW = Math.min(44, innerW / 6);
        int delayW = Math.max(40, innerW / 6);
        int buttonW = (innerW - delayW - gap * 3) / 3;
        return new KbLayout(false, left, top, owner.contentWidth(), cardY - Theme.GAP_M - top,
                left, cardY, owner.contentWidth(), cardH, 0, 0,
                new UiRect(innerX + innerW - gameW, row1, gameW, h),
                new UiRect(innerX, row2, nameW, h),
                new UiRect(innerX + nameW + gap, row2, innerW - nameW - editW - gap * 2, h),
                new UiRect(innerX + innerW - editW, row2, editW, h),
                new UiRect(innerX, row3, delayW, h),
                new UiRect(innerX + delayW + gap + (buttonW + gap) * 2, row3, innerW - delayW - gap - (buttonW + gap) * 2, h),
                new UiRect(innerX + delayW + gap, row3, buttonW, h),
                new UiRect(innerX + delayW + gap + buttonW + gap, row3, buttonW, h));
    }

    private int keyboardMainWidth(int baseWidth, int gap, int[]... rows) {
        int max = 0;
        for (int[] row : rows) {
            max = Math.max(max, rowPixelWidth(baseWidth, gap, row));
        }
        return max;
    }

    private int rowPixelWidth(int baseWidth, int gap, int... keys) {
        int width = 0;
        for (int i = 0; i < keys.length; i++) {
            width += keyCellWidth(baseWidth, keys[i]);
            if (i < keys.length - 1) {
                width += gap;
            }
        }
        return width;
    }

    private int keyCellWidth(int baseWidth, int key) {
        if (key == InputConstants.KEY_SPACE) {
            return baseWidth * 4;
        }
        if (key == InputConstants.KEY_LSHIFT || key == InputConstants.KEY_RSHIFT || key == InputConstants.KEY_NUMPAD0) {
            return baseWidth * 2;
        }
        if (key == InputConstants.KEY_BACKSPACE || key == InputConstants.KEY_TAB || key == InputConstants.KEY_CAPSLOCK || key == InputConstants.KEY_RETURN) {
            return baseWidth + 18;
        }
        return baseWidth;
    }

    private void addRow(int xStart, int y, int w, int h, int gap, int... keys) {
        int x = xStart;
        for (int key : keys) {
            int keyW = keyCellWidth(w, key);
            cells.add(new KeyCell(key, MacroWorkbenchCanvasUtils.keyLabel(key), x, y, keyW, h));
            x += keyW + gap;
        }
    }

    void syncKeyboardFields() {
        if (owner.kbNameField == null || owner.kbCommandsField == null || owner.kbDelayField == null) {
            return;
        }
        MacroDataHandler.MacroEntry macro = owner.selectedMacroId == null ? null : MacroDataHandler.getMacro(owner.selectedMacroId);
        boolean active = macro != null;
        owner.kbNameField.setEditable(active);
        owner.kbCommandsField.setEditable(active);
        owner.kbDelayField.setEditable(active);
        if (!active) {
            owner.kbNameField.setValue("");
            owner.kbCommandsField.setValue("");
            owner.kbDelayField.setValue("");
            return;
        }
        owner.kbNameField.setValue(StringUtils.safe(macro.name));
        owner.kbCommandsField.setValue(macro.commands == null ? "" : String.join(";", macro.commands));
        owner.kbDelayField.setValue(Integer.toString(Math.max(0, macro.delayTicks)));
    }

    void saveKeyboardMacro() {
        if (owner.selectedMacroId == null) {
            return;
        }
        MacroDataHandler.MacroEntry existing = MacroDataHandler.getMacro(owner.selectedMacroId);
        if (existing == null) {
            return;
        }

        int delay = existing.delayTicks;
        try {
            if (owner.kbDelayField.getValue() != null && !owner.kbDelayField.getValue().isBlank()) {
                delay = Math.max(0, Integer.parseInt(owner.kbDelayField.getValue().trim()));
            }
        } catch (Exception ignored) {
            // keep previous
        }

        List<String> commands = new ArrayList<>();
        String raw = owner.kbCommandsField.getValue() == null ? "" : owner.kbCommandsField.getValue().trim();
        if (!raw.isBlank()) {
            for (String part : raw.split("[;\\n]+")) {
                String t = part.trim();
                if (!t.isEmpty()) {
                    commands.add(t);
                }
            }
        }

        MacroDataHandler.updateMacro(
                owner.selectedMacroId,
                StringUtils.safe(owner.kbNameField.getValue()),
                commands,
                existing.keyCode,
                existing.modifierKey,
                delay,
                existing.showInOverlay
        );
        CommandMacros.refreshKeybindings();
        rebuildBindingMaps();
    }

    void deleteKeyboardMacro() {
        if (owner.selectedMacroId == null) {
            return;
        }
        MacroDataHandler.removeMacro(owner.selectedMacroId);
        owner.selectedMacroId = null;
        CommandMacros.refreshKeybindings();
        rebuildBindingMaps();
        syncKeyboardFields();
    }

    void createKeyboardMacro() {
        // Macros are keyboard-only; mouse cells only display game bindings.
        if (owner.selectedKey < 0 || MacroWorkbenchCanvasUtils.isMouseCell(owner.selectedKey)) {
            return;
        }
        String id = UUID.randomUUID().toString().substring(0, 8);
        MacroDataHandler.addMacro(id, "New Macro", List.of("/"), owner.selectedKey, "", 0, false);
        owner.selectedMacroId = id;
        CommandMacros.refreshKeybindings();
        rebuildBindingMaps();
        syncKeyboardFields();
    }
}
