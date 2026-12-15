package me.m0dii.mixin;

import me.m0dii.layout.ClientDock;
import me.m0dii.layout.DockPanel;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.input.MouseButtonEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Lets the client layout's dock be used from the chat screen, where the cursor is free: hover and click rows, scroll
 * panels, and send a row's text (such as a recent command) into the chat box.
 */
@Mixin(ChatScreen.class)
public abstract class ChatScreenDockMixin {
    @Shadow
    public abstract void insertText(String text, boolean overwrite);

    @Inject(method = "mouseClicked", at = @At("HEAD"), cancellable = true)
    private void m0dev$dockClick(MouseButtonEvent click, boolean doubled, CallbackInfoReturnable<Boolean> cir) {
        DockPanel.ChatSink chat = text -> this.insertText(text, true);
        if (click.button() == com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT && ClientDock.click(click.x(), click.y(), chat)) {
            cir.setReturnValue(true);
        }
    }

    @Inject(method = "mouseScrolled", at = @At("HEAD"), cancellable = true)
    private void m0dev$dockScroll(double mouseX, double mouseY, double scrollX, double scrollY, CallbackInfoReturnable<Boolean> cir) {
        if (ClientDock.scroll(mouseX, mouseY, scrollY)) {
            cir.setReturnValue(true);
        }
    }
}
