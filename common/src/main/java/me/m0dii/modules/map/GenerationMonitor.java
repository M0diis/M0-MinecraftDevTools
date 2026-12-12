package me.m0dii.modules.map;

import me.m0dii.ModInfo;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.protocol.game.ClientboundLevelChunkWithLightPacket;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunkSection;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.LongAdder;
import java.util.function.Supplier;

/**
 * Watches the game's own world generator while the 3D map asks it for chunks: how long each decoration pass (lakes,
 * ores, vegetation ...) takes, what it adds, what the workers are placing right now, and, for the chunks near the
 * camera, a picture of the chunk after every pass. The generator calls in from two mixins.
 */
public final class GenerationMonitor {
    /** The decoration passes of the game, in the order it runs them. */
    public static final String[] STEPS = {
            "Raw generation", "Lakes", "Local modifications", "Underground structures", "Surface structures",
            "Strongholds", "Underground ores", "Underground decoration", "Fluid springs",
            "Vegetation (trees, flowers)", "Top layer"};

    /** What one worker thread is doing in a decoration run. */
    private static final class Run {
        ChunkAccess chunk;
        boolean counting;
        int current = -1;
        long begun;
        long stepStart;
        @Nullable Map<Block, Integer> last;
        short feature;
        boolean inRegionWrite;
        @Nullable BlockState regionBefore;
    }

    /** The latest thing a worker placed. */
    public static final class Placing {
        volatile int chunkX;
        volatile int chunkZ;
        volatile Supplier<String> what;
        volatile long at;
    }

    private static final ThreadLocal<Run> RUN = new ThreadLocal<>();
    private static final Map<Thread, Placing> PLACING = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<Block, LongAdder> FINAL_COUNTS = new ConcurrentHashMap<>();
    /** The writes the generator made into one chunk, in the order they happened (also those of its neighbours' decoration). */
    static final class ChunkLog {
        int size;
        int[] position = new int[2048];
        byte[] step = new byte[2048];
        short[] feature = new short[2048];
        char[] before = new char[2048];
        char[] after = new char[2048];

        synchronized void add(int index, int passStep, short featureId, int stateBefore, int stateAfter) {
            if (size == position.length) {
                int grown = size * 2;
                position = java.util.Arrays.copyOf(position, grown);
                step = java.util.Arrays.copyOf(step, grown);
                feature = java.util.Arrays.copyOf(feature, grown);
                before = java.util.Arrays.copyOf(before, grown);
                after = java.util.Arrays.copyOf(after, grown);
            }
            position[size] = index;
            step[size] = (byte) passStep;
            feature[size] = featureId;
            before[size] = (char) stateBefore;
            after[size] = (char) stateAfter;
            size++;
        }
    }

    private static final ConcurrentHashMap<Long, ChunkLog> LOGS = new ConcurrentHashMap<>();
    /** Chunks whose record was let go of: a record that starts late would be wrong, so they have none. */
    private static final Set<Long> NO_LOG = ConcurrentHashMap.newKeySet();
    private static final ConcurrentHashMap<String, Short> FEATURE_IDS = new ConcurrentHashMap<>();
    private static final CopyOnWriteArrayList<String> FEATURE_NAMES = new CopyOnWriteArrayList<>(List.of("(unnamed)"));
    @SuppressWarnings("unchecked")
    private static final ConcurrentHashMap<Short, LongAdder>[] FEATURE_BLOCKS = newFeatureMaps();
    private static volatile Map<Block, Integer> owners = Map.of();
    private static volatile long ownersAt;
    private static final LongAdder[] STEP_NANOS = adders();
    private static final LongAdder[] STEP_CHUNKS = adders();
    @SuppressWarnings("unchecked")
    private static final ConcurrentHashMap<Block, LongAdder>[] STEP_ADDED = newMaps();
    private static final LongAdder DECORATED = new LongAdder();
    private static final LongAdder DECORATED_NANOS = new LongAdder();
    private static volatile boolean enabled;
    private static volatile boolean counting;

    private GenerationMonitor() {
    }

    @SuppressWarnings("unchecked")
    private static ConcurrentHashMap<Short, LongAdder>[] newFeatureMaps() {
        ConcurrentHashMap<Short, LongAdder>[] maps = new ConcurrentHashMap[STEPS.length];
        for (int i = 0; i < maps.length; i++) {
            maps[i] = new ConcurrentHashMap<>();
        }
        return maps;
    }

    private static LongAdder[] adders() {
        LongAdder[] adders = new LongAdder[STEPS.length];
        for (int i = 0; i < adders.length; i++) {
            adders[i] = new LongAdder();
        }
        return adders;
    }

    @SuppressWarnings("unchecked")
    private static ConcurrentHashMap<Block, LongAdder>[] newMaps() {
        ConcurrentHashMap<Block, LongAdder>[] maps = new ConcurrentHashMap[STEPS.length];
        for (int i = 0; i < maps.length; i++) {
            maps[i] = new ConcurrentHashMap<>();
        }
        return maps;
    }

    // ---- control (client side) --------------------------------------------------------------------------------

    /** Starts a fresh count. While not enabled the generator is not slowed down at all. */
    static void start() {
        reset();
        enabled = true;
    }

    static void stop() {
        enabled = false;
        reset();
    }

    private static void reset() {
        PLACING.clear();
        FINAL_COUNTS.clear();
        LOGS.clear();
        NO_LOG.clear();
        SECTION_OWNERS.clear();
        FEATURE_IDS.clear();
        FEATURE_NAMES.clear();
        FEATURE_NAMES.add("(unnamed)");
        for (ConcurrentHashMap<Short, LongAdder> map : FEATURE_BLOCKS) {
            map.clear();
        }
        owners = Map.of();
        for (int i = 0; i < STEPS.length; i++) {
            STEP_NANOS[i].reset();
            STEP_CHUNKS[i].reset();
            STEP_ADDED[i].clear();
        }
        DECORATED.reset();
        DECORATED_NANOS.reset();
    }

    /** Whether the generator's passes are counted (they cost a little time). */
    static void setCounting(boolean on) {
        counting = on;
    }

    // ---- reading (client side) --------------------------------------------------------------------------------

    static long decoratedChunks() {
        return DECORATED.sum();
    }

    static double averageDecorationMillis() {
        long count = DECORATED.sum();
        return count == 0 ? 0 : DECORATED_NANOS.sum() / 1.0e6 / count;
    }

    /** Chunks that ran this pass, and their average time for it, in milliseconds. */
    static long stepChunks(int step) {
        return STEP_CHUNKS[step].sum();
    }

    static double stepMillis(int step) {
        long count = STEP_CHUNKS[step].sum();
        return count == 0 ? 0 : STEP_NANOS[step].sum() / 1.0e6 / count;
    }

    /** What this pass added, over every chunk that was watched: the biggest few block kinds. */
    static List<Map.Entry<Block, Long>> stepAdded(int step, int limit) {
        List<Map.Entry<Block, Long>> list = new ArrayList<>();
        STEP_ADDED[step].forEach((block, count) -> list.add(Map.entry(block, count.sum())));
        list.sort(Map.Entry.<Block, Long>comparingByValue().reversed());
        return list.size() > limit ? list.subList(0, limit) : list;
    }

    /** What the workers placed in the last moment. */
    static List<String> placingNow(long nowNanos) {
        List<String> lines = new ArrayList<>();
        for (Placing placing : PLACING.values()) {
            Supplier<String> what = placing.what;
            if (what == null || nowNanos - placing.at > 700_000_000L) {
                continue;
            }
            try {
                String name = what.get();
                lines.add("(" + placing.chunkX + ", " + placing.chunkZ + ")  " + (name == null ? "" : name.replace("minecraft:", "")));
            } catch (RuntimeException ignored) {
                // a supplier that cannot be read now
            }
        }
        lines.sort(Comparator.naturalOrder());
        return lines;
    }

    // ---- called by the generator (server threads) -------------------------------------------------------------

    /** A decoration run starts for the chunk: the terrain is done. */
    public static void decorationStart(net.minecraft.world.level.WorldGenLevel level, ChunkAccess chunk) {
        if (!enabled) {
            return;
        }
        Run run = new Run();
        run.chunk = chunk;
        run.counting = counting;
        run.begun = run.stepStart = System.nanoTime();
        RUN.set(run);
        if (run.counting) {
            run.last = counts(chunk);
            registerSections(level, chunk);
        }
    }

    /** The generator is about to place things of this pass (called before each of its features). */
    public static void decorationStep(int step) {
        Run run = RUN.get();
        if (run == null || step <= run.current || step >= STEPS.length) {
            return;
        }
        finish(run);
        run.current = step;
        run.stepStart = System.nanoTime();
    }

    /** The decoration run is over. */
    public static void decorationEnd() {
        Run run = RUN.get();
        if (run == null) {
            return;
        }
        RUN.remove();
        finish(run);
        DECORATED.increment();
        DECORATED_NANOS.add(System.nanoTime() - run.begun);
        if (run.last != null) {
            run.last.forEach((block, count) -> FINAL_COUNTS.computeIfAbsent(block, key -> new LongAdder()).add(count));
        }
    }

    /** Completes the pass that was running (if any): its time, and what it added. */
    private static void finish(Run run) {
        int done = run.current;
        if (done < 0) {
            return;
        }
        long elapsed = System.nanoTime() - run.stepStart;
        STEP_NANOS[done].add(elapsed);
        STEP_CHUNKS[done].increment();
        if (run.counting && run.last != null) {
            Map<Block, Integer> after = counts(run.chunk);
            record(done, run.last, after);
            run.last = after;
        }
    }

    private static void record(int step, Map<Block, Integer> before, Map<Block, Integer> after) {
        for (Map.Entry<Block, Integer> entry : after.entrySet()) {
            int delta = entry.getValue() - before.getOrDefault(entry.getKey(), 0);
            if (delta > 0 && !entry.getKey().defaultBlockState().isAir()) {
                STEP_ADDED[step].computeIfAbsent(entry.getKey(), block -> new LongAdder()).add(delta);
            }
        }
    }

    /** What a worker places: the feature (or structure) it is working on, for the live list. */
    public static void placing(WorldGenRegion region, @Nullable Supplier<String> what) {
        if (!enabled || what == null) {
            return;
        }
        Run run = RUN.get();
        if (run != null && counting) {
            run.feature = featureId(what);
        }
        Placing placing = PLACING.computeIfAbsent(Thread.currentThread(), thread -> new Placing());
        ChunkPos center = region.getCenter();
        placing.chunkX = center.x();
        placing.chunkZ = center.z();
        placing.what = what;
        placing.at = System.nanoTime();
    }

    private static short featureId(Supplier<String> what) {
        try {
            String name = what.get();
            if (name == null) {
                return 0;
            }
            Short known = FEATURE_IDS.get(name);
            if (known != null) {
                return known;
            }
            synchronized (FEATURE_NAMES) {
                Short id = FEATURE_IDS.get(name);
                if (id == null) {
                    FEATURE_NAMES.add(name);
                    id = (short) (FEATURE_NAMES.size() - 1);
                    FEATURE_IDS.put(name, id);
                }
                return id;
            }
        } catch (RuntimeException e) {
            return 0;
        }
    }

    /** Which chunk a section belongs to (a section does not know), while a decoration run can write into it. */
    private record Owner(long chunkKey, int sectionIndex, long stamp) {
    }

    private static final ConcurrentHashMap<LevelChunkSection, Owner> SECTION_OWNERS = new ConcurrentHashMap<>();

    /** The chunk being decorated and its neighbours: everything the run may write into. */
    private static void registerSections(net.minecraft.world.level.WorldGenLevel level, ChunkAccess center) {
        long now = System.nanoTime();
        ChunkPos pos = center.getPos();
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                try {
                    ChunkAccess chunk = dx == 0 && dz == 0 ? center : level.getChunk(pos.x() + dx, pos.z() + dz);
                    long key = MapWorldView.key(chunk.getPos().x(), chunk.getPos().z());
                    LevelChunkSection[] sections = chunk.getSections();
                    for (int i = 0; i < sections.length; i++) {
                        if (sections[i] != null) {
                            SECTION_OWNERS.put(sections[i], new Owner(key, i, now));
                        }
                    }
                } catch (RuntimeException ignored) {
                    // a neighbour outside what this run may touch
                }
            }
        }
    }

    /** A block was written into a section by the generator: which pass and feature did it, and what it replaced. */
    /** A feature or structure is about to place a block through the generation region. */
    public static void regionWriteStart(net.minecraft.server.level.WorldGenRegion region, BlockPos pos) {
        if (!counting) {
            return;
        }
        Run run = RUN.get();
        if (run == null || run.current < 0) {
            return;
        }
        run.inRegionWrite = true;
        run.regionBefore = region.getBlockState(pos);
    }

    public static void regionWriteEnd(net.minecraft.server.level.WorldGenRegion region, BlockPos pos, BlockState after) {
        Run run = RUN.get();
        if (run == null || !run.inRegionWrite) {
            return;
        }
        run.inRegionWrite = false;
        BlockState before = run.regionBefore;
        run.regionBefore = null;
        BlockState now = region.getBlockState(pos);
        if (before == null || before == now) {
            return;
        }
        after = now;
        long chunkKey = MapWorldView.key(pos.getX() >> 4, pos.getZ() >> 4);
        if (NO_LOG.contains(chunkKey)) {
            return;
        }
        int y = pos.getY() - region.getMinY();
        if (y < 0) {
            return;
        }
        LOGS.computeIfAbsent(chunkKey, key -> new ChunkLog())
                .add(y << 8 | (pos.getZ() & 15) << 4 | (pos.getX() & 15), run.current, run.feature,
                        Block.BLOCK_STATE_REGISTRY.getId(before), Block.BLOCK_STATE_REGISTRY.getId(after));
        FEATURE_BLOCKS[run.current].computeIfAbsent(run.feature, key -> new LongAdder()).increment();
    }


    public static void sectionWritten(LevelChunkSection section, int x, int y, int z, @Nullable BlockState before, BlockState after) {
        if (!counting || before == null || before == after) {
            return;
        }
        Run run = RUN.get();
        if (run == null || run.current < 0 || run.inRegionWrite) {
            return;
        }
        Owner owner = SECTION_OWNERS.get(section);
        if (owner == null || NO_LOG.contains(owner.chunkKey())) {
            return;
        }
        LOGS.computeIfAbsent(owner.chunkKey(), key -> new ChunkLog())
                .add(((owner.sectionIndex() << 4) + (y & 15)) << 8 | (z & 15) << 4 | (x & 15), run.current, run.feature,
                        Block.BLOCK_STATE_REGISTRY.getId(before), Block.BLOCK_STATE_REGISTRY.getId(after));
        FEATURE_BLOCKS[run.current].computeIfAbsent(run.feature, key -> new LongAdder()).increment();
    }

    static @Nullable ChunkLog log(long chunkKey) {
        return NO_LOG.contains(chunkKey) ? null : LOGS.get(chunkKey);
    }

    /** Keeps the logs of the chunks nearest to a chunk and lets go of the rest. */
    static void trimLogs(int centerX, int centerZ, int keep) {
        long cutoff = System.nanoTime() - 30_000_000_000L;
        SECTION_OWNERS.values().removeIf(owner -> owner.stamp() < cutoff);
        if (LOGS.size() <= keep) {
            return;
        }
        List<Long> keys = new ArrayList<>(LOGS.keySet());
        keys.sort(Comparator.comparingDouble(key -> Math.hypot((int) (key >> 32) - centerX, (int) (long) key - centerZ)));
        for (long key : keys.subList(keep, keys.size())) {
            LOGS.remove(key);
            NO_LOG.add(key);
        }
    }

    /** The features of a pass that wrote most blocks, with how many. */
    static List<Map.Entry<Short, Long>> featuresOf(int step, int limit) {
        List<Map.Entry<Short, Long>> list = new ArrayList<>();
        FEATURE_BLOCKS[step].forEach((id, count) -> list.add(Map.entry(id, count.sum())));
        list.sort(Map.Entry.<Short, Long>comparingByValue().reversed());
        return list.size() > limit ? list.subList(0, limit) : list;
    }

    static String featureName(short id) {
        return id < 0 || id >= FEATURE_NAMES.size() ? "?" : FEATURE_NAMES.get(id).replace("minecraft:", "").replace('_', ' ');
    }

    private static Map<Block, Integer> counts(ChunkAccess chunk) {
        Map<Block, Integer> counts = new HashMap<>();
        for (LevelChunkSection section : chunk.getSections()) {
            if (section == null || section.hasOnlyAir()) {
                continue;
            }
            section.getStates().count((state, count) -> counts.merge(state.getBlock(), count, Integer::sum));
        }
        return counts;
    }

    /**
     * The pass that makes a kind of block: the one that added most of what exists of it, if that is most of it. Blocks
     * that belong to the terrain itself (stone, dirt, water, sand ...) have no such pass and stay in every picture.
     * Returns the index of the pass, or -1.
     */
    static int owner(Block block) {
        long now = System.nanoTime();
        if (now - ownersAt > 1_000_000_000L) {
            owners = computeOwners();
            ownersAt = now;
        }
        return owners.getOrDefault(block, -1);
    }

    private static Map<Block, Integer> computeOwners() {
        Map<Block, Integer> result = new HashMap<>();
        FINAL_COUNTS.forEach((block, total) -> {
            long all = total.sum();
            if (all <= 0) {
                return;
            }
            int best = -1;
            double bestShare = 0.55;
            for (int step = 0; step < STEPS.length; step++) {
                LongAdder added = STEP_ADDED[step].get(block);
                if (added != null && added.sum() / (double) all >= bestShare) {
                    bestShare = added.sum() / (double) all;
                    best = step;
                }
            }
            if (best >= 0) {
                result.put(block, best);
            }
        });
        return result;
    }

    /** A readable name for a block. */
    static String name(Block block) {
        String id = BuiltInRegistries.BLOCK.getKey(block).getPath();
        return id.replace('_', ' ');
    }
}
