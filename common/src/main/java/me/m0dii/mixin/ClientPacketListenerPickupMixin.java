package me.m0dii.mixin;

import me.m0dii.modules.pickup.ItemPickupNotifierModule;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.game.ClientboundTakeItemEntityPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ClientPacketListener.class)
public class ClientPacketListenerPickupMixin {
    @Inject(method = "handleTakeItemEntity", at = @At("HEAD"))
    private void m0$notifyPickup(ClientboundTakeItemEntityPacket packet, CallbackInfo ci) {
        // The packet arrives on the network thread first and is then run again on the client thread. Vanilla removes
        // the entity further down, so it can still be looked up here.
        if (Minecraft.getInstance().isSameThread()) {
            ItemPickupNotifierModule.INSTANCE.onPickup(packet);
        }
    }
}
