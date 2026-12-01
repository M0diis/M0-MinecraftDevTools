package me.m0dii.neoforge.platform;

import me.m0dii.platform.client.HudElement;
import me.m0dii.platform.client.VanillaHudElements;
import me.m0dii.platform.services.ClientService;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipComponent;
import net.minecraft.resources.Identifier;
import net.minecraft.world.inventory.tooltip.TooltipComponent;
import net.neoforged.neoforge.client.event.RegisterClientTooltipComponentFactoriesEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.UnaryOperator;

/** Queues client registrations made during initialisation until NeoForge posts the matching events. */
public final class NeoForgeClientService implements ClientService {
    private static final List<KeyMapping> KEY_MAPPINGS = new ArrayList<>();
    private static final List<Consumer<RegisterGuiLayersEvent>> GUI_LAYERS = new ArrayList<>();
    private static final List<Consumer<RegisterClientTooltipComponentFactoriesEvent>> TOOLTIPS = new ArrayList<>();

    public static void onRegisterKeyMappings(RegisterKeyMappingsEvent event) {
        KEY_MAPPINGS.forEach(event::register);
    }

    public static void onRegisterGuiLayers(RegisterGuiLayersEvent event) {
        GUI_LAYERS.forEach(registration -> registration.accept(event));
    }

    public static void onRegisterTooltipComponents(RegisterClientTooltipComponentFactoriesEvent event) {
        TOOLTIPS.forEach(registration -> registration.accept(event));
    }

    @Override
    public KeyMapping registerKeyMapping(KeyMapping keyMapping) {
        KEY_MAPPINGS.add(keyMapping);
        return keyMapping;
    }

    @Override
    public void attachHudElementBefore(VanillaHudElements anchor, Identifier id, HudElement element) {
        List<Identifier> anchors = layerIds(anchor);
        if (anchors.isEmpty()) {
            throw new IllegalArgumentException("No NeoForge HUD layer to anchor to for " + anchor);
        }
        GUI_LAYERS.add(event -> event.registerBelow(anchors.getFirst(), id, (graphics, deltaTracker) -> {
            // Vanilla layers hide themselves with F1; added layers have to do it on their own.
            if (!Minecraft.getInstance().gui.hud.isHidden()) {
                element.extractRenderState(graphics, deltaTracker);
            }
        }));
    }

    @Override
    public void replaceHudElement(VanillaHudElements target, UnaryOperator<HudElement> replacer) {
        for (Identifier layerId : layerIds(target)) {
            GUI_LAYERS.add(event -> event.wrapLayer(layerId, original -> {
                HudElement replaced = replacer.apply(original::render);
                return replaced::extractRenderState;
            }));
        }
    }

    @Override
    public <T extends TooltipComponent> void registerTooltipComponent(
            Class<T> type, Function<? super T, ? extends ClientTooltipComponent> factory) {
        TOOLTIPS.add(event -> event.register(type, factory));
    }

    private static List<Identifier> layerIds(VanillaHudElements element) {
        return switch (element) {
            case CROSSHAIR -> List.of(VanillaGuiLayers.CROSSHAIR);
            // Drawn by the hotbar layer; wrapping that layer twice would apply HUD tweaks twice.
            case SPECTATOR_MENU -> List.of();
            case HOTBAR -> List.of(VanillaGuiLayers.HOTBAR);
            case ARMOR_BAR -> List.of(VanillaGuiLayers.ARMOR_LEVEL);
            case HEALTH_BAR -> List.of(VanillaGuiLayers.PLAYER_HEALTH);
            case FOOD_BAR -> List.of(VanillaGuiLayers.FOOD_LEVEL);
            case AIR_BAR -> List.of(VanillaGuiLayers.AIR_LEVEL);
            case MOUNT_HEALTH -> List.of(VanillaGuiLayers.VEHICLE_HEALTH);
            case INFO_BAR -> List.of(VanillaGuiLayers.CONTEXTUAL_INFO_BAR_BACKGROUND, VanillaGuiLayers.CONTEXTUAL_INFO_BAR);
            case EXPERIENCE_LEVEL -> List.of(VanillaGuiLayers.EXPERIENCE_LEVEL);
            case HELD_ITEM_TOOLTIP -> List.of(VanillaGuiLayers.SELECTED_ITEM_NAME);
            case SPECTATOR_TOOLTIP -> List.of(VanillaGuiLayers.SPECTATOR_TOOLTIP);
            case MOB_EFFECTS -> List.of(VanillaGuiLayers.EFFECTS);
            case SCOREBOARD -> List.of(VanillaGuiLayers.SCOREBOARD_SIDEBAR);
            case OVERLAY_MESSAGE -> List.of(VanillaGuiLayers.OVERLAY_MESSAGE);
            case TITLE_AND_SUBTITLE -> List.of(VanillaGuiLayers.TITLE);
            case CHAT -> List.of(VanillaGuiLayers.CHAT);
            case PLAYER_LIST -> List.of(VanillaGuiLayers.TAB_LIST);
        };
    }
}
