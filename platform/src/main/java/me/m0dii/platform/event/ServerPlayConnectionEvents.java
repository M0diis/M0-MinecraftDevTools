package me.m0dii.platform.event;

import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;

public final class ServerPlayConnectionEvents {
    public static final Event<Connection> JOIN = new Event<>();
    public static final Event<Connection> DISCONNECT = new Event<>();

    private ServerPlayConnectionEvents() {
    }

    public static void fire(Event<Connection> event, ServerGamePacketListenerImpl handler, MinecraftServer server) {
        for (Connection listener : event.listeners()) {
            listener.on(handler, server);
        }
    }

    @FunctionalInterface
    public interface Connection {
        void on(ServerGamePacketListenerImpl handler, MinecraftServer server);
    }
}
