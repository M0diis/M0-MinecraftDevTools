package me.m0dii.platform.services;

import me.m0dii.platform.network.ClientPlayNetworking;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

public interface ClientNetworkService {
    <T extends CustomPacketPayload> void registerClientReceiver(CustomPacketPayload.Type<T> type,
                                                                ClientPlayNetworking.PlayPayloadHandler<T> handler);

    void sendToServer(CustomPacketPayload payload);

    /** Whether the connected server accepts this payload channel; false when not connected. */
    boolean canSendToServer(Identifier channel);
}
