package me.m0dii.mixin.gui;

import com.mojang.blaze3d.platform.InputConstants;
import me.m0dii.modules.inventorytools.InventoryActions;
import me.m0dii.modules.inventorytools.InventoryToolsModule;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.ArrayList;
import java.util.List;

/** The buttons, slot locks and middle-click sorting of {@link InventoryToolsModule}. */
@Mixin(AbstractContainerScreen.class)
public abstract class InventoryToolsMixin extends Screen {
    @Shadow
    protected int leftPos;
    @Shadow
    protected int topPos;
    @Shadow
    protected Slot hoveredSlot;
    @Shadow
    @Final
    protected AbstractContainerMenu menu;

    @Unique
    private final List<Button> m0dev$buttons = new ArrayList<>();

    private InventoryToolsMixin() {
        super(null);
    }

    @Inject(method = "init", at = @At("TAIL"))
    private void m0dev$addButtons(CallbackInfo ci) {
        m0dev$buttons.clear();
        InventoryToolsModule tools = InventoryToolsModule.INSTANCE;
        boolean storage = InventoryActions.isStorage(menu);
        if (!tools.isEnabled() || !tools.buttons() || !(storage || (Object) this instanceof InventoryScreen)
                || Minecraft.getInstance().player == null || Minecraft.getInstance().player.isSpectator()) {
            return;
        }
        m0dev$button("Sort", storage ? "Sort this container" : "Sort your inventory",
                () -> InventoryActions.sort(menu, !storage));
        if (storage) {
            m0dev$button("Store", "Put away everything the container already holds some of",
                    () -> InventoryActions.store(menu));
            m0dev$button("Take", "Take everything", () -> InventoryActions.takeAll(menu));
        }
        m0dev$place();
    }

    @Unique
    private void m0dev$button(String label, String tooltip, Runnable action) {
        Button button = Button.builder(Component.literal(label), pressed -> action.run())
                .size(36, 14)
                .tooltip(Tooltip.create(Component.literal(tooltip)))
                .build();
        m0dev$buttons.add(this.addRenderableWidget(button));
    }

    @Unique
    private void m0dev$place() {
        for (int i = 0; i < m0dev$buttons.size(); i++) {
            m0dev$buttons.get(i).setPosition(leftPos + i * 38, Math.max(2, topPos - 16));
        }
    }

    @Inject(method = "extractSlot", at = @At("TAIL"))
    private void m0dev$markLocked(GuiGraphicsExtractor graphics, Slot slot, int mouseX, int mouseY, CallbackInfo ci) {
        m0dev$place(); // the recipe book moves the panel
        if (InventoryToolsModule.isLocked(slot)) {
            graphics.fill(slot.x, slot.y, slot.x + 5, slot.y + 1, 0xFFFFCC55);
            graphics.fill(slot.x, slot.y, slot.x + 1, slot.y + 5, 0xFFFFCC55);
        }
    }

    @Inject(method = "mouseClicked", at = @At("HEAD"), cancellable = true)
    private void m0dev$lockOrSort(MouseButtonEvent click, boolean doubled, CallbackInfoReturnable<Boolean> cir) {
        InventoryToolsModule tools = InventoryToolsModule.INSTANCE;
        if (!tools.isEnabled() || hoveredSlot == null || (Object) this instanceof CreativeModeInventoryScreen) {
            return;
        }
        boolean playerSlot = hoveredSlot.container instanceof net.minecraft.world.entity.player.Inventory;
        if (click.button() == InputConstants.MOUSE_BUTTON_LEFT && click.hasAltDown() && playerSlot) {
            tools.toggleLock(hoveredSlot);
            cir.setReturnValue(true);
        } else if (click.button() == InputConstants.MOUSE_BUTTON_MIDDLE && tools.middleClickSort()
                && Minecraft.getInstance().player != null && !Minecraft.getInstance().player.hasInfiniteMaterials()
                && (playerSlot || InventoryActions.isStorage(menu))) {
            InventoryActions.sort(menu, playerSlot);
            cir.setReturnValue(true);
        }
    }

    @Inject(method = "keyPressed", at = @At("HEAD"), cancellable = true)
    private void m0dev$keepLockedItems(KeyEvent event, CallbackInfoReturnable<Boolean> cir) {
        if (hoveredSlot != null && InventoryToolsModule.isLocked(hoveredSlot)
                && Minecraft.getInstance().options.keyDrop.matches(event)) {
            cir.setReturnValue(true);
        }
    }
}
