package me.m0dii.modules.datapack;

import net.minecraft.commands.execution.UnboundEntryAction;
import net.minecraft.resources.Identifier;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Counts how often each command of each function runs and how long it takes. Only touched on the server thread, except
 * for {@link #on()}. A command that calls another function only queues it, so the time of a command is its own.
 */
public final class FunctionProbe {
    private static volatile boolean on;
    private static final Map<Identifier, Stat> STATS = new HashMap<>();
    private static long ticks;
    private static long tickNanos;
    private static long maxTickNanos;
    private static long tickStart;
    /** The function command running right now, as {@code id#index}; null outside functions. Server thread only. */
    private static String current;
    /** The command being charged for time: a command's work is queued and runs after its entry returns. */
    private static Stat lastStat;
    private static int lastIndex;
    private static long lastStart;

    private static final class Stat {
        long calls;
        long[] hits = new long[0];
        long[] nanos = new long[0];

        void size(int count) {
            if (hits.length < count) {
                hits = Arrays.copyOf(hits, count);
                nanos = Arrays.copyOf(nanos, count);
            }
        }
    }

    private FunctionProbe() {
    }

    public static boolean on() {
        return on;
    }

    /** Whether function entries need wrapping: for the profiler, or to say where a score change came from. */
    public static boolean wanted() {
        return on || ScoreTracker.on();
    }

    public static String current() {
        return current;
    }

    /** Server thread only. */
    public static void set(boolean value, boolean reset) {
        clearCurrent();
        on = value;
        if (reset) {
            STATS.clear();
            ticks = 0;
            tickNanos = 0;
            maxTickNanos = 0;
        }
    }

    public static <T> List<UnboundEntryAction<T>> wrap(Identifier id, List<UnboundEntryAction<T>> entries) {
        boolean count = on;
        Stat stat = count ? STATS.computeIfAbsent(id, key -> new Stat()) : null;
        if (count) {
            stat.calls++;
            stat.size(entries.size());
        }
        String name = id.toString();
        List<UnboundEntryAction<T>> wrapped = new ArrayList<>(entries.size());
        for (int i = 0; i < entries.size(); i++) {
            int index = i;
            UnboundEntryAction<T> inner = entries.get(i);
            wrapped.add((sender, context, frame) -> {
                if (count) {
                    long now = System.nanoTime();
                    flush(now);
                    stat.hits[index]++;
                    lastStat = stat;
                    lastIndex = index;
                    lastStart = now;
                }
                // Stays until the next function command starts or the commands run out, so the work this
                // command queues is still its own.
                current = name + "#" + index;
                inner.execute(sender, context, frame);
            });
        }
        return wrapped;
    }

    private static void flush(long now) {
        if (lastStat != null) {
            lastStat.nanos[lastIndex] += now - lastStart;
            lastStat = null;
        }
    }

    /** Called when a batch of commands has run out: nothing is attributed to a function line any more. */
    public static void clearCurrent() {
        flush(System.nanoTime());
        current = null;
    }

    public static void tickStart() {
        current = null;
        if (on) {
            tickStart = System.nanoTime();
        }
    }

    public static void tickEnd() {
        clearCurrent();
        if (on && tickStart != 0) {
            long elapsed = System.nanoTime() - tickStart;
            tickStart = 0;
            ticks++;
            tickNanos += elapsed;
            maxTickNanos = Math.max(maxTickNanos, elapsed);
        }
    }

    public static DatapackGame.Profile snapshot() {
        List<DatapackGame.FunctionStats> rows = new ArrayList<>();
        STATS.forEach((id, stat) -> rows.add(new DatapackGame.FunctionStats(id.toString(), stat.calls,
                stat.hits.clone(), stat.nanos.clone())));
        rows.sort((a, b) -> Long.compare(b.selfNanos(), a.selfNanos()));
        return new DatapackGame.Profile(on, ticks, tickNanos, maxTickNanos, rows);
    }
}
