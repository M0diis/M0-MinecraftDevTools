package me.m0dii.modules.macros.hud;

import com.mojang.blaze3d.platform.InputConstants;
import me.m0dii.modules.macros.CommandMacros;
import me.m0dii.modules.macros.MacroDataHandler;
import me.m0dii.modules.macros.MacroPlaceholders;
import me.m0dii.modules.scripting.HudButtonScriptExecutor;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.ContainerScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.jetbrains.annotations.NotNull;

import java.util.*;
import java.util.regex.Pattern;
import static me.m0dii.utils.ColorUtils.blendColor;
import static me.m0dii.utils.ColorUtils.mapLegacyColor;
import static me.m0dii.utils.NumberText.parseFirstDouble;
import static me.m0dii.utils.NumberText.formatValue;
import static me.m0dii.modules.macros.hud.HudShapeInfo.roundedInset;

public final class MacroHudRuntime {

    private static final Pattern HEX_COLOR = Pattern.compile("#[0-9a-fA-F]{6}");

    private MacroHudRuntime() {
    }

    public static void extractRenderState(@NotNull GuiGraphicsExtractor context, boolean interactiveMode) {
        // The HUD canvas is laid out in whole-window coordinates, exactly as the Canvas editor shows it. The HUD may
        // be drawn with an offset (the client layout's game view), so undo whatever translation the pose carries.
        float offsetX = context.pose().m20();
        float offsetY = context.pose().m21();
        me.m0dii.layout.ClientViewport.Rect view = me.m0dii.layout.ClientViewport.hudView();
        if (view == null && offsetX == 0f && offsetY == 0f) {
            drawElements(context, interactiveMode);
            return;
        }
        context.pose().pushMatrix();
        context.pose().translate(-offsetX, -offsetY);
        me.m0dii.layout.ClientViewport.setHudView(null);
        try {
            drawElements(context, interactiveMode);
        } finally {
            me.m0dii.layout.ClientViewport.setHudView(view);
            context.pose().popMatrix();
        }
    }

    private static void drawElements(@NotNull GuiGraphicsExtractor context, boolean interactiveMode) {
        MacroHudDataHandler.HudConfig cfg = MacroHudDataHandler.getConfigCopy();
        if (!cfg.enabled) {
            return;
        }

        Minecraft client = Minecraft.getInstance();
        int screenW = client.getWindow().getGuiScaledWidth();
        int screenH = client.getWindow().getGuiScaledHeight();
        List<MacroHudDataHandler.HudElement> layeredElements = HudElementUtils.sortedByLayer(cfg.elements);
        indexElements(layeredElements);
        String hoveredButtonId = interactiveMode ? resolveHoveredButtonId(layeredElements, client, screenW, screenH) : null;

        for (MacroHudDataHandler.HudElement element : layeredElements) {
            if (!element.visible) {
                continue;
            }

            if (!isShown(element, client.gui.screen())) {
                continue;
            }

            int x = resolveX(element, screenW);
            int y = resolveY(element, screenH);

            // Margin: draw the whole element inside a box that is smaller on every side.
            int fullW = element.width;
            int fullH = element.height;
            int margin = Math.min(element.margin, Math.max(0, Math.min(fullW, fullH) / 2 - 2));
            if (margin > 0) {
                x += margin;
                y += margin;
                element.width = fullW - margin * 2;
                element.height = fullH - margin * 2;
            }

            Animation anim = animate(element, x, y, screenW, screenH);
            boolean transformed = anim != null && (anim.dx != 0 || anim.dy != 0 || anim.scale != 1f);
            if (anim != null && anim.hidden) {
                element.width = fullW;
                element.height = fullH;
                continue;
            }
            if (transformed) {
                context.pose().pushMatrix();
                context.pose().translate(anim.dx, anim.dy);
                if (anim.scale != 1f) {
                    float cx = x + element.width / 2f;
                    float cy = y + element.height / 2f;
                    context.pose().translate(cx, cy);
                    context.pose().scale(anim.scale, anim.scale);
                    context.pose().translate(-cx, -cy);
                }
            }
            textOptions = element;
            float previousDim = me.m0dii.modules.hudcanvas.HudDim.begin(element.opacity, element.undimMask);
            try {
                renderElement(context, element, x, y, interactiveMode, hoveredButtonId);
            } finally {
                me.m0dii.modules.hudcanvas.HudDim.end(previousDim);
                textOptions = null;
                if (transformed) {
                    context.pose().popMatrix();
                }
                element.width = fullW;
                element.height = fullH;
            }
        }
    }

    private static void renderElement(GuiGraphicsExtractor context, MacroHudDataHandler.HudElement element, int x, int y,
                                      boolean interactiveMode, String hoveredButtonId) {
        switch (element.type) {
            case TEXT -> renderTextElement(context, element, x, y);
            case BUTTON -> renderButtonElement(context, element, x, y, interactiveMode, element.id.equals(hoveredButtonId));
            case MACRO_KEYBINDS -> renderMacroKeybindElement(context, element, x, y);
            case ICON -> renderIconElement(context, element, x, y);
            case BAR -> renderBarElement(context, element, x, y);
            case VALUE -> renderValueElement(context, element, x, y);
            case LIST -> renderListElement(context, element, x, y);
            case INVENTORY -> renderInventoryElement(context, element, x, y);
            case SHAPE -> renderShapeElement(context, element, x, y);
            case STATE_BADGE -> renderStateBadgeElement(context, element, x, y);
            case REDSTONE_TIMELINE -> renderRedstoneTimelineElement(context, element, x, y);
            case STATUS -> renderStatusElement(context, element, x, y);
            case RADIAL_GAUGE -> renderGaugeElement(context, element, x, y);
            case SPARKLINE -> renderSparklineElement(context, element, x, y);
            case CROSSHAIR -> renderCrosshairElement(context, element, x, y);
            case COMPASS -> renderCompassElement(context, element, x, y);
            case GROUP_BOX -> renderGroupBoxElement(context, element, x, y);
            case IMAGE -> HudWidgets.image(context, Minecraft.getInstance().font, element, x, y, element.width,
                    element.height, false);
        }
    }

    // ---- Groups, conditions and animation -----------------------------------------------------------------------

    private static Map<String, MacroHudDataHandler.HudElement> elementIndex = Map.of();
    private static MacroHudDataHandler.HudElement textOptions;
    private static final Map<String, long[]> ANIMATION_STATE = new HashMap<>();

    private static void indexElements(List<MacroHudDataHandler.HudElement> elements) {
        Map<String, MacroHudDataHandler.HudElement> index = new HashMap<>();
        for (MacroHudDataHandler.HudElement e : elements) {
            index.put(e.id, e);
        }
        elementIndex = index;
    }

    private static MacroHudDataHandler.HudElement parentOf(MacroHudDataHandler.HudElement element) {
        if (element.parentId == null || element.parentId.isEmpty()) {
            return null;
        }
        MacroHudDataHandler.HudElement parent = elementIndex.get(element.parentId);
        return parent == element ? null : parent;
    }

    /** Whether the element and every group it sits in is visible right now. */
    private static boolean isShown(MacroHudDataHandler.HudElement element, Screen screen) {
        MacroHudDataHandler.HudElement current = element;
        for (int depth = 0; current != null && depth < 6; depth++) {
            if (!current.visible || !matchesVisibility(current, screen)
                    || !HudConditions.holds(current.visibilityCondition)) {
                return false;
            }
            current = parentOf(current);
        }
        return true;
    }

    private static final class Animation {
        boolean hidden;
        float dx;
        float dy;
        float scale = 1f;
    }

    private static Animation animate(MacroHudDataHandler.HudElement e, int x, int y, int screenW, int screenH) {
        MacroHudDataHandler.AnimType type = e.animType == null ? MacroHudDataHandler.AnimType.NONE : e.animType;
        if (type == MacroHudDataHandler.AnimType.NONE) {
            ANIMATION_STATE.remove(e.id);
            return null;
        }
        long now = System.currentTimeMillis();
        long period = Math.max(100, e.animPeriodMs);
        long[] state = ANIMATION_STATE.computeIfAbsent(e.id, k -> new long[]{0, now, 0});
        boolean justShown = now - state[0] > 250;
        state[0] = now;
        MacroHudDataHandler.AnimTrigger trigger = e.animTrigger == null
                ? MacroHudDataHandler.AnimTrigger.ALWAYS : e.animTrigger;
        boolean slide = type.name().startsWith("SLIDE_");
        long elapsed;
        switch (trigger) {
            case ON_SHOW -> {
                if (justShown) {
                    state[1] = now;
                }
                elapsed = now - state[1];
                if (elapsed > period) {
                    return null;
                }
            }
            case WHEN -> {
                boolean on = HudConditions.holds(e.animCondition);
                if (on && state[2] == 0) {
                    state[1] = now;
                }
                state[2] = on ? 1 : 0;
                if (!on) {
                    return null;
                }
                elapsed = slide ? now - state[1] : now;
            }
            default -> elapsed = slide ? now % period : now;
        }
        double phase = (elapsed % period) / (double) period;
        Animation a = new Animation();
        switch (type) {
            case BLINK -> a.hidden = phase >= 0.5;
            case PULSE -> a.scale = 1f + e.animAmount / 100f * (float) (0.5 - 0.5 * Math.cos(phase * Math.PI * 2));
            case BOUNCE -> a.dy = (float) (-Math.abs(Math.sin(phase * Math.PI)) * e.animAmount);
            case SHAKE -> a.dx = (float) (Math.sin(phase * Math.PI * 8) * e.animAmount / 2.0);
            default -> {
                double t = Math.min(1.0, elapsed / (double) period);
                float remaining = (float) ((1.0 - t) * (1.0 - t) * (1.0 - t));
                switch (type) {
                    case SLIDE_LEFT -> a.dx = -remaining * (x + e.width);
                    case SLIDE_RIGHT -> a.dx = remaining * (screenW - x);
                    case SLIDE_UP -> a.dy = -remaining * (y + e.height);
                    default -> a.dy = remaining * (screenH - y);
                }
            }
        }
        return a;
    }

    public static boolean handleClick(double mouseX, double mouseY, int button) {
        if (button != InputConstants.MOUSE_BUTTON_LEFT) {
            return false;
        }

        Minecraft client = Minecraft.getInstance();
        if (client.player == null || client.gui.screen() == null) {
            return false;
        }

        MacroHudDataHandler.HudConfig cfg = MacroHudDataHandler.getConfigCopy();
        if (!cfg.enabled) {
            return false;
        }

        int screenW = client.getWindow().getGuiScaledWidth();
        int screenH = client.getWindow().getGuiScaledHeight();

        List<MacroHudDataHandler.HudElement> layeredElements = HudElementUtils.sortedByLayer(cfg.elements);
        indexElements(layeredElements);
        for (int i = layeredElements.size() - 1; i >= 0; i--) {
            MacroHudDataHandler.HudElement element = layeredElements.get(i);
            if (!element.visible || element.type != MacroHudDataHandler.ElementType.BUTTON) {
                continue;
            }
            if (!isShown(element, client.gui.screen())) {
                continue;
            }
            int x = resolveX(element, screenW);
            int y = resolveY(element, screenH);
            if (!contains(x, y, element, mouseX, mouseY)) {
                continue;
            }

            String actionName = (element.label == null || element.label.isBlank()) ? "HUD Action" : element.label;
            if (element.buttonAction != null && !element.buttonAction.isBlank()) {
                switch (element.buttonExecutionMode) {
                    case COMMAND -> CommandMacros.runInlineAction(actionName, element.buttonAction);
                    case GROOVY_SCRIPT, KOTLIN_SCRIPT, JAVASCRIPT_SCRIPT ->
                            HudButtonScriptExecutor.runScript(actionName, element.buttonAction, element.buttonExecutionMode, element.runScriptsAsync);
                }
                return true;
            }

            if (element.macroId == null || element.macroId.isBlank()) {
                client.player.sendOverlayMessage(Component.literal("HUD button '" + actionName + "' has no macro id or action."));
                return true;
            }

            boolean ok = CommandMacros.runMacroById(element.macroId);
            if (!ok) {
                client.player.sendOverlayMessage(Component.literal("Unknown macro id: " + element.macroId).withStyle(ChatFormatting.RED));
            }
            return true;
        }

        return false;
    }

    public static boolean isInteractiveContext() {
        Minecraft client = Minecraft.getInstance();
        return client.gui.screen() instanceof ChatScreen;
    }

    private static boolean matchesVisibility(MacroHudDataHandler.HudElement element, Screen screen) {
        MacroHudDataHandler.VisibilityMode mode = element.visibilityMode;
        return switch (mode == null ? MacroHudDataHandler.VisibilityMode.ALWAYS : mode) {
            case ALWAYS -> true;
            case CHAT -> screen instanceof ChatScreen;
            case INVENTORY -> screen instanceof InventoryScreen;
            case CONTAINER -> screen instanceof AbstractContainerScreen<?> handled && !(handled instanceof InventoryScreen);
            case CHEST -> screen instanceof ContainerScreen;
            case SCREEN -> matchesScreenTypeFilter(screen, element.visibilityScreenType, element.visibilityScreenMatch);
        };
    }

    private static boolean matchesScreenTypeFilter(Screen screen, String filter,
                                                   MacroHudDataHandler.ScreenMatch match) {
        if (screen == null) {
            return false;
        }
        String needle = filter == null ? "" : filter.trim().toLowerCase(Locale.ROOT);
        if (needle.isEmpty()) {
            return true;
        }
        String simple = screen.getClass().getSimpleName().toLowerCase(Locale.ROOT);
        String fqcn = screen.getClass().getName().toLowerCase(Locale.ROOT);
        MacroHudDataHandler.ScreenMatch mode = match == null ? MacroHudDataHandler.ScreenMatch.CONTAINS : match;
        return switch (mode) {
            case CONTAINS -> simple.contains(needle) || fqcn.contains(needle);
            case NOT_CONTAINS -> !(simple.contains(needle) || fqcn.contains(needle));
            case EQUALS -> simple.equals(needle) || fqcn.equals(needle);
            case NOT_EQUALS -> !(simple.equals(needle) || fqcn.equals(needle));
            case STARTS_WITH -> simple.startsWith(needle) || fqcn.startsWith(needle);
            case NOT_STARTS_WITH -> !(simple.startsWith(needle) || fqcn.startsWith(needle));
        };
    }

    private static String resolveHoveredButtonId(List<MacroHudDataHandler.HudElement> layeredElements,
                                                 Minecraft client,
                                                 int screenW,
                                                 int screenH) {
        int mx = (int) Math.round(client.mouseHandler.xpos() * (double) screenW / Math.max(1, client.getWindow().getScreenWidth()));
        int my = (int) Math.round(client.mouseHandler.ypos() * (double) screenH / Math.max(1, client.getWindow().getScreenHeight()));
        for (int i = layeredElements.size() - 1; i >= 0; i--) {
            MacroHudDataHandler.HudElement element = layeredElements.get(i);
            if (!element.visible || element.type != MacroHudDataHandler.ElementType.BUTTON) {
                continue;
            }
            if (!isShown(element, client.gui.screen())) {
                continue;
            }
            int x = resolveX(element, screenW);
            int y = resolveY(element, screenH);
            if (contains(x, y, element, mx, my)) {
                return element.id;
            }
        }
        return null;
    }

    private static void renderTextElement(GuiGraphicsExtractor context, MacroHudDataHandler.HudElement element, int x, int y) {
        List<String> lines = splitLines(expanded(element.text));
        drawFrame(context, element, x, y);

        int startY;
        float scale = Math.clamp(element.fontScale, 0.5f, 4.0f);
        int lineHeight = Math.max(6, Math.round(Math.max(6, element.lineHeight) * scale));
        int totalTextHeight = Math.max(8, lines.size() * lineHeight);
        startY = alignedStartY(y, element, totalTextHeight, element.drawBackground);

        for (int i = 0; i < lines.size(); i++) {
            String line = lines.get(i);
            int yy = startY + i * lineHeight;
            int xx = alignedStartX(x, element, line, element.drawBackground, scale);
            drawStyledTextLine(context, line, xx, yy, element.textColor, scale);
        }
    }

    private static void renderButtonElement(GuiGraphicsExtractor context,
                                            MacroHudDataHandler.HudElement element,
                                            int x,
                                            int y,
                                            boolean interactiveMode,
                                            boolean hovered) {
        int x1 = x;
        int y1 = y;
        int x2 = x + element.width;
        int y2 = y + element.height;
        List<String> lines = splitLines(expanded(element.label));

        if (isVanillaStyle(element)) {
            drawVanillaFrame(context, element.style, x1, y1, element.width, element.height, hovered);
        } else if (element.style == MacroHudDataHandler.ElementStyle.ROUNDED) {
            drawRoundedFrame(context, element, x1, y1,
                    interactiveMode ? brighten(element.backgroundColor, hovered ? 0x30303030 : 0x10101010) : element.backgroundColor,
                    hovered ? brighten(element.borderColor, 0x00181818) : element.borderColor);
        } else {
            if (element.drawBackground) {
                int bg = interactiveMode ? brighten(element.backgroundColor, hovered ? 0x30303030 : 0x10101010) : element.backgroundColor;
                bg = effectiveBackgroundColor(bg, element.backgroundOpaque, element.backgroundAlpha);
                context.fill(x1, y1, x2, y2, bg);
            }
            if (element.drawBorder) {
                int border = hovered ? brighten(element.borderColor, 0x00181818) : element.borderColor;
                drawBorder(context, x1, y1, element.width, element.height, border, element.borderMode);
            }
            if (hovered) {
                context.fill(x1 + 1, y1 + 1, x2 - 1, y1 + 2, 0x60FFFFFF);
                context.fill(x1 + 1, y2 - 2, x2 - 1, y2 - 1, 0x50000000);
            }
        }

        float scale = Math.clamp(element.fontScale, 0.5f, 4.0f);
        int lineHeight = Math.max(6, Math.round(Math.max(6, element.lineHeight) * scale));
        int totalTextHeight = Math.max(8, lines.size() * lineHeight);
        int baseY = alignedStartY(y, element, totalTextHeight, true);
        for (int i = 0; i < lines.size(); i++) {
            String line = lines.get(i);
            int textX = alignedStartX(x, element, line, true, scale);
            int textY = baseY + i * lineHeight;
            drawStyledTextLine(context, line, textX, textY, element.textColor, scale);
        }
    }

    private static void renderMacroKeybindElement(GuiGraphicsExtractor context, MacroHudDataHandler.HudElement element, int x, int y) {
        if (!me.m0dii.modules.macros.gui.MacroKeybindHudModule.INSTANCE.isEnabled()
                || !me.m0dii.utils.ModConfig.showMacroKeybindOverlay) {
            return;
        }
        List<String> lines = MacroKeybindLines.build(element, false);
        lines.replaceAll(line -> { String done = expanded(line); return done == null ? line : done; });
        renderLinesElement(context, element, x, y, lines);
    }

    private static void renderIconElement(GuiGraphicsExtractor context, MacroHudDataHandler.HudElement element, int x, int y) {
        drawFrame(context, element, x, y);

        if ("entity_model".equalsIgnoreCase(safe(element.iconKind))) {
            drawPlayerModelIcon(context, element, x, y);
            String label = safe(element.label);
            if (!label.isBlank()) {
                float scale = Math.max(0.5f, element.fontScale);
                int tx = alignedStartX(x, element, label, true, scale);
                int ty = y + Math.max(1, element.height - Math.max(9, Math.round(9 * scale)));
                drawStyledTextLine(context, label, tx, ty, element.textColor, scale);
            }
            return;
        }

        ItemStack stack = resolveIconStack(element);
        int ix = x + Math.max(0, (element.width - 16) / 2);
        int iy = y + Math.max(0, (element.height - 16) / 2);
        context.item(stack, ix, iy);

        if (element.iconShowCount && stack.getCount() > 1) {
            context.text(Minecraft.getInstance().font, Integer.toString(stack.getCount()), x + element.width - 8, y + element.height - 8, 0xFFFFFFFF);
        }

        if (element.iconShowDurability && stack.isDamageableItem()) {
            int max = stack.getMaxDamage();
            int remain = Math.max(0, max - stack.getDamageValue());
            float ratio = max <= 0 ? 0.0f : (remain / (float) max);
            int bw = Math.max(1, Math.round((element.width - 2) * ratio));
            context.fill(x + 1, y + element.height - 2, x + element.width - 1, y + element.height - 1, 0x66000000);
            context.fill(x + 1, y + element.height - 2, x + 1 + bw, y + element.height - 1, blendColor(0xFFFF4444, 0xFF44FF44, ratio));
        }

        if (element.iconShowCooldown) {
            float cd = resolveCooldownProgress(stack);
            if (cd > 0.0f) {
                int overlayH = Math.clamp((int) Math.ceil(16.0f * cd), 0, 16);
                context.fill(ix, iy + 16 - overlayH, ix + 16, iy + 16, 0x88000000);
            }
        }

        String label = safe(element.label);
        if (!label.isBlank()) {
            float scale = Math.max(0.5f, element.fontScale);
            int tx = alignedStartX(x, element, label, element.drawBackground, scale);
            int ty = y + Math.max(1, element.height - Math.max(9, Math.round(9 * scale)));
            drawStyledTextLine(context, label, tx, ty, element.textColor, scale);
        }
    }

    private static void renderBarElement(GuiGraphicsExtractor context, MacroHudDataHandler.HudElement element, int x, int y) {
        drawFrame(context, element, x, y);

        double min = element.minValue;
        double max = element.maxValue;
        if (!element.sourceTokenMax.isBlank()) {
            Double maxToken = resolveNumericToken(element.sourceTokenMax);
            if (maxToken != null) {
                max = maxToken;
            }
        }
        Double valueToken = resolveNumericToken(element.sourceToken);
        double value = valueToken == null ? min : valueToken;
        if (max <= min) {
            max = min + 1.0;
        }
        float progress = (float) Math.clamp((value - min) / (max - min), 0.0, 1.0);

        int innerX = x + 1;
        int innerY = y + 1;
        int innerW = Math.max(1, element.width - 2);
        int innerH = Math.max(1, element.height - 2);

        if (element.segmented) {
            int segments = Math.max(1, element.segments);
            int gap = 1;
            int segW = Math.max(1, (innerW - (segments - 1) * gap) / segments);
            float filled = progress * segments;
            for (int i = 0; i < segments; i++) {
                int sx = innerX + i * (segW + gap);
                float local = Math.clamp(filled - i, 0.0f, 1.0f);
                int fillW = Math.max(0, Math.round(segW * local));
                context.fill(sx, innerY, sx + segW, innerY + innerH, 0x33000000);
                if (fillW > 0) {
                    float t = segments == 1 ? progress : (i / (float) (segments - 1));
                    int c = HudWidgets.fillColor(element, t, progress);
                    context.fill(sx, innerY, sx + fillW, innerY + innerH, c);
                }
            }
        } else {
            int fillW = Math.max(0, Math.round(innerW * progress));
            context.fill(innerX, innerY, innerX + innerW, innerY + innerH, 0x33000000);
            for (int px = 0; px < fillW; px++) {
                float t = innerW == 1 ? progress : (px / (float) (innerW - 1));
                int c = HudWidgets.fillColor(element, t, progress);
                context.fill(innerX + px, innerY, innerX + px + 1, innerY + innerH, c);
            }
        }

        String txt = element.prefix + formatValue(value) + element.suffix;
        float scale = Math.max(0.5f, element.fontScale);
        int tx = alignedStartX(x, element, txt, true, scale);
        int ty = alignedStartY(y, element, Math.max(9, Math.round(9 * scale)), true);
        drawStyledTextLine(context, txt, tx, ty, element.textColor, scale);
    }

    private static void renderValueElement(GuiGraphicsExtractor context, MacroHudDataHandler.HudElement element, int x, int y) {
        drawFrame(context, element, x, y);

        Double valueToken = resolveNumericToken(element.sourceToken);
        double value = valueToken == null ? 0.0 : valueToken;
        int color = element.textColor;
        if (value <= element.critThreshold) {
            color = element.colorCrit;
        } else if (value <= element.warnThreshold) {
            color = element.colorWarn;
        }

        String prefix = preserve(element.prefix);
        if (prefix.isBlank()) {
            String label = safe(element.label);
            if (!label.isBlank() && !"Value".equalsIgnoreCase(label)) {
                prefix = label + ": ";
            }
        }
        String text = prefix + formatValue(value) + preserve(element.suffix);
        float scale = Math.max(0.5f, element.fontScale);
        int tx = alignedStartX(x, element, text, element.drawBackground, scale);
        int ty = alignedStartY(y, element, Math.max(9, Math.round(9 * scale)), element.drawBackground);
        drawStyledTextLine(context, text, tx, ty, color, scale);
    }

    private static void renderListElement(GuiGraphicsExtractor context, MacroHudDataHandler.HudElement element, int x, int y) {
        drawFrame(context, element, x, y);

        String src = MacroPlaceholders.expand(Minecraft.getInstance(), "{" + element.sourceToken + "}");
        if (src == null) {
            src = "";
        }
        List<String> lines = splitListSource(src);
        if (lines.isEmpty()) {
            lines = List.of("(none)");
        }

        int maxLines = Math.max(1, element.maxLines);
        int scroll = Math.max(0, element.listScroll);
        if (scroll >= lines.size()) {
            scroll = Math.max(0, lines.size() - 1);
        }
        int end = Math.min(lines.size(), scroll + maxLines);
        List<String> visible = lines.subList(scroll, end);
        renderLinesElement(context, element, x, y, visible);
    }

    private static void renderInventoryElement(GuiGraphicsExtractor context, MacroHudDataHandler.HudElement element, int x, int y) {
        drawFrame(context, element, x, y);

        Minecraft client = Minecraft.getInstance();
        if (client.player == null) {
            return;
        }
        MacroInventoryWidgetSupport.extractRenderState(
                context,
                client.font,
                element,
                client.player,
                x,
                y,
                element.width,
                element.height
        );
    }

    private static void renderShapeElement(GuiGraphicsExtractor context, MacroHudDataHandler.HudElement element, int x, int y) {
        HudShapes.render(context, element, x, y, Math.max(1, element.width), Math.max(1, element.height),
                effectiveBackgroundColor(element.backgroundColor, element.backgroundOpaque, element.backgroundAlpha),
                element.borderColor);
    }

    private static void renderGaugeElement(GuiGraphicsExtractor context, MacroHudDataHandler.HudElement element, int x, int y) {
        drawFrame(context, element, x, y);
        double min = element.minValue;
        double max = element.maxValue;
        if (!element.sourceTokenMax.isBlank()) {
            Double maxToken = resolveNumericToken(element.sourceTokenMax);
            if (maxToken != null) {
                max = maxToken;
            }
        }
        Double valueToken = resolveNumericToken(element.sourceToken);
        double value = valueToken == null ? min : valueToken;
        HudWidgets.radialGauge(context, Minecraft.getInstance().font, element, x, y, element.width, element.height,
                value, min, max, preserve(element.prefix) + formatValue(value) + preserve(element.suffix));
    }

    private static void renderSparklineElement(GuiGraphicsExtractor context, MacroHudDataHandler.HudElement element, int x, int y) {
        drawFrame(context, element, x, y);
        HudWidgets.sparkline(context, Minecraft.getInstance().font, element, x, y, element.width, element.height,
                resolveNumericToken(element.sourceToken), false);
    }

    private static void renderCompassElement(GuiGraphicsExtractor context, MacroHudDataHandler.HudElement element, int x, int y) {
        Minecraft client = Minecraft.getInstance();
        if (client.player == null) {
            return;
        }
        drawFrame(context, element, x, y);
        // Yaw 0 faces south; a heading of 0 is north.
        HudWidgets.compass(context, client.font, element, x, y, element.width, element.height, client.player.getYRot() + 180f);
    }

    private static void renderCrosshairElement(GuiGraphicsExtractor context, MacroHudDataHandler.HudElement element, int x, int y) {
        drawFrame(context, element, x, y);
        HudWidgets.crosshair(context, element, x, y, element.width, element.height, crosshairTarget(element));
    }

    private static HudWidgets.CrosshairTarget crosshairTarget(MacroHudDataHandler.HudElement element) {
        Minecraft client = Minecraft.getInstance();
        net.minecraft.world.phys.HitResult hit = client.hitResult;
        if (hit instanceof net.minecraft.world.phys.EntityHitResult entityHit) {
            Entity entity = entityHit.getEntity();
            if (entity instanceof net.minecraft.world.entity.player.Player) {
                return HudWidgets.CrosshairTarget.PLAYER;
            }
            return entity.getType().getCategory() == net.minecraft.world.entity.MobCategory.MONSTER
                    ? HudWidgets.CrosshairTarget.HOSTILE : HudWidgets.CrosshairTarget.ENTITY;
        }
        if (hit instanceof net.minecraft.world.phys.BlockHitResult) {
            String id = MacroPlaceholders.expand(client, "{look.block.id}");
            return HudWidgets.matchesBlockList(element, id)
                    ? HudWidgets.CrosshairTarget.MATCHED_BLOCK : HudWidgets.CrosshairTarget.BLOCK;
        }
        return HudWidgets.CrosshairTarget.NONE;
    }

    private static void renderGroupBoxElement(GuiGraphicsExtractor context, MacroHudDataHandler.HudElement element, int x, int y) {
        if (HudWidgets.groupUsesFrame(element)) {
            drawFrame(context, element, x, y);
        }
        HudWidgets.groupBox(context, Minecraft.getInstance().font, element, x, y, element.width, element.height,
                expanded(element.label));
    }

    private static void renderStateBadgeElement(GuiGraphicsExtractor context, MacroHudDataHandler.HudElement element, int x, int y) {
        String raw = MacroPlaceholders.expand(Minecraft.getInstance(), "{" + element.sourceToken + "}");
        boolean on = resolveStateBoolean(raw, element);
        int bg = effectiveBackgroundColor(on ? element.colorStart : element.colorEnd, element.backgroundOpaque, element.backgroundAlpha);

        if (isVanillaStyle(element)) {
            drawVanillaFrame(context, element.style, x, y, element.width, element.height, false);
            context.fill(x + 2, y + 2, x + element.width - 2, y + element.height - 2, bg);
        } else if (element.style == MacroHudDataHandler.ElementStyle.ROUNDED) {
            drawRoundedFrame(context, element, x, y, bg, element.borderColor);
        } else {
            context.fill(x, y, x + element.width, y + element.height, bg);
            if (element.drawBorder) {
                drawBorder(context, x, y, element.width, element.height, element.borderColor, element.borderMode);
            }
        }

        String label = safe(element.label).isBlank() ? "STATE" : element.label;
        String value = on ? safe(element.stateOnText) : safe(element.stateOffText);
        String text = element.stateShowValue ? (label + ": " + value) : label;
        float scale = Math.max(0.5f, element.fontScale);
        int tx = alignedStartX(x, element, text, true, scale);
        int ty = alignedStartY(y, element, Math.max(9, Math.round(9 * scale)), true);
        drawStyledTextLine(context, text, tx, ty, element.textColor, scale);
    }

    private static void renderStatusElement(GuiGraphicsExtractor context, MacroHudDataHandler.HudElement element, int x, int y) {
        if (!StatusHudWidget.hasContent(element, false)) {
            return;
        }
        drawFrame(context, element, x, y);
        StatusHudWidget.render(context, Minecraft.getInstance().font, x, y, element.width, element.height, element, false);
    }

    private static void renderRedstoneTimelineElement(GuiGraphicsExtractor context, MacroHudDataHandler.HudElement element, int x, int y) {
        drawFrame(context, element, x, y);
        me.m0dii.modules.redstonetimeline.RedstoneTimelineWidget.render(context, Minecraft.getInstance().font,
                x, y, element.width, element.height, safe(element.label).isBlank() ? "Redstone" : element.label,
                Math.max(1, element.maxLines), element.timelineWindowTicks, element.timelineShowLabels,
                element.colorStart, element.textColor, false);
    }

    private static void renderLinesElement(GuiGraphicsExtractor context, MacroHudDataHandler.HudElement element, int x, int y, List<String> lines) {
        drawFrame(context, element, x, y);

        float scale = Math.clamp(element.fontScale, 0.5f, 4.0f);
        int lineHeight = Math.max(6, Math.round(Math.max(6, element.lineHeight) * scale));
        int totalTextHeight = Math.max(8, lines.size() * lineHeight);
        int startY = alignedStartY(y, element, totalTextHeight, element.drawBackground);
        int maxBottom = y + element.height - Math.max(2, lineHeight);

        for (int i = 0; i < lines.size(); i++) {
            int yy = startY + i * lineHeight;
            if (yy > maxBottom) {
                break;
            }
            String line = lines.get(i);
            int xx = alignedStartX(x, element, line, element.drawBackground, scale);
            drawStyledTextLine(context, line, xx, yy, element.textColor, scale);
        }
    }

    private static boolean contains(int x, int y, MacroHudDataHandler.HudElement e, double mouseX, double mouseY) {
        return mouseX >= x && mouseX <= x + e.width && mouseY >= y && mouseY <= y + e.height;
    }

    private static void drawBorder(GuiGraphicsExtractor context, int x, int y, int width, int height, int color, MacroHudDataHandler.BorderMode mode) {
        int x2 = x + width;
        int y2 = y + height;
        MacroHudDataHandler.BorderMode resolved = mode == null ? MacroHudDataHandler.BorderMode.FULL : mode;
        if (resolved == MacroHudDataHandler.BorderMode.FULL || resolved == MacroHudDataHandler.BorderMode.TOP) {
            context.fill(x, y, x2, y + 1, color);
        }
        if (resolved == MacroHudDataHandler.BorderMode.FULL || resolved == MacroHudDataHandler.BorderMode.BOTTOM) {
            context.fill(x, y2 - 1, x2, y2, color);
        }
        if (resolved == MacroHudDataHandler.BorderMode.FULL || resolved == MacroHudDataHandler.BorderMode.LEFT) {
            context.fill(x, y, x + 1, y2, color);
        }
        if (resolved == MacroHudDataHandler.BorderMode.FULL || resolved == MacroHudDataHandler.BorderMode.RIGHT) {
            context.fill(x2 - 1, y, x2, y2, color);
        }
    }

    private static int brighten(int color, int add) {
        long c = (color & 0xFFFFFFFFL);
        long a = c & 0xFF000000L;
        long rgb = c & 0x00FFFFFFL;
        long out = Math.min(0x00FFFFFFL, rgb + (add & 0x00FFFFFFL));
        return (int) (a | out);
    }
    /** For the editor preview: draws a non-flat style frame and returns true, or returns false for FLAT. */
    public static boolean drawStyleFrame(GuiGraphicsExtractor context, MacroHudDataHandler.HudElement element,
                                         int x, int y, int w, int h, boolean hovered) {
        if (isVanillaStyle(element)) {
            drawVanillaFrame(context, element.style, x, y, w, h, hovered);
            return true;
        }
        if (element.style == MacroHudDataHandler.ElementStyle.ROUNDED) {
            drawRoundedFrame(context, element, x, y, element.backgroundColor, element.borderColor);
            return true;
        }
        return false;
    }

    private static boolean isVanillaStyle(MacroHudDataHandler.HudElement element) {
        MacroHudDataHandler.ElementStyle st = element.style;
        return st == MacroHudDataHandler.ElementStyle.VANILLA_PANEL || st == MacroHudDataHandler.ElementStyle.VANILLA_INSET
                || st == MacroHudDataHandler.ElementStyle.VANILLA_BUTTON || st == MacroHudDataHandler.ElementStyle.VANILLA_TOOLTIP;
    }

    /** Draws the element's box according to its style (background and border settings apply to FLAT and ROUNDED). */
    private static void drawFrame(GuiGraphicsExtractor context, MacroHudDataHandler.HudElement element, int x, int y) {
        if (isVanillaStyle(element)) {
            drawVanillaFrame(context, element.style, x, y, element.width, element.height, false);
            return;
        }
        if (element.style == MacroHudDataHandler.ElementStyle.ROUNDED) {
            drawRoundedFrame(context, element, x, y, element.backgroundColor, element.borderColor);
            return;
        }
        if (element.drawBackground) {
            context.fill(x, y, x + element.width, y + element.height,
                    effectiveBackgroundColor(element.backgroundColor, element.backgroundOpaque, element.backgroundAlpha));
        }
        if (element.drawBorder) {
            drawBorder(context, x, y, element.width, element.height, element.borderColor, element.borderMode);
        }
    }

    private static void drawRoundedFrame(GuiGraphicsExtractor context, MacroHudDataHandler.HudElement element,
                                         int x, int y, int fill, int border) {
        int bg = effectiveBackgroundColor(fill, element.backgroundOpaque, element.backgroundAlpha);
        int r = Math.clamp(element.cornerRadius, 0, Math.max(0, Math.min(element.width, element.height) / 2));
        drawRoundedShape(context, x, y, element.width, element.height, r, bg, border,
                element.drawBackground, element.drawBorder, 1);
    }

    /** Procedural look-alikes of the vanilla GUI: bevelled panel, sunken slot, button and tooltip. */
    private static void drawVanillaFrame(GuiGraphicsExtractor context, MacroHudDataHandler.ElementStyle style,
                                         int x, int y, int w, int h, boolean hovered) {
        int x2 = x + w;
        int y2 = y + h;
        switch (style) {
            case VANILLA_PANEL -> {
                context.fill(x, y, x2, y2, 0xFF000000);
                context.fill(x + 1, y + 1, x2 - 1, y2 - 1, 0xFFC6C6C6);
                context.fill(x + 1, y + 1, x2 - 2, y + 3, 0xFFFFFFFF);
                context.fill(x + 1, y + 1, x + 3, y2 - 2, 0xFFFFFFFF);
                context.fill(x + 2, y2 - 3, x2 - 1, y2 - 1, 0xFF555555);
                context.fill(x2 - 3, y + 2, x2 - 1, y2 - 1, 0xFF555555);
            }
            case VANILLA_INSET -> {
                context.fill(x, y, x2, y2, 0xFF8B8B8B);
                context.fill(x, y, x2 - 1, y + 1, 0xFF373737);
                context.fill(x, y, x + 1, y2 - 1, 0xFF373737);
                context.fill(x + 1, y2 - 1, x2, y2, 0xFFFFFFFF);
                context.fill(x2 - 1, y + 1, x2, y2, 0xFFFFFFFF);
            }
            case VANILLA_BUTTON -> {
                context.fill(x, y, x2, y2, hovered ? 0xFFFFFFFF : 0xFF000000);
                context.fill(x + 1, y + 1, x2 - 1, y2 - 1, hovered ? 0xFF8F8FB8 : 0xFF6C6C6C);
                context.fill(x + 1, y + 1, x2 - 1, y + 2, 0xFFB0B0B0);
                context.fill(x + 1, y + 1, x + 2, y2 - 1, 0xFFB0B0B0);
                context.fill(x + 1, y2 - 2, x2 - 1, y2 - 1, 0xFF3A3A3A);
                context.fill(x2 - 2, y + 1, x2 - 1, y2 - 1, 0xFF3A3A3A);
            }
            case VANILLA_TOOLTIP -> {
                context.fill(x + 1, y, x2 - 1, y2, 0xF0100010);
                context.fill(x, y + 1, x2, y2 - 1, 0xF0100010);
                // Vanilla draws a translucent purple gradient border over the dark background.
                int topEdge = 0x505000FF;
                int bottomEdge = 0x5028007F;
                context.fill(x + 1, y + 1, x2 - 1, y + 2, topEdge);
                context.fill(x + 1, y2 - 2, x2 - 1, y2 - 1, bottomEdge);
                int rows = Math.max(1, h - 4);
                for (int i = 0; i < rows; i++) {
                    int c = HudShapeInfo.lerp(topEdge, bottomEdge, i / (float) Math.max(1, rows - 1));
                    context.fill(x + 1, y + 2 + i, x + 2, y + 3 + i, c);
                    context.fill(x2 - 2, y + 2 + i, x2 - 1, y + 3 + i, c);
                }
            }
            default -> {
            }
        }
    }

    private static int effectiveBackgroundColor(int color, boolean forceOpaque, int alphaOverride) {
        int alpha = Math.clamp(alphaOverride, 0, 255);
        int withAlpha = (alpha << 24) | (color & 0x00FFFFFF);
        if (forceOpaque) {
            return 0xFF000000 | (withAlpha & 0x00FFFFFF);
        }
        Minecraft client = Minecraft.getInstance();
        if (client.gui.screen() instanceof AbstractContainerScreen<?> handled && !(handled instanceof InventoryScreen)) {
            // Reduce alpha and lift brightness so HUD remains readable above container dim overlays.
            int targetAlpha = Math.clamp(alpha, 0x66, 0xA0);
            int brightened = brighten(withAlpha, 0x14141414);
            return (targetAlpha << 24) | (brightened & 0x00FFFFFF);
        }
        return withAlpha;
    }

    private static ItemStack resolveIconStack(MacroHudDataHandler.HudElement element) {
        String kind = safe(element.iconKind).toLowerCase(Locale.ROOT);
        String rawId = safe(element.iconId);
        Identifier id = Identifier.tryParse(rawId);
        if (id == null) {
            return new ItemStack(Items.BARRIER);
        }

        try {
            if ("block".equals(kind)) {
                var block = BuiltInRegistries.BLOCK.getValue(id);
                return block == null ? new ItemStack(Items.BARRIER) : new ItemStack(block.asItem());
            }
            if ("entity".equals(kind)) {
                if (BuiltInRegistries.ITEM.containsKey(id)) {
                    var directItem = BuiltInRegistries.ITEM.getValue(id);
                    if (directItem != null && directItem != Items.AIR) {
                        return new ItemStack(directItem);
                    }
                }
                Identifier eggId = Identifier.tryParse(id.getNamespace() + ":" + id.getPath() + "_spawn_egg");
                if (eggId != null && BuiltInRegistries.ITEM.containsKey(eggId)) {
                    return new ItemStack(BuiltInRegistries.ITEM.getValue(eggId));
                }
                return new ItemStack(Items.BARRIER);
            }

            var item = BuiltInRegistries.ITEM.getValue(id);
            if (item == null || item == Items.AIR) {
                return new ItemStack(Items.BARRIER);
            }
            return new ItemStack(item);
        } catch (Exception ignored) {
            return new ItemStack(Items.BARRIER);
        }
    }

    private static void drawPlayerModelIcon(GuiGraphicsExtractor context, MacroHudDataHandler.HudElement element, int x, int y) {
        HudEntityModelRenderer.draw(context, Minecraft.getInstance(), element, x, y, element.width, element.height);
    }

    private static float resolveCooldownProgress(ItemStack stack) {
        Minecraft client = Minecraft.getInstance();
        if (client.player == null || stack == null || stack.isEmpty()) {
            return 0.0f;
        }
        try {
            return Math.clamp(client.player.getCooldowns().getCooldownPercent(stack, 0.0f), 0.0f, 1.0f);
        } catch (Exception ignored) {
            return 0.0f;
        }
    }

    private static Double resolveNumericToken(String token) {
        if (token == null || token.isBlank()) {
            return null;
        }
        String expanded = MacroPlaceholders.expand(Minecraft.getInstance(), "{" + token + "}");
        return parseFirstDouble(expanded);
    }
    private static List<String> splitListSource(String src) {
        if (src == null || src.isBlank()) {
            return new ArrayList<>();
        }
        String normalized = src.replace("\\n", "\n").replace("\r", "");
        List<String> out = new ArrayList<>();
        if (normalized.contains("\n")) {
            for (String line : normalized.split("\\n")) {
                String t = line == null ? "" : line.trim();
                if (!t.isEmpty()) {
                    out.add(t);
                }
            }
            return out;
        }
        for (String part : normalized.split(",")) {
            String t = part == null ? "" : part.trim();
            if (!t.isEmpty()) {
                out.add(t);
            }
        }
        return out;
    }

    private static boolean parseBoolean(String raw) {
        if (raw == null) {
            return false;
        }
        String t = raw.trim().toLowerCase(Locale.ROOT);
        return t.equals("true") || t.equals("1") || t.equals("yes") || t.equals("on") || t.equals("enabled");
    }

    private static boolean resolveStateBoolean(String raw, MacroHudDataHandler.HudElement element) {
        String t = raw == null ? "" : raw.trim().toLowerCase(Locale.ROOT);
        if (!t.isEmpty()) {
            for (String token : splitCsv(element.stateTrueValues)) {
                if (t.equals(token)) {
                    return true;
                }
            }
            for (String token : splitCsv(element.stateFalseValues)) {
                if (t.equals(token)) {
                    return false;
                }
            }
        }
        return parseBoolean(raw);
    }

    private static List<String> splitCsv(String raw) {
        if (raw == null || raw.isBlank()) {
            return List.of();
        }
        List<String> out = new ArrayList<>();
        for (String part : raw.split(",")) {
            String token = part == null ? "" : part.trim().toLowerCase(Locale.ROOT);
            if (!token.isEmpty()) {
                out.add(token);
            }
        }
        return out;
    }

    /**
     * Rounded rectangle (a circle when the radius is half the size) drawn one row at a time, so translucent colors
     * never overlap and the border follows the rounded outline.
     */
    public static void drawRoundedShape(GuiGraphicsExtractor context, int x, int y, int w, int h, int radius,
                                        int fillColor, int borderColor, boolean filled,
                                        boolean drawBorder, int thickness) {
        if (w <= 0 || h <= 0) {
            return;
        }
        int r = Math.clamp(radius, 0, Math.min(w, h) / 2);
        int t = drawBorder ? Math.clamp(thickness, 1, Math.max(1, Math.min(w, h) / 2)) : 0;
        int innerW = w - t * 2;
        int innerH = h - t * 2;
        int innerR = Math.max(0, r - t);
        for (int row = 0; row < h; row++) {
            int outerInset = roundedInset(row, h, r);
            int left = x + outerInset;
            int right = x + w - outerInset;
            int innerRow = row - t;
            boolean hasInner = innerW > 0 && innerH > 0 && innerRow >= 0 && innerRow < innerH;
            int innerLeft = left;
            int innerRight = left;
            if (hasInner) {
                int innerInset = roundedInset(innerRow, innerH, innerR);
                innerLeft = x + t + innerInset;
                innerRight = x + t + innerW - innerInset;
            }
            int yy = y + row;
            if (filled && hasInner && innerRight > innerLeft) {
                context.fill(innerLeft, yy, innerRight, yy + 1, fillColor);
            } else if (filled && !drawBorder && right > left) {
                context.fill(left, yy, right, yy + 1, fillColor);
            }
            if (drawBorder) {
                if (!hasInner || innerRight <= innerLeft) {
                    if (right > left) {
                        context.fill(left, yy, right, yy + 1, borderColor);
                    }
                } else {
                    context.fill(left, yy, innerLeft, yy + 1, borderColor);
                    context.fill(innerRight, yy, right, yy + 1, borderColor);
                }
            }
        }
    }

    private static String safe(String value) {
        return value == null ? "" : value;
    }

    private static String preserve(String value) {
        return value == null ? "" : value;
    }

    private static String expanded(String raw) {
        Minecraft client = Minecraft.getInstance();
        try {
            String out = MacroPlaceholders.expand(client, raw);
            return out == null ? "" : out;
        } catch (Exception ignored) {
            return raw == null ? "" : raw;
        }
    }

    private static String safeKeyName(int keyCode) {
        try {
            return InputConstants.Type.KEYBOARD.getOrCreate(keyCode).getDisplayName().getString();
        } catch (Exception ignored) {
            return "Key " + keyCode;
        }
    }

    private static List<String> splitLines(String raw) {
        if (raw == null || raw.isEmpty()) {
            return List.of("");
        }
        String normalized = raw.replace("\\n", "\n");
        String[] lines = normalized.split("\\n", -1);
        List<String> out = new ArrayList<>(lines.length);
        for (String line : lines) {
            out.add(line == null ? "" : line);
        }
        return out;
    }

    private static int alignedStartX(int x, MacroHudDataHandler.HudElement element, String line, boolean insideBox, float scale) {
        int pad = insideBox ? element.paddingX : 0;
        int textWidth = Math.max(1, Math.round(styledLineWidth(line) * scale));
        return switch (element.horizontalAlign) {
            case LEFT -> x + pad;
            case RIGHT -> x + Math.max(pad, element.width - textWidth - pad);
            case CENTER -> x + (element.width - textWidth) / 2;
        };
    }

    private static int styledLineWidth(String rawLine) {
        int width = 0;
        for (TextRun run : parseColorRuns(rawLine, 0xFFFFFFFF)) {
            String shown = textOptions != null && textOptions.textUppercase ? run.text().toUpperCase(Locale.ROOT) : run.text();
            width += Minecraft.getInstance().font.width(shown);
        }
        return width;
    }

    private static void drawStyledTextLine(GuiGraphicsExtractor context, String rawLine, int x, int y, int defaultColor, float scale) {
        List<TextRun> runs = parseColorRuns(rawLine, defaultColor);
        if (runs.isEmpty()) {
            return;
        }

        context.pose().pushMatrix();
        context.pose().scale(scale, scale);

        int logicalX = Math.round(x / scale);
        int logicalY = Math.round(y / scale);
        int cursor = logicalX;

        var tr = Minecraft.getInstance().font;
        MacroHudDataHandler.HudElement options = textOptions;
        for (TextRun run : runs) {
            if (run.text().isEmpty()) {
                continue;
            }
            String shown = options != null && options.textUppercase ? run.text().toUpperCase(Locale.ROOT) : run.text();
            if (options != null && options.textOutline) {
                int outline = options.textOutlineColor;
                context.text(tr, shown, cursor + 1, logicalY, outline, false);
                context.text(tr, shown, cursor - 1, logicalY, outline, false);
                context.text(tr, shown, cursor, logicalY + 1, outline, false);
                context.text(tr, shown, cursor, logicalY - 1, outline, false);
            }
            context.text(tr, shown, cursor, logicalY, run.color(), options == null || options.textShadow);
            cursor += tr.width(shown);
        }

        context.pose().popMatrix();
    }

    private record TextRun(String text, int color) {
    }

    private static List<TextRun> parseColorRuns(String raw, int defaultColor) {
        // The same parser as the editor preview: & codes (with &r), <#rrggbb> and #rrggbb.
        List<TextRun> runs = new ArrayList<>();
        for (me.m0dii.utils.StyledTextParser.ColorRun run : me.m0dii.utils.StyledTextParser.parseColorRuns(raw, defaultColor)) {
            runs.add(new TextRun(run.text(), run.color()));
        }
        if (runs.isEmpty()) {
            runs.add(new TextRun("", defaultColor));
        }
        return runs;
    }
    private static int alignedStartY(int y, MacroHudDataHandler.HudElement element, int totalTextHeight, boolean insideBox) {
        int pad = insideBox ? element.paddingY : 0;
        return switch (element.verticalAlign) {
            case TOP -> y + pad;
            case BOTTOM -> y + Math.max(pad, element.height - totalTextHeight - pad);
            case CENTER -> y + Math.max(0, (element.height - totalTextHeight) / 2);
        };
    }

    private static int resolveX(MacroHudDataHandler.HudElement element, int screenW) {
        return resolveX(element, screenW, 0);
    }

    private static int resolveX(MacroHudDataHandler.HudElement element, int screenW, int depth) {
        MacroHudDataHandler.HudElement parent = depth < 6 ? parentOf(element) : null;
        if (parent != null) {
            return resolveX(parent, screenW, depth + 1) + element.x;
        }
        return switch (element.anchor) {
            case TOP_LEFT, MIDDLE_LEFT, BOTTOM_LEFT -> element.x;
            case TOP_RIGHT, MIDDLE_RIGHT, BOTTOM_RIGHT -> screenW - element.width - element.x;
            case TOP_CENTER, BOTTOM_CENTER, MIDDLE_CENTER, CENTER -> (screenW - element.width) / 2 + element.x;
        };
    }

    private static int resolveY(MacroHudDataHandler.HudElement element, int screenH) {
        return resolveY(element, screenH, 0);
    }

    private static int resolveY(MacroHudDataHandler.HudElement element, int screenH, int depth) {
        MacroHudDataHandler.HudElement parent = depth < 6 ? parentOf(element) : null;
        if (parent != null) {
            return resolveY(parent, screenH, depth + 1) + element.y;
        }
        return switch (element.anchor) {
            case TOP_LEFT, TOP_CENTER, TOP_RIGHT -> element.y;
            case MIDDLE_LEFT, MIDDLE_CENTER, MIDDLE_RIGHT, CENTER -> (screenH - element.height) / 2 + element.y;
            case BOTTOM_LEFT, BOTTOM_CENTER, BOTTOM_RIGHT -> screenH - element.height - element.y;
        };
    }
}

