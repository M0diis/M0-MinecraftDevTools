package me.m0dii.neoforge;

import me.m0dii.platform.command.ClientCommandSource;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.Component;

record NeoForgeCommandSource(CommandSourceStack source) implements ClientCommandSource {
    @Override
    public void sendFeedback(Component message) {
        source.sendSystemMessage(message);
    }

    @Override
    public void sendError(Component message) {
        source.sendSystemMessage(Component.empty().append(message).withStyle(ChatFormatting.RED));
    }

    @Override
    public Minecraft getClient() {
        return Minecraft.getInstance();
    }
}
