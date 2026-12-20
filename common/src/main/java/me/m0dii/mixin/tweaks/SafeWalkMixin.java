package me.m0dii.mixin.tweaks;

import me.m0dii.modules.tweaks.TweaksModule;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Safe Walk: your player stops at ledges as if sneaking, at walking speed. */
@Mixin(Player.class)
public class SafeWalkMixin {
    @Inject(method = "isStayingOnGroundSurface", at = @At("HEAD"), cancellable = true)
    private void m0$stopAtLedges(CallbackInfoReturnable<Boolean> cir) {
        if ((Object) this instanceof LocalPlayer && TweaksModule.INSTANCE.safeWalk()) {
            cir.setReturnValue(true);
        }
    }
}
