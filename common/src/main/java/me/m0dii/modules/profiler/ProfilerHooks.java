package me.m0dii.modules.profiler;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.TickingBlockEntity;

/**
 * What the mixins call. Each side has its own {@link TickProfiler}, touched only by the thread that ticks that side
 * (the server thread, or the client thread), so no locking is needed. While a side is not wanted the hooks cost a
 * single volatile read per entity.
 */
public final class ProfilerHooks {
    /** Reports on screen average the last five seconds; a timed profile can reach back five minutes. */
    public static final int WINDOW_BUCKETS = 5;
    public static final int MAX_BUCKETS = 300;

    public static final TickProfiler SERVER = new TickProfiler(MAX_BUCKETS);
    public static final TickProfiler CLIENT = new TickProfiler(MAX_BUCKETS);

    private static volatile boolean serverActive;
    private static volatile boolean clientActive;

    private ProfilerHooks() {
    }

    public static boolean serverActive() {
        return serverActive;
    }

    public static boolean clientActive() {
        return clientActive;
    }

    /** Turns server profiling on or off; stale data is dropped when it is turned on. */
    public static void setServerActive(boolean active) {
        if (active && !serverActive) {
            SERVER.clear();
        }
        serverActive = active;
    }

    public static void setClientActive(boolean active) {
        if (active && !clientActive) {
            CLIENT.clear();
        }
        clientActive = active;
    }

    public static boolean active(Level level) {
        return level.isClientSide() ? clientActive : serverActive;
    }

    private static TickProfiler of(Level level) {
        return level.isClientSide() ? CLIENT : SERVER;
    }

    public static void entityTicked(Level level, Entity entity, long startNanos) {
        long elapsed = System.nanoTime() - startNanos;
        BlockPos pos = entity.blockPosition();
        of(level).recordEntity(entity.typeHolder().getRegisteredName(), entity.getId(), pos.getX(), pos.getY(),
                pos.getZ(), elapsed);
    }

    public static void blockEntityTicked(Level level, TickingBlockEntity ticker, long startNanos) {
        long elapsed = System.nanoTime() - startNanos;
        BlockPos pos = ticker.getPos();
        of(level).recordBlockEntity(ticker.getType(), pos.getX(), pos.getY(), pos.getZ(), elapsed);
    }

    public static void levelTicked(Level level, long startNanos) {
        of(level).recordLevel(level.dimension().identifier().toString(), System.nanoTime() - startNanos);
    }

    /** Called when a whole server tick ends, with how long it took. */
    public static void serverTickEnded(long nanos) {
        SERVER.endTick(nanos);
    }

    /** Called at the end of every client tick. */
    public static void clientTickEnded(long nanos) {
        CLIENT.endTick(nanos);
    }
}
