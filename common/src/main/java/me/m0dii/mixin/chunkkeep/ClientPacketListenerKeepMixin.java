package me.m0dii.mixin.chunkkeep;

import me.m0dii.modules.chunkkeep.KeepChunksModule;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.game.ClientboundForgetLevelChunkPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ClientPacketListener.class)
public abstract class ClientPacketListenerKeepMixin {
    /** Ignore "forget this chunk" for chunks near enough. Only on the game thread, where the packet is handled. */
    @Inject(method = "handleForgetLevelChunk", at = @At("HEAD"), cancellable = true)
    private void m0dev$keep(ClientboundForgetLevelChunkPacket packet, CallbackInfo ci) {
        if (Minecraft.getInstance().isSameThread() && KeepChunksModule.shouldKeep(packet.pos())) {
            ci.cancel();
        }
    }
}
