package me.m0dii.mixin.gui;

import com.mojang.blaze3d.platform.InputConstants;
import me.m0dii.modules.recipes.RecipeLookupModule;
import me.m0dii.modules.recipes.RecipeScreen;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.world.inventory.Slot;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** R over an item shows how it is made, U what it is used in. */
@Mixin(AbstractContainerScreen.class)
public abstract class RecipeKeysMixin extends Screen {
    @Shadow
    protected Slot hoveredSlot;

    private RecipeKeysMixin() {
        super(null);
    }

    @Inject(method = "keyPressed", at = @At("HEAD"), cancellable = true)
    private void m0dev$showRecipes(KeyEvent event, CallbackInfoReturnable<Boolean> cir) {
        boolean uses = event.input() == InputConstants.KEY_U;
        if ((uses || event.input() == InputConstants.KEY_R) && !event.hasControlDown()
                && RecipeLookupModule.INSTANCE.hoverKeys() && hoveredSlot != null && hoveredSlot.hasItem()
                && !(this.getFocused() instanceof EditBox)) {
            // Closing the recipes returns to the container, which stays open on the server meanwhile.
            Minecraft.getInstance().gui.setScreen(new RecipeScreen(this, hoveredSlot.getItem().getItem(), uses));
            cir.setReturnValue(true);
        }
    }
}
