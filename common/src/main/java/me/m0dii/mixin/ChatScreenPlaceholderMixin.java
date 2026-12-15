package me.m0dii.mixin;

import me.m0dii.modules.macros.ChatPlaceholders;
import me.m0dii.modules.macros.PlaceholderAssist;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Our placeholders in chat: coloured while typing, suggested after "{", previewed, and expanded on send. */
@Mixin(ChatScreen.class)
public abstract class ChatScreenPlaceholderMixin extends Screen {
    @Shadow
    protected EditBox input;


    @Unique
    private PlaceholderAssist m0dev$assist;

    protected ChatScreenPlaceholderMixin(Component title) {
        super(title);
    }

    @Inject(method = "init", at = @At("TAIL"))
    private void m0dev$attach(CallbackInfo ci) {
        this.m0dev$assist = new PlaceholderAssist(this.input, () -> this.input.getValue().startsWith("/") ? new int[]{this.width, this.input.getY() - 4, 0, 0} : null);
    }

    @ModifyVariable(method = "handleChatInput", at = @At("HEAD"), argsOnly = true)
    private String m0dev$expandPlaceholders(String message) {
        return ChatPlaceholders.expand(Minecraft.getInstance(), message);
    }

    @Inject(method = "keyPressed", at = @At("HEAD"), cancellable = true)
    private void m0dev$suggestionKeys(KeyEvent event, CallbackInfoReturnable<Boolean> cir) {
        if (this.m0dev$assist != null && this.m0dev$assist.keyPressed(event.input())) {
            cir.setReturnValue(true);
        }
    }

    @Inject(method = "extractRenderState", at = @At("TAIL"))
    private void m0dev$drawAssist(GuiGraphicsExtractor context, int mouseX, int mouseY, float delta, CallbackInfo ci) {
        if (this.m0dev$assist == null) {
            return;
        }
        boolean suggesting = !this.m0dev$assist.suggestions().isEmpty();
        this.m0dev$assist.renderSuggestions(context, this.font, true);
        String resolved = this.m0dev$assist.preview();
        if (resolved != null) {
            String preview = "\u2192 " + resolved;
            int w = Math.min(this.width - 8, this.font.width(preview) + 6);
            int y = this.input.getY() - 14 - (suggesting ? 12 * this.m0dev$assist.suggestions().size() + 6 : 0);
            context.fill(2, y - 2, 2 + w, y + 10, 0xC0000000);
            context.text(this.font, this.font.plainSubstrByWidth(preview, w - 4), 4, y, 0xFF8CFF8C, false);
        }
    }
}
