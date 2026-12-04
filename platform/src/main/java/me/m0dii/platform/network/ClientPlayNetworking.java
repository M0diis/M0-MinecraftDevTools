package me.m0dii.platform.network;

import me.m0dii.platform.Services;
import me.m0dii.platform.services.ClientNetworkService;
import net.minecraft.client.Minecraft;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

public final class ClientPlayNetworking {
    private ClientPlayNetworking() {
    }

    private static final class Holder {
        private static final ClientNetworkService SERVICE = Services.load(ClientNetworkService.class);
    }

    public static <T extends CustomPacketPayload> void registerGlobalReceiver(CustomPacketPayload.Type<T> type,
                                                                              PlayPayloadHandler<T> handler) {
        Holder.SERVICE.registerClientReceiver(type, handler);
    }

    /** Does nothing when the server did not declare the channel (vanilla, or without this mod). */
    public static void send(CustomPacketPayload payload) {
        if (canSend(payload.type())) {
            Holder.SERVICE.sendToServer(payload);
        }
    }

    public static boolean canSend(Identifier channel) {
        return Holder.SERVICE.canSendToServer(channel);
    }

    public static boolean canSend(CustomPacketPayload.Type<?> type) {
        return canSend(type.id());
    }

    public record Context(Minecraft client) {
    }

    /** Invoked on the client thread. */
    @FunctionalInterface
    public interface PlayPayloadHandler<T extends CustomPacketPayload> {
        void receive(T payload, Context context);
    }
}
