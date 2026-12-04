package me.m0dii.platform.command;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;

/** The source of a client-side command, independent of the loader's own source type. */
public interface ClientCommandSource {
    void sendFeedback(Component message);

    void sendError(Component message);

    Minecraft getClient();

    default LocalPlayer getPlayer() {
        return getClient().player;
    }

    default ClientLevel getLevel() {
        return getClient().level;
    }
}
