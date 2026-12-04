package me.m0dii.platform.client;

import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipComponent;
import net.minecraft.world.inventory.tooltip.TooltipComponent;

import java.util.function.Function;

public final class ClientTooltipComponents {
    private ClientTooltipComponents() {
    }

    public static <T extends TooltipComponent> void register(
            Class<T> type, Function<? super T, ? extends ClientTooltipComponent> factory) {
        ClientServices.CLIENT.registerTooltipComponent(type, factory);
    }
}
