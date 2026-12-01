package me.m0dii.mixin;

import me.m0dii.modules.metrics.Metrics;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.game.ClientboundSetTimePacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ClientPacketListener.class)
public class ClientPacketListenerTimeMixin {
    @Inject(method = "handleSetTime", at = @At("HEAD"))
    private void m0$serverTime(ClientboundSetTimePacket packet, CallbackInfo ci) {
        // Runs on the network thread first and then again on the client thread.
        if (Minecraft.getInstance().isSameThread()) {
            Metrics.onServerTime(packet.gameTime());
        }
    }
}
