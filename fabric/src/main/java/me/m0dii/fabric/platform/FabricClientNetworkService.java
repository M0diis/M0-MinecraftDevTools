package me.m0dii.fabric.platform;

import me.m0dii.platform.network.ClientPlayNetworking;
import me.m0dii.platform.services.ClientNetworkService;
import net.minecraft.client.Minecraft;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

public final class FabricClientNetworkService implements ClientNetworkService {
    @Override
    public <T extends CustomPacketPayload> void registerClientReceiver(CustomPacketPayload.Type<T> type,
                                                                       ClientPlayNetworking.PlayPayloadHandler<T> handler) {
        net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.registerGlobalReceiver(type, (payload, context) ->
                handler.receive(payload, new ClientPlayNetworking.Context(context.client())));
    }

    @Override
    public void sendToServer(CustomPacketPayload payload) {
        net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.send(payload);
    }

    @Override
    public boolean canSendToServer(Identifier channel) {
        // Fabric throws when asked outside of a world.
        return Minecraft.getInstance().getConnection() != null
                && net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.canSend(channel);
    }
}
