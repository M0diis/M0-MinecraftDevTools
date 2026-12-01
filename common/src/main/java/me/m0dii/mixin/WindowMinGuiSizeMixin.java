package me.m0dii.mixin;

import com.mojang.blaze3d.platform.Window;
import me.m0dii.gui.theme.MinGuiSize;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Lowers the GUI scale while a screen that needs more room than the scale leaves is open. */
@Mixin(Window.class)
public class WindowMinGuiSizeMixin {
    @Shadow
    private int framebufferWidth;
    @Shadow
    private int framebufferHeight;

    @Inject(method = "calculateScale", at = @At("RETURN"), cancellable = true)
    private void m0dev$leaveRoomForTheScreen(int maxScale, boolean enforceUnicode, CallbackInfoReturnable<Integer> cir) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft == null || minecraft.gui == null) {
            return;
        }
        int limited = MinGuiSize.limit(minecraft.gui.screen(), framebufferWidth, framebufferHeight,
                cir.getReturnValueI());
        if (limited != cir.getReturnValueI()) {
            cir.setReturnValue(limited);
        }
    }
}
