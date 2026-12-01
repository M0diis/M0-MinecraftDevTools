package me.m0dii.modules.metrics;

import me.m0dii.platform.event.ServerLifecycleEvents;
import me.m0dii.platform.event.ServerTickEvents;
import me.m0dii.platform.network.ServerPlayNetworking;
import net.minecraft.commands.Commands;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.level.NaturalSpawner;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** Reports tick times and mob caps once a second to operators who asked for them. */
public final class MetricsServer {
    private static final int INTERVAL_TICKS = 20;
    /** Chunks around one player that count towards the mob cap: 17 × 17. */
    private static final int CHUNKS_PER_PLAYER = 289;

    /** Server thread only. */
    private static final Set<UUID> SUBSCRIBERS = new HashSet<>();
    private static int ticks;
    private static boolean registered;

    private MetricsServer() {
    }

    public static void registerReceivers() {
        if (registered) {
            return;
        }
        registered = true;
        ServerPlayNetworking.registerGlobalReceiver(MetricsPayloads.SubscribePayload.ID, (payload, context) ->
                context.server().execute(() -> {
                    ServerPlayer player = context.player();
                    if (payload.subscribe() && allowed(context.server(), player)) {
                        SUBSCRIBERS.add(player.getUUID());
                    } else {
                        SUBSCRIBERS.remove(player.getUUID());
                    }
                }));
        ServerTickEvents.END_SERVER_TICK.register(MetricsServer::tick);
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> SUBSCRIBERS.clear());
    }

    private static boolean allowed(MinecraftServer server, ServerPlayer player) {
        return server.isSingleplayerOwner(player.nameAndId())
                || Commands.hasPermission(Commands.LEVEL_GAMEMASTERS).test(player.createCommandSourceStack());
    }

    private static void tick(MinecraftServer server) {
        if (++ticks < INTERVAL_TICKS) {
            return;
        }
        ticks = 0;
        if (SUBSCRIBERS.isEmpty()) {
            return;
        }
        float mspt = server.getAverageTickTimeNanos() / 1_000_000.0f;
        float rate = server.tickRateManager().tickrate();
        float tps = mspt > 0 ? Math.min(rate, 1000.0f / mspt) : rate;
        for (UUID id : List.copyOf(SUBSCRIBERS)) {
            ServerPlayer player = server.getPlayerList().getPlayer(id);
            if (player == null || !allowed(server, player)) {
                SUBSCRIBERS.remove(id);
                continue;
            }
            ServerPlayNetworking.send(player, new MetricsPayloads.MetricsPayload(tps, mspt, mobCaps(player)));
        }
    }

    private static List<MetricsPayloads.MobCap> mobCaps(ServerPlayer player) {
        NaturalSpawner.SpawnState state = player.level().getChunkSource().getLastSpawnState();
        if (state == null) {
            return List.of();
        }
        List<MetricsPayloads.MobCap> caps = new ArrayList<>();
        for (MobCategory category : MobCategory.values()) {
            if (category != MobCategory.MISC) {
                caps.add(new MetricsPayloads.MobCap(category.getName(),
                        state.getMobCategoryCounts().getInt(category),
                        category.getMaxInstancesPerChunk() * state.getSpawnableChunkCount() / CHUNKS_PER_PLAYER));
            }
        }
        return caps;
    }
}
