package me.m0dii.mixin;

import me.m0dii.modules.schematics.EasyPlaceModule;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Minecraft.class)
public class MinecraftEasyPlaceMixin {
    @Inject(method = "startUseItem", at = @At("HEAD"), cancellable = true)
    private void m0$easyPlace(CallbackInfo ci) {
        if (EasyPlaceModule.INSTANCE.handleUse()) {
            ci.cancel();
        }
    }
}
