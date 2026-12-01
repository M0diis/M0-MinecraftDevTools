package me.m0dii.neoforge;

import me.m0dii.platform.event.CommandRegistrationCallback;
import me.m0dii.platform.event.ServerLifecycleEvents;
import me.m0dii.platform.event.ServerPlayConnectionEvents;
import me.m0dii.platform.event.ServerTickEvents;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/** Forwards NeoForge's common (server side) events to the loader-neutral events. */
final class NeoForgeEvents {
    private NeoForgeEvents() {
    }

    static void register() {
        NeoForge.EVENT_BUS.addListener((RegisterCommandsEvent event) -> CommandRegistrationCallback.fire(
                event.getDispatcher(), event.getBuildContext(), event.getCommandSelection()));

        NeoForge.EVENT_BUS.addListener((ServerTickEvent.Post event) -> ServerTickEvents.fireEndTick(event.getServer()));

        NeoForge.EVENT_BUS.addListener((ServerStartedEvent event) ->
                ServerLifecycleEvents.fire(ServerLifecycleEvents.SERVER_STARTED, event.getServer()));
        NeoForge.EVENT_BUS.addListener((ServerStoppingEvent event) ->
                ServerLifecycleEvents.fire(ServerLifecycleEvents.SERVER_STOPPING, event.getServer()));
        NeoForge.EVENT_BUS.addListener((ServerStoppedEvent event) ->
                ServerLifecycleEvents.fire(ServerLifecycleEvents.SERVER_STOPPED, event.getServer()));

        NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerLoggedInEvent event) -> {
            if (event.getEntity() instanceof ServerPlayer player) {
                ServerPlayConnectionEvents.fire(ServerPlayConnectionEvents.JOIN, player.connection, player.level().getServer());
            }
        });
        NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerLoggedOutEvent event) -> {
            if (event.getEntity() instanceof ServerPlayer player) {
                ServerPlayConnectionEvents.fire(ServerPlayConnectionEvents.DISCONNECT, player.connection,
                        player.level().getServer());
            }
        });
    }
}
