package me.m0dii.neoforge.platform;

import me.m0dii.platform.network.ServerPlayNetworking;
import me.m0dii.platform.services.NetworkService;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

/** NeoForge registers payloads in one event, so declarations made during initialisation are queued until then. */
public final class NeoForgeNetworkService implements NetworkService {
    private static final String PROTOCOL_VERSION = "1";

    private static final List<Consumer<PayloadRegistrar>> REGISTRATIONS = new ArrayList<>();
    private static final Map<CustomPacketPayload.Type<?>, ServerPlayNetworking.PlayPayloadHandler<?>> SERVER_RECEIVERS =
            new ConcurrentHashMap<>();

    public static void onRegisterPayloads(RegisterPayloadHandlersEvent event) {
        // Optional: vanilla clients and servers without the mod must still be able to connect.
        PayloadRegistrar registrar = event.registrar(PROTOCOL_VERSION).optional();
        REGISTRATIONS.forEach(registration -> registration.accept(registrar));
    }

    @Override
    public synchronized <T extends CustomPacketPayload> void registerServerbound(
            CustomPacketPayload.Type<T> type, StreamCodec<? super RegistryFriendlyByteBuf, T> codec) {
        REGISTRATIONS.add(registrar -> registrar.playToServer(type, codec, (payload, context) -> {
            ServerPlayNetworking.PlayPayloadHandler<T> handler = serverReceiver(type);
            if (handler != null && context.player() instanceof ServerPlayer player) {
                handler.receive(payload, new ServerPlayNetworking.Context(player.level().getServer(), player));
            }
        }));
    }

    @Override
    public synchronized <T extends CustomPacketPayload> void registerClientbound(
            CustomPacketPayload.Type<T> type, StreamCodec<? super RegistryFriendlyByteBuf, T> codec) {
        REGISTRATIONS.add(registrar -> registrar.playToClient(type, codec));
        NeoForgeClientboundTypes.add(type);
    }

    @Override
    public <T extends CustomPacketPayload> void registerServerReceiver(
            CustomPacketPayload.Type<T> type, ServerPlayNetworking.PlayPayloadHandler<T> handler) {
        SERVER_RECEIVERS.put(type, handler);
    }

    @SuppressWarnings("unchecked")
    private static <T extends CustomPacketPayload> ServerPlayNetworking.PlayPayloadHandler<T> serverReceiver(
            CustomPacketPayload.Type<T> type) {
        return (ServerPlayNetworking.PlayPayloadHandler<T>) SERVER_RECEIVERS.get(type);
    }

    @Override
    public void sendToPlayer(ServerPlayer player, CustomPacketPayload payload) {
        PacketDistributor.sendToPlayer(player, payload);
    }

    @Override
    public boolean canSendToPlayer(ServerPlayer player, CustomPacketPayload.Type<?> type) {
        return player.connection != null && player.connection.hasChannel(type);
    }
}
