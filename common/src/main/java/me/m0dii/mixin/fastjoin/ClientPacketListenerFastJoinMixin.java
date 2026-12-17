package me.m0dii.mixin.fastjoin;

import me.m0dii.modules.fastjoin.FastJoinModule;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.gui.screens.LevelLoadingScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.LevelLoadTracker;
import net.minecraft.client.player.LocalPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ClientPacketListener.class)
public abstract class ClientPacketListenerFastJoinMixin {
    @Shadow
    private LevelLoadTracker levelLoadTracker;

    // Joining a world: skip the loading screen and let the module hold the player until the ground is ready. Portals
    // keep their own transition screens.
    @Inject(method = "startWaitingForNewLevel", at = @At("HEAD"), cancellable = true)
    private void m0dev$fastJoin(LocalPlayer player, ClientLevel level, LevelLoadingScreen.Reason reason,
                                CallbackInfo ci) {
        if (reason != LevelLoadingScreen.Reason.OTHER) {
            return;
        }
        if (this.levelLoadTracker == null) {
            this.levelLoadTracker = new LevelLoadTracker();
        }
        if (FastJoinModule.INSTANCE.begin(this.levelLoadTracker, player, level)) {
            // Vanilla replaces the "Joining world..." connect screen with the loading screen; since we skip that
            // swap, the connect screen would otherwise stay up forever over the running world.
            Screen current = Minecraft.getInstance().gui.screen();
            if (current instanceof LevelLoadingScreen || current instanceof ConnectScreen) {
                Minecraft.getInstance().setScreenAndShow(null);
            }
            ci.cancel();
        }
    }
}
