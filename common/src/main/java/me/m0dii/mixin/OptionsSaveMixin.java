package me.m0dii.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import me.m0dii.modules.fullbright.FullbrightModule;
import net.minecraft.client.Options;
import org.spongepowered.asm.mixin.Mixin;

@Mixin(Options.class)
public abstract class OptionsSaveMixin {
    /** Fullbright's gamma is outside what options.txt accepts, so the player's own brightness is what gets saved. */
    @WrapMethod(method = "save")
    private void m0dev$saveOwnBrightness(Operation<Void> original) {
        FullbrightModule.INSTANCE.setSavingOptions(true);
        try {
            original.call();
        } finally {
            FullbrightModule.INSTANCE.setSavingOptions(false);
        }
    }
}
