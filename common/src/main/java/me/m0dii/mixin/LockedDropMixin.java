package me.m0dii.mixin;

import me.m0dii.modules.inventorytools.InventoryToolsModule;
import net.minecraft.client.player.LocalPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** The drop key does nothing while a locked hotbar slot is held. */
@Mixin(LocalPlayer.class)
public class LockedDropMixin {
    @Inject(method = "canDropItems", at = @At("HEAD"), cancellable = true)
    private void m0dev$keepLockedItem(CallbackInfoReturnable<Boolean> cir) {
        if (InventoryToolsModule.isLocked(((LocalPlayer) (Object) this).getInventory().getSelectedSlot())) {
            cir.setReturnValue(false);
        }
    }
}
