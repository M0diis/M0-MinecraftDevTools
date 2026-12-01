package me.m0dii.mixin.tweaks;

import me.m0dii.modules.tweaks.TweaksModule;
import net.minecraft.client.renderer.ScreenEffectRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ScreenEffectRenderer.class)
public class ScreenEffectTweaksMixin {

    @Inject(method = "submitFire", at = @At("HEAD"), cancellable = true)
    private static void m0$noFireOverlay(CallbackInfo ci) {
        if (TweaksModule.INSTANCE.disableFireOverlay()) {
            ci.cancel();
        }
    }

    @Inject(method = "submitWater", at = @At("HEAD"), cancellable = true)
    private static void m0$noWaterOverlay(CallbackInfo ci) {
        if (TweaksModule.INSTANCE.disableWaterOverlay()) {
            ci.cancel();
        }
    }
}
