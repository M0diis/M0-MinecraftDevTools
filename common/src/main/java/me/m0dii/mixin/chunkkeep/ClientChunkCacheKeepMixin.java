package me.m0dii.mixin.chunkkeep;

import me.m0dii.modules.chunkkeep.KeepChunksModule;
import net.minecraft.client.multiplayer.ClientChunkCache;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ClientChunkCache.class)
public abstract class ClientChunkCacheKeepMixin {
    /** The cache holds as many chunks as the server sends; make room for the ones we keep. */
    @Inject(method = "calculateStorageRange", at = @At("RETURN"), cancellable = true)
    private static void m0dev$roomToKeep(int viewRange, CallbackInfoReturnable<Integer> cir) {
        int keep = KeepChunksModule.radius();
        if (keep > 0) {
            cir.setReturnValue(Math.max(cir.getReturnValueI(), keep + 3));
        }
    }
}
