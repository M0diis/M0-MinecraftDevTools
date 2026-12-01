package me.m0dii.mixin.tweaks;

import me.m0dii.modules.tweaks.TweaksModule;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleEngine;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ParticleEngine.class)
public class ParticleTweaksMixin {

    // Every particle, however it was made, is added here.
    @Inject(method = "add", at = @At("HEAD"), cancellable = true)
    private void m0$noParticles(Particle particle, CallbackInfo ci) {
        if (TweaksModule.INSTANCE.disableParticles()) {
            ci.cancel();
        }
    }
}
