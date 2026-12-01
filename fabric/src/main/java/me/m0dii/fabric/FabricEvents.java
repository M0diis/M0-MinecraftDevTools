package me.m0dii.fabric;

import me.m0dii.platform.event.CommandRegistrationCallback;
import me.m0dii.platform.event.ServerLifecycleEvents;
import me.m0dii.platform.event.ServerPlayConnectionEvents;
import me.m0dii.platform.event.ServerTickEvents;

/** Forwards Fabric's common (server side) events to the loader-neutral events. */
final class FabricEvents {
    private FabricEvents() {
    }

    static void register() {
        net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback.EVENT.register(CommandRegistrationCallback::fire);

        net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents.END_SERVER_TICK
                .register(ServerTickEvents::fireEndTick);

        net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents.SERVER_STARTED.register(server ->
                ServerLifecycleEvents.fire(ServerLifecycleEvents.SERVER_STARTED, server));
        net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents.SERVER_STOPPING.register(server ->
                ServerLifecycleEvents.fire(ServerLifecycleEvents.SERVER_STOPPING, server));
        net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents.SERVER_STOPPED.register(server ->
                ServerLifecycleEvents.fire(ServerLifecycleEvents.SERVER_STOPPED, server));

        net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents.JOIN.register((handler, sender, server) ->
                ServerPlayConnectionEvents.fire(ServerPlayConnectionEvents.JOIN, handler, server));
        net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents.DISCONNECT.register((handler, server) ->
                ServerPlayConnectionEvents.fire(ServerPlayConnectionEvents.DISCONNECT, handler, server));
    }
}
