package me.m0dii.platform.client;

import net.minecraft.resources.Identifier;

import java.util.function.UnaryOperator;

public final class HudElementRegistry {
    private HudElementRegistry() {
    }

    public static void attachElementBefore(VanillaHudElements anchor, Identifier id, HudElement element) {
        ClientServices.CLIENT.attachHudElementBefore(anchor, id, element);
    }

    public static void replaceElement(VanillaHudElements target, UnaryOperator<HudElement> replacer) {
        ClientServices.CLIENT.replaceHudElement(target, replacer);
    }
}
