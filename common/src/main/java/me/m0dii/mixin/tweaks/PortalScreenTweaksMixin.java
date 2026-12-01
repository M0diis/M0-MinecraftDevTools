package me.m0dii.mixin.tweaks;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import me.m0dii.modules.tweaks.TweaksModule;
import net.minecraft.client.player.LocalPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Lets screens stay open (and be opened) while standing in a nether portal. */
@Mixin(LocalPlayer.class)
public class PortalScreenTweaksMixin {

    @ModifyExpressionValue(method = "handlePortalTransitionEffect",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/screens/Screen;isAllowedInPortal()Z"))
    private boolean m0$keepScreen(boolean allowed) {
        return allowed || TweaksModule.INSTANCE.disablePortalScreenClosing();
    }
}
