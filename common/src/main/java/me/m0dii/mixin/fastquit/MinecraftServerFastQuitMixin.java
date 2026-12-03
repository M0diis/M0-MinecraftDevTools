package me.m0dii.mixin.fastquit;

import me.m0dii.modules.fastquit.FastQuitManager;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.server.MinecraftServer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(MinecraftServer.class)
public abstract class MinecraftServerFastQuitMixin {
    @Inject(method = "onServerExit", at = @At("RETURN"))
    private void m0dev$savedAndGone(CallbackInfo ci) {
        if ((Object) this instanceof IntegratedServer server) {
            FastQuitManager.finished(server);
        }
    }
}
