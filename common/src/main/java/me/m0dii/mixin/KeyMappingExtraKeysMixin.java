package me.m0dii.mixin;

import com.mojang.blaze3d.platform.InputConstants;
import me.m0dii.utils.KeybindExtras;
import net.minecraft.client.KeyMapping;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.function.Consumer;

@Mixin(KeyMapping.class)
public abstract class KeyMappingExtraKeysMixin {
    /** A key press (or release) also reaches the actions that have this key as an extra key. */
    @Inject(method = "forAllKeyMappings", at = @At("HEAD"))
    private static void m0dev$extraKeys(InputConstants.Key key, Consumer<KeyMapping> consumer, CallbackInfo ci) {
        for (KeyMapping mapping : KeybindExtras.mappingsFor(key)) {
            consumer.accept(mapping);
        }
    }
}
