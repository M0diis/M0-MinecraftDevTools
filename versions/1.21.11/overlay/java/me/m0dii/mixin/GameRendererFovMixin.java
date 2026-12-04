package me.m0dii.mixin;

import me.m0dii.modules.freecam.CameraEntity;
import me.m0dii.modules.freecam.FreecamModule;
import me.m0dii.modules.zoom.ZoomModule;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** 1.21.11: the field of view is worked out by the game renderer (26.x: by the camera). */
@Mixin(GameRenderer.class)
public abstract class GameRendererFovMixin {
    @Inject(method = "getFov", at = @At("HEAD"), cancellable = true)
    private void applyZoom(Camera camera, float partialTicks, boolean useFovSetting, CallbackInfoReturnable<Float> callback) {
        if (ZoomModule.INSTANCE.isHeld()) callback.setReturnValue(ZoomModule.INSTANCE.getZoomFov());
        else if (FreecamModule.INSTANCE.isEnabled() || CameraEntity.hasController())
            callback.setReturnValue(Minecraft.getInstance().options.fov().get().floatValue());
    }
}
