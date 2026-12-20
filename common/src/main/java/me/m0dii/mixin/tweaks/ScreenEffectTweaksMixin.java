package me.m0dii.mixin.tweaks;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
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

    @Inject(method = "submitFire", at = @At("HEAD"))
    private static void m0$lowerFire(PoseStack poseStack, SubmitNodeCollector collector, TextureAtlasSprite sprite,
                                     CallbackInfo ci) {
        if (TweaksModule.INSTANCE.disableFireOverlay()) {
            return;
        }
        poseStack.pushPose();
        if (TweaksModule.INSTANCE.lowFire()) {
            poseStack.translate(0, -0.3f, 0);
        }
    }

    @Inject(method = "submitFire", at = @At("RETURN"))
    private static void m0$restoreFire(PoseStack poseStack, SubmitNodeCollector collector, TextureAtlasSprite sprite,
                                       CallbackInfo ci) {
        poseStack.popPose();
    }
}
