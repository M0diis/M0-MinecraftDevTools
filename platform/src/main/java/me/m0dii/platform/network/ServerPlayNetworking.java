package me.m0dii.platform.network;

import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

public final class ServerPlayNetworking {
    private ServerPlayNetworking() {
    }

    public static <T extends CustomPacketPayload> void registerGlobalReceiver(CustomPacketPayload.Type<T> type,
                                                                              PlayPayloadHandler<T> handler) {
        NetworkServices.NETWORK.registerServerReceiver(type, handler);
    }

    /** Does nothing for players whose client did not declare the channel (vanilla, or without this mod). */
    public static void send(ServerPlayer player, CustomPacketPayload payload) {
        if (canSend(player, payload.type())) {
            NetworkServices.NETWORK.sendToPlayer(player, payload);
        }
    }

    public static boolean canSend(ServerPlayer player, CustomPacketPayload.Type<?> type) {
        return NetworkServices.NETWORK.canSendToPlayer(player, type);
    }

    public record Context(MinecraftServer server, ServerPlayer player) {
    }

    /** Invoked on the server thread. */
    @FunctionalInterface
    public interface PlayPayloadHandler<T extends CustomPacketPayload> {
        void receive(T payload, Context context);
    }
}
