package me.m0dii.modules.map;

import me.m0dii.ModInfo;
import me.m0dii.modules.freecam.CameraEntity;
import me.m0dii.modules.seed.SeedExtractorModule;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.network.protocol.game.ClientboundForgetLevelChunkPacket;
import net.minecraft.network.protocol.game.ClientboundLevelChunkWithLightPacket;
import net.minecraft.network.protocol.game.ClientboundLightUpdatePacket;
import net.minecraft.network.protocol.game.ClientboundSetChunkCacheCenterPacket;
import net.minecraft.network.protocol.game.ClientboundSetChunkCacheRadiusPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.biome.BiomeResolver;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.PalettedContainerFactory;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * The 3D view of the world map: the game's own renderer, looking at chunks that were never sent by a server. While
 * it runs, chunks of the seed's world are fed to the client like network packets, from a camera that flies freely.
 *
 * <p>Two sources: terrain made from the seed alone, quickly and for any seed, and (in singleplayer) the real chunks
 * of the integrated server with trees, structures, caves and light, which replace the first as they are done.
 */
final class MapWorldView {
    static final int MAX_VIEW_CHUNKS = 32;
    static final int MAX_FLIGHT_RADIUS = 14;
    /** Finished chunks are added for at most this long a frame (at least one is always added). */
    private static final long APPLY_BUDGET_NANOS = 3_000_000L;
    private static final int[][] OFFSETS = offsets(MAX_VIEW_CHUNKS + 1);

    static long key(int x, int z) {
        return ((long) x << 32) | (z & 0xFFFFFFFFL);
    }

    /** @param fixed a picture chosen on purpose (a stage of the timeline): it is shown as it is */
    private record Result(int x, int z, ClientboundLevelChunkWithLightPacket packet, boolean exact, boolean fixed, int stage) {
        Result(int x, int z, ClientboundLevelChunkWithLightPacket packet, boolean exact) {
            this(x, z, packet, exact, false, -1);
        }
    }

    /** The timeline: what the stage selector can show. 0 is the terrain, 1 to 11 the decoration passes, then the finished chunk. */
    static final int STAGE_TERRAIN = 0;
    static final int STAGE_FINAL = GenerationMonitor.STEPS.length + 1;
    /** How many chunks keep their pictures of the passes (the nearest to the camera). */
    static final int STAGE_KEEP = 400;
    private static boolean[] newVisible() {
        boolean[] all = new boolean[GenerationMonitor.STEPS.length];
        java.util.Arrays.fill(all, true);
        return all;
    }

    private static final long PLAY_STEP_NANOS = 1_600_000_000L;
    private static final int[] NO_STATUS = new int[ChunkStatus.FULL.getIndex() + 1];

    private final Minecraft client = Minecraft.getInstance();
    private final SeedWorld seed;
    private final ClientLevel level;
    private final String dimension;
    private final PalettedContainerFactory containers;
    private final ThreadLocal<BiomeResolver> resolvers;
    private final ExecutorService pool;
    private final ConcurrentLinkedQueue<Result> done = new ConcurrentLinkedQueue<>();
    private final Set<Long> synthPending = ConcurrentHashMap.newKeySet();
    private final Set<Long> exactPending = ConcurrentHashMap.newKeySet();
    private final AtomicInteger synthInFlight = new AtomicInteger();
    private final AtomicInteger exactInFlight = new AtomicInteger();
    /** What this view put into the chunk cache: chunk position to whether the real thing is there. */
    private final Map<Long, Boolean> injected = new HashMap<>();
    /** Real chunks that could not be had, until when to leave them alone (nanoTime). */
    private final Map<Long, Long> failedExact = new ConcurrentHashMap<>();
    private final @Nullable ServerLevel server;
    private final boolean roaming;

    private final int originalRenderDistance;
    private final int originalRadius;
    private final int playerChunkX;
    private final int playerChunkZ;
    private int centerX = Integer.MIN_VALUE;
    private int centerZ = Integer.MIN_VALUE;
    private int frames;
    private boolean started;
    private volatile boolean stopped;
    private volatile int cameraChunkX;
    private volatile int cameraChunkZ;
    private final java.util.concurrent.atomic.AtomicLong synthNanos = new java.util.concurrent.atomic.AtomicLong();
    private final java.util.concurrent.atomic.AtomicLong exactNanos = new java.util.concurrent.atomic.AtomicLong();
    private final java.util.concurrent.atomic.AtomicInteger synthDone = new java.util.concurrent.atomic.AtomicInteger();
    private final java.util.concurrent.atomic.AtomicInteger exactDoneCount = new java.util.concurrent.atomic.AtomicInteger();
    private long applyNanos;
    private final long startedAt = System.nanoTime();
    private boolean placed;
    /** What the stage bar shows as chosen: a stage, or -1 when passes and features were picked one by one. */
    private int stage = STAGE_FINAL;
    private final boolean[] passVisible = newVisible();
    private final Set<Short> hiddenFeatures = ConcurrentHashMap.newKeySet();
    private volatile int maskVersion;
    private int focusPass = -1;
    /** Whether the generator's passes are pictured (they cost a little time; only while the timeline is open). */
    private volatile boolean capturing;
    private boolean playing;
    private long playedAt;
    /** The finished packets of the chunks that have pictures, to go back to them. */
    private final Map<Long, ClientboundLevelChunkWithLightPacket> finals = new HashMap<>();
    private volatile int[] statusCounts = NO_STATUS;
    private volatile int[] stepsSeen = new int[0];
    private boolean hiddenGui;
    private final MapCameraController controller = new MapCameraController();
    private int generated;
    private int appliedExact;

    /** The running view, for the game tests. */
    static volatile @Nullable MapWorldView current;

    /** The latest numbers, for the game tests. */
    static volatile String lastStats = "";
    /** Chunks within the view that the client does not have, for the game tests. */
    static volatile int lastHoles;

    final FlyCamera camera = new FlyCamera();
    /** Chunks around the camera that are shown. */
    private int viewChunks;
    /** Chunks around the camera that the real world generator makes, in singleplayer (0 for none). */
    private int exactChunks;
    private final int maxSynthInFlight;
    private final int maxExactInFlight;

    MapWorldView(SeedWorld seed, String dimension, int viewChunks, int exactChunks) {
        this.viewChunks = viewChunks;
        this.exactChunks = exactChunks;
        this.seed = seed;
        this.level = client.level;
        this.dimension = dimension;
        this.containers = PalettedContainerFactory.create(level.registryAccess());
        this.resolvers = ThreadLocal.withInitial(seed::biomes);
        var singleplayer = client.getSingleplayerServer();
        this.server = singleplayer == null ? null : singleplayer.getLevel(level.dimension());
        // Without the integrated server, the real chunks near the player cannot be sent again afterwards.
        this.roaming = server != null;
        this.originalRenderDistance = client.options.renderDistance().get();
        this.originalRadius = client.options.getEffectiveRenderDistance();
        this.playerChunkX = client.player.chunkPosition().x();
        this.playerChunkZ = client.player.chunkPosition().z();
        int cores = Runtime.getRuntime().availableProcessors();
        int threads = Math.clamp(cores - 2, 1, 16);
        this.maxSynthInFlight = threads * 2;
        this.maxExactInFlight = Math.clamp(cores * 3, 16, 64);
        AtomicInteger counter = new AtomicInteger();
        this.pool = Executors.newFixedThreadPool(threads, runnable -> {
            Thread thread = new Thread(runnable, "M0 Map World " + counter.incrementAndGet());
            thread.setDaemon(true);
            thread.setPriority(Thread.MIN_PRIORITY + 1);
            return thread;
        });
    }

    boolean exactAvailable() {
        return server != null;
    }

    boolean roaming() {
        return roaming;
    }

    int generated() {
        return generated;
    }

    int exactDone() {
        return appliedExact;
    }

    int previewCount() {
        return synthDone.get();
    }

    double previewMillis() {
        return synthNanos.get() / 1.0e6 / Math.max(1, synthDone.get());
    }

    int exactCount() {
        return exactDoneCount.get();
    }

    int pending() {
        return synthInFlight.get() + exactInFlight.get() + done.size();
    }

    // ---- start and stop ---------------------------------------------------------------------------------------

    void start(double x, double y, double z, float yaw, float pitch) {
        started = true;
        current = this;
        GenerationMonitor.start();
        camera.place(x, y, z, yaw, pitch);
        // A controller makes the freecam machinery treat this camera as scripted: no hand, no manual movement.
        CameraEntity.setController(controller);
        CameraEntity.setCameraState(true);
        hiddenGui = client.gui.hud.isHidden();
        if (!hiddenGui) {
            client.gui.hud.toggle();
        }
        applyViewDistance();
        updateCenter(true);
    }

    private void applyViewDistance() {
        client.options.renderDistance().set(Math.max(originalRenderDistance, viewChunks));
        client.getConnection().handleSetChunkCacheRadius(new ClientboundSetChunkCacheRadiusPacket(viewChunks));
    }

    int viewChunks() {
        return viewChunks;
    }

    int exactChunks() {
        return exactChunks;
    }

    /** Changes how far is shown and how far the real generator is used; takes effect at once. */
    void setRadii(int view, int exact) {
        view = Math.clamp(view, 4, MAX_VIEW_CHUNKS);
        exact = server == null ? 0 : Math.clamp(exact, 0, view);
        boolean viewChanged = view != viewChunks;
        viewChunks = view;
        exactChunks = exact;
        if (viewChanged && started && !stopped) {
            applyViewDistance();
        }
    }

    void stop() {
        if (!started || stopped) {
            return;
        }
        stopped = true;
        if (current == this) {
            current = null;
        }
        GenerationMonitor.stop();
        finals.clear();
        pool.shutdownNow();
        controller.active = false;
        CameraEntity.clearController();
        CameraEntity.setCameraState(false);
        if (client.gui.hud.isHidden() != hiddenGui) {
            client.gui.hud.toggle();
        }
        for (long key : new ArrayList<>(injected.keySet())) {
            forget(key);
        }
        injected.clear();
        client.options.renderDistance().set(originalRenderDistance);
        var connection = client.getConnection();
        if (connection != null && client.level == level) {
            connection.handleSetChunkCacheRadius(new ClientboundSetChunkCacheRadiusPacket(originalRadius));
            connection.handleSetChunkCacheCenter(new ClientboundSetChunkCacheCenterPacket(playerChunkX, playerChunkZ));
            restoreRealChunks();
        }
        done.clear();
    }

    /** Sends the chunks around the player again, which the cache may have dropped or replaced meanwhile. */
    private void restoreRealChunks() {
        if (server == null) {
            return;
        }
        ServerChunkCache cache = server.getChunkSource();
        server.getServer().execute(() -> {
            for (int dx = -originalRadius; dx <= originalRadius; dx++) {
                for (int dz = -originalRadius; dz <= originalRadius; dz++) {
                    LevelChunk chunk = cache.getChunkNow(playerChunkX + dx, playerChunkZ + dz);
                    if (chunk != null) {
                        ClientboundLevelChunkWithLightPacket packet =
                                new ClientboundLevelChunkWithLightPacket(chunk, server.getLightEngine(), null, null);
                        client.execute(() -> {
                            if (client.level == level && client.getConnection() != null) {
                                deliver(client, level, packet);
                            }
                        });
                    }
                }
            }
        });
    }

    /**
     * Puts a chunk into the client the way a server's packet does. A chunk that is already there is read into directly:
     * the connection's handler leaves it as it was, which would keep the old picture on screen.
     */
    private static void deliver(Minecraft client, ClientLevel level, ClientboundLevelChunkWithLightPacket packet) {
        SeedExtractorModule.inject(() -> {
            var cache = level.getChunkSource();
            if (cache.getChunk(packet.x(), packet.z(), ChunkStatus.FULL, false) != null) {
                cache.replaceWithPacketData(packet.x(), packet.z(), packet.chunkData());
                client.getConnection().handleLightUpdatePacket(
                        new ClientboundLightUpdatePacket(packet.x(), packet.z(), packet.lightData()));
                level.setSectionRangeDirty(packet.x(), level.getMinSectionY(), packet.z(), packet.x(), level.getMaxSectionY(),
                        packet.z());
            } else {
                client.getConnection().handleLevelChunkWithLight(packet);
            }
        });
    }

    private void forget(long key) {
        ChunkPos pos = new ChunkPos((int) (key >> 32), (int) key);
        if (client.getConnection() != null && client.level == level) {
            client.getConnection().handleForgetLevelChunk(new ClientboundForgetLevelChunkPacket(pos));
        }
    }

    // ---- per frame --------------------------------------------------------------------------------------------

    /** Once per frame: moves the camera, applies finished chunks and starts new ones. */
    void frame(float seconds) {
        if (!started || stopped || client.level != level) {
            return;
        }
        camera.update(seconds, level, roaming ? Double.NaN : playerChunkX, roaming ? Double.NaN : playerChunkZ);
        if (!placed) {
            double ground = groundAt(camera.x, camera.z);
            if (!Double.isNaN(ground)) {
                camera.y = ground + 45;
                placed = true;
            }
        }
        CameraEntity entity = CameraEntity.getCamera();
        if (entity != null) {
            entity.setRenderPoseExact(new Vec3(camera.x, camera.y, camera.z), camera.yaw, camera.pitch);
        }
        cameraChunkX = (int) Math.floor(camera.x) >> 4;
        cameraChunkZ = (int) Math.floor(camera.z) >> 4;
        updateCenter(false);
        frames++;
        applyFinished();
        lastStats = details();
        schedule();
        advancePlayback();
        if (frames % 10 == 0) {
            pollStatuses();
        }
        if (frames % 20 == 0) {
            lastHoles = holes();
            reconcile();
        }
        if (frames % 40 == 0) {
            evict();
        }
    }

    private void updateCenter(boolean force) {
        int x = roaming ? (int) Math.floor(camera.x) >> 4 : playerChunkX;
        int z = roaming ? (int) Math.floor(camera.z) >> 4 : playerChunkZ;
        if (force || x != centerX || z != centerZ) {
            centerX = x;
            centerZ = z;
            client.getConnection().handleSetChunkCacheCenter(new ClientboundSetChunkCacheCenterPacket(x, z));
        }
    }

    private boolean isReal(int x, int z) {
        return !injected.containsKey(key(x, z)) && level.getChunkSource().getChunk(x, z, ChunkStatus.FULL, false) != null;
    }

    private boolean withinWindow(int x, int z) {
        return roaming || Math.abs(x - playerChunkX) <= viewChunks + 1 && Math.abs(z - playerChunkZ) <= viewChunks + 1;
    }

    private void schedule() {
        double yaw = Math.toRadians(camera.yaw);
        double forwardX = -Math.sin(yaw);
        double forwardZ = Math.cos(yaw);
        // Chunks in front of the camera first, then the rest: what is looked at fills in before what is behind.
        for (int pass = 0; pass < 2; pass++) {
            for (int[] offset : OFFSETS) {
                int distance = offset[0] * offset[0] + offset[1] * offset[1];
                if (distance > viewChunks * viewChunks) {
                    break;
                }
                boolean ahead = distance < 9 || (offset[0] * forwardX + offset[1] * forwardZ) > 0.35 * Math.sqrt(distance);
                if (ahead != (pass == 0)) {
                    continue;
                }
                scheduleChunk(cameraChunkX + offset[0], cameraChunkZ + offset[1], distance);
            }
        }
    }

    private void scheduleChunk(int x, int z, int distance) {
        if (!withinWindow(x, z)) {
            return;
        }
        long key = key(x, z);
        Boolean have = injected.get(key);
        Long retryAt = failedExact.get(key);
        boolean cooling = retryAt != null && System.nanoTime() < retryAt;
        // A real chunk that failed is replaced by the seed's terrain until it can be tried again.
        boolean wantsExact = server != null && distance <= exactChunks * exactChunks && !cooling;
        if (wantsExact) {
            // The real generator is fast enough to fill the near area itself; a preview there would only compete.
            if ((have == null || !have) && exactInFlight.get() < maxExactInFlight
                    && !isReal(x, z) && exactPending.add(key)) {
                exactInFlight.incrementAndGet();
                requestExact(x, z, key);
            }
        } else if (have == null && synthInFlight.get() < maxSynthInFlight && !isReal(x, z) && synthPending.add(key)) {
            synthInFlight.incrementAndGet();
            pool.execute(() -> synthesize(x, z, key));
        }
    }

    private void synthesize(int x, int z, long key) {
        try {
            if (stopped || Math.abs(x - cameraChunkX) > viewChunks + 2 || Math.abs(z - cameraChunkZ) > viewChunks + 2) {
                return;
            }
            long begun = System.nanoTime();
            BiomeResolver resolver = resolvers.get();
            BiomeResolver mapped = SynthChunks.clientBiomes(level, resolver);
            ClientboundLevelChunkWithLightPacket packet =
                    SynthChunks.generate(seed, level, containers, resolver, mapped, x, z);
            synthNanos.addAndGet(System.nanoTime() - begun);
            synthDone.incrementAndGet();
            if (packet != null) {
                done.add(new Result(x, z, packet, false));
            }
        } catch (RuntimeException | Error e) {
            ModInfo.LOGGER.warn("Could not make terrain for the 3D map: {}", e.toString());
        } finally {
            synthPending.remove(key);
            synthInFlight.decrementAndGet();
        }
    }

    /** Asks the integrated server for the real chunk; it generates it if it does not exist yet. */
    private void requestExact(int x, int z, long key) {
        ServerChunkCache cache = server.getChunkSource();
        server.getServer().execute(() -> {
            if (stopped) {
                finishExact(key);
                return;
            }
            boolean existed = cache.getChunkNow(x, z) != null;
            long begun = System.nanoTime();
            cache.getChunkFuture(x, z, ChunkStatus.FULL, true).thenAcceptAsync(result -> {
                try {
                    if (result.orElse(null) instanceof LevelChunk chunk && !stopped) {
                        ClientboundLevelChunkWithLightPacket packet =
                                new ClientboundLevelChunkWithLightPacket(chunk, server.getLightEngine(), null, null);
                        // A chunk made only to be looked at is not saved with the world.
                        if (!existed) {
                            chunk.tryMarkSaved();
                        }
                        done.add(new Result(x, z, packet, true));
                        exactNanos.addAndGet(System.nanoTime() - begun);
                        exactDoneCount.incrementAndGet();
                    } else {
                        failedExact.put(key, System.nanoTime() + 5_000_000_000L);
                    }
                } catch (RuntimeException e) {
                    failedExact.put(key, System.nanoTime() + 5_000_000_000L);
                    ModInfo.LOGGER.warn("Could not read a chunk for the 3D map: {}", e.toString());
                } finally {
                    finishExact(key);
                }
            }, server.getServer());
        });
    }

    private void finishExact(long key) {
        exactPending.remove(key);
        exactInFlight.decrementAndGet();
    }

    private void applyFinished() {
        long begun = System.nanoTime();
        for (int i = 0; ; i++) {
            if (i > 0 && System.nanoTime() - begun > APPLY_BUDGET_NANOS) {
                return;
            }
            Result result = done.poll();
            if (result == null) {
                return;
            }
            long key = key(result.x(), result.z());
            Boolean have = injected.get(key);
            if (have != null && have && !result.exact()) {
                continue;
            }
            if (have == null && isReal(result.x(), result.z())) {
                continue;
            }
            if (Math.abs(result.x() - cameraChunkX) > viewChunks + 2 || Math.abs(result.z() - cameraChunkZ) > viewChunks + 2) {
                continue;
            }
            if (result.fixed() && result.stage() != maskVersion) {
                continue;
            }
            ClientboundLevelChunkWithLightPacket shown = result.packet();
            if (result.exact() && !result.fixed() && capturing) {
                // Keep the finished chunk; at an earlier stage the picture of that stage is made and shown instead.
                finals.put(key, shown);
                if (!allVisible()) {
                    buildPicture(key, shown);
                    continue;
                }
            }
            try {
                long one = System.nanoTime();
                ClientboundLevelChunkWithLightPacket packetToShow = shown;
                deliver(client, level, packetToShow);
                applyNanos += System.nanoTime() - one;
                // The client ignores a chunk that is outside the area it keeps (the camera may have moved on).
                if (level.getChunkSource().getChunk(result.x(), result.z(), ChunkStatus.FULL, false) == null) {
                    continue;
                }
                injected.put(key, result.exact());
                generated++;
                if (result.exact()) {
                    appliedExact++;
                }
            } catch (RuntimeException e) {
                ModInfo.LOGGER.warn("The 3D map could not add a chunk: {}", e.toString());
            }
        }
    }

    // ---- the timeline -----------------------------------------------------------------------------------------

    int stage() {
        return stage;
    }

    boolean playing() {
        return playing;
    }

    int[] statusCounts() {
        return statusCounts;
    }

    boolean allVisible() {
        for (boolean on : passVisible) {
            if (!on) {
                return false;
            }
        }
        return hiddenFeatures.isEmpty();
    }

    boolean passVisible(int step) {
        return passVisible[step];
    }

    boolean featureHidden(short id) {
        return hiddenFeatures.contains(id);
    }

    int focusPass() {
        return focusPass;
    }

    /** Shows the world as it was after a pass of the generator: the terrain alone (0), up to a pass (1 and on), or finished. */
    void setStage(int next) {
        int target = Math.clamp(next, STAGE_TERRAIN, STAGE_FINAL);
        for (int step = 0; step < passVisible.length; step++) {
            passVisible[step] = step < target;
        }
        hiddenFeatures.clear();
        refresh();
    }

    /** Shows or hides what one pass of the generator made. */
    void togglePass(int step) {
        passVisible[step] = !passVisible[step];
        focusPass = step;
        refresh();
    }

    /** Shows or hides what one feature (trees, a kind of ore ...) made. */
    void toggleFeature(short id) {
        if (!hiddenFeatures.remove(id)) {
            hiddenFeatures.add(id);
        }
        refresh();
    }

    void focus(int step) {
        focusPass = focusPass == step ? -1 : step;
    }

    /** The choice changed: every chunk that can be changed is made again. */
    private void refresh() {
        maskVersion++;
        int shown = 0;
        for (boolean on : passVisible) {
            if (on) {
                shown++;
            }
        }
        boolean contiguous = true;
        for (int step = 0; step < passVisible.length; step++) {
            contiguous &= passVisible[step] == (step < shown);
        }
        if (!hiddenFeatures.isEmpty() || !contiguous) {
            stage = -1;
        } else {
            stage = shown == 0 ? STAGE_TERRAIN : shown == passVisible.length ? STAGE_FINAL : shown;
        }
        for (Map.Entry<Long, ClientboundLevelChunkWithLightPacket> entry : new ArrayList<>(finals.entrySet())) {
            if (allVisible()) {
                done.add(new Result((int) (entry.getKey() >> 32), (int) (long) entry.getKey(), entry.getValue(), true, true, maskVersion));
            } else {
                buildPicture(entry.getKey(), entry.getValue());
            }
        }
    }

    /** Makes the picture of a chunk for what is shown now, on a worker thread; it is used if nothing was changed meanwhile. */
    private void buildPicture(long key, ClientboundLevelChunkWithLightPacket finished) {
        if (stopped) {
            return;
        }
        int version = maskVersion;
        boolean[] visible = passVisible.clone();
        Set<Short> hidden = Set.copyOf(hiddenFeatures);
        pool.execute(() -> {
            try {
                if (stopped || version != maskVersion) {
                    return;
                }
                done.add(new Result((int) (key >> 32), (int) key,
                        StagePictures.build(level, finished, GenerationMonitor.log(key), visible, hidden), true, true, version));
            } catch (RuntimeException e) {
                ModInfo.LOGGER.debug("Could not make a picture of a chunk: {}", e.toString());
            }
        });
    }

    void setCapturing(boolean on) {
        if (capturing == on) {
            return;
        }
        if (!on) {
            if (!allVisible()) {
                setStage(STAGE_FINAL);
            }
            playing = false;
            finals.clear();
        }
        capturing = on;
        GenerationMonitor.setCounting(on);
    }

    void togglePlaying() {
        playing = !playing;
        playedAt = System.nanoTime();
        if (playing && (stage == STAGE_FINAL || stage < 0)) {
            setStage(STAGE_TERRAIN);
        }
    }

    /** The stages worth stopping at: the terrain, the passes that placed something, and the finished chunk. */
    List<Integer> interestingStages() {
        List<Integer> list = new ArrayList<>();
        list.add(STAGE_TERRAIN);
        for (int step = 0; step < GenerationMonitor.STEPS.length; step++) {
            if (GenerationMonitor.stepChunks(step) > 0) {
                list.add(step + 1);
            }
        }
        list.add(STAGE_FINAL);
        return list;
    }

    private void advancePlayback() {
        if (!playing || System.nanoTime() - playedAt < PLAY_STEP_NANOS) {
            return;
        }
        playedAt = System.nanoTime();
        List<Integer> stops = interestingStages();
        int at = stops.indexOf(stage);
        setStage(stops.get(at < 0 || at + 1 >= stops.size() ? 0 : at + 1));
    }

    /** Asks the server which stage the chunks being made are at (on its own thread, which owns that data). */
    private void pollStatuses() {
        if (server == null || exactPending.isEmpty()) {
            statusCounts = NO_STATUS;
            return;
        }
        long[] keys = exactPending.stream().mapToLong(Long::longValue).toArray();
        ServerChunkCache cache = server.getChunkSource();
        server.getServer().execute(() -> {
            int[] counts = new int[NO_STATUS.length];
            for (long key : keys) {
                var holder = cache.chunkMap.getUpdatingChunkIfPresent(ChunkPos.pack((int) (key >> 32), (int) key));
                if (holder != null && holder.getLatestStatus() != null) {
                    counts[holder.getLatestStatus().getIndex()]++;
                }
            }
            statusCounts = counts;
        });
    }

    /** What is known about one chunk, for the timeline's chunk view. */
    List<String> describe(int chunkX, int chunkZ) {
        long key = key(chunkX, chunkZ);
        List<String> lines = new ArrayList<>();
        lines.add("Chunk " + chunkX + ", " + chunkZ + "  (blocks " + chunkX * 16 + ", " + chunkZ * 16 + ")");
        Boolean exact = injected.get(key);
        if (exact == null) {
            lines.add(level.getChunkSource().getChunk(chunkX, chunkZ, ChunkStatus.FULL, false) != null
                    ? "Sent to you by the server" : "Not loaded yet");
        } else if (!exact) {
            lines.add("Seed preview: terrain and surface only");
            lines.add("(no trees, caves or structures)");
            return lines;
        } else {
            lines.add("Real chunk from the game's generator");
        }
        var chunk = level.getChunkSource().getChunk(chunkX, chunkZ, ChunkStatus.FULL, false);
        if (chunk == null) {
            return lines;
        }
        GenerationMonitor.ChunkLog log = GenerationMonitor.log(key);
        if (log != null) {
            // What each pass wrote into this chunk, as recorded while the generator made it.
            long[] perPass = new long[GenerationMonitor.STEPS.length];
            Map<Integer, Map<Short, Integer>> features = new java.util.TreeMap<>();
            synchronized (log) {
                for (int i = 0; i < log.size; i++) {
                    perPass[log.step[i]]++;
                    features.computeIfAbsent((int) log.step[i], k -> new HashMap<>()).merge(log.feature[i], 1, Integer::sum);
                }
            }
            for (int step = 0; step < perPass.length; step++) {
                if (perPass[step] == 0) {
                    continue;
                }
                StringBuilder line = new StringBuilder(GenerationMonitor.STEPS[step]).append(": ").append(perPass[step]).append(" blocks (");
                features.get(step).entrySet().stream().sorted(Map.Entry.<Short, Integer>comparingByValue().reversed()).limit(2)
                        .forEach(feature -> line.append(GenerationMonitor.featureName(feature.getKey())).append(' ')
                                .append(feature.getValue()).append(", "));
                lines.add(line.substring(0, line.length() - 2) + ")");
            }
            return lines;
        }
        lines.add("(made before the timeline was open: passes are estimated)");
        // What each pass of the generator made of this chunk, from the blocks that are in it.
        Map<Integer, Map<net.minecraft.world.level.block.Block, Integer>> byPass = new java.util.TreeMap<>();
        for (var section : chunk.getSections()) {
            if (section == null || section.hasOnlyAir()) {
                continue;
            }
            section.getStates().count((state, count) -> {
                int owner = GenerationMonitor.owner(state.getBlock());
                if (owner >= 0) {
                    byPass.computeIfAbsent(owner, k -> new HashMap<>()).merge(state.getBlock(), count, Integer::sum);
                }
            });
        }
        for (Map.Entry<Integer, Map<net.minecraft.world.level.block.Block, Integer>> entry : byPass.entrySet()) {
            StringBuilder line = new StringBuilder(GenerationMonitor.STEPS[entry.getKey()]).append(": ");
            entry.getValue().entrySet().stream()
                    .sorted(Map.Entry.<net.minecraft.world.level.block.Block, Integer>comparingByValue().reversed()).limit(3)
                    .forEach(block -> line.append(block.getValue()).append(' ').append(GenerationMonitor.name(block.getKey())).append(", "));
            lines.add(line.substring(0, line.length() - 2));
        }
        return lines;
    }

    /** The finished chunk where a pass wrote the most blocks, for the game tests (0 when none). */
    long chunkWithMostFrom(int step, int minDistanceFromPlayer, int playerChunk) {
        long best = 0;
        int most = 0;
        for (long key : finals.keySet()) {
            if (Math.hypot((int) (key >> 32) - playerChunk, (int) (long) key - playerChunk) < minDistanceFromPlayer) {
                continue;
            }
            GenerationMonitor.ChunkLog log = GenerationMonitor.log(key);
            if (log == null) {
                continue;
            }
            int count = 0;
            synchronized (log) {
                for (int i = 0; i < log.size; i++) {
                    if (log.step[i] == step) {
                        count++;
                    }
                }
            }
            if (count > most) {
                most = count;
                best = key;
            }
        }
        return best;
    }

    String describeForTest(int cx, int cz) {
        return String.join(" | ", describe(cx, cz));
    }

    void togglePassForTest(int step) {
        togglePass(step);
    }

    /** The chunks that can be shown at a stage, for the game tests. */
    List<Long> finalKeys() {
        return new ArrayList<>(finals.keySet());
    }

    int failedExactCount() {
        return failedExact.size();
    }

    boolean isExactAt(int cx, int cz) {
        return Boolean.TRUE.equals(injected.get(key(cx, cz)));
    }

    /** How many chunks within the view are missing in the client (progress counts as missing too). */
    int holes() {
        int missing = 0;
        for (int[] offset : OFFSETS) {
            if (offset[0] * offset[0] + offset[1] * offset[1] > viewChunks * viewChunks) {
                break;
            }
            int x = cameraChunkX + offset[0];
            int z = cameraChunkZ + offset[1];
            if (withinWindow(x, z) && level.getChunkSource().getChunk(x, z, ChunkStatus.FULL, false) == null) {
                missing++;
            }
        }
        return missing;
    }

    /** Forgets chunks that the client no longer has, so that they are made again rather than left as holes. */
    private void reconcile() {
        List<Long> lost = new ArrayList<>();
        for (Map.Entry<Long, Boolean> entry : injected.entrySet()) {
            int x = (int) (entry.getKey() >> 32);
            int z = (int) (long) entry.getKey();
            if (Math.abs(x - cameraChunkX) <= viewChunks && Math.abs(z - cameraChunkZ) <= viewChunks
                    && level.getChunkSource().getChunk(x, z, ChunkStatus.FULL, false) == null) {
                lost.add(entry.getKey());
            }
        }
        lost.forEach(injected::remove);
    }

    private void evict() {
        if (capturing) {
            GenerationMonitor.trimLogs(cameraChunkX, cameraChunkZ, STAGE_KEEP);
        }
        if (capturing && finals.size() > STAGE_KEEP) {
            List<Long> keys = new ArrayList<>(finals.keySet());
            keys.sort(Comparator.comparingDouble(key -> Math.hypot((int) (key >> 32) - cameraChunkX, (int) (long) key - cameraChunkZ)));
            keys.subList(STAGE_KEEP, keys.size()).forEach(finals::remove);
        }
        List<Long> far = new ArrayList<>();
        for (long key : injected.keySet()) {
            int x = (int) (key >> 32);
            int z = (int) key;
            if (Math.abs(x - cameraChunkX) > viewChunks + 3 || Math.abs(z - cameraChunkZ) > viewChunks + 3) {
                far.add(key);
            }
        }
        for (long key : far) {
            injected.remove(key);
            forget(key);
        }
    }

    // ---- projection -------------------------------------------------------------------------------------------

    /** Screen position (GUI units) of a world point, or {@code null} when it is behind the camera. */
    int @Nullable [] project(double wx, double wy, double wz, int screenWidth, int screenHeight) {
        double yaw = Math.toRadians(camera.yaw);
        double pitch = Math.toRadians(camera.pitch);
        double relX = wx - camera.x;
        double relY = wy - camera.y;
        double relZ = wz - camera.z;
        double cosP = Math.cos(pitch);
        double sinP = Math.sin(pitch);
        double sinY = Math.sin(yaw);
        double cosY = Math.cos(yaw);
        double depth = relX * -sinY * cosP + relY * -sinP + relZ * cosY * cosP;
        if (depth < 0.5) {
            return null;
        }
        double side = relX * -cosY + relZ * -sinY;
        double up = relX * -sinY * sinP + relY * cosP + relZ * cosY * sinP;
        double scale = 1.0 / Math.tan(Math.toRadians(client.options.fov().get()) / 2.0);
        double aspect = (double) screenWidth / screenHeight;
        double ndcX = side * scale / depth / aspect;
        double ndcY = up * scale / depth;
        if (Math.abs(ndcX) > 1.5 || Math.abs(ndcY) > 1.5) {
            return null;
        }
        return new int[]{(int) ((ndcX + 1) / 2 * screenWidth), (int) ((1 - ndcY) / 2 * screenHeight)};
    }

    /**
     * The block under a point of the screen, or {@code null} if the ray leaves the loaded world: what a click on the
     * 3D view means.
     */
    @Nullable BlockPos pick(double mouseX, double mouseY, int screenWidth, int screenHeight) {
        double yaw = Math.toRadians(camera.yaw);
        double pitch = Math.toRadians(camera.pitch);
        double cosP = Math.cos(pitch);
        double sinP = Math.sin(pitch);
        double sinY = Math.sin(yaw);
        double cosY = Math.cos(yaw);
        Vec3 forward = new Vec3(-sinY * cosP, -sinP, cosY * cosP);
        Vec3 right = new Vec3(-cosY, 0, -sinY);
        Vec3 up = new Vec3(-sinY * sinP, cosP, cosY * sinP);
        double tan = Math.tan(Math.toRadians(client.options.fov().get()) / 2.0);
        double aspect = (double) screenWidth / screenHeight;
        double ndcX = mouseX / screenWidth * 2 - 1;
        double ndcY = 1 - mouseY / screenHeight * 2;
        Vec3 direction = forward.add(right.scale(ndcX * tan * aspect)).add(up.scale(ndcY * tan)).normalize();
        Vec3 from = new Vec3(camera.x, camera.y, camera.z);
        Vec3 to = from.add(direction.scale(viewChunks * 16.0 * 1.5 + 64));
        BlockHitResult hit = level.clip(new ClipContext(from, to, ClipContext.Block.OUTLINE, ClipContext.Fluid.ANY,
                CameraEntity.getCamera() != null ? CameraEntity.getCamera() : client.player));
        return hit.getType() == HitResult.Type.BLOCK ? hit.getBlockPos() : null;
    }

    /** The height of the ground at a column, or {@code NaN} where no chunk is loaded. */
    double groundAt(double x, double z) {
        int bx = (int) Math.floor(x);
        int bz = (int) Math.floor(z);
        if (level.getChunkSource().getChunk(bx >> 4, bz >> 4, ChunkStatus.FULL, false) == null) {
            return Double.NaN;
        }
        return level.getHeight(Heightmap.Types.WORLD_SURFACE, bx, bz);
    }

    /** A short line for the screen. */
    String stats() {
        int total = generated;
        return total + " chunks" + (pending() > 0 ? ", " + pending() + " loading" : "");
    }

    /** The details, for the game tests. */
    private String details() {
        int sd = Math.max(1, synthDone.get());
        int ed = Math.max(1, exactDoneCount.get());
        return String.format("[%.1fs synth %d x %.1fms, exact %d x %.0fms, apply %.1fms avg] %d chunks shown, %d real, %d in progress",
                (System.nanoTime() - startedAt) / 1e9, synthDone.get(), synthNanos.get() / 1e6 / sd,
                exactDoneCount.get(), exactNanos.get() / 1e6 / ed, applyNanos / 1e6 / Math.max(1, generated),
                generated, appliedExact, pending());
    }

    /** Tells the camera code that this view owns the camera. */
    private static final class MapCameraController implements CameraEntity.CameraController {
        volatile boolean active = true;

        @Override
        public void tick(CameraEntity camera) {
        }

        @Override
        public boolean isActive() {
            return active;
        }

        @Override
        public boolean blocksManualControl() {
            return true;
        }
    }

    private static int[][] offsets(int radius) {
        List<int[]> list = new ArrayList<>();
        for (int x = -radius; x <= radius; x++) {
            for (int z = -radius; z <= radius; z++) {
                if (x * x + z * z <= radius * radius) {
                    list.add(new int[]{x, z});
                }
            }
        }
        list.sort(Comparator.comparingInt(a -> a[0] * a[0] + a[1] * a[1]));
        return list.toArray(new int[0][]);
    }
}
