package me.m0dii.modules.macros.gui;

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
final class MacroWorkbenchCanvasRenderer {
    private final MacroWorkbenchScreen owner;

    MacroWorkbenchCanvasRenderer(MacroWorkbenchScreen owner) {
        this.owner = owner;
    }

    private static final Identifier HUD_HOTBAR_TEXTURE = Identifier.withDefaultNamespace("hud/hotbar");
    private static final Identifier HUD_HOTBAR_SELECTION_TEXTURE = Identifier.withDefaultNamespace("hud/hotbar_selection");
    private static final Identifier HUD_CROSSHAIR_TEXTURE = Identifier.withDefaultNamespace("hud/crosshair");
    private static final Identifier HUD_ARMOR_EMPTY_TEXTURE = Identifier.withDefaultNamespace("hud/armor_empty");
    private static final Identifier HUD_ARMOR_HALF_TEXTURE = Identifier.withDefaultNamespace("hud/armor_half");
    private static final Identifier HUD_ARMOR_FULL_TEXTURE = Identifier.withDefaultNamespace("hud/armor_full");
    private static final Identifier HUD_EXPERIENCE_BAR_BACKGROUND_TEXTURE = Identifier.withDefaultNamespace("hud/experience_bar_background");
    private static final Identifier HUD_EXPERIENCE_BAR_PROGRESS_TEXTURE = Identifier.withDefaultNamespace("hud/experience_bar_progress");
    private static final Identifier HUD_EFFECT_BACKGROUND_TEXTURE = Identifier.withDefaultNamespace("hud/effect_background");
    private static final Identifier HUD_EFFECT_BACKGROUND_AMBIENT_TEXTURE = Identifier.withDefaultNamespace("hud/effect_background_ambient");
    private static final Identifier TOAST_SYSTEM_TEXTURE = Identifier.withDefaultNamespace("toast/system");
    private static final Identifier BOSS_BAR_PINK_BACKGROUND_TEXTURE = Identifier.withDefaultNamespace("boss_bar/pink_background");
    private static final Identifier BOSS_BAR_PINK_PROGRESS_TEXTURE = Identifier.withDefaultNamespace("boss_bar/pink_progress");

    void drawGridOverlay(GuiGraphicsExtractor context) {
        int canvasTop = owner.canvasTopBound();
        int canvasBottom = Math.max(canvasTop + 1, owner.canvasBottomBound());
        int canvasRight = owner.width;

        for (int c = 1; c < Math.max(1, owner.gridCols); c++) {
            int x = (int) Math.round((c * canvasRight) / (double) Math.max(1, owner.gridCols));
            context.fill(x, canvasTop, x + 1, canvasBottom, 0x45FFFFFF);
        }
        for (int r = 1; r < Math.max(1, owner.gridRows); r++) {
            int y = canvasTop + (int) Math.round((r * (canvasBottom - canvasTop)) / (double) Math.max(1, owner.gridRows));
            context.fill(0, y, canvasRight, y + 1, 0x35FFFFFF);
        }
    }

    void drawCenterLinesOverlay(GuiGraphicsExtractor context) {
        int canvasTop = owner.canvasTopBound();
        int canvasBottom = Math.max(canvasTop + 1, owner.canvasBottomBound());
        int centerX = owner.width / 2;
        int centerY = canvasTop + (canvasBottom - canvasTop) / 2;
        context.fill(centerX, canvasTop, centerX + 1, canvasBottom, 0x80FFCC66);
        context.fill(0, centerY, owner.width, centerY + 1, 0x80FFCC66);
    }

    void drawCanvasElement(GuiGraphicsExtractor context, MacroHudDataHandler.HudElement element) {
        int margin = Math.min(element.margin, Math.max(0, Math.min(element.width, element.height) / 2 - 2));
        if (margin > 0 && !owner.proxies.isVanillaHudProxy(element) && !owner.proxies.isExternalCanvasProxy(element)) {
            // Draw a smaller copy, then the selection outline around the full box.
            int fx = owner.editing.resolveElementX(element);
            int fy = owner.editing.resolveElementY(element);
            MacroHudDataHandler.HudElement inset = MacroHudDataHandler.cloneElement(element);
            inset.id = "";
            inset.margin = 0;
            inset.parentId = "";
            inset.anchor = MacroHudDataHandler.Anchor.TOP_LEFT;
            inset.x = fx + margin;
            inset.y = fy + margin;
            inset.width = element.width - margin * 2;
            inset.height = element.height - margin * 2;
            owner.previewTextOptions = element;
            try {
                drawCanvasElementBox(context, inset);
            } finally {
                owner.previewTextOptions = null;
            }
            drawSelectedOutline(context, fx, fy, fx + element.width, fy + element.height,
                    owner.selectedElementIds.contains(element.id));
            return;
        }
        owner.previewTextOptions = element;
        try {
            drawCanvasElementBox(context, element);
        } finally {
            owner.previewTextOptions = null;
        }
    }

    private void drawCanvasElementBox(GuiGraphicsExtractor context, MacroHudDataHandler.HudElement element) {
        if (owner.proxies.isVanillaHudProxy(element)) {
            owner.proxies.refreshVanillaProxyPreview(element);
        }

        int x1 = owner.editing.resolveElementX(element);
        int y1 = owner.editing.resolveElementY(element);
        int x2 = x1 + element.width;
        int y2 = y1 + element.height;

        if (owner.proxies.isVanillaHudProxy(element) && owner.vanillaPreviewMode == VanillaPreviewMode.ACTUAL) {
            drawVanillaHudActualPreview(context, element, x1, y1, x2, y2);
            drawSelectedOutline(context, x1, y1, x2, y2, owner.selectedElementIds.contains(element.id));
            return;
        }

        boolean customWidget = element.type == MacroHudDataHandler.ElementType.ICON
                || element.type == MacroHudDataHandler.ElementType.BAR
                || element.type == MacroHudDataHandler.ElementType.VALUE
                || element.type == MacroHudDataHandler.ElementType.LIST
                || element.type == MacroHudDataHandler.ElementType.INVENTORY
                || element.type == MacroHudDataHandler.ElementType.SHAPE
                || element.type == MacroHudDataHandler.ElementType.STATE_BADGE
                || element.type == MacroHudDataHandler.ElementType.REDSTONE_TIMELINE
                || element.type == MacroHudDataHandler.ElementType.STATUS
                || element.type == MacroHudDataHandler.ElementType.RADIAL_GAUGE
                || element.type == MacroHudDataHandler.ElementType.SPARKLINE
                || element.type == MacroHudDataHandler.ElementType.CROSSHAIR
                || element.type == MacroHudDataHandler.ElementType.COMPASS
                || element.type == MacroHudDataHandler.ElementType.GROUP_BOX
                || element.type == MacroHudDataHandler.ElementType.IMAGE;

        if (customWidget) {
            drawCanvasSpecialWidget(context, element, x1, y1, x2, y2);
            drawSelectedOutline(context, x1, y1, x2, y2, owner.selectedElementIds.contains(element.id));
            return;
        }

        if (isMinimapProxy(element) && MinimapModule.INSTANCE.isEnabled() && MapTracker.currentKey() != null) {
            // The real minimap, so that size and style can be judged while editing.
            HudCanvasDataHandler.HudCanvasElement preview = new HudCanvasDataHandler.HudCanvasElement();
            applyProxyToExternalCanvas(element, preview);
            preview.padding = owner.proxies.getMutableExternalCanvasElement(element).padding;
            MinimapRenderer.render(context, x1, y1, element.width, element.height, preview, 1.0f);
            drawSelectedOutline(context, x1, y1, x2, y2, owner.selectedElementIds.contains(element.id));
            return;
        }

        List<String> lines;
        if (isSecondaryChatProxy(element)) {
            lines = owner.proxies.buildExternalProxyPreviewLines(element, "Secondary Chat");
        } else if (isPickupNotifierProxy(element)) {
            lines = owner.proxies.buildExternalProxyPreviewLines(element, "Pick-up Notifier");
        } else if (isNbtInspectorProxy(element)) {
            lines = owner.proxies.buildExternalProxyPreviewLines(element, "NBT Inspector");
        } else if (isMinimapProxy(element)) {
            lines = owner.proxies.buildExternalProxyPreviewLines(element, "Minimap");
        } else if (element.type == MacroHudDataHandler.ElementType.MACRO_KEYBINDS) {
            lines = owner.buildMacroKeybindPreviewLines(element);
        } else {
            lines = MacroWorkbenchScreen.splitLines(owner.editing.expandForCanvas(element.type == MacroHudDataHandler.ElementType.TEXT ? element.text : element.label));
        }

        if (!MacroHudRuntime.drawStyleFrame(context, element, x1, y1, x2 - x1, y2 - y1, false)) {
            if (element.drawBackground) {
                context.fill(x1, y1, x2, y2, canvasBackgroundColor(element));
            }
            if (element.drawBorder) {
                drawCanvasElementBorder(context, element, x1, y1, x2, y2);
            }
        }

        float scale = Math.clamp(element.fontScale, 0.5f, 4.0f);
        int lineHeight = Math.max(6, Math.round(Math.max(6, element.lineHeight) * scale));
        int totalHeight = Math.max(8, lines.size() * lineHeight);
        int startY = owner.editing.alignedStartY(element, totalHeight, element.drawBackground);

        for (int i = 0; i < lines.size(); i++) {
            String line = lines.get(i);
            int textWidth = Math.max(1, Math.round(owner.styledLineWidth(line) * scale));
            int x = owner.editing.alignedStartX(x1, element, textWidth, element.drawBackground);
            int y = startY + i * lineHeight;
            owner.drawStyledTextLine(context, line, x, y, element.textColor, scale);
        }

        drawSelectedOutline(context, x1, y1, x2, y2, owner.selectedElementIds.contains(element.id));
    }

    private void drawCanvasSpecialWidget(GuiGraphicsExtractor context, MacroHudDataHandler.HudElement e, int x1, int y1, int x2, int y2) {
        switch (e.type) {
            case ICON -> drawCanvasIconPreview(context, e, x1, y1, x2, y2);
            case BAR -> drawCanvasBarPreview(context, e, x1, y1, x2, y2);
            case VALUE -> drawCanvasValuePreview(context, e, x1, y1, x2, y2);
            case LIST -> drawCanvasListPreview(context, e, x1, y1, x2, y2);
            case INVENTORY -> drawCanvasInventoryPreview(context, e, x1, y1, x2, y2);
            case SHAPE -> drawCanvasShapePreview(context, e, x1, y1, x2, y2);
            case STATE_BADGE -> drawCanvasStateBadgePreview(context, e, x1, y1, x2, y2);
            case REDSTONE_TIMELINE -> drawCanvasRedstoneTimelinePreview(context, e, x1, y1, x2, y2);
            case STATUS -> drawCanvasStatusPreview(context, e, x1, y1, x2, y2);
            case IMAGE -> {
                drawCanvasFrame(context, e, x1, y1, x2, y2);
                me.m0dii.modules.macros.hud.HudWidgets.image(context, owner.getFont(), e, x1, y1, x2 - x1, y2 - y1, true);
            }
            case RADIAL_GAUGE -> {
                drawCanvasFrame(context, e, x1, y1, x2, y2);
                double min = e.minValue;
                double max = e.maxValue;
                Double maxToken = owner.resolveCanvasNumericToken(e.sourceTokenMax);
                if (maxToken != null) {
                    max = maxToken;
                }
                Double valueToken = owner.resolveCanvasNumericToken(e.sourceToken);
                double value = valueToken == null ? (min + max) * 0.65 : valueToken;
                me.m0dii.modules.macros.hud.HudWidgets.radialGauge(context, owner.getFont(), e, x1, y1, x2 - x1, y2 - y1, value, min, max,
                        StringUtils.preserve(e.prefix) + NumberText.formatValue(value) + StringUtils.preserve(e.suffix));
            }
            case SPARKLINE -> {
                drawCanvasFrame(context, e, x1, y1, x2, y2);
                me.m0dii.modules.macros.hud.HudWidgets.sparkline(context, owner.getFont(), e, x1, y1, x2 - x1, y2 - y1,
                        owner.resolveCanvasNumericToken(e.sourceToken), true);
            }
            case CROSSHAIR -> {
                drawCanvasFrame(context, e, x1, y1, x2, y2);
                me.m0dii.modules.macros.hud.HudWidgets.crosshair(context, e, x1, y1, x2 - x1, y2 - y1,
                        me.m0dii.modules.macros.hud.HudWidgets.CrosshairTarget.parse(e.crosshairPreview));
            }
            case COMPASS -> {
                drawCanvasFrame(context, e, x1, y1, x2, y2);
                float heading = Minecraft.getInstance() != null && Minecraft.getInstance().player != null
                        ? Minecraft.getInstance().player.getYRot() + 180f : 35f;
                me.m0dii.modules.macros.hud.HudWidgets.compass(context, owner.getFont(), e, x1, y1, x2 - x1, y2 - y1, heading);
            }
            case GROUP_BOX -> {
                if (me.m0dii.modules.macros.hud.HudWidgets.groupUsesFrame(e)) {
                    drawCanvasFrame(context, e, x1, y1, x2, y2);
                }
                me.m0dii.modules.macros.hud.HudWidgets.groupBox(context, owner.getFont(), e, x1, y1, x2 - x1, y2 - y1,
                        owner.editing.expandForCanvas(e.label));
            }
            default -> {
                // no-op
            }
        }
    }

    private void drawCanvasIconPreview(GuiGraphicsExtractor context, MacroHudDataHandler.HudElement e, int x1, int y1, int x2, int y2) {
        if (!MacroHudRuntime.drawStyleFrame(context, e, x1, y1, x2 - x1, y2 - y1, false)) {
            if (e.drawBackground) {
                context.fill(x1, y1, x2, y2, canvasBackgroundColor(e));
            }
            if (e.drawBorder) {
                drawCanvasElementBorder(context, e, x1, y1, x2, y2);
            }
        }
        if ("entity_model".equalsIgnoreCase(StringUtils.safe(e.iconKind))) {
            HudEntityModelRenderer.draw(context, Minecraft.getInstance(), e, x1, y1, e.width, e.height);
        } else {
            ItemStack stack = MacroHudRuntime.resolveIconStack(e.iconKind, e.iconId);
            int ix = x1 + Math.max(0, (e.width - 16) / 2);
            int iy = y1 + Math.max(0, (e.height - 16) / 2);
            context.item(stack, ix, iy);
        }
        String label = StringUtils.safe(e.label);
        if (!label.isBlank()) {
            float scale = Math.max(0.5f, e.fontScale);
            int textW = Math.max(1, Math.round(owner.styledLineWidth(label) * scale));
            int tx = owner.editing.alignedStartX(x1, e, textW, true);
            int ty = y1 + Math.max(1, e.height - Math.max(9, Math.round(9 * scale)));
            owner.drawStyledTextLine(context, label, tx, ty, e.textColor, scale);
        }
    }

    private void drawCanvasBarPreview(GuiGraphicsExtractor context, MacroHudDataHandler.HudElement e, int x1, int y1, int x2, int y2) {
        if (!MacroHudRuntime.drawStyleFrame(context, e, x1, y1, x2 - x1, y2 - y1, false)) {
            if (e.drawBackground) {
                context.fill(x1, y1, x2, y2, canvasBackgroundColor(e));
            }
            if (e.drawBorder) {
                drawCanvasElementBorder(context, e, x1, y1, x2, y2);
            }
        }
        double min = e.minValue;
        double max = e.maxValue;
        Double maxToken = owner.resolveCanvasNumericToken(e.sourceTokenMax);
        if (maxToken != null) {
            max = maxToken;
        }
        Double valueToken = owner.resolveCanvasNumericToken(e.sourceToken);
        double value = valueToken == null ? min : valueToken;
        if (max <= min) {
            max = min + 1.0;
        }
        float progress = (float) Math.clamp((value - min) / (max - min), 0.0, 1.0);
        int innerX = x1 + 1;
        int innerY = y1 + 1;
        int innerW = Math.max(1, e.width - 2);
        int innerH = Math.max(1, e.height - 2);
        int fillW = Math.round(innerW * progress);
        for (int px = 0; px < fillW; px++) {
            float t = innerW == 1 ? progress : (px / (float) (innerW - 1));
            int c = me.m0dii.modules.macros.hud.HudWidgets.fillColor(e, t, progress);
            context.fill(innerX + px, innerY, innerX + px + 1, innerY + innerH, c);
        }
    }

    private void drawCanvasValuePreview(GuiGraphicsExtractor context, MacroHudDataHandler.HudElement e, int x1, int y1, int x2, int y2) {
        if (!MacroHudRuntime.drawStyleFrame(context, e, x1, y1, x2 - x1, y2 - y1, false)) {
            if (e.drawBackground) {
                context.fill(x1, y1, x2, y2, canvasBackgroundColor(e));
            }
            if (e.drawBorder) {
                drawCanvasElementBorder(context, e, x1, y1, x2, y2);
            }
        }
        Double valueToken = owner.resolveCanvasNumericToken(e.sourceToken);
        double value = valueToken == null ? 0.0 : valueToken;
        String prefix = StringUtils.preserve(e.prefix);
        if (prefix.isBlank()) {
            String label = StringUtils.safe(e.label);
            if (!label.isBlank() && !"Value".equalsIgnoreCase(label)) {
                prefix = label + ": ";
            }
        }
        String text = prefix + NumberText.formatValue(value) + StringUtils.preserve(e.suffix);
        float scale = Math.max(0.5f, e.fontScale);
        int tw = Math.max(1, Math.round(owner.styledLineWidth(text) * scale));
        int tx = owner.editing.alignedStartX(x1, e, tw, true);
        int ty = owner.editing.alignedStartY(e, Math.max(9, Math.round(9 * scale)), true);
        owner.drawStyledTextLine(context, text, tx, ty, e.textColor, scale);
    }

    private void drawCanvasListPreview(GuiGraphicsExtractor context, MacroHudDataHandler.HudElement e, int x1, int y1, int x2, int y2) {
        if (!MacroHudRuntime.drawStyleFrame(context, e, x1, y1, x2 - x1, y2 - y1, false)) {
            if (e.drawBackground) {
                context.fill(x1, y1, x2, y2, canvasBackgroundColor(e));
            }
            if (e.drawBorder) {
                drawCanvasElementBorder(context, e, x1, y1, x2, y2);
            }
        }
        String src = MacroPlaceholders.expandForCanvas(Minecraft.getInstance(), "{" + StringUtils.safe(e.sourceToken) + "}");
        List<String> lines = MacroWorkbenchCanvasUtils.splitListSource(src);
        if (lines.isEmpty()) {
            lines = List.of("(none)");
        }
        int maxLines = Math.max(1, e.maxLines);
        int scroll = Math.clamp(e.listScroll, 0, Math.max(0, lines.size() - 1));
        int end = Math.min(lines.size(), scroll + maxLines);
        List<String> visible = lines.subList(scroll, end);
        int startY = y1 + 3;
        int lineHeight = Math.max(8, Math.round(Math.max(6, e.lineHeight) * Math.max(0.5f, e.fontScale)));
        for (int i = 0; i < visible.size(); i++) {
            int yy = startY + i * lineHeight;
            if (yy > y2 - 10) {
                break;
            }
            owner.drawStyledTextLine(context, visible.get(i), x1 + 4, yy, e.textColor, Math.max(0.5f, e.fontScale));
        }
    }

    private void drawCanvasInventoryPreview(GuiGraphicsExtractor context, MacroHudDataHandler.HudElement e, int x1, int y1, int x2, int y2) {
        if (!MacroHudRuntime.drawStyleFrame(context, e, x1, y1, x2 - x1, y2 - y1, false)) {
            if (e.drawBackground) {
                context.fill(x1, y1, x2, y2, canvasBackgroundColor(e));
            }
            if (e.drawBorder) {
                drawCanvasElementBorder(context, e, x1, y1, x2, y2);
            }
        }
        if (Minecraft.getInstance() == null || Minecraft.getInstance().player == null) {
            return;
        }
        MacroInventoryWidgetSupport.extractRenderState(
                context,
                owner.getFont(),
                e,
                Minecraft.getInstance().player,
                x1,
                y1,
                e.width,
                e.height
        );
    }

    private void drawCanvasShapePreview(GuiGraphicsExtractor context, MacroHudDataHandler.HudElement e, int x1, int y1, int x2, int y2) {
        me.m0dii.modules.macros.hud.HudShapes.render(context, e, x1, y1, Math.max(1, x2 - x1), Math.max(1, y2 - y1),
                canvasBackgroundColor(e), e.borderColor);
    }

    private void drawCanvasFrame(GuiGraphicsExtractor context, MacroHudDataHandler.HudElement e, int x1, int y1, int x2, int y2) {
        if (!MacroHudRuntime.drawStyleFrame(context, e, x1, y1, x2 - x1, y2 - y1, false)) {
            if (e.drawBackground) {
                context.fill(x1, y1, x2, y2, canvasBackgroundColor(e));
            }
            if (e.drawBorder) {
                drawCanvasElementBorder(context, e, x1, y1, x2, y2);
            }
        }
    }

    private void drawCanvasStatusPreview(GuiGraphicsExtractor context, MacroHudDataHandler.HudElement e, int x1, int y1, int x2, int y2) {
        if (!MacroHudRuntime.drawStyleFrame(context, e, x1, y1, x2 - x1, y2 - y1, false)) {
            if (e.drawBackground) {
                context.fill(x1, y1, x2, y2, canvasBackgroundColor(e));
            }
            if (e.drawBorder) {
                drawCanvasElementBorder(context, e, x1, y1, x2, y2);
            }
        }
        me.m0dii.modules.macros.hud.StatusHudWidget.render(context, owner.getFont(), x1, y1, x2 - x1, y2 - y1, e, true);
    }

    private void drawCanvasRedstoneTimelinePreview(GuiGraphicsExtractor context, MacroHudDataHandler.HudElement e, int x1, int y1, int x2, int y2) {
        if (!MacroHudRuntime.drawStyleFrame(context, e, x1, y1, x2 - x1, y2 - y1, false)) {
            if (e.drawBackground) {
                context.fill(x1, y1, x2, y2, canvasBackgroundColor(e));
            }
            if (e.drawBorder) {
                drawCanvasElementBorder(context, e, x1, y1, x2, y2);
            }
        }
        me.m0dii.modules.redstonetimeline.RedstoneTimelineWidget.render(context, owner.getFont(), x1, y1, x2 - x1, y2 - y1,
                StringUtils.safe(e.label).isBlank() ? "Redstone" : e.label, Math.max(1, e.maxLines),
                e.timelineWindowTicks, e.timelineShowLabels, e.colorStart, e.textColor, true);
    }

    private void drawCanvasStateBadgePreview(GuiGraphicsExtractor context, MacroHudDataHandler.HudElement e, int x1, int y1, int x2, int y2) {
        boolean on = true;
        int bg = on ? e.colorStart : e.colorEnd;
        context.fill(x1, y1, x2, y2, bg);
        if (e.drawBorder) {
            drawCanvasElementBorder(context, e, x1, y1, x2, y2);
        }
        String baseLabel = StringUtils.safe(e.label).isBlank() ? "State" : e.label;
        String label = e.stateShowValue ? (baseLabel + ": " + (on ? StringUtils.safe(e.stateOnText) : StringUtils.safe(e.stateOffText))) : baseLabel;
        float scale = Math.clamp(e.fontScale, 0.5f, 4.0f);
        int textWidth = Math.max(1, Math.round(owner.styledLineWidth(label) * scale));
        int tx = owner.editing.alignedStartX(x1, e, textWidth, true);
        int ty = owner.editing.alignedStartY(e, Math.max(9, Math.round(Math.max(6, e.lineHeight) * scale)), true);
        owner.drawStyledTextLine(context, label, tx, ty, e.textColor, scale);
    }

    private void drawVanillaHudActualPreview(GuiGraphicsExtractor context, MacroHudDataHandler.HudElement element, int x1, int y1, int x2, int y2) {
        HudTweaksSettings.ElementType type = vanillaHudElementType(element);
        if (type == null) {
            return;
        }
        float scale = owner.proxies.vanillaScaleForProxy(type, element);
        HudTweaksSettings.ElementConfig config = owner.proxies.currentVanillaHudConfig(type, scale, element);
        int baseWidth = owner.proxies.vanillaBaseWidth(type);
        int baseHeight = owner.proxies.vanillaBaseHeight(type);
        VanillaHudDescriptor descriptor = vanillaHudDescriptor(type);
        float sx = Math.max(0.01f, element.width / (float) Math.max(1, baseWidth));
        float sy = Math.max(0.01f, element.height / (float) Math.max(1, baseHeight));

        context.pose().pushMatrix();
        context.pose().translate(x1, y1);
        context.pose().scale(sx, sy);
        switch (type) {
            case ACTION_BAR -> drawActualActionBarPreview(context, descriptor.baseWidth(), descriptor.baseHeight());
            case BOSS_BAR -> drawActualBossBarPreview(context);
            case CROSSHAIR -> drawActualCrosshairPreview(context);
            case DEBUG_SCREEN -> drawActualDebugScreenPreview(context);
            case HOTBAR_GROUP -> drawActualHotbarGroupPreview(context);
            case PLAYER_LIST -> drawActualPlayerListPreview(context, baseWidth, baseHeight);
            case SCOREBOARD -> drawActualScoreboardPreview(context, baseWidth, baseHeight);
            case SCREEN_TITLE -> drawActualScreenTitlePreview(context, descriptor.baseWidth());
            case STATUS_EFFECT -> drawActualStatusEffectPreview(context, descriptor.baseWidth());
            case SUBTITLES -> drawActualSubtitlesPreview(context, descriptor.baseWidth(), descriptor.baseHeight());
            case TOAST -> drawActualToastPreview(context);
            case TOOLTIP -> drawActualTooltipPreview(context, descriptor.baseWidth(), descriptor.baseHeight());
        }
        context.pose().popMatrix();

        drawVanillaPreviewOverlay(context, type, config, x1, y1, x2, y2);
    }

    private void drawActualActionBarPreview(GuiGraphicsExtractor context, int width, int height) {
        String text = "Sample Action Bar";
        int tw = owner.getFont().width(text);
        int tx = Math.max(0, (width - tw) / 2);
        int ty = Math.max(0, (height - 9) / 2);
        context.textWithBackdrop(owner.getFont(), Component.literal(text), tx, ty, tw, 0xFFFFFFFF);
    }

    private void drawActualBossBarPreview(GuiGraphicsExtractor context) {
        String title = "Boss Name";
        int tw = owner.getFont().width(title);
        context.text(owner.getFont(), title, Math.max(0, (182 - tw) / 2), 0, 0xFFFFFFFF);
        context.blitSprite(RenderPipelines.GUI_TEXTURED, BOSS_BAR_PINK_BACKGROUND_TEXTURE, 182, 5, 0, 0, 0, 12, 182, 5);
        context.blitSprite(RenderPipelines.GUI_TEXTURED, BOSS_BAR_PINK_PROGRESS_TEXTURE, 182, 5, 0, 0, 0, 12, 118, 5);
    }

    private void drawActualCrosshairPreview(GuiGraphicsExtractor context) {
        context.blitSprite(RenderPipelines.GUI_TEXTURED, HUD_CROSSHAIR_TEXTURE, 0, 0, 15, 15);
    }

    private void drawActualDebugScreenPreview(GuiGraphicsExtractor context) {
        String[] lines = {
                "Minecraft 1.21.11/Fabric",
                "XYZ: 123.45 / 64.00 / -78.90",
                "Block: 123 64 -79",
                "Facing: north",
                "Biome: minecraft:plains",
                "FPS: 144"
        };
        for (int i = 0; i < lines.length; i++) {
            context.text(owner.getFont(), lines[i], 2, 2 + i * 10, 0xFFE0E0E0);
        }
    }

    private void drawActualHotbarGroupPreview(GuiGraphicsExtractor context) {
        Player player = Minecraft.getInstance() == null ? null : Minecraft.getInstance().player;
        int health = player == null ? 18 : Math.clamp(Math.round(player.getHealth()), 1, 20);
        int food = player == null ? 18 : Math.clamp(player.getFoodData().getFoodLevel(), 0, 20);
        int selectedSlot = player == null ? 0 : Math.clamp(player.getInventory().getSelectedSlot(), 0, 8);
        int experience = player == null ? 12 : Math.max(1, player.experienceLevel);

        for (int i = 0; i < 10; i++) {
            int heartX = i * 8;
            int foodX = 182 - 9 - i * 8;
            context.blitSprite(RenderPipelines.GUI_TEXTURED, HungerTweaksTextureHelper.getHeartTexture(false, HungerTweaksTextureHelper.HeartType.CONTAINER),
                    heartX, 0, 9, 9);
            context.blitSprite(RenderPipelines.GUI_TEXTURED, HungerTweaksTextureHelper.getFoodTexture(false, HungerTweaksTextureHelper.FoodType.EMPTY),
                    foodX, 0, 9, 9);

            int heartValue = i * 2 + 2;
            if (health >= heartValue) {
                context.blitSprite(RenderPipelines.GUI_TEXTURED, HungerTweaksTextureHelper.getHeartTexture(false, HungerTweaksTextureHelper.HeartType.FULL),
                        heartX, 0, 9, 9);
            } else if (health == heartValue - 1) {
                context.blitSprite(RenderPipelines.GUI_TEXTURED, HungerTweaksTextureHelper.getHeartTexture(false, HungerTweaksTextureHelper.HeartType.HALF),
                        heartX, 0, 9, 9);
            }

            int foodValue = i * 2 + 2;
            if (food >= foodValue) {
                context.blitSprite(RenderPipelines.GUI_TEXTURED, HungerTweaksTextureHelper.getFoodTexture(false, HungerTweaksTextureHelper.FoodType.FULL),
                        foodX, 0, 9, 9);
            } else if (food == foodValue - 1) {
                context.blitSprite(RenderPipelines.GUI_TEXTURED, HungerTweaksTextureHelper.getFoodTexture(false, HungerTweaksTextureHelper.FoodType.HALF),
                        foodX, 0, 9, 9);
            }
        }

        for (int i = 0; i < 10; i++) {
            int armorValue = player == null ? 14 : Math.clamp(player.getArmorValue(), 0, 20);
            int armorX = i * 8;
            context.blitSprite(RenderPipelines.GUI_TEXTURED, HUD_ARMOR_EMPTY_TEXTURE, armorX, 8, 9, 9);
            int armorTarget = i * 2 + 2;
            if (armorValue >= armorTarget) {
                context.blitSprite(RenderPipelines.GUI_TEXTURED, HUD_ARMOR_FULL_TEXTURE, armorX, 8, 9, 9);
            } else if (armorValue == armorTarget - 1) {
                context.blitSprite(RenderPipelines.GUI_TEXTURED, HUD_ARMOR_HALF_TEXTURE, armorX, 8, 9, 9);
            }
        }

        context.blitSprite(RenderPipelines.GUI_TEXTURED, HUD_EXPERIENCE_BAR_BACKGROUND_TEXTURE, 182, 5, 0, 0, 0, 12, 182, 5);
        context.blitSprite(RenderPipelines.GUI_TEXTURED, HUD_EXPERIENCE_BAR_PROGRESS_TEXTURE, 182, 5, 0, 0, 0, 12, 124, 5);
        String level = Integer.toString(experience);
        context.text(owner.getFont(), level, Math.max(0, (182 - owner.getFont().width(level)) / 2), 8, 0xFF80FF20);

        context.blitSprite(RenderPipelines.GUI_TEXTURED, HUD_HOTBAR_TEXTURE, 182, 22, 0, 0, 0, 17, 182, 22);
        context.blitSprite(RenderPipelines.GUI_TEXTURED, HUD_HOTBAR_SELECTION_TEXTURE, selectedSlot * 20 - 1, 16, 24, 24);
        for (int slot = 0; slot < 9; slot++) {
            ItemStack stack = previewHotbarStack(player, slot);
            if (!stack.isEmpty()) {
                context.item(stack, 3 + slot * 20, 20);
                context.itemDecorations(owner.getFont(), stack, 3 + slot * 20, 20);
            }
        }
    }

    private void drawActualPlayerListPreview(GuiGraphicsExtractor context, int width, int height) {
        if (Minecraft.getInstance() != null && Minecraft.getInstance().level != null && Minecraft.getInstance().gui != null) {
            Scoreboard scoreboard = Minecraft.getInstance().level.getScoreboard();
            Objective objective = scoreboard == null ? null : scoreboard.getDisplayObjective(DisplaySlot.LIST);
            if (scoreboard != null) {
                VanillaPlayerListMetrics metrics = currentPlayerListMetrics();
                context.pose().pushMatrix();
                context.pose().translate(-metrics.left(), -metrics.top());
                Minecraft.getInstance().gui.hud.getTabList().extractRenderState(context, metrics.renderWidth(), scoreboard, objective);
                context.pose().popMatrix();
                return;
            }
        }
        int panelColor = 0xA0202020;
        context.fill(20, 0, width - 20, height, panelColor);
        String[] rows = {
                playerPreviewName(),
                "Alex",
                "Builder42",
                "Spectator",
                "NetherRunner"
        };
        int y = 8;
        for (int i = 0; i < rows.length; i++) {
            context.fill(24, y - 2, width - 24, y + 9, (i & 1) == 0 ? 0x402F2F2F : 0x30202020);
            context.text(owner.getFont(), rows[i], 30, y, 0xFFFFFFFF);
            context.text(owner.getFont(), "||||", width - 48, y, 0xFF7CFF7C);
            y += 12;
        }
    }

    private void drawActualScoreboardPreview(GuiGraphicsExtractor context, int width, int height) {
        if (Minecraft.getInstance() != null && Minecraft.getInstance().gui != null) {
            Objective objective = effectiveSidebarObjective();
            if (objective != null) {
                VanillaSidebarMetrics metrics = currentSidebarMetrics();
                context.pose().pushMatrix();
                context.pose().translate(-metrics.left(), -metrics.top());
                ((InGameHudAccessor) Minecraft.getInstance().gui.hud).m0dev$renderScoreboardSidebar(context, objective);
                context.pose().popMatrix();
                return;
            }
        }
        context.fill(0, 0, width, height, 0x70101010);
    }

    private void drawActualScreenTitlePreview(GuiGraphicsExtractor context, int width) {
        String title = "Title";
        String subtitle = "Subtitle text";
        int titleWidth = owner.getFont().width(title);
        context.pose().pushMatrix();
        context.pose().translate(Math.max(0, (width - titleWidth * 2) / 2), 6);
        context.pose().scale(2.0f, 2.0f);
        context.text(owner.getFont(), title, 0, 0, 0xFFFFFFFF);
        context.pose().popMatrix();
        int subtitleWidth = owner.getFont().width(subtitle);
        context.text(owner.getFont(), subtitle, Math.max(0, (width - subtitleWidth) / 2), 44, 0xFFE0E0E0);
    }

    private void drawActualStatusEffectPreview(GuiGraphicsExtractor context, int width) {
        ItemStack[] icons = {
                new ItemStack(Items.POTION),
                new ItemStack(Items.GOLDEN_APPLE),
                new ItemStack(Items.FEATHER),
                new ItemStack(Items.TURTLE_HELMET)
        };
        for (int i = 0; i < icons.length; i++) {
            int row = i / 2;
            int col = i % 2;
            int x = width - 25 - col * 25;
            int y = 1 + row * 25;
            context.blitSprite(RenderPipelines.GUI_TEXTURED,
                    i == 0 ? HUD_EFFECT_BACKGROUND_AMBIENT_TEXTURE : HUD_EFFECT_BACKGROUND_TEXTURE,
                    x, y, 24, 24);
            context.item(icons[i], x + 4, y + 4);
        }
    }

    private void drawActualSubtitlesPreview(GuiGraphicsExtractor context, int width, int height) {
        String[] lines = {"< Footsteps", "> Zombie groans"};
        for (int i = 0; i < lines.length; i++) {
            int yy = height - 20 - i * 10;
            int lineWidth = owner.getFont().width(lines[i]);
            int x = Math.max(0, width - lineWidth - 8);
            context.fill(x - 2, yy - 1, width, yy + 9, 0x80000000);
            context.text(owner.getFont(), lines[i], x, yy, 0xFFFFFFFF);
        }
    }

    private void drawActualToastPreview(GuiGraphicsExtractor context) {
        context.blitSprite(RenderPipelines.GUI_TEXTURED, TOAST_SYSTEM_TEXTURE, 160, 32, 0, 0, 0, 0, 160, 32);
        context.item(new ItemStack(Items.DIAMOND), 8, 8);
        context.text(owner.getFont(), "Advancement Made!", 30, 7, 0xFFFFFF00);
        context.text(owner.getFont(), "Shiny Preview", 30, 18, 0xFFFFFFFF);
    }

    private void drawActualTooltipPreview(GuiGraphicsExtractor context, int width, int height) {
        context.fill(0, 0, width, height, 0xF0100010);
        context.fill(0, 0, width, 1, 0x50A0A0FF);
        context.fill(0, height - 1, width, height, 0x505050AA);
        context.fill(0, 0, 1, height, 0x50A0A0FF);
        context.fill(width - 1, 0, width, height, 0x505050AA);
        context.text(owner.getFont(), "Diamond Sword", 4, 4, 0xFF55FFFF);
        context.text(owner.getFont(), "+7 Attack Damage", 4, 16, 0xFFAAAAFF);
    }

    private void drawVanillaPreviewOverlay(GuiGraphicsExtractor context,
                                           HudTweaksSettings.ElementType type,
                                           HudTweaksSettings.ElementConfig config,
                                           int x1,
                                           int y1,
                                           int x2,
                                           int y2) {
        float opacity = Math.clamp(config.opacity, 0.0f, 1.0f);
        if (opacity < 0.99f) {
            int alpha = Math.clamp(Math.round((1.0f - opacity) * 180.0f), 0, 220);
            context.fill(x1, y1, x2, y2, alpha << 24);
        }
        if (!config.display) {
            context.fill(x1, y1, x2, y2, 0x88000000);
            String hidden = owner.proxies.vanillaPreviewLabel(type) + " [Hidden]";
            context.text(owner.getFont(), hidden, x1 + 4, y1 + 4, 0xFFFFA0A0);
        }
    }

    private ItemStack previewHotbarStack(Player player, int slot) {
        if (player != null && slot >= 0 && slot < 9) {
            return player.getInventory().getItem(slot);
        }
        return switch (slot) {
            case 0 -> new ItemStack(Items.DIAMOND_SWORD);
            case 1 -> new ItemStack(Items.BOW);
            case 2 -> new ItemStack(Items.COOKED_BEEF, 16);
            case 3 -> new ItemStack(Items.COBBLESTONE, 64);
            case 4 -> new ItemStack(Items.TORCH, 32);
            case 5 -> new ItemStack(Items.WATER_BUCKET);
            case 6 -> new ItemStack(Items.GOLDEN_APPLE, 3);
            case 7 -> new ItemStack(Items.ENDER_PEARL, 8);
            case 8 -> new ItemStack(Items.CLOCK);
            default -> ItemStack.EMPTY;
        };
    }

    private String playerPreviewName() {
        if (Minecraft.getInstance() != null && Minecraft.getInstance().player != null) {
            return Minecraft.getInstance().player.getName().getString();
        }
        return "Player";
    }

    VanillaPlayerListMetrics currentPlayerListMetrics() {
        return currentPlayerListMetrics(1.0f);
    }

    VanillaPlayerListMetrics currentPlayerListMetrics(float scale) {
        float clampedScale = Math.clamp(scale, HudTweaksSettings.MIN_SCALE, HudTweaksSettings.MAX_SCALE);
        int renderWidth = Math.max(1, Math.round(owner.width / clampedScale));
        int top = 9;
        if (Minecraft.getInstance() == null || Minecraft.getInstance().gui == null || Minecraft.getInstance().player == null || Minecraft.getInstance().player.connection == null) {
            int fallbackWidth = 240;
            return new VanillaPlayerListMetrics(
                    Math.round(((renderWidth - fallbackWidth) / 2.0f) * clampedScale),
                    Math.round(top * clampedScale),
                    Math.round(fallbackWidth * clampedScale),
                    Math.round(140 * clampedScale),
                    renderWidth
            );
        }

        var playerListHud = Minecraft.getInstance().gui.hud.getTabList();
        List<PlayerInfo> entries = Minecraft.getInstance().player.connection.getListedOnlinePlayers().stream().limit(80).toList();
        int nameWidth = 0;
        int scoreWidth = 0;
        Scoreboard scoreboard = Minecraft.getInstance().level == null ? null : Minecraft.getInstance().level.getScoreboard();
        Objective objective = scoreboard == null ? null : scoreboard.getDisplayObjective(DisplaySlot.LIST);
        boolean scoreHearts = objective != null && objective.getRenderType() == net.minecraft.world.scores.criteria.ObjectiveCriteria.RenderType.HEARTS;
        int colonWidth = owner.getFont().width(":");

        for (PlayerInfo entry : entries) {
            nameWidth = Math.max(nameWidth, owner.getFont().width(playerListHud.getNameForDisplay(entry)));
            if (objective != null && scoreboard != null && !scoreHearts) {
                ReadOnlyScoreInfo score = scoreboard.getPlayerScoreInfo(ScoreHolder.fromGameProfile(entry.getProfile()), objective);
                if (score != null) {
                    scoreWidth = Math.max(scoreWidth, colonWidth + owner.getFont().width(score.formatValue(objective.numberFormatOrDefault(net.minecraft.network.chat.numbers.StyledFormat.PLAYER_LIST_DEFAULT))));
                }
            }
        }

        int size = entries.size();
        int rows = size;
        int columns = 1;
        while (rows > 20) {
            columns++;
            rows = (size + columns - 1) / columns;
        }

        boolean showSkins = true;
        int scoreAreaWidth = objective == null ? 0 : (scoreHearts ? 90 : scoreWidth);
        int columnWidth = columns == 0 ? 0 : Math.min(columns * ((showSkins ? 9 : 0) + nameWidth + scoreAreaWidth + 13), renderWidth - 50) / Math.max(1, columns);
        int tableWidth = columnWidth * Math.max(1, columns) + Math.max(0, columns - 1) * 5;
        int fullWidth = tableWidth;

        Component header = ((PlayerListHudAccessor) playerListHud).m0dev$getHeader();
        Component footer = ((PlayerListHudAccessor) playerListHud).m0dev$getFooter();
        int currentY = 10;
        if (header != null) {
            List<?> wrappedHeader = owner.getFont().split(header, renderWidth - 50);
            for (Object line : wrappedHeader) {
                fullWidth = Math.max(fullWidth, owner.getFont().width((net.minecraft.util.FormattedCharSequence) line));
            }
            currentY += wrappedHeader.size() * 9 + 1;
        }
        currentY += rows * 9;
        if (footer != null) {
            currentY += 1;
            List<?> wrappedFooter = owner.getFont().split(footer, renderWidth - 50);
            for (Object line : wrappedFooter) {
                fullWidth = Math.max(fullWidth, owner.getFont().width((net.minecraft.util.FormattedCharSequence) line));
            }
            currentY += wrappedFooter.size() * 9;
        }

        int left = renderWidth / 2 - fullWidth / 2 - 1;
        int height = Math.max(20, currentY - top);
        int width = Math.max(20, fullWidth + 2);
        return new VanillaPlayerListMetrics(
                Math.round(left * clampedScale),
                Math.round(top * clampedScale),
                Math.round(width * clampedScale),
                Math.round(height * clampedScale),
                renderWidth
        );
    }

    VanillaSidebarMetrics currentSidebarMetrics() {
        return currentSidebarMetrics(1.0f);
    }

    VanillaSidebarMetrics currentSidebarMetrics(float scale) {
        float clampedScale = Math.clamp(scale, HudTweaksSettings.MIN_SCALE, HudTweaksSettings.MAX_SCALE);
        Objective objective = effectiveSidebarObjective();
        if (objective == null) {
            int fallbackWidth = 144;
            int fallbackHeight = 100;
            int logicalHeight = Math.max(1, Math.round(owner.height / clampedScale));
            int logicalTop = Math.max(0, logicalHeight / 2 - (fallbackHeight * 2 / 3));
            int logicalLeft = Math.max(0, Math.round(owner.width / clampedScale) - fallbackWidth - 5);
            return new VanillaSidebarMetrics(
                    Math.round(logicalLeft * clampedScale),
                    Math.round(logicalTop * clampedScale),
                    Math.round(fallbackWidth * clampedScale),
                    Math.round(fallbackHeight * clampedScale)
            );
        }

        Scoreboard scoreboard = objective.getScoreboard();
        int width = owner.getFont().width(objective.getDisplayName());
        int colonWidth = owner.getFont().width(":");
        List<VanillaSidebarEntryMetrics> entries = scoreboard.listPlayerScores(objective).stream()
                .filter(entry -> !entry.isHidden())
                .sorted(Comparator.comparingInt(PlayerScoreEntry::value).reversed().thenComparing(PlayerScoreEntry::owner))
                .limit(15)
                .map(entry -> measureSidebarEntry(scoreboard, objective, entry))
                .toList();
        for (VanillaSidebarEntryMetrics entry : entries) {
            width = Math.max(width, owner.getFont().width(entry.name()) + (entry.scoreWidth() > 0 ? colonWidth + entry.scoreWidth() : 0));
        }

        int listHeight = entries.size() * 9;
        int logicalHeight = Math.max(1, Math.round(owner.height / clampedScale));
        int logicalWidth = Math.max(1, Math.round(owner.width / clampedScale));
        int bottom = logicalHeight / 2 + listHeight / 3;
        int top = bottom - listHeight - 10;
        int scaledWidth = Math.round((width + 4) * clampedScale);
        int scaledHeight = Math.round((listHeight + 10) * clampedScale);
        int scaledRight = Math.round((logicalWidth - 1) * clampedScale);
        int scaledBottom = Math.round(bottom * clampedScale);
        return new VanillaSidebarMetrics(
                scaledRight - scaledWidth,
                scaledBottom - scaledHeight,
                scaledWidth,
                scaledHeight
        );
    }

    private VanillaSidebarEntryMetrics measureSidebarEntry(Scoreboard scoreboard,
                                                           Objective objective,
                                                           PlayerScoreEntry entry) {
        PlayerTeam team = scoreboard.getPlayersTeam(entry.owner());
        Component decoratedName = PlayerTeam.formatNameForTeam(team, entry.ownerName());
        Component scoreText = entry.formatValue(objective.numberFormatOrDefault(StyledFormat.SIDEBAR_DEFAULT));
        return new VanillaSidebarEntryMetrics(decoratedName, owner.getFont().width(scoreText));
    }

    private Objective effectiveSidebarObjective() {
        Scoreboard scoreboard = Minecraft.getInstance() == null || Minecraft.getInstance().level == null ? null : Minecraft.getInstance().level.getScoreboard();
        Objective live = scoreboard == null ? null : scoreboard.getDisplayObjective(DisplaySlot.SIDEBAR);
        if (live != null) {
            return live;
        }
        return previewSidebarObjective();
    }

    private Objective previewSidebarObjective() {
        Scoreboard scoreboard = new Scoreboard();
        Objective objective = scoreboard.addObjective(
                "m0dev_preview_sidebar",
                ObjectiveCriteria.DUMMY,
                Component.literal("Objectives"),
                ObjectiveCriteria.RenderType.INTEGER,
                false,
                StyledFormat.SIDEBAR_DEFAULT
        );
        addPreviewSidebarScore(scoreboard, objective, "Kills", 12);
        addPreviewSidebarScore(scoreboard, objective, "Beds", 3);
        addPreviewSidebarScore(scoreboard, objective, "Ping", 42);
        addPreviewSidebarScore(scoreboard, objective, "Coins", 256);
        return objective;
    }

    private void addPreviewSidebarScore(Scoreboard scoreboard, Objective objective, String name, int value) {
        scoreboard.getOrCreatePlayerScore(ScoreHolder.forNameOnly(name), objective).set(value);
    }

    private void drawSelectedOutline(GuiGraphicsExtractor context, int x1, int y1, int x2, int y2, boolean isSelected) {
        if (!isSelected) {
            return;
        }
        context.fill(x1, y1, x2, y1 + 1, 0xFFFFFF00);
        context.fill(x1, y2 - 1, x2, y2, 0xFFFFFF00);
        context.fill(x1, y1, x1 + 1, y2, 0xFFFFFF00);
        context.fill(x2 - 1, y1, x2, y2, 0xFFFFFF00);
        int handleSize = 6;
        int hx = x2 - handleSize;
        int hy = y2 - handleSize;
        int handleColor = owner.resizing ? 0xFFFFC36B : 0xFFC0C0C0;
        context.fill(hx, hy, x2, y2, handleColor);
    }

    private static int canvasBackgroundColor(MacroHudDataHandler.HudElement element) {
        if (element == null) {
            return 0x00000000;
        }
        int alpha = Math.clamp(element.backgroundAlpha, 0, 255);
        int color = (alpha << 24) | (element.backgroundColor & 0x00FFFFFF);
        if (element.backgroundOpaque) {
            return 0xFF000000 | (color & 0x00FFFFFF);
        }
        return color;
    }

    private static void drawCanvasElementBorder(GuiGraphicsExtractor context, MacroHudDataHandler.HudElement element,
                                                int x1, int y1, int x2, int y2) {
        MacroHudDataHandler.BorderMode mode = element == null || element.borderMode == null
                ? MacroHudDataHandler.BorderMode.FULL
                : element.borderMode;
        int color = element == null ? 0xFFFFFFFF : element.borderColor;
        if (mode == MacroHudDataHandler.BorderMode.FULL || mode == MacroHudDataHandler.BorderMode.TOP) {
            context.fill(x1, y1, x2, y1 + 1, color);
        }
        if (mode == MacroHudDataHandler.BorderMode.FULL || mode == MacroHudDataHandler.BorderMode.BOTTOM) {
            context.fill(x1, y2 - 1, x2, y2, color);
        }
        if (mode == MacroHudDataHandler.BorderMode.FULL || mode == MacroHudDataHandler.BorderMode.LEFT) {
            context.fill(x1, y1, x1 + 1, y2, color);
        }
        if (mode == MacroHudDataHandler.BorderMode.FULL || mode == MacroHudDataHandler.BorderMode.RIGHT) {
            context.fill(x2 - 1, y1, x2, y2, color);
        }
    }
}
