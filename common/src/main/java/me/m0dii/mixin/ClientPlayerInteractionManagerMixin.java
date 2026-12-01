package me.m0dii.mixin;

import me.m0dii.modules.freecam.CameraUtils;
import me.m0dii.modules.instantbreak.InstantBreakModule;
import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.EntityHitResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(MultiPlayerGameMode.class)
public class ClientPlayerInteractionManagerMixin {

    @Shadow
    private int destroyDelay;

    @Inject(method = "continueDestroyBlock", at = @At("HEAD"), cancellable = true)
    private void handleInstantBreak(BlockPos pos, Direction side, CallbackInfoReturnable<Boolean> cir) {
        if (InstantBreakModule.INSTANCE.isEnabled()) {
            this.destroyDelay = 0;
        }

        if (CameraUtils.shouldPreventPlayerInputs()) {
            cir.setReturnValue(true);
        }
    }

    // With the camera detached (freecam, camera paths) the crosshair can rest on your own player. Servers kick
    // clients that attack or interact with themselves, so those packets are never sent.
    @Inject(method = "attack", at = @At("HEAD"), cancellable = true)
    private void preventSelfAttack(Player player, Entity target, CallbackInfo ci) {
        if (target == player) {
            ci.cancel();
        }
    }

    @Inject(method = "interact", at = @At("HEAD"), cancellable = true)
    private void preventSelfInteraction(Player player, Entity target, EntityHitResult hitResult, InteractionHand hand,
                                        CallbackInfoReturnable<InteractionResult> cir) {
        if (target == player) {
            cir.setReturnValue(InteractionResult.PASS);
        }
    }
}
