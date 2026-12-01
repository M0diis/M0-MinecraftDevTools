package me.m0dii.platform.event;

import com.mojang.brigadier.CommandDispatcher;
import net.minecraft.commands.CommandBuildContext;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;

/** Server command registration. */
@FunctionalInterface
public interface CommandRegistrationCallback {
    Event<CommandRegistrationCallback> EVENT = new Event<>();

    static void fire(CommandDispatcher<CommandSourceStack> dispatcher, CommandBuildContext registryAccess,
                     Commands.CommandSelection environment) {
        for (CommandRegistrationCallback listener : EVENT.listeners()) {
            listener.register(dispatcher, registryAccess, environment);
        }
    }

    void register(CommandDispatcher<CommandSourceStack> dispatcher, CommandBuildContext registryAccess,
                  Commands.CommandSelection environment);
}
