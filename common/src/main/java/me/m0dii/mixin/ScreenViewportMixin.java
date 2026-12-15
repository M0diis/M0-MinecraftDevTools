package me.m0dii.mixin;

import me.m0dii.layout.ClientViewport;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.Screen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/**
 * The chat screen builds its input box from the screen size, which is the whole window. With the client layout on it
 * must be laid out for the game view instead, or the input line ends up on a margin.
 */
@Mixin(Screen.class)
public abstract class ScreenViewportMixin {
    @ModifyVariable(method = {"init(II)V", "resize(II)V"}, at = @At("HEAD"), argsOnly = true, ordinal = 0)
    private int m0dev$layoutWidth(int width) {
        ClientViewport.Rect view = (Object) this instanceof ChatScreen ? ClientViewport.guiRect() : null;
        return view != null ? view.width() : width;
    }

    @ModifyVariable(method = {"init(II)V", "resize(II)V"}, at = @At("HEAD"), argsOnly = true, ordinal = 1)
    private int m0dev$layoutHeight(int height) {
        ClientViewport.Rect view = (Object) this instanceof ChatScreen ? ClientViewport.guiRect() : null;
        return view != null ? view.height() : height;
    }
}
