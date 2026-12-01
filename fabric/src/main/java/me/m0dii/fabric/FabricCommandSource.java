package me.m0dii.fabric;

import me.m0dii.platform.command.ClientCommandSource;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

record FabricCommandSource(FabricClientCommandSource source) implements ClientCommandSource {
    @Override
    public void sendFeedback(Component message) {
        source.sendFeedback(message);
    }

    @Override
    public void sendError(Component message) {
        source.sendError(message);
    }

    @Override
    public Minecraft getClient() {
        return source.getClient();
    }
}
