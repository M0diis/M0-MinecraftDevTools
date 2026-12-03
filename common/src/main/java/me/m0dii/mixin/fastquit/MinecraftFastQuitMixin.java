package me.m0dii.mixin.fastquit;

import me.m0dii.modules.fastquit.FastQuitManager;
import net.minecraft.client.Minecraft;
import net.minecraft.client.server.IntegratedServer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Minecraft.class)
public abstract class MinecraftFastQuitMixin {
    /** Leaving a world waits for its server to stop; say it already has, and let it finish on its own. */
    @Redirect(method = "disconnect(Lnet/minecraft/client/gui/screens/Screen;ZZ)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/server/IntegratedServer;isShutdown()Z"))
    private boolean m0dev$doNotWaitForSave(IntegratedServer server) {
        if (!FastQuitManager.active()) {
            return server.isShutdown();
        }
        if (!server.isShutdown()) {
            FastQuitManager.leave(server);
        }
        return true;
    }

    /** Closing the game must not cut a save short. */
    @Inject(method = "exitWorldAndClose", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/Minecraft;disconnectWithProgressScreen()V", shift = At.Shift.AFTER))
    private void m0dev$waitForSavesOnExit(CallbackInfo ci) {
        FastQuitManager.exit();
    }
}
