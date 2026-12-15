package me.m0dii.mixin;

import com.mojang.blaze3d.platform.InputConstants;
import me.m0dii.layout.ClientDock;
import net.minecraft.client.MouseHandler;
import net.minecraft.client.input.MouseButtonInfo;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Tells the dock when the left button is let go, so a held scrollbar or dragged row can finish. */
@Mixin(MouseHandler.class)
public abstract class MouseHandlerDockMixin {
    @Inject(method = "onButton", at = @At("HEAD"))
    private void m0dev$dockRelease(long window, MouseButtonInfo info, int action, CallbackInfo ci) {
        if (action == InputConstants.RELEASE && info.button() == InputConstants.MOUSE_BUTTON_LEFT) {
            ClientDock.releaseMouse();
        }
    }
}
