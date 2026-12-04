package me.m0dii.modules.profiler;

import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.ToLongFunction;
import java.util.stream.Stream;

/**
 * Collects how long entities and block entities take to tick and attributes it to their type, their chunk and the
 * single instance. Samples go into one-second buckets (a bucket is {@link #BUCKET_TICKS} ticks); a report merges the
 * newest buckets, so the numbers slide instead of jumping.
 * <p>
 * Not thread-safe: one profiler per thread that ticks (the server thread and the client thread each have their own).
 * Nothing here knows about Minecraft, so it can be tested with made-up samples.
 */
public final class TickProfiler {
    public static final int BUCKET_TICKS = 20;
    /** Instances and chunks remembered per closed bucket; the cheapest are dropped, which keeps long sessions small. */
    static final int KEEP_CLOSED = 128;

    public enum Kind {
        ENTITY, BLOCK_ENTITY
    }

    /** Running totals for one key. */
    public static final class Stat {
        long count;
        long nanos;
        long max;

        void add(long sampleNanos) {
            count++;
            nanos += sampleNanos;
            max = Math.max(max, sampleNanos);
        }

        void merge(Stat other) {
            count += other.count;
            nanos += other.nanos;
            max = Math.max(max, other.max);
        }

        Stat copy() {
            Stat copy = new Stat();
            copy.merge(this);
            return copy;
        }
    }

    /** One instance (a particular entity or block entity) in a bucket. */
    private static final class Instance {
        final Kind kind;
        final String type;
        final int x;
        final int y;
        final int z;
        final Stat stat = new Stat();

        Instance(Kind kind, String type, int x, int y, int z) {
            this.kind = kind;
            this.type = type;
            this.x = x;
            this.y = y;
            this.z = z;
        }
    }

    private static final class Bucket {
        final Map<String, Stat> entityTypes = new HashMap<>();
        final Map<String, Stat> blockEntityTypes = new HashMap<>();
        final Map<Long, Stat> chunks = new HashMap<>();
        final Map<Long, Instance> entities = new HashMap<>();
        final Map<Long, Instance> blockEntities = new HashMap<>();
        final Map<String, Stat> levels = new HashMap<>();
        long tickNanos;
        int ticks;
        long worstTick;

        /** Called when the bucket closes. Totals per type are never cut; only per-chunk and per-instance rows are. */
        void trim() {
            trim(entities, i -> i.stat.nanos);
            trim(blockEntities, i -> i.stat.nanos);
            trim(chunks, s -> s.nanos);
        }

        private static <V> void trim(Map<Long, V> map, ToLongFunction<V> cost) {
            if (map.size() <= KEEP_CLOSED) {
                return;
            }
            List<Map.Entry<Long, V>> kept = new ArrayList<>(map.entrySet());
            kept.sort(Comparator.comparingLong((Map.Entry<Long, V> e) -> cost.applyAsLong(e.getValue())).reversed());
            map.clear();
            for (Map.Entry<Long, V> entry : kept.subList(0, KEEP_CLOSED)) {
                map.put(entry.getKey(), entry.getValue());
            }
        }
    }

    /** A row of a report: totals over the report window. */
    public record Entry(String key, long count, long totalNanos, long maxNanos) {
        public double msPerTick(int ticks) {
            return ticks <= 0 ? 0 : totalNanos / 1_000_000.0 / ticks;
        }

        public double avgMicros() {
            return count <= 0 ? 0 : totalNanos / 1000.0 / count;
        }
    }

    /** One chunk's share. The key packs the chunk coordinates like {@code ChunkPos.pack}. */
    public record ChunkEntry(int chunkX, int chunkZ, long count, long totalNanos, long maxNanos) {
        public double msPerTick(int ticks) {
            return ticks <= 0 ? 0 : totalNanos / 1_000_000.0 / ticks;
        }
    }

    /** One entity or block entity that was expensive. */
    public record InstanceEntry(Kind kind, String type, int x, int y, int z, long count, long totalNanos,
                                long maxNanos) {
        public double msPerTick(int ticks) {
            return ticks <= 0 ? 0 : totalNanos / 1_000_000.0 / ticks;
        }
    }

    /**
     * A snapshot over {@code ticks} ticks. The lists are sorted by total time, most expensive first, and cut to the
     * requested number of rows.
     */
    public record Report(int ticks, double avgTickMs, double worstTickMs, long entityNanos, long blockEntityNanos,
                         List<Entry> entityTypes, List<Entry> blockEntityTypes, List<ChunkEntry> chunks,
                         List<InstanceEntry> instances, List<Entry> levels) {
        public static final Report EMPTY = new Report(0, 0, 0, 0, 0, List.of(), List.of(), List.of(), List.of(),
                List.of());

        /** Milliseconds per tick spent in entities and block entities together. */
        public double trackedMsPerTick() {
            return ticks <= 0 ? 0 : (entityNanos + blockEntityNanos) / 1_000_000.0 / ticks;
        }
    }

    private final int bucketCount;
    private final Bucket[] ring;
    private int head;

    /** @param capacity how many one-second buckets are kept, which is the longest window a report can cover */
    public TickProfiler(int capacity) {
        this.bucketCount = Math.max(1, capacity);
        this.ring = new Bucket[bucketCount];
        for (int i = 0; i < bucketCount; i++) {
            ring[i] = new Bucket();
        }
    }

    public int capacity() {
        return bucketCount;
    }

    /** Records one entity tick. {@code id} must be stable for the entity's life (its network id works). */
    public void recordEntity(String type, int id, int blockX, int blockY, int blockZ, long nanos) {
        Bucket bucket = ring[head];
        bucket.entityTypes.computeIfAbsent(type, k -> new Stat()).add(nanos);
        recordChunk(bucket, blockX, blockZ, nanos);
        bucket.entities.computeIfAbsent((long) id,
                k -> new Instance(Kind.ENTITY, type, blockX, blockY, blockZ)).stat.add(nanos);
    }

    /** Records one block entity tick; the position identifies the instance. */
    public void recordBlockEntity(String type, int blockX, int blockY, int blockZ, long nanos) {
        Bucket bucket = ring[head];
        bucket.blockEntityTypes.computeIfAbsent(type, k -> new Stat()).add(nanos);
        recordChunk(bucket, blockX, blockZ, nanos);
        long pos = ((long) blockX & 0x3FFFFFFL) << 38 | ((long) blockZ & 0x3FFFFFFL) << 12 | ((long) blockY & 0xFFFL);
        bucket.blockEntities.computeIfAbsent(pos,
                k -> new Instance(Kind.BLOCK_ENTITY, type, blockX, blockY, blockZ)).stat.add(nanos);
    }

    private static void recordChunk(Bucket bucket, int blockX, int blockZ, long nanos) {
        long key = ((long) (blockX >> 4) & 0xFFFFFFFFL) | ((long) (blockZ >> 4) << 32);
        bucket.chunks.computeIfAbsent(key, k -> new Stat()).add(nanos);
    }

    /** Records the time one level (dimension) took for a whole tick, for the share the samples do not explain. */
    public void recordLevel(String level, long nanos) {
        ring[head].levels.computeIfAbsent(level, k -> new Stat()).add(nanos);
    }

    /** Called once per game tick with how long the whole tick took. Closes the bucket every {@link #BUCKET_TICKS}. */
    public void endTick(long tickNanos) {
        Bucket bucket = ring[head];
        bucket.ticks++;
        bucket.tickNanos += tickNanos;
        bucket.worstTick = Math.max(bucket.worstTick, tickNanos);
        if (bucket.ticks >= BUCKET_TICKS) {
            bucket.trim();
            head = (head + 1) % bucketCount;
            ring[head] = new Bucket();
        }
    }

    public void clear() {
        for (int i = 0; i < bucketCount; i++) {
            ring[i] = new Bucket();
        }
        head = 0;
    }

    /** The newest {@code buckets} buckets (the one being filled counts), at most {@link #capacity()}. */
    public Report report(int rows, int buckets) {
        int count = Math.clamp(buckets, 1, bucketCount);
        Bucket[] window = new Bucket[count];
        // Oldest first.
        for (int i = 0; i < count; i++) {
            window[i] = ring[Math.floorMod(head - (count - 1 - i), bucketCount)];
        }
        return report(rows, window);
    }

    private static Report report(int rows, Bucket[] ring) {
        Map<String, Stat> entityTypes = new HashMap<>();
        Map<String, Stat> blockEntityTypes = new HashMap<>();
        Map<Long, Stat> chunks = new HashMap<>();
        Map<String, Stat> levels = new HashMap<>();
        Map<Long, Instance> entityInstances = new HashMap<>();
        Map<Long, Instance> blockEntityInstances = new HashMap<>();
        int ticks = 0;
        long tickNanos = 0;
        long worst = 0;
        for (Bucket bucket : ring) {
            ticks += bucket.ticks;
            tickNanos += bucket.tickNanos;
            worst = Math.max(worst, bucket.worstTick);
            mergeInto(entityTypes, bucket.entityTypes);
            mergeInto(blockEntityTypes, bucket.blockEntityTypes);
            mergeInto(chunks, bucket.chunks);
            mergeInto(levels, bucket.levels);
            mergeInstances(entityInstances, bucket.entities);
            mergeInstances(blockEntityInstances, bucket.blockEntities);
        }
        if (ticks == 0) {
            return Report.EMPTY;
        }
        long entityNanos = entityTypes.values().stream().mapToLong(s -> s.nanos).sum();
        long blockEntityNanos = blockEntityTypes.values().stream().mapToLong(s -> s.nanos).sum();
        return new Report(ticks, tickNanos / 1_000_000.0 / ticks, worst / 1_000_000.0, entityNanos, blockEntityNanos,
                top(entityTypes, rows), top(blockEntityTypes, rows), topChunks(chunks, rows),
                topInstances(entityInstances, blockEntityInstances, rows), top(levels, rows));
    }

    private static void mergeInstances(Map<Long, Instance> target, Map<Long, Instance> source) {
        for (Map.Entry<Long, Instance> entry : source.entrySet()) {
            Instance from = entry.getValue();
            // Buckets are merged oldest first, so the position of an entity that moved ends up the newest one.
            Instance seen = target.computeIfAbsent(entry.getKey(),
                    k -> new Instance(from.kind, from.type, from.x, from.y, from.z));
            seen.stat.merge(from.stat);
        }
    }

    private static <K> void mergeInto(Map<K, Stat> target, Map<K, Stat> source) {
        for (Map.Entry<K, Stat> entry : source.entrySet()) {
            target.computeIfAbsent(entry.getKey(), k -> new Stat()).merge(entry.getValue());
        }
    }

    private static List<Entry> top(Map<String, Stat> stats, int rows) {
        return stats.entrySet().stream()
                .sorted(Comparator.comparingLong((Map.Entry<String, Stat> e) -> e.getValue().nanos).reversed()
                        .thenComparing(Map.Entry::getKey))
                .limit(rows)
                .map(e -> new Entry(e.getKey(), e.getValue().count, e.getValue().nanos, e.getValue().max))
                .toList();
    }

    private static List<ChunkEntry> topChunks(Map<Long, Stat> stats, int rows) {
        return stats.entrySet().stream()
                .sorted(Comparator.comparingLong((Map.Entry<Long, Stat> e) -> e.getValue().nanos).reversed())
                .limit(rows)
                .map(e -> new ChunkEntry((int) (long) e.getKey(), (int) (e.getKey() >> 32), e.getValue().count,
                        e.getValue().nanos, e.getValue().max))
                .toList();
    }

    private static List<InstanceEntry> topInstances(Map<Long, Instance> entities, Map<Long, Instance> blockEntities,
                                                    int rows) {
        return Stream.concat(entities.values().stream(), blockEntities.values().stream())
                .sorted(Comparator.comparingLong((Instance i) -> i.stat.nanos).reversed())
                .limit(rows)
                .map(i -> new InstanceEntry(i.kind, i.type, i.x, i.y, i.z, i.stat.count, i.stat.nanos, i.stat.max))
                .toList();
    }

    /** Shortens {@code minecraft:zombie} style keys for display. */
    public static String shortName(@Nullable String key) {
        if (key == null) {
            return "?";
        }
        return key.startsWith("minecraft:") ? key.substring("minecraft:".length()) : key;
    }
}
