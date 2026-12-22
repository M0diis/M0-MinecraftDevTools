package me.m0dii.mixin;

import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.Inject;
import me.m0dii.utils.ModConfig;
import me.m0dii.gui.theme.Theme;
import me.m0dii.gui.theme.Notices;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import me.m0dii.gui.theme.Motion;
import me.m0dii.gui.theme.ThemedScreen;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** The mod's screens rise into place when they open. The background stays put; only the contents move. */
@Mixin(Screen.class)
public class ScreenEntranceMixin {
    @Inject(method = "extractRenderStateWithTooltipAndSubtitles", at = @At("TAIL"))
    private void m0dev$notices(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta, CallbackInfo ci) {
        Screen screen = (Screen) (Object) this;
        Notices.draw(graphics, screen.width, screen.height);
    }

    @WrapOperation(
            method = "extractRenderStateWithTooltipAndSubtitles",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/screens/Screen;extractRenderState(Lnet/minecraft/client/gui/GuiGraphicsExtractor;IIF)V")
    )
    private void m0dev$enter(Screen screen, GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta,
                             Operation<Void> original) {
        Theme.useAccent(ModConfig.accentColour);
        float in = screen instanceof ThemedScreen ? Motion.enter(screen, 0.18f) : 1;
        if (in >= 1) {
            original.call(screen, graphics, mouseX, mouseY, delta);
            return;
        }
        graphics.pose().pushMatrix();
        graphics.pose().translate(0, Math.round((1 - in) * 10));
        try {
            original.call(screen, graphics, mouseX, mouseY, delta);
        } finally {
            graphics.pose().popMatrix();
        }
    }
}
