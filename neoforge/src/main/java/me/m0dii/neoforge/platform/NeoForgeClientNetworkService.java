package me.m0dii.neoforge.platform;

import me.m0dii.platform.network.ClientPlayNetworking;
import me.m0dii.platform.services.ClientNetworkService;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;
import net.neoforged.neoforge.client.network.event.RegisterClientPayloadHandlersEvent;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

public final class NeoForgeClientNetworkService implements ClientNetworkService {
    private static final Map<CustomPacketPayload.Type<?>, ClientPlayNetworking.PlayPayloadHandler<?>> RECEIVERS =
            new ConcurrentHashMap<>();

    public static void onRegisterClientPayloadHandlers(RegisterClientPayloadHandlersEvent event) {
        NeoForgeClientboundTypes.all().forEach(type -> registerDispatcher(event, type));
    }

    private static <T extends CustomPacketPayload> void registerDispatcher(RegisterClientPayloadHandlersEvent event,
                                                                          CustomPacketPayload.Type<T> type) {
        event.register(type, (payload, context) -> {
            ClientPlayNetworking.PlayPayloadHandler<T> handler = receiver(type);
            if (handler != null) {
                handler.receive(payload, new ClientPlayNetworking.Context(Minecraft.getInstance()));
            }
        });
    }

    @SuppressWarnings("unchecked")
    private static <T extends CustomPacketPayload> ClientPlayNetworking.PlayPayloadHandler<T> receiver(
            CustomPacketPayload.Type<T> type) {
        return (ClientPlayNetworking.PlayPayloadHandler<T>) RECEIVERS.get(type);
    }

    @Override
    public <T extends CustomPacketPayload> void registerClientReceiver(
            CustomPacketPayload.Type<T> type, ClientPlayNetworking.PlayPayloadHandler<T> handler) {
        RECEIVERS.put(type, handler);
    }

    @Override
    public void sendToServer(CustomPacketPayload payload) {
        ClientPacketDistributor.sendToServer(payload);
    }

    @Override
    public boolean canSendToServer(Identifier channel) {
        ClientPacketListener connection = Minecraft.getInstance().getConnection();
        return connection != null && connection.hasChannel(channel);
    }
}
