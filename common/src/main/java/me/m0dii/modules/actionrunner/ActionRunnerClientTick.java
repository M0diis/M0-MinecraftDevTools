package me.m0dii.modules.actionrunner;

import me.m0dii.platform.event.ClientPlayConnectionEvents;
import me.m0dii.platform.event.ClientTickEvents;

public class ActionRunnerClientTick {
    public static void register() {
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            ActionRunnerModule.getInstance().onClientTick();
        });
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> ActionRunnerModule.getInstance().onDisconnect());
    }
}
