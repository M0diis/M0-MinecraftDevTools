package me.m0dii.platform.command;

import com.mojang.brigadier.CommandDispatcher;
import me.m0dii.platform.event.Event;
import net.minecraft.commands.CommandBuildContext;

/** Client command registration. May run again whenever the client (re)connects. */
@FunctionalInterface
public interface ClientCommandRegistrationCallback {
    Event<ClientCommandRegistrationCallback> EVENT = new Event<>();

    void register(CommandDispatcher<ClientCommandSource> dispatcher, CommandBuildContext registryAccess);
}
