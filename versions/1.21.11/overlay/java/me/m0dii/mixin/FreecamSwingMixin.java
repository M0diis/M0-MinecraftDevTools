package me.m0dii.mixin;

import me.m0dii.modules.freecam.CameraUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 1.21.11: swing() does not report whether it swung, so the swing is cancelled instead. */
@Mixin(LivingEntity.class)
public abstract class FreecamSwingMixin {
    @Inject(method = "swing(Lnet/minecraft/world/InteractionHand;Z)V", at = @At("HEAD"), cancellable = true)
    private void preventHandSwing(InteractionHand hand, boolean sendToServer, CallbackInfo callback) {
        if ((Object) this == Minecraft.getInstance().player && CameraUtils.shouldPreventPlayerInputs()) callback.cancel();
    }
}
