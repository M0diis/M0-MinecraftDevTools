package me.m0dii.mixin;

import me.m0dii.gui.theme.MinGuiSize;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.screens.Screen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Applies or releases a screen's minimum GUI size right after the screen changes. */
@Mixin(Gui.class)
public class GuiMinGuiSizeMixin {
    @Unique
    private boolean m0dev$limited;

    @Inject(method = "setScreen", at = @At("TAIL"))
    private void m0dev$fitScale(Screen ignored, CallbackInfo ci) {
        Minecraft minecraft = Minecraft.getInstance();
        boolean limits = MinGuiSize.limits(minecraft.gui.screen());
        if (!limits && !m0dev$limited) {
            return;
        }
        m0dev$limited = limits;
        MinGuiSize.refresh();
    }
}
