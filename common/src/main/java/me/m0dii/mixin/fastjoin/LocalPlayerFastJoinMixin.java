package me.m0dii.mixin.fastjoin;

import me.m0dii.modules.fastjoin.FastJoinModule;
import net.minecraft.client.player.LocalPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LocalPlayer.class)
public class LocalPlayerFastJoinMixin {
    // While the world loads around the player they do not move, fall or send movement, as if the game were paused.
    @Inject(method = "tick", at = @At("HEAD"), cancellable = true)
    private void m0dev$holdWhileLoading(CallbackInfo ci) {
        if (FastJoinModule.INSTANCE.frozen()) {
            ci.cancel();
        }
    }
}
