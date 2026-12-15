package me.m0dii.mixin;

import com.mojang.blaze3d.platform.Window;
import me.m0dii.layout.ClientViewport;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * While the HUD is being drawn inside the client layout's game view, the window reports the game view's GUI size.
 * Vanilla HUD elements (crosshair, hotbar) centre themselves on that size, so they land on the visible world instead
 * of the whole window.
 */
@Mixin(Window.class)
public abstract class WindowViewportMixin {
    @Inject(method = "getGuiScaledWidth", at = @At("HEAD"), cancellable = true)
    private void m0dev$viewWidth(CallbackInfoReturnable<Integer> cir) {
        ClientViewport.Rect view = ClientViewport.hudView();
        if (view != null) {
            cir.setReturnValue(view.width());
        }
    }

    @Inject(method = "getGuiScaledHeight", at = @At("HEAD"), cancellable = true)
    private void m0dev$viewHeight(CallbackInfoReturnable<Integer> cir) {
        ClientViewport.Rect view = ClientViewport.hudView();
        if (view != null) {
            cir.setReturnValue(view.height());
        }
    }
}
