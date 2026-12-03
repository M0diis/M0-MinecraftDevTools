package me.m0dii.modules.pregen;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import me.m0dii.M0DevTools;
import me.m0dii.modules.Module;
import me.m0dii.platform.command.ClientCommandRegistrationCallback;
import me.m0dii.platform.command.ClientCommandSource;
import me.m0dii.platform.command.ClientCommands;
import me.m0dii.platform.event.ClientTickEvents;
import me.m0dii.utils.ModText;
import net.minecraft.client.Minecraft;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.status.ChunkStatus;

import java.util.Locale;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Generates the chunks around a point in the world you play in (singleplayer / LAN host), from the middle outwards,
 * a little every tick so the game stays playable: {@code /pregen <radius>}. It is a client tool, so it needs the
 * integrated server; on someone else's server use a server-side tool such as Chunky.
 */
public class PregenModule extends Module {
    public static final PregenModule INSTANCE = new PregenModule();
    /**
     * How many chunks are being generated at once. Like Chunky, requests are asynchronous and many are kept in
     * flight, so the world generation threads all stay busy; asking for one chunk at a time and waiting for it (what
     * this did before) leaves every thread but one idle.
     */
    private static final int WINDOW = Math.clamp(Runtime.getRuntime().availableProcessors() * 3L, 8, 96);
    private static final int MAX_RADIUS = 1024;

    /** The running job. Touched on the server thread (step) and the client thread (commands, status). */
    private volatile Job job;
    private final AtomicBoolean stepQueued = new AtomicBoolean();
    private int statusTicks;

    private PregenModule() {
        super("pregen", "Chunk Pregeneration", true);
    }

    @Override
    public void register() {
        ClientTickEvents.END_CLIENT_TICK.register(this::tick);
        ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) -> dispatcher.register(command()));
    }

    // ---- commands -------------------------------------------------------------------------------------------

    private LiteralArgumentBuilder<ClientCommandSource> command() {
        return ClientCommands.literal("pregen")
                .executes(c -> say(c.getSource(), status()))
                .then(ClientCommands.literal("start")
                        .then(ClientCommands.argument("radius", IntegerArgumentType.integer(1, MAX_RADIUS))
                                .executes(c -> say(c.getSource(), start(IntegerArgumentType.getInteger(c, "radius"), null, null)))
                                .then(ClientCommands.argument("x", IntegerArgumentType.integer())
                                        .then(ClientCommands.argument("z", IntegerArgumentType.integer())
                                                .executes(c -> say(c.getSource(), start(
                                                        IntegerArgumentType.getInteger(c, "radius"),
                                                        IntegerArgumentType.getInteger(c, "x"),
                                                        IntegerArgumentType.getInteger(c, "z"))))))))
                .then(ClientCommands.literal("pause").executes(c -> say(c.getSource(), pause(true))))
                .then(ClientCommands.literal("resume").executes(c -> say(c.getSource(), pause(false))))
                .then(ClientCommands.literal("cancel").executes(c -> say(c.getSource(), cancel())))
                .then(ClientCommands.literal("status").executes(c -> say(c.getSource(), status())));
    }

    private static int say(ClientCommandSource source, String message) {
        source.sendFeedback(ModText.line("Pregen", message));
        return 1;
    }

    private String start(int radius, Integer blockX, Integer blockZ) {
        Minecraft client = Minecraft.getInstance();
        IntegratedServer server = client.getSingleplayerServer();
        if (server == null || client.player == null || client.level == null) {
            return "Pregeneration needs a singleplayer world or a LAN host. On a server, use a server-side tool.";
        }
        if (job != null && !job.finished) {
            return "A job is already running. /pregen cancel stops it.";
        }
        ResourceKey<Level> dimension = client.level.dimension();
        int centerX = (blockX != null ? blockX : client.player.getBlockX()) >> 4;
        int centerZ = (blockZ != null ? blockZ : client.player.getBlockZ()) >> 4;
        job = new Job(dimension, centerX, centerZ, radius);
        M0DevTools.LOGGER.info("[Pregen] {} chunks around {}, {} in {}", job.total, centerX, centerZ, dimension.identifier());
        return "Generating " + job.total + " chunks (" + (radius * 2 + 1) + " x " + (radius * 2 + 1)
                + ") around chunk " + centerX + ", " + centerZ + ". /pregen pause | cancel | status";
    }

    private String pause(boolean pause) {
        Job current = job;
        if (current == null || current.finished) {
            return "Nothing is running.";
        }
        current.paused = pause;
        return pause ? "Paused at " + current.percent() + "%." : "Resumed.";
    }

    private String cancel() {
        Job current = job;
        if (current == null || current.finished) {
            return "Nothing is running.";
        }
        current.cancelled = true;
        return "Cancelled at " + current.percent() + "%. The chunks made so far are kept.";
    }

    public String status() {
        Job current = job;
        if (current == null) {
            return "Nothing is running. /pregen start <radius> [x z]";
        }
        return current.describe();
    }

    // ---- stepping -------------------------------------------------------------------------------------------

    private void tick(Minecraft client) {
        Job current = job;
        IntegratedServer server = client.getSingleplayerServer();
        if (current == null) {
            return;
        }
        if (server == null || client.level == null) {
            job = null; // left the world
            return;
        }
        if (current.finished) {
            if (!current.announced && client.player != null) {
                current.announced = true;
                client.player.sendSystemMessage(ModText.line("Pregen", current.describe()));
            }
            return;
        }
        if (current.cancelled) {
            if (current.inFlight.get() == 0) {
                current.finished = true;
            }
            return;
        }
        if (!current.paused && stepQueued.compareAndSet(false, true)) {
            server.execute(() -> {
                try {
                    current.step(server);
                } finally {
                    stepQueued.set(false);
                }
            });
        }
        if (client.player != null && !current.paused && ++statusTicks >= 20) {
            statusTicks = 0;
            client.player.sendOverlayMessage(Component.literal("Pregenerating: " + current.describe()));
        }
    }

    /** One square of chunks, made ring by ring from the middle. */
    private static final class Job {
        final ResourceKey<Level> dimension;
        final int centerX;
        final int centerZ;
        final int radius;
        final long total;
        final long startNanos = System.nanoTime();
        volatile boolean paused;
        volatile boolean cancelled;
        volatile boolean finished;
        volatile boolean announced;
        // Progress: chunks finished (any thread), and the ring and position inside it of the next one to ask for.
        private final AtomicLong doneCount = new AtomicLong();
        private final AtomicInteger inFlight = new AtomicInteger();
        private int ring;
        private int index;

        Job(ResourceKey<Level> dimension, int centerX, int centerZ, int radius) {
            this.dimension = dimension;
            this.centerX = centerX;
            this.centerZ = centerZ;
            this.radius = radius;
            long side = radius * 2L + 1;
            this.total = side * side;
        }

        String percent() {
            return String.format(Locale.ROOT, "%.1f", doneCount.get() * 100.0 / total);
        }

        String describe() {
            double seconds = (System.nanoTime() - startNanos) / 1.0E9;
            long done = doneCount.get();
            double rate = seconds > 0 ? done / seconds : 0;
            if (finished) {
                return cancelled ? "Cancelled." : String.format(Locale.ROOT, "Done: %d chunks in %.0fs.", done, seconds);
            }
            long left = rate > 0 ? (long) ((total - done) / rate) : -1;
            return String.format(Locale.ROOT, "%s%% (%d/%d, %.1f chunks/s%s)%s", percent(), done, total, rate,
                    left >= 0 ? ", about " + eta(left) + " left" : "", paused ? " [paused]" : "");
        }

        private static String eta(long seconds) {
            return seconds >= 3600 ? seconds / 3600 + " h " + (seconds % 3600) / 60 + " min"
                    : seconds >= 60 ? seconds / 60 + " min" : seconds + " s";
        }

        /** Keeps the window of requests full. Runs on the server thread; each finished chunk calls it again. */
        void step(IntegratedServer server) {
            if (finished) {
                return;
            }
            ServerLevel level = server.getLevel(dimension);
            if (level == null) {
                finished = true;
                return;
            }
            while (!cancelled && !paused && ring <= radius && inFlight.get() < WINDOW) {
                int[] at = ringCell(ring, index);
                inFlight.incrementAndGet();
                level.getChunkSource().getChunkFuture(centerX + at[0], centerZ + at[1], ChunkStatus.FULL, true)
                        .whenComplete((result, error) -> {
                            doneCount.incrementAndGet();
                            inFlight.decrementAndGet();
                            server.execute(() -> step(server));
                        });
                index++;
                if (index >= (ring == 0 ? 1 : ring * 8)) {
                    ring++;
                    index = 0;
                }
            }
            if (ring > radius && inFlight.get() == 0 && !finished) {
                finished = true;
                server.saveAllChunks(true, false, false);
            }
        }

        /** The index-th cell of the square ring at this distance, going around. */
        private static int[] ringCell(int ring, int index) {
            if (ring == 0) {
                return new int[]{0, 0};
            }
            int side = ring * 2;
            int edge = index / side;
            int along = index % side;
            return switch (edge) {
                case 0 -> new int[]{-ring + along, -ring};
                case 1 -> new int[]{ring, -ring + along};
                case 2 -> new int[]{ring - along, ring};
                default -> new int[]{-ring, ring - along};
            };
        }
    }
}
