package me.m0dii.mixin.tweaks;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import me.m0dii.modules.tweaks.CreativeNoClip;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Treats a no-clipping player like a spectator where movement and pose are concerned. */
@Mixin(Player.class)
public class PlayerNoClipMixin {

    // Both calls in tick(): the one that sets noPhysics and the one that keeps the player off the ground.
    @ModifyExpressionValue(method = {"tick", "updatePlayerPose"},
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/player/Player;isSpectator()Z"))
    private boolean m0$noClip(boolean spectator) {
        return spectator || CreativeNoClip.isActive((Player) (Object) this);
    }
}
