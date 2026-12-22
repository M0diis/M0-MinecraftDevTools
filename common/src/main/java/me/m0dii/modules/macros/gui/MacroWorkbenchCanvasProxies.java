package me.m0dii.modules.macros.gui;

import me.m0dii.modules.macros.gui.MacroWorkbenchScreen.InspectorHost;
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
final class MacroWorkbenchCanvasProxies {
    private final MacroWorkbenchScreen owner;

    MacroWorkbenchCanvasProxies(MacroWorkbenchScreen owner) {
        this.owner = owner;
    }

    void syncExternalCanvasElementsFromSources() {
        syncExternalProxy(
                EXTERNAL_SECONDARY_CHAT_ID,
                HudCanvasDataHandler.ELEMENT_SECONDARY_CHAT,
                "Secondary Chat",
                MacroWorkbenchExternalProxies::defaultSecondaryChatCanvas
        );
        syncExternalProxy(
                EXTERNAL_NBT_INSPECTOR_ID,
                HudCanvasDataHandler.ELEMENT_NBT_INSPECTOR,
                "NBT Inspector",
                MacroWorkbenchExternalProxies::defaultNbtInspectorCanvas
        );
        syncExternalProxy(
                EXTERNAL_PICKUP_NOTIFIER_ID,
                HudCanvasDataHandler.ELEMENT_PICKUP_NOTIFIER,
                "Pick-up Notifier",
                MacroWorkbenchExternalProxies::defaultPickupNotifierCanvas
        );
        syncExternalProxy(
                EXTERNAL_MINIMAP_ID,
                HudCanvasDataHandler.ELEMENT_MINIMAP,
                "Minimap",
                MacroWorkbenchExternalProxies::defaultMinimapCanvas
        );
    }

    void syncVanillaCanvasElementsFromSettings() {
        HudTweaksSettings.ElementType selectedType = vanillaHudElementType(owner.selected);
        owner.vanillaCanvasElements.clear();
        owner.vanillaCanvasConfigs.clear();
        for (HudTweaksSettings.ElementType type : HudTweaksSettings.ElementType.values()) {
            HudTweaksSettings.ElementConfig copy = copyHudTweaksConfig(HudTweaksSettings.getElement(type));
            owner.vanillaCanvasConfigs.put(type, copy);
            owner.vanillaCanvasElements.add(buildVanillaHudProxy(type, copy));
        }
        if (selectedType != null) {
            owner.selected = findVanillaHudProxy(selectedType);
            owner.selectedElementIds.clear();
            if (owner.selected != null) {
                owner.selectedElementIds.add(owner.selected.id);
            }
        }
    }

    void persistVanillaCanvasElements() {
        if (owner.vanillaCanvasElements.isEmpty()) {
            return;
        }

        EnumMap<HudTweaksSettings.ElementType, HudTweaksSettings.ElementConfig> updated =
                new EnumMap<>(HudTweaksSettings.ElementType.class);
        for (HudTweaksSettings.ElementType type : HudTweaksSettings.ElementType.values()) {
            HudTweaksSettings.ElementConfig baseConfig = copyHudTweaksConfig(owner.vanillaCanvasConfigs.get(type));
            MacroHudDataHandler.HudElement proxy = findVanillaHudProxy(type);
            if (proxy != null) {
                float scale = vanillaScaleForProxy(type, proxy);
                baseConfig.scale = scale;
                baseConfig.offsetX = Math.clamp(owner.editing.resolveElementX(proxy) - defaultVanillaElementX(type, scale), -500, 500);
                baseConfig.offsetY = Math.clamp(owner.editing.resolveElementY(proxy) - defaultVanillaElementY(type, scale), -500, 500);
            }
            updated.put(type, baseConfig);
        }

        HudTweaksSettings.updateAndSave(() -> {
            for (Map.Entry<HudTweaksSettings.ElementType, HudTweaksSettings.ElementConfig> entry : updated.entrySet()) {
                HudTweaksSettings.get().elements.put(entry.getKey(), copyHudTweaksConfig(entry.getValue()));
            }
        });

        owner.vanillaCanvasConfigs.clear();
        owner.vanillaCanvasConfigs.putAll(updated);
    }

    List<MacroHudDataHandler.HudElement> activeCanvasElements() {
        return isVanillaCanvasMode() ? owner.vanillaCanvasElements : owner.working.elements;
    }

    boolean isVanillaCanvasMode() {
        return owner.canvasMode == CanvasMode.VANILLA;
    }

    boolean isVanillaHudProxy(MacroHudDataHandler.HudElement element) {
        return vanillaHudElementType(element) != null;
    }

    private MacroHudDataHandler.HudElement findVanillaHudProxy(HudTweaksSettings.ElementType type) {
        String id = vanillaHudProxyId(type);
        for (MacroHudDataHandler.HudElement element : owner.vanillaCanvasElements) {
            if (element != null && id.equals(element.id)) {
                return element;
            }
        }
        return null;
    }

    private MacroHudDataHandler.HudElement buildVanillaHudProxy(HudTweaksSettings.ElementType type,
                                                                HudTweaksSettings.ElementConfig config) {
        MacroHudDataHandler.HudElement proxy = MacroHudDataHandler.createElement(MacroHudDataHandler.ElementType.TEXT);
        proxy.id = vanillaHudProxyId(type);
        proxy.anchor = MacroHudDataHandler.Anchor.TOP_LEFT;
        proxy.horizontalAlign = MacroHudDataHandler.HorizontalAlign.LEFT;
        proxy.verticalAlign = MacroHudDataHandler.VerticalAlign.TOP;
        proxy.drawBackground = true;
        proxy.drawBorder = true;
        applyVanillaProxyStyle(proxy, config);
        proxy.fontScale = 0.9f;
        proxy.lineHeight = 9;
        proxy.zIndex = vanillaHudDescriptor(type).baseZ();
        proxy.width = vanillaScaledWidth(type, config.scale);
        proxy.height = vanillaScaledHeight(type, config.scale);
        proxy.x = defaultVanillaElementX(type, config.scale) + config.offsetX;
        proxy.y = defaultVanillaElementY(type, config.scale) + config.offsetY;
        proxy.label = vanillaPreviewLabel(type);
        proxy.text = vanillaPreviewText(type, config);
        normalizeVanillaProxyForCanvas(type, proxy, config);
        return proxy;
    }

    private void normalizeVanillaProxyForCanvas(HudTweaksSettings.ElementType type,
                                                MacroHudDataHandler.HudElement proxy,
                                                HudTweaksSettings.ElementConfig config) {
        if (type == null || proxy == null || config == null) {
            return;
        }

        int canvasWidth = Math.max(40, owner.width);
        int canvasHeight = Math.max(40, owner.canvasHeightBound() - owner.canvasTopBound());
        int maxWidth = Math.max(40, canvasWidth - 16);
        int maxHeight = Math.max(40, canvasHeight - 16);
        int baseWidth = Math.max(1, vanillaBaseWidth(type));
        int baseHeight = Math.max(1, vanillaBaseHeight(type));
        float fitScale = Math.clamp(
                Math.min(maxWidth / (float) baseWidth, maxHeight / (float) baseHeight),
                HudTweaksSettings.MIN_SCALE,
                HudTweaksSettings.MAX_SCALE
        );

        if (proxy.width > maxWidth || proxy.height > maxHeight) {
            float recoveredScale = Math.min(
                    Math.clamp(config.scale, HudTweaksSettings.MIN_SCALE, HudTweaksSettings.MAX_SCALE),
                    fitScale
            );
            if (recoveredScale < config.scale) {
                config.scale = recoveredScale;
                proxy.width = vanillaScaledWidth(type, recoveredScale);
                proxy.height = vanillaScaledHeight(type, recoveredScale);
            }
        }

        int screenX = owner.editing.resolveElementX(proxy);
        int screenY = owner.editing.resolveElementY(proxy);
        int clampedX = Math.clamp(screenX, 0, Math.max(0, owner.width - proxy.width));
        int clampedY = Math.clamp(screenY, owner.canvasTopBound(), Math.max(owner.canvasTopBound(), owner.canvasBottomBound() - proxy.height));
        if (screenX != clampedX || screenY != clampedY) {
            owner.editing.setElementScreenPosition(proxy, clampedX, clampedY);
            config.offsetX = Math.clamp(owner.editing.resolveElementX(proxy) - defaultVanillaElementX(type, config.scale), -500, 500);
            config.offsetY = Math.clamp(owner.editing.resolveElementY(proxy) - defaultVanillaElementY(type, config.scale), -500, 500);
        }

        proxy.text = vanillaPreviewText(type, config);
    }

    String vanillaPreviewLabel(HudTweaksSettings.ElementType type) {
        return vanillaHudDescriptor(type).label();
    }

    private String vanillaPreviewText(HudTweaksSettings.ElementType type, HudTweaksSettings.ElementConfig config) {
        return vanillaPreviewLabel(type)
                + "\nScale " + String.format(Locale.ROOT, "%.2f", Math.clamp(config.scale, HudTweaksSettings.MIN_SCALE, HudTweaksSettings.MAX_SCALE))
                + "  Opacity " + String.format(Locale.ROOT, "%.2f", Math.clamp(config.opacity, 0.0f, 1.0f))
                + (config.display ? "" : "  Hidden");
    }

    int vanillaBaseWidth(HudTweaksSettings.ElementType type) {
        return switch (type) {
            case PLAYER_LIST -> owner.canvasRenderer.currentPlayerListMetrics().width();
            case SCOREBOARD -> owner.canvasRenderer.currentSidebarMetrics().width();
            default -> vanillaHudDescriptor(type).baseWidth();
        };
    }

    int vanillaBaseHeight(HudTweaksSettings.ElementType type) {
        return switch (type) {
            case PLAYER_LIST -> owner.canvasRenderer.currentPlayerListMetrics().height();
            case SCOREBOARD -> owner.canvasRenderer.currentSidebarMetrics().height();
            default -> vanillaHudDescriptor(type).baseHeight();
        };
    }

    private int vanillaScaledWidth(HudTweaksSettings.ElementType type, float scale) {
        return Math.max(12, Math.round(vanillaBaseWidth(type) * Math.clamp(scale, HudTweaksSettings.MIN_SCALE, HudTweaksSettings.MAX_SCALE)));
    }

    private int vanillaScaledHeight(HudTweaksSettings.ElementType type, float scale) {
        return Math.max(12, Math.round(vanillaBaseHeight(type) * Math.clamp(scale, HudTweaksSettings.MIN_SCALE, HudTweaksSettings.MAX_SCALE)));
    }

    /** The area the real HUD is drawn in: the game view when the client layout is on, otherwise the whole screen. */
    private me.m0dii.layout.ClientViewport.Rect vanillaHudArea() {
        me.m0dii.layout.ClientViewport.Rect view = me.m0dii.layout.ClientViewport.guiRect();
        return view != null ? view : new me.m0dii.layout.ClientViewport.Rect(0, 0, owner.width, owner.height);
    }

    private int defaultVanillaElementX(HudTweaksSettings.ElementType type, float scale) {
        int width = vanillaScaledWidth(type, scale);
        me.m0dii.layout.ClientViewport.Rect area = vanillaHudArea();
        return switch (type) {
            case ACTION_BAR, BOSS_BAR, CROSSHAIR, HOTBAR_GROUP, PLAYER_LIST, SCREEN_TITLE, TOOLTIP ->
                    type == HudTweaksSettings.ElementType.PLAYER_LIST
                            ? area.x() + owner.canvasRenderer.currentPlayerListMetrics(scale).left() + (area.width() - owner.width) / 2
                            : area.x() + Math.round((area.width() - width) / 2.0f);
            case DEBUG_SCREEN -> area.x() + vanillaScaledOffset(2, scale);
            case SCOREBOARD -> area.x() + area.width() - (owner.width - owner.canvasRenderer.currentSidebarMetrics(scale).left());
            case STATUS_EFFECT -> area.x() + area.width() - width - vanillaScaledOffset(1, scale);
            case SUBTITLES -> area.x() + area.width() - width - vanillaScaledOffset(8, scale);
            case TOAST -> area.x() + area.width() - width;
        };
    }

    private int defaultVanillaElementY(HudTweaksSettings.ElementType type, float scale) {
        int height = vanillaScaledHeight(type, scale);
        me.m0dii.layout.ClientViewport.Rect view = me.m0dii.layout.ClientViewport.guiRect();
        int canvasTop = view != null ? view.y() : owner.canvasTopBound();
        int canvasHeight = view != null ? view.height() : owner.canvasHeightBound();
        int canvasBottom = view != null ? view.y() + view.height() : owner.canvasBottomBound();
        int canvasCenter = canvasTop + canvasHeight / 2;
        int originY = view != null ? view.y() : 0;
        return switch (type) {
            case ACTION_BAR -> canvasBottom - vanillaScaledOffset(72, scale);
            case BOSS_BAR -> originY + vanillaScaledOffset(3, scale);
            case CROSSHAIR -> canvasTop + Math.round((canvasHeight - height) / 2.0f);
            case DEBUG_SCREEN -> originY + vanillaScaledOffset(2, scale);
            case HOTBAR_GROUP -> canvasBottom - height;
            case PLAYER_LIST -> originY + owner.canvasRenderer.currentPlayerListMetrics(scale).top();
            case SCOREBOARD -> originY + owner.canvasRenderer.currentSidebarMetrics(scale).top();
            case SCREEN_TITLE -> canvasCenter - vanillaScaledOffset(40, scale);
            case STATUS_EFFECT -> originY + vanillaScaledOffset(1, scale);
            case SUBTITLES -> canvasBottom - height - vanillaScaledOffset(30, scale);
            case TOAST -> originY + vanillaScaledOffset(16, scale);
            case TOOLTIP -> canvasTop + Math.round((canvasHeight - height) / 2.0f) + vanillaScaledOffset(20, scale);
        };
    }

    float vanillaScaleForProxy(HudTweaksSettings.ElementType type, MacroHudDataHandler.HudElement proxy) {
        float widthScale = Math.max(0.01f, proxy.width / (float) vanillaBaseWidth(type));
        float heightScale = Math.max(0.01f, proxy.height / (float) vanillaBaseHeight(type));
        return Math.clamp(Math.min(widthScale, heightScale), HudTweaksSettings.MIN_SCALE, HudTweaksSettings.MAX_SCALE);
    }

    void applyVanillaProxyResize(MacroHudDataHandler.HudElement proxy, int nextWidth, int nextHeight) {
        HudTweaksSettings.ElementType type = vanillaHudElementType(proxy);
        if (type == null) {
            return;
        }
        float widthScale = Math.max(0.01f, nextWidth / (float) vanillaBaseWidth(type));
        float heightScale = Math.max(0.01f, nextHeight / (float) vanillaBaseHeight(type));
        float scale = Math.clamp(Math.min(widthScale, heightScale), HudTweaksSettings.MIN_SCALE, HudTweaksSettings.MAX_SCALE);
        proxy.width = vanillaScaledWidth(type, scale);
        proxy.height = vanillaScaledHeight(type, scale);
        syncVanillaProxyConfigFromProxy(proxy);
        refreshVanillaProxyPreview(proxy);
    }

    HudTweaksSettings.ElementConfig currentVanillaHudConfig(HudTweaksSettings.ElementType type,
                                                                    float scale,
                                                                    MacroHudDataHandler.HudElement proxy) {
        HudTweaksSettings.ElementConfig config = copyHudTweaksConfig(owner.vanillaCanvasConfigs.get(type));
        config.scale = scale;
        config.offsetX = Math.clamp(owner.editing.resolveElementX(proxy) - defaultVanillaElementX(type, scale), -500, 500);
        config.offsetY = Math.clamp(owner.editing.resolveElementY(proxy) - defaultVanillaElementY(type, scale), -500, 500);
        return config;
    }

    void syncVanillaProxyConfigFromProxy(MacroHudDataHandler.HudElement proxy) {
        HudTweaksSettings.ElementType type = vanillaHudElementType(proxy);
        if (type == null) {
            return;
        }
        float scale = vanillaScaleForProxy(type, proxy);
        owner.vanillaCanvasConfigs.put(type, currentVanillaHudConfig(type, scale, proxy));
    }

    private void syncVanillaProxyLayoutFromConfig(MacroHudDataHandler.HudElement proxy) {
        HudTweaksSettings.ElementType type = vanillaHudElementType(proxy);
        if (type == null) {
            return;
        }

        HudTweaksSettings.ElementConfig config = copyHudTweaksConfig(owner.vanillaCanvasConfigs.get(type));
        proxy.width = vanillaScaledWidth(type, config.scale);
        proxy.height = vanillaScaledHeight(type, config.scale);

        int targetX = defaultVanillaElementX(type, config.scale) + config.offsetX;
        int targetY = defaultVanillaElementY(type, config.scale) + config.offsetY;
        int clampedX = Math.clamp(targetX, 0, Math.max(0, owner.width - proxy.width));
        int clampedY = Math.clamp(targetY, owner.canvasTopBound(), Math.max(owner.canvasTopBound(), owner.canvasBottomBound() - proxy.height));
        owner.editing.setElementScreenPosition(proxy, clampedX, clampedY);

        if (targetX != clampedX || targetY != clampedY) {
            config.offsetX = Math.clamp(clampedX - defaultVanillaElementX(type, config.scale), -500, 500);
            config.offsetY = Math.clamp(clampedY - defaultVanillaElementY(type, config.scale), -500, 500);
            owner.vanillaCanvasConfigs.put(type, config);
        }

        proxy.text = vanillaPreviewText(type, config);
    }

    String vanillaQuickFieldText(MacroHudDataHandler.HudElement proxy) {
        HudTweaksSettings.ElementType type = vanillaHudElementType(proxy);
        if (type == null) {
            return "";
        }
        HudTweaksSettings.ElementConfig config = currentVanillaHudConfig(type, vanillaScaleForProxy(type, proxy), proxy);
        return vanillaPreviewLabel(type) + "  scale " + String.format(Locale.ROOT, "%.2f", config.scale)
                + "  offset " + config.offsetX + "," + config.offsetY;
    }

    String vanillaSelectionSummary(MacroHudDataHandler.HudElement proxy) {
        HudTweaksSettings.ElementType type = vanillaHudElementType(proxy);
        if (type == null) {
            return "Selected: Vanilla HUD";
        }
        HudTweaksSettings.ElementConfig config = currentVanillaHudConfig(type, vanillaScaleForProxy(type, proxy), proxy);
        return "Selected: " + vanillaPreviewLabel(type)
                + "  Scale: " + String.format(Locale.ROOT, "%.2f", config.scale)
                + "  Opacity: " + String.format(Locale.ROOT, "%.2f", config.opacity)
                + "  Offset: " + config.offsetX + "," + config.offsetY;
    }

    void refreshVanillaProxyPreview(MacroHudDataHandler.HudElement proxy) {
        syncVanillaProxyLayoutFromConfig(proxy);
    }

    void resetVanillaProxy(MacroHudDataHandler.HudElement proxy) {
        HudTweaksSettings.ElementType type = vanillaHudElementType(proxy);
        if (type == null) {
            return;
        }
        HudTweaksSettings.ElementConfig config = copyHudTweaksConfig(owner.vanillaCanvasConfigs.get(type));
        config.scale = 1.0f;
        config.offsetX = 0;
        config.offsetY = 0;
        owner.vanillaCanvasConfigs.put(type, config);
        proxy.width = vanillaScaledWidth(type, config.scale);
        proxy.height = vanillaScaledHeight(type, config.scale);
        proxy.x = defaultVanillaElementX(type, config.scale);
        proxy.y = defaultVanillaElementY(type, config.scale);
        proxy.text = vanillaPreviewText(type, config);
        clampElementToCanvas(proxy);
    }

    void resetAllVanillaProxies() {
        for (MacroHudDataHandler.HudElement proxy : owner.vanillaCanvasElements) {
            resetVanillaProxy(proxy);
        }
    }

    void toggleVanillaProxyDisplay(MacroHudDataHandler.HudElement proxy) {
        HudTweaksSettings.ElementType type = vanillaHudElementType(proxy);
        if (type == null) {
            return;
        }
        HudTweaksSettings.ElementConfig config = copyHudTweaksConfig(owner.vanillaCanvasConfigs.get(type));
        config.display = !config.display;
        owner.vanillaCanvasConfigs.put(type, config);
        applyVanillaProxyStyle(proxy, config);
        refreshVanillaProxyPreview(proxy);
    }

    /** Removes elements from the canvas; one that the game draws itself (chat, minimap, ...) is switched off. */
    void removeCanvasElements(Set<String> ids) {
        boolean external = false;
        for (MacroHudDataHandler.HudElement element : owner.working.elements) {
            if (element != null && ids.contains(element.id) && isExternalCanvasProxy(element)) {
                getMutableExternalCanvasElement(element).placed = false;
                external = true;
            }
        }
        if (external) {
            HudCanvasDataHandler.save();
        }
        owner.working.elements.removeIf(e -> e != null && ids.contains(e.id));
    }

    /** Adds an element that the game draws itself (chat, minimap, ...) to the canvas and switches it on. */
    void addExternalElement(ElementInspectorModel.External kind) {
        String proxyId;
        String canvasId;
        java.util.function.Supplier<HudCanvasDataHandler.HudCanvasElement> defaults;
        switch (kind) {
            case SECONDARY_CHAT -> {
                proxyId = EXTERNAL_SECONDARY_CHAT_ID;
                canvasId = HudCanvasDataHandler.ELEMENT_SECONDARY_CHAT;
                defaults = MacroWorkbenchExternalProxies::defaultSecondaryChatCanvas;
            }
            case NBT_INSPECTOR -> {
                proxyId = EXTERNAL_NBT_INSPECTOR_ID;
                canvasId = HudCanvasDataHandler.ELEMENT_NBT_INSPECTOR;
                defaults = MacroWorkbenchExternalProxies::defaultNbtInspectorCanvas;
            }
            case PICKUP_NOTIFIER -> {
                proxyId = EXTERNAL_PICKUP_NOTIFIER_ID;
                canvasId = HudCanvasDataHandler.ELEMENT_PICKUP_NOTIFIER;
                defaults = MacroWorkbenchExternalProxies::defaultPickupNotifierCanvas;
            }
            case MINIMAP -> {
                proxyId = EXTERNAL_MINIMAP_ID;
                canvasId = HudCanvasDataHandler.ELEMENT_MINIMAP;
                defaults = MacroWorkbenchExternalProxies::defaultMinimapCanvas;
            }
            default -> {
                return;
            }
        }
        HudCanvasDataHandler.HudCanvasElement canvas = HudCanvasDataHandler.getMutableElement(canvasId, defaults);
        canvas.placed = true;
        canvas.visible = true;
        HudCanvasDataHandler.save();
        MacroHudDataHandler.HudElement existing = owner.working.elements.stream()
                .filter(e -> e != null && proxyId.equals(e.id)).findFirst().orElse(null);
        if (existing == null) {
            syncExternalCanvasElementsFromSources();
            existing = owner.working.elements.stream().filter(e -> e != null && proxyId.equals(e.id)).findFirst().orElse(null);
        }
        if (existing != null) {
            existing.visible = true;
            owner.selected = existing;
            owner.selectedElementIds.clear();
            owner.selectedElementIds.add(existing.id);
            clampProxyToCanvas(existing);
            owner.syncCanvasFields();
        }
        owner.new InspectorHost().enableModuleOf(kind);
    }

    void persistExternalCanvasElements() {
        boolean changed = false;
        for (MacroHudDataHandler.HudElement element : owner.working.elements) {
            if (!isExternalCanvasProxy(element)) {
                continue;
            }
            HudCanvasDataHandler.HudCanvasElement external = getMutableExternalCanvasElement(element);
            applyProxyToExternalCanvas(element, external);
            changed = true;
        }
        if (changed) {
            HudCanvasDataHandler.save();
        }
    }

    boolean isExternalCanvasProxy(MacroHudDataHandler.HudElement element) {
        return isSecondaryChatProxy(element) || isNbtInspectorProxy(element)
                || isPickupNotifierProxy(element) || isMinimapProxy(element);
    }

    private void syncExternalProxy(String proxyId,
                                   String hudCanvasId,
                                   String title,
                                   java.util.function.Supplier<HudCanvasDataHandler.HudCanvasElement> defaults) {
        // Only what was added to the canvas is shown on it.
        if (!HudCanvasDataHandler.getMutableElement(hudCanvasId, defaults).placed) {
            owner.working.elements.removeIf(e -> e != null && proxyId.equals(e.id));
            return;
        }
        MacroHudDataHandler.HudElement proxy = owner.working.elements.stream()
                .filter(e -> e != null && proxyId.equals(e.id))
                .findFirst()
                .orElse(null);
        if (proxy == null) {
            proxy = MacroHudDataHandler.createElement(MacroHudDataHandler.ElementType.TEXT);
            proxy.id = proxyId;
            proxy.type = MacroHudDataHandler.ElementType.TEXT;
            proxy.zIndex = owner.nextAvailableZIndex();
            owner.working.elements.add(proxy);
        }

        HudCanvasDataHandler.HudCanvasElement external = HudCanvasDataHandler.getMutableElement(hudCanvasId, defaults);
        proxy.type = MacroHudDataHandler.ElementType.TEXT;
        proxy.text = title;
        proxy.label = title;
        proxy.anchor = MacroHudDataHandler.Anchor.TOP_LEFT;
        proxy.horizontalAlign = MacroHudDataHandler.HorizontalAlign.LEFT;
        proxy.verticalAlign = MacroHudDataHandler.VerticalAlign.TOP;
        proxy.visibilityMode = MacroHudDataHandler.VisibilityMode.ALWAYS;
        applyExternalCanvasToProxy(external, proxy);

        clampProxyToCanvas(proxy);
    }

    HudCanvasDataHandler.HudCanvasElement getMutableExternalCanvasElement(MacroHudDataHandler.HudElement proxy) {
        if (isMinimapProxy(proxy)) {
            return HudCanvasDataHandler.getMutableElement(HudCanvasDataHandler.ELEMENT_MINIMAP, MacroWorkbenchExternalProxies::defaultMinimapCanvas);
        }
        if (isSecondaryChatProxy(proxy)) {
            return HudCanvasDataHandler.getMutableElement(HudCanvasDataHandler.ELEMENT_SECONDARY_CHAT, MacroWorkbenchExternalProxies::defaultSecondaryChatCanvas);
        }
        if (isPickupNotifierProxy(proxy)) {
            return HudCanvasDataHandler.getMutableElement(HudCanvasDataHandler.ELEMENT_PICKUP_NOTIFIER, MacroWorkbenchExternalProxies::defaultPickupNotifierCanvas);
        }
        return HudCanvasDataHandler.getMutableElement(HudCanvasDataHandler.ELEMENT_NBT_INSPECTOR, MacroWorkbenchExternalProxies::defaultNbtInspectorCanvas);
    }

    List<String> buildExternalProxyPreviewLines(MacroHudDataHandler.HudElement element, String title) {
        ExternalProxyRenderState state = getExternalProxyRenderState(element);
        if (state == ExternalProxyRenderState.MODULE_DISABLED) {
            return List.of(title, "&cSwitched off: turn it on in the module list");
        }
        return List.of(title, "&7Drawn by the game here");
    }

    ExternalProxyRenderState getExternalProxyRenderState(MacroHudDataHandler.HudElement element) {
        if (isSecondaryChatProxy(element)) {
            SecondaryChatSettings.Data settings = SecondaryChatSettings.get();
            boolean active = settings.enabled && settings.showOverlay;
            return active ? ExternalProxyRenderState.ACTIVE : ExternalProxyRenderState.MODULE_DISABLED;
        }
        if (isNbtInspectorProxy(element)) {
            boolean active = NBTInfoHudModule.INSTANCE.isEnabled();
            return active ? ExternalProxyRenderState.ACTIVE : ExternalProxyRenderState.MODULE_DISABLED;
        }
        if (isMinimapProxy(element)) {
            return MinimapModule.INSTANCE.isEnabled()
                    ? ExternalProxyRenderState.ACTIVE
                    : ExternalProxyRenderState.MODULE_DISABLED;
        }
        if (isPickupNotifierProxy(element)) {
            return ItemPickupNotifierModule.INSTANCE.isEnabled()
                    ? ExternalProxyRenderState.ACTIVE
                    : ExternalProxyRenderState.MODULE_DISABLED;
        }
        return ExternalProxyRenderState.ACTIVE;
    }

    private void clampProxyToCanvas(MacroHudDataHandler.HudElement proxy) {
        if (proxy == null) {
            return;
        }
        proxy.width = Math.clamp(proxy.width, 40, Math.max(40, owner.width));
        proxy.height = Math.clamp(proxy.height, 20, Math.max(20, owner.canvasHeightBound()));
        proxy.x = Math.clamp(proxy.x, 0, Math.max(0, owner.width - proxy.width));
        proxy.y = Math.clamp(proxy.y, owner.canvasTopBound(), Math.max(owner.canvasTopBound(), owner.canvasBottomBound() - proxy.height));
    }

    void clampElementToCanvas(MacroHudDataHandler.HudElement element) {
        if (element == null) {
            return;
        }
        if (isVanillaHudProxy(element)) {
            HudTweaksSettings.ElementType type = vanillaHudElementType(element);
            if (type == null) {
                return;
            }
            float scale = vanillaScaleForProxy(type, element);
            element.width = vanillaScaledWidth(type, scale);
            element.height = vanillaScaledHeight(type, scale);
            int screenX = Math.clamp(owner.editing.resolveElementX(element), 0, Math.max(0, owner.width - element.width));
            int screenY = Math.clamp(owner.editing.resolveElementY(element), owner.canvasTopBound(),
                    Math.max(owner.canvasTopBound(), owner.canvasBottomBound() - element.height));
            owner.editing.setElementScreenPosition(element, screenX, screenY);
            syncVanillaProxyConfigFromProxy(element);
            refreshVanillaProxyPreview(element);
            return;
        }
        element.width = Math.clamp(element.width, 1, Math.max(1, owner.width));
        element.height = Math.clamp(element.height, 1, Math.max(1, owner.canvasHeightBound()));
        int screenX = Math.clamp(owner.editing.resolveElementX(element), 0, Math.max(0, owner.width - element.width));
        int screenY = Math.clamp(owner.editing.resolveElementY(element), owner.canvasTopBound(),
                Math.max(owner.canvasTopBound(), owner.canvasBottomBound() - element.height));
        owner.editing.setElementScreenPosition(element, screenX, screenY);
    }
}
