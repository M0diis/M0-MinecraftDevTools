package me.m0dii.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import me.m0dii.modules.map.MobIcons;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Lets the minimap learn which model goes with which mob texture. */
@Mixin(LivingEntityRenderer.class)
public abstract class MapMobIconMixin {
    @SuppressWarnings({"unchecked", "rawtypes"})
    @Inject(method = "submit(Lnet/minecraft/client/renderer/entity/state/LivingEntityRenderState;"
            + "Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;"
            + "Lnet/minecraft/client/renderer/state/level/CameraRenderState;)V", at = @At("HEAD"))
    private void m0dev$observeModel(LivingEntityRenderState state, PoseStack poseStack, SubmitNodeCollector collector,
                                    CameraRenderState camera, CallbackInfo ci) {
        MobIcons.observe((LivingEntityRenderer) (Object) this, state);
    }
}
