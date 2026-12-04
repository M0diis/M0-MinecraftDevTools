package me.m0dii.platform.command;

import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

/** A client command source that needs nothing from the loader, for completion outside of command execution. */
enum LocalCommandSource implements ClientCommandSource {
    INSTANCE;

    @Override
    public void sendFeedback(Component message) {
        if (getPlayer() != null) {
            getPlayer().sendSystemMessage(message);
        }
    }

    @Override
    public void sendError(Component message) {
        sendFeedback(message);
    }

    @Override
    public Minecraft getClient() {
        return Minecraft.getInstance();
    }
}
