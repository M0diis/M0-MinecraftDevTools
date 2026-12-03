package me.m0dii.mixin.chunkkeep;

import me.m0dii.modules.chunkkeep.KeepChunksModule;
import net.minecraft.client.Options;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Options.class)
public abstract class OptionsKeepMixin {
    /** The server's view distance caps what the game draws; with kept chunks, draw what you asked for. */
    @Inject(method = "getEffectiveRenderDistance", at = @At("RETURN"), cancellable = true)
    private void m0dev$ownDistance(CallbackInfoReturnable<Integer> cir) {
        int keep = KeepChunksModule.radius();
        if (keep > 0) {
            int own = ((Options) (Object) this).renderDistance().get();
            cir.setReturnValue(Math.max(cir.getReturnValueI(), Math.min(own, keep)));
        }
    }
}
