package me.m0dii.platform.event;

import net.minecraft.server.MinecraftServer;

public final class ServerLifecycleEvents {
    public static final Event<ServerEvent> SERVER_STARTED = new Event<>();
    public static final Event<ServerEvent> SERVER_STOPPING = new Event<>();
    public static final Event<ServerEvent> SERVER_STOPPED = new Event<>();

    private ServerLifecycleEvents() {
    }

    public static void fire(Event<ServerEvent> event, MinecraftServer server) {
        for (ServerEvent listener : event.listeners()) {
            listener.on(server);
        }
    }

    @FunctionalInterface
    public interface ServerEvent {
        void on(MinecraftServer server);
    }
}
