package me.m0dii.mixin.tweaks;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import me.m0dii.modules.tweaks.CreativeNoClip;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Keeps the world visible while the camera is inside a block. */
@Mixin(Camera.class)
public class CameraNoClipMixin {

    @ModifyExpressionValue(method = "extractRenderState",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/player/LocalPlayer;isSpectator()Z"))
    private boolean m0$noClip(boolean spectator) {
        return spectator || Minecraft.getInstance().player != null
                && CreativeNoClip.isActive(Minecraft.getInstance().player);
    }
}
