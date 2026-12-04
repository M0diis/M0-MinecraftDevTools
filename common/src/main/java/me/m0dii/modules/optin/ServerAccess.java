package me.m0dii.modules.optin;

import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.commands.Commands;

/** Who may use the server-side inspection tools (loot, metrics, profiler): the owner of a singleplayer world and operators. */
public final class ServerAccess {
    private ServerAccess() {
    }

    public static boolean allowed(MinecraftServer server, ServerPlayer player) {
        return server.isSingleplayerOwner(player.nameAndId())
                || Commands.hasPermission(Commands.LEVEL_GAMEMASTERS).test(player.createCommandSourceStack());
    }
}
