package me.m0dii.platform.event;

import net.minecraft.client.Minecraft;

public final class ClientTickEvents {
    public static final Event<EndTick> END_CLIENT_TICK = new Event<>();

    private ClientTickEvents() {
    }

    public static void fireEndTick(Minecraft client) {
        for (EndTick listener : END_CLIENT_TICK.listeners()) {
            listener.onEndTick(client);
        }
    }

    @FunctionalInterface
    public interface EndTick {
        void onEndTick(Minecraft client);
    }
}
