package me.m0dii.platform.services;

import me.m0dii.platform.client.HudElement;
import me.m0dii.platform.client.VanillaHudElements;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipComponent;
import net.minecraft.resources.Identifier;
import net.minecraft.world.inventory.tooltip.TooltipComponent;

import java.util.function.Function;
import java.util.function.UnaryOperator;

public interface ClientService {
    KeyMapping registerKeyMapping(KeyMapping keyMapping);

    void attachHudElementBefore(VanillaHudElements anchor, Identifier id, HudElement element);

    void replaceHudElement(VanillaHudElements target, UnaryOperator<HudElement> replacer);

    <T extends TooltipComponent> void registerTooltipComponent(Class<T> type,
                                                               Function<? super T, ? extends ClientTooltipComponent> factory);
}
