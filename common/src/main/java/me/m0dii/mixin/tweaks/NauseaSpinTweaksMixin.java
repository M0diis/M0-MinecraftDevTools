package me.m0dii.mixin.tweaks;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import me.m0dii.modules.tweaks.TweaksModule;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Stops nausea and portals from warping the view. */
@Mixin(GameRenderer.class)
public class NauseaSpinTweaksMixin {

    @ModifyExpressionValue(method = "renderLevel",
            at = @At(value = "INVOKE", target = "Ljava/lang/Math;max(FF)F"))
    private float m0$noSpinning(float intensity) {
        return TweaksModule.INSTANCE.disableNausea() ? 0.0f : intensity;
    }
}
