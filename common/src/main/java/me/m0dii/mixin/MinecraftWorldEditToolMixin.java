package me.m0dii.mixin;

import me.m0dii.modules.worldedit.WorldEditClientOps;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Lets WorldEdit brushes and tools take clicks made with a bound item. */
@Mixin(value = Minecraft.class, priority = 500)
public class MinecraftWorldEditToolMixin {
    @Inject(method = "startUseItem", at = @At("HEAD"), cancellable = true)
    private void m0$worldEditUse(CallbackInfo ci) {
        if (WorldEditClientOps.handleClick(false)) {
            ci.cancel();
        }
    }

    /** Runs before the vanilla pick-block, so a middle click on a selection face resizes it instead. */
    @Inject(method = "handleKeybinds", at = @At("HEAD"))
    private void m0$worldEditFaceDrag(CallbackInfo ci) {
        WorldEditClientOps.beginFaceDrag();
    }

    @Inject(method = "startAttack", at = @At("HEAD"), cancellable = true)
    private void m0$worldEditAttack(CallbackInfoReturnable<Boolean> cir) {
        if (WorldEditClientOps.handleClick(true)) {
            cir.setReturnValue(false);
        }
    }
}
