package me.m0dii.mixin.gui;

import me.m0dii.modules.clickgui.ModuleBrowserScreen;
import me.m0dii.utils.ModConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Puts a button that opens the module browser in the corner of the pause menu. */
@Mixin(PauseScreen.class)
public class PauseScreenMixin extends Screen {

    private PauseScreenMixin() {
        super(null);
    }

    @Inject(at = @At("TAIL"), method = "init")
    private void m0dev$addModulesButton(CallbackInfo ci) {
        if (ModConfig.pauseMenuButton && ((PauseScreen) (Object) this).showsPauseMenu()) {
            this.addRenderableWidget(Button.builder(Component.literal("M0 Tools"),
                            button -> Minecraft.getInstance().gui.setScreen(new ModuleBrowserScreen(this)))
                    .bounds(4, 4, 64, 20)
                    .build());
        }
    }
}
