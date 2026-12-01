package me.m0dii.fabric.platform;

import me.m0dii.platform.client.HudElement;
import me.m0dii.platform.services.ClientService;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.ClientTooltipComponentCallback;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipComponent;
import net.minecraft.resources.Identifier;
import net.minecraft.world.inventory.tooltip.TooltipComponent;

import java.util.function.Function;
import java.util.function.UnaryOperator;

public final class FabricClientService implements ClientService {
    @Override
    public KeyMapping registerKeyMapping(KeyMapping keyMapping) {
        return KeyMappingHelper.registerKeyMapping(keyMapping);
    }

    @Override
    public void attachHudElementBefore(me.m0dii.platform.client.VanillaHudElements anchor, Identifier id,
                                       HudElement element) {
        HudElementRegistry.attachElementBefore(fabricId(anchor), id, element::extractRenderState);
    }

    @Override
    public void replaceHudElement(me.m0dii.platform.client.VanillaHudElements target,
                                  UnaryOperator<HudElement> replacer) {
        HudElementRegistry.replaceElement(fabricId(target), original -> {
            HudElement replaced = replacer.apply(original::extractRenderState);
            return replaced::extractRenderState;
        });
    }

    @Override
    public <T extends TooltipComponent> void registerTooltipComponent(
            Class<T> type, Function<? super T, ? extends ClientTooltipComponent> factory) {
        ClientTooltipComponentCallback.EVENT.register(data -> type.isInstance(data) ? factory.apply(type.cast(data)) : null);
    }

    private static Identifier fabricId(me.m0dii.platform.client.VanillaHudElements element) {
        return switch (element) {
            case CROSSHAIR -> VanillaHudElements.CROSSHAIR;
            case SPECTATOR_MENU -> VanillaHudElements.SPECTATOR_MENU;
            case HOTBAR -> VanillaHudElements.HOTBAR;
            case ARMOR_BAR -> VanillaHudElements.ARMOR_BAR;
            case HEALTH_BAR -> VanillaHudElements.HEALTH_BAR;
            case FOOD_BAR -> VanillaHudElements.FOOD_BAR;
            case AIR_BAR -> VanillaHudElements.AIR_BAR;
            case MOUNT_HEALTH -> VanillaHudElements.MOUNT_HEALTH;
            case INFO_BAR -> VanillaHudElements.INFO_BAR;
            case EXPERIENCE_LEVEL -> VanillaHudElements.EXPERIENCE_LEVEL;
            case HELD_ITEM_TOOLTIP -> VanillaHudElements.HELD_ITEM_TOOLTIP;
            case SPECTATOR_TOOLTIP -> VanillaHudElements.SPECTATOR_TOOLTIP;
            case MOB_EFFECTS -> VanillaHudElements.MOB_EFFECTS;
            case SCOREBOARD -> VanillaHudElements.SCOREBOARD;
            case OVERLAY_MESSAGE -> VanillaHudElements.OVERLAY_MESSAGE;
            case TITLE_AND_SUBTITLE -> VanillaHudElements.TITLE_AND_SUBTITLE;
            case CHAT -> VanillaHudElements.CHAT;
            case PLAYER_LIST -> VanillaHudElements.PLAYER_LIST;
        };
    }
}
