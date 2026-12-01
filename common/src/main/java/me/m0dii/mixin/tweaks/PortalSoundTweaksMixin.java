package me.m0dii.mixin.tweaks;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import me.m0dii.modules.tweaks.TweaksModule;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.NetherPortalBlock;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(NetherPortalBlock.class)
public class PortalSoundTweaksMixin {

    @WrapOperation(method = "animateTick", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/Level;playLocalSound(DDDLnet/minecraft/sounds/SoundEvent;Lnet/minecraft/sounds/SoundSource;FFZ)V"))
    private void m0$noPortalSound(Level level, double x, double y, double z, SoundEvent sound, SoundSource source,
                                  float volume, float pitch, boolean delayed, Operation<Void> original) {
        // animateTick only runs on the client.
        if (!TweaksModule.INSTANCE.disablePortalSound()) {
            original.call(level, x, y, z, sound, source, volume, pitch, delayed);
        }
    }
}
