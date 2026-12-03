package me.m0dii.modules.profiler;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import me.m0dii.M0DevTools;
import me.m0dii.platform.event.CommandRegistrationCallback;
import me.m0dii.platform.event.ServerLifecycleEvents;
import me.m0dii.platform.event.ServerTickEvents;
import me.m0dii.platform.network.ServerPlayNetworking;
import me.m0dii.utils.ModText;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import org.jetbrains.annotations.Nullable;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * The server half of the profiler: it keeps timing switched on while an operator is watching (the overlay) or a timed
 * profile runs ({@code /profiler start}), and sends the overlay its report once a second. Operators only.
 */
public final class ProfilerServer {
    private static final int INTERVAL_TICKS = TickProfiler.BUCKET_TICKS;
    private static final int DEFAULT_SECONDS = 30;
    private static final int COMMAND_ROWS = 10;

    /** Server thread only. */
    private static final Set<UUID> SUBSCRIBERS = new HashSet<>();
    private static int ticks;
    private static boolean registered;
    /** A timed profile: who started it (null for the console) and when it ends, in server ticks. */
    private static boolean sessionRunning;
    private static long sessionEndsAt;
    private static int sessionSeconds;
    private static @Nullable UUID sessionOwner;

    private ProfilerServer() {
    }

    public static void register() {
        if (registered) {
            return;
        }
        registered = true;
        ServerPlayNetworking.registerGlobalReceiver(ProfilerPayloads.SubscribePayload.ID, (payload, context) ->
                context.server().execute(() -> {
                    ServerPlayer player = context.player();
                    if (payload.subscribe() && allowed(context.server(), player)) {
                        SUBSCRIBERS.add(player.getUUID());
                    } else {
                        SUBSCRIBERS.remove(player.getUUID());
                    }
                    refreshActive();
                }));
        ServerTickEvents.END_SERVER_TICK.register(ProfilerServer::tick);
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
            SUBSCRIBERS.clear();
            sessionRunning = false;
            ProfilerHooks.setServerActive(false);
        });
        CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) ->
                dispatcher.register(Commands.literal("profiler")
                        .requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
                        .then(Commands.literal("start")
                                .executes(context -> start(context.getSource(), DEFAULT_SECONDS))
                                .then(Commands.argument("seconds", IntegerArgumentType.integer(5,
                                                ProfilerHooks.MAX_BUCKETS))
                                        .executes(context -> start(context.getSource(),
                                                IntegerArgumentType.getInteger(context, "seconds")))))
                        .then(Commands.literal("stop").executes(context -> stop(context.getSource())))
                        .then(Commands.literal("report")
                                .executes(context -> report(context.getSource(), ProfilerHooks.WINDOW_BUCKETS))
                                .then(Commands.argument("seconds", IntegerArgumentType.integer(1,
                                                ProfilerHooks.MAX_BUCKETS))
                                        .executes(context -> report(context.getSource(),
                                                IntegerArgumentType.getInteger(context, "seconds")))))));
    }

    private static boolean allowed(MinecraftServer server, ServerPlayer player) {
        return server.isSingleplayerOwner(player.nameAndId())
                || Commands.hasPermission(Commands.LEVEL_GAMEMASTERS).test(player.createCommandSourceStack());
    }

    private static void refreshActive() {
        ProfilerHooks.setServerActive(!SUBSCRIBERS.isEmpty() || sessionRunning);
    }

    private static int start(CommandSourceStack source, int seconds) {
        if (sessionRunning) {
            source.sendFailure(ModText.line("Profiler", "A profile is already running. /profiler stop ends it."));
            return 0;
        }
        sessionRunning = true;
        sessionSeconds = seconds;
        sessionEndsAt = source.getServer().getTickCount() + seconds * 20L;
        sessionOwner = source.getEntity() == null ? null : source.getEntity().getUUID();
        ProfilerHooks.SERVER.clear();
        // Clear first, then switch on, so that data from an earlier watch does not leak into the profile.
        ProfilerHooks.setServerActive(true);
        source.sendSuccess(() -> ModText.line("Profiler", "Profiling for " + seconds + " seconds. "
                + "/profiler stop ends it early."), true);
        return 1;
    }

    private static int stop(CommandSourceStack source) {
        if (!sessionRunning) {
            source.sendFailure(ModText.line("Profiler", "No profile is running."));
            return 0;
        }
        finishSession(source.getServer(), source);
        return 1;
    }

    private static int report(CommandSourceStack source, int seconds) {
        if (!ProfilerHooks.serverActive()) {
            source.sendFailure(ModText.line("Profiler", "Nothing is being profiled. Use /profiler start."));
            return 0;
        }
        send(source, "Last " + seconds + " s", ProfilerHooks.SERVER.report(COMMAND_ROWS, seconds));
        return 1;
    }

    private static void finishSession(MinecraftServer server, @Nullable CommandSourceStack source) {
        sessionRunning = false;
        TickProfiler.Report report = ProfilerHooks.SERVER.report(COMMAND_ROWS, sessionSeconds);
        List<String> lines = ProfilerFormat.lines("Profile", report, COMMAND_ROWS);
        refreshActive();
        if (source != null) {
            lines.forEach(line -> source.sendSuccess(() -> ModText.line("Profiler", line), false));
        }
        ServerPlayer owner = sessionOwner == null ? null : server.getPlayerList().getPlayer(sessionOwner);
        if (owner != null && (source == null || source.getEntity() != owner)) {
            lines.forEach(line -> owner.sendSystemMessage(ModText.line("Profiler", line)));
        }
        lines.forEach(line -> M0DevTools.LOGGER.info("[profiler] {}", line));
        sessionOwner = null;
    }

    private static void send(CommandSourceStack source, String title, TickProfiler.Report report) {
        ProfilerFormat.lines(title, report, COMMAND_ROWS)
                .forEach(line -> source.sendSuccess(() -> ModText.line("Profiler", line), false));
    }

    private static void tick(MinecraftServer server) {
        if (sessionRunning && server.getTickCount() >= sessionEndsAt) {
            finishSession(server, null);
        }
        if (++ticks < INTERVAL_TICKS) {
            return;
        }
        ticks = 0;
        if (SUBSCRIBERS.isEmpty()) {
            return;
        }
        ProfilerPayloads.ReportPayload payload = new ProfilerPayloads.ReportPayload(
                ProfilerHooks.SERVER.report(ProfilerPayloads.ROWS, ProfilerHooks.WINDOW_BUCKETS));
        for (UUID id : List.copyOf(SUBSCRIBERS)) {
            ServerPlayer player = server.getPlayerList().getPlayer(id);
            if (player == null || !allowed(server, player)) {
                SUBSCRIBERS.remove(id);
                refreshActive();
                continue;
            }
            ServerPlayNetworking.send(player, payload);
        }
    }
}
