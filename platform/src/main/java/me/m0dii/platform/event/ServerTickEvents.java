package me.m0dii.platform.event;

import net.minecraft.server.MinecraftServer;

public final class ServerTickEvents {
    public static final Event<EndTick> END_SERVER_TICK = new Event<>();

    private ServerTickEvents() {
    }

    public static void fireEndTick(MinecraftServer server) {
        for (EndTick listener : END_SERVER_TICK.listeners()) {
            listener.onEndTick(server);
        }
    }

    @FunctionalInterface
    public interface EndTick {
        void onEndTick(MinecraftServer server);
    }
}
