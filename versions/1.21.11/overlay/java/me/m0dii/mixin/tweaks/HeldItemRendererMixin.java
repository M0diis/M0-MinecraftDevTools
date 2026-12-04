package me.m0dii.mixin.tweaks;

import com.mojang.blaze3d.vertex.PoseStack;
import me.m0dii.modules.tweaks.TweaksModule;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.ItemInHandRenderer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 1.21.11: the first person hands are drawn by the item in hand renderer (26.x: from a render state). */
@Mixin(ItemInHandRenderer.class)
public class HeldItemRendererMixin {
    @Inject(method = "renderArmWithItem", at = @At("HEAD"), cancellable = true)
    private void hideOffhandItem(AbstractClientPlayer player, float tickProgress, float pitch, InteractionHand hand,
                                 float swingProgress, ItemStack item, float equipProgress, PoseStack matrices,
                                 SubmitNodeCollector renderQueue, int light, CallbackInfo ci) {
        if (hand == InteractionHand.OFF_HAND && TweaksModule.INSTANCE.hideOffhandItem()) {
            ci.cancel();
        }
    }
}
