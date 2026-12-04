package me.m0dii.mixin;

import me.m0dii.modules.tweaks.TweaksModule;
import net.minecraft.client.Camera;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.WeatherEffectRenderer;
import net.minecraft.server.level.ParticleStatus;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 1.21.11: rain particles and sound are ticked by the weather renderer (26.x: by the level). */
@Mixin(WeatherEffectRenderer.class)
public abstract class WeatherEffectRendererMixin {
    @Inject(method = "tickRainParticles", at = @At("HEAD"), cancellable = true)
    private void disableRainParticlesAndSound(ClientLevel level, Camera camera, int ticks, ParticleStatus status,
                                              int radius, CallbackInfo ci) {
        if (TweaksModule.INSTANCE.disableRainEffects()) ci.cancel();
    }
}
