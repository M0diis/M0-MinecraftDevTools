package me.m0dii.mixin;

import me.m0dii.modules.schematics.SchematicPlacementScreen;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * NeoForge reports in-game keys as released while any screen is open. The keys that the schematic adjust screen holds
 * down must still move the player.
 */
@Mixin(KeyMapping.class)
public class KeyMappingPlacementMoveMixin {

    @Shadow
    private boolean isDown;

    @Inject(method = "isDown", at = @At("RETURN"), cancellable = true)
    private void m0dev$moveWhileAdjusting(CallbackInfoReturnable<Boolean> cir) {
        if (this.isDown && !cir.getReturnValueZ() && Minecraft.getInstance() != null
                && Minecraft.getInstance().gui != null
                && Minecraft.getInstance().gui.screen() instanceof SchematicPlacementScreen) {
            cir.setReturnValue(true);
        }
    }
}
