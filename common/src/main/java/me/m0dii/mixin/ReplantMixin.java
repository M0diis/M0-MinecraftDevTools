package me.m0dii.mixin;

import me.m0dii.modules.autoreplant.AutoReplantModule;
import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Lets Auto Replant see a crop before it is broken, and keeps what it has just planted. */
@Mixin(MultiPlayerGameMode.class)
public class ReplantMixin {
    @Inject(method = "destroyBlock", at = @At("HEAD"))
    private void m0dev$rememberCrop(BlockPos pos, CallbackInfoReturnable<Boolean> cir) {
        AutoReplantModule.INSTANCE.beforeBreak(pos);
    }

    @Inject(method = {"startDestroyBlock", "continueDestroyBlock"}, at = @At("HEAD"), cancellable = true)
    private void m0dev$keepSprout(BlockPos pos, Direction direction, CallbackInfoReturnable<Boolean> cir) {
        if (AutoReplantModule.INSTANCE.isProtected(pos)) {
            cir.setReturnValue(false);
        }
    }
}
