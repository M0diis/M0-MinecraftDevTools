package me.m0dii.mixin.chunkkeep;

import me.m0dii.modules.worlddl.WorldDownloader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.game.ClientboundForgetLevelChunkPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = ClientPacketListener.class, priority = 900)
public abstract class ClientPacketListenerWorldDlMixin {
    /** The world downloader writes a chunk before the client lets go of it. */
    @Inject(method = "handleForgetLevelChunk", at = @At("HEAD"))
    private void m0dev$writeBeforeForget(ClientboundForgetLevelChunkPacket packet, CallbackInfo ci) {
        if (WorldDownloader.active() && Minecraft.getInstance().isSameThread()) {
            WorldDownloader.beforeForget(packet.pos());
        }
    }
}
