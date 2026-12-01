package me.m0dii.modules.actionrunner;

import me.m0dii.platform.command.ClientCommandRegistrationCallback;

public class ActionRunnerClientInit {
    public static void register() {
        ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) -> {
            ActionRunnerClientCommand.register(dispatcher);
        });
    }
}
