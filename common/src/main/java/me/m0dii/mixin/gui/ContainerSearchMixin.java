package me.m0dii.mixin.gui;

import com.mojang.blaze3d.platform.InputConstants;
import me.m0dii.modules.containersearch.ContainerSearchModule;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.world.inventory.Slot;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** The search box of {@link ContainerSearchModule}. The creative inventory has a search of its own. */
@Mixin(AbstractContainerScreen.class)
public abstract class ContainerSearchMixin extends Screen {
    @Shadow
    protected int leftPos;
    @Shadow
    protected int topPos;
    @Shadow
    @org.spongepowered.asm.mixin.Final
    protected int imageWidth;

    @Unique
    private EditBox m0dev$search;

    private ContainerSearchMixin() {
        super(null);
    }

    @Inject(method = "init", at = @At("TAIL"))
    private void m0dev$forgetSearch(CallbackInfo ci) {
        // The screen's widgets are cleared before init, so a kept box would no longer be on the screen.
        m0dev$search = null;
    }

    @Inject(method = "keyPressed", at = @At("HEAD"), cancellable = true)
    private void m0dev$onSearchKey(KeyEvent event, CallbackInfoReturnable<Boolean> cir) {
        if (!ContainerSearchModule.INSTANCE.isEnabled()
                || (Object) this instanceof CreativeModeInventoryScreen) {
            return;
        }
        if (event.input() == InputConstants.KEY_F && event.hasControlDown()) {
            if (m0dev$search == null) {
                m0dev$search = new EditBox(this.font, 90, 14, Component.literal("Search items"));
                m0dev$search.setHint(Component.literal("Search"));
                this.addRenderableWidget(m0dev$search);
            }
            m0dev$place();
            this.setFocused(m0dev$search);
            cir.setReturnValue(true);
        } else if (m0dev$search != null && m0dev$search.isFocused()) {
            if (event.input() == InputConstants.KEY_ESCAPE) {
                this.removeWidget(m0dev$search);
                m0dev$search = null;
                this.setFocused(null);
            } else {
                // Keeps the inventory key and hotbar numbers from acting while they are being typed.
                m0dev$search.keyPressed(event);
            }
            cir.setReturnValue(true);
        }
    }

    @Unique
    private void m0dev$place() {
        m0dev$search.setPosition(leftPos + imageWidth - m0dev$search.getWidth(), Math.max(2, topPos - 16));
    }

    @Inject(method = "extractSlot", at = @At("TAIL"))
    private void m0dev$dimOtherSlots(GuiGraphicsExtractor graphics, Slot slot, int mouseX, int mouseY, CallbackInfo ci) {
        if (m0dev$search == null) {
            return;
        }
        m0dev$place(); // the recipe book moves the panel
        String query = m0dev$search.getValue();
        if (!query.isBlank() && !ContainerSearchModule.matches(slot.getItem(), query)) {
            graphics.fill(slot.x, slot.y, slot.x + 16, slot.y + 16, 0xC0101010);
        }
    }
}
