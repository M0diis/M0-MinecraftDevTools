package me.m0dii.utils;

import me.m0dii.platform.event.ClientPlayConnectionEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.gui.screens.multiplayer.JoinMultiplayerScreen;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import org.jetbrains.annotations.Nullable;

/** Remembers the last server joined, so the disconnect screen can offer to join it again. */
public final class Reconnect {
    private static @Nullable ServerData lastServer;

    private Reconnect() {
    }

    public static void register() {
        ClientPlayConnectionEvents.JOIN.register((handler, client) -> lastServer = client.getCurrentServer());
    }

    /** Null after singleplayer, or before any server was joined. */
    public static @Nullable ServerData lastServer() {
        return lastServer;
    }

    public static void connect(ServerData server) {
        Screen back = new JoinMultiplayerScreen(new TitleScreen());
        ConnectScreen.startConnecting(back, Minecraft.getInstance(), ServerAddress.parseString(server.ip), server,
                false, null);
    }
}
