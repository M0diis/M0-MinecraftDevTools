package me.m0dii.platform.event;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import org.jetbrains.annotations.Nullable;

public final class ClientPlayConnectionEvents {
    /** The local player has joined a world. */
    public static final Event<Join> JOIN = new Event<>();
    /** The client left a world. */
    public static final Event<Disconnect> DISCONNECT = new Event<>();

    private ClientPlayConnectionEvents() {
    }

    public static void fireJoin(@Nullable ClientPacketListener handler, Minecraft client) {
        for (Join listener : JOIN.listeners()) {
            listener.onPlayReady(handler, client);
        }
    }

    public static void fireDisconnect(@Nullable ClientPacketListener handler, Minecraft client) {
        for (Disconnect listener : DISCONNECT.listeners()) {
            listener.onPlayDisconnect(handler, client);
        }
    }

    @FunctionalInterface
    public interface Join {
        void onPlayReady(@Nullable ClientPacketListener handler, Minecraft client);
    }

    @FunctionalInterface
    public interface Disconnect {
        void onPlayDisconnect(@Nullable ClientPacketListener handler, Minecraft client);
    }
}
