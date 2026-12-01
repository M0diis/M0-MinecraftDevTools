package me.m0dii.mixin.tweaks;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import me.m0dii.modules.tweaks.TweaksModule;
import net.minecraft.client.gui.Hud;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Hud.class)
public class HudOverlayTweaksMixin {

    @ModifyExpressionValue(method = "extractCameraOverlays",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/player/LocalPlayer;getTicksFrozen()I"))
    private int m0$noFreezeOverlay(int ticksFrozen) {
        return TweaksModule.INSTANCE.disableFreezeOverlay() ? 0 : ticksFrozen;
    }

    @Inject(method = {"extractPortalOverlay", "extractConfusionOverlay"}, at = @At("HEAD"), cancellable = true)
    private void m0$noNauseaOverlay(CallbackInfo ci) {
        if (TweaksModule.INSTANCE.disableNausea()) {
            ci.cancel();
        }
    }
}
