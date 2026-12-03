package me.m0dii.modules.cavefinder;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.vertex.VertexConsumer;
import me.m0dii.modules.Module;
import me.m0dii.modules.xray.network.XrayOptInNetworking;
import me.m0dii.render.OverlayBufferSource;
import me.m0dii.render.OverlayRenderEvents;
import me.m0dii.utils.CustomRenderLayers;
import me.m0dii.utils.DrawUtil;
import me.m0dii.utils.KeybindCatalog;
import me.m0dii.utils.ModConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import it.unimi.dsi.fastutil.longs.LongArrayFIFOQueue;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.world.level.chunk.LevelChunkSection;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Finds caves and shows them through the walls.
 *
 * <p>Searching for cave air alone does not work: since 1.18 only the carver caves are made of cave air, while the
 * big noise caves, ravines' open parts and most lush caves are ordinary air. Instead a cell of 4x4x4 blocks counts as
 * cave when enough of it is air that lies below the surface of its column (the surface is the world-surface
 * heightmap, minus a margin, so open ground, trees and buildings above do not count). Cells that touch each other form
 * one cave, and caves smaller than a minimum are dropped as pockets. Only the cells on the outside of a cave are
 * drawn, as boxes that fade with distance, so the shape of a cave is readable without hiding any block: there is
 * nothing to hide and nothing to lose when stone and deepslate stay where they are.
 *
 * <p>It works on the chunks the game has loaded, so it needs the same server opt-in as X-Ray.
 */
public final class CaveFinderModule extends Module {
    public static final CaveFinderModule INSTANCE = new CaveFinderModule();

    private static final int CELL = 4;
    private static final int CHUNKS_PER_FRAME = 2;
    private static final long RESCAN_MS = 60_000L;
    private static final long SCHEDULE_MS = 250L;
    /** Scanning and flood-filling are heavy, so they run on this thread and never on the render thread. */
    private static final ExecutorService WORKER = Executors.newSingleThreadExecutor(task -> {
        Thread thread = new Thread(task, "M0DevTools-CaveFinder");
        thread.setDaemon(true);
        thread.setPriority(Thread.MIN_PRIORITY);
        return thread;
    });
    private static final long REBUILD_MS = 700L;

    private record Scanned(BitSet cells, long at) {
    }

    private final Map<Long, Scanned> chunks = new ConcurrentHashMap<>();
    private final Set<Long> queued = ConcurrentHashMap.newKeySet();
    private final AtomicBoolean rebuilding = new AtomicBoolean();
    private volatile int generation;
    private long scheduledAt;

    private ClientLevel level;
    private final AtomicInteger version = new AtomicInteger();
    private int builtVersion = -1;
    private long builtAt;
    private BlockPos builtFor = BlockPos.ZERO;

    /** The cells on the outside of the caves, nearest first. */
    private volatile List<long[]> boxes = List.of();
    private volatile int caveCount;
    private volatile int nearestDistance = -1;
    private volatile BlockPos nearest;

    private CaveFinderModule() {
        super("cave_finder", "Cave Finder", false);
    }

    @Override
    public void register() {
        registerPressedKeybind(KeybindCatalog.CAVE_FINDER_TOGGLE.translationKey(), InputConstants.Type.KEYBOARD,
                KeybindCatalog.CAVE_FINDER_TOGGLE.defaultKey(), client -> toggleEnabled());
        OverlayRenderEvents.AFTER_ENTITIES.register(this::render);
    }

    @Override
    protected void onDisable() {
        clear();
    }

    @Override
    public boolean requiresServerSideOptIn() {
        return true;
    }

    @Override
    protected Identifier getRequiredServerOptInChannel() {
        return XrayOptInNetworking.CHANNEL_ID;
    }

    @Override
    public List<String> getSettingsDisplay() {
        List<String> settings = new ArrayList<>();
        settings.add("Toggle: " + (isEnabled() ? "ON" : "OFF"));
        settings.add("Server Opt-In: " + getServerSideOptInStatus());
        settings.add("Caves found: " + caveCount);
        return settings;
    }

    @Override
    public void onSettingSelected(int settingIndex) {
        if (settingIndex == 0) {
            toggleEnabled();
        }
    }

    // ---- results for placeholders ---------------------------------------------------------------------------------

    public int caveCount() {
        return isEnabled() ? caveCount : 0;
    }

    /** Distance in blocks to the nearest cave, or -1. */
    public int nearestDistance() {
        return isEnabled() ? nearestDistance : -1;
    }

    public BlockPos nearestPos() {
        return isEnabled() ? nearest : null;
    }

    /** "NE, 12 below" from the player's point of view. */
    public String nearestDirection() {
        Minecraft client = Minecraft.getInstance();
        BlockPos at = nearestPos();
        if (client.player == null || at == null) {
            return "";
        }
        double dx = at.getX() + 0.5 - client.player.getX();
        double dz = at.getZ() + 0.5 - client.player.getZ();
        String[] names = {"N", "NE", "E", "SE", "S", "SW", "W", "NW"};
        int index = Math.floorMod((int) Math.round(Math.toDegrees(Math.atan2(dx, -dz)) / 45.0), 8);
        int dy = (int) Math.round(at.getY() + 0.5 - client.player.getY());
        String vertical = Math.abs(dy) < 3 ? "level" : Math.abs(dy) + (dy < 0 ? " below" : " above");
        return names[index] + ", " + vertical;
    }

    // ---- scanning -------------------------------------------------------------------------------------------------

    private void clear() {
        generation++;
        chunks.clear();
        queued.clear();
        boxes = List.of();
        caveCount = 0;
        nearestDistance = -1;
        nearest = null;
        builtVersion = -1;
        level = null;
    }

    private void render(OverlayRenderEvents.OverlayRenderContext context) {
        if (!isEnabled()) {
            return;
        }
        Minecraft client = Minecraft.getInstance();
        if (client.player == null || client.level == null) {
            clear();
            return;
        }
        if (client.level != level) {
            clear();
            level = client.level;
        }

        BlockPos center = client.player.blockPosition();
        int radius = Math.clamp(ModConfig.caveFinderChunkRadius, 2, 16);
        long nowMs = System.currentTimeMillis();
        if (nowMs - scheduledAt >= SCHEDULE_MS) {
            scheduledAt = nowMs;
            schedule(client.level, center, radius);
        }
        maybeRebuild(client, center);

        List<long[]> toDraw = boxes;
        if (toDraw.isEmpty()) {
            return;
        }
        OverlayBufferSource consumers = context.consumers();
        if (consumers == null) {
            consumers = OverlayBufferSource.current();
        }
        VertexConsumer lines = consumers.getBuffer(RenderTypes.LINES);
        VertexConsumer linesNoDepth = consumers.getBuffer(CustomRenderLayers.LINES_NO_DEPTH);
        Vec3 camera = context.gameRenderer().mainCamera().position();

        int color = ModConfig.caveFinderColor;
        float baseR = (color >> 16 & 0xFF) / 255f;
        float baseG = (color >> 8 & 0xFF) / 255f;
        float baseB = (color & 0xFF) / 255f;
        double reach = radius * 16.0;
        for (long[] box : toDraw) {
            double minX = box[0] * CELL - camera.x;
            double minY = box[1] * CELL - camera.y;
            double minZ = box[2] * CELL - camera.z;
            double distance = Math.sqrt((minX + 2) * (minX + 2) + (minY + 2) * (minY + 2) + (minZ + 2) * (minZ + 2));
            float fade = (float) Math.clamp(1.0 - distance / reach, 0.0, 1.0);
            // Near cells are bright and the colour cools towards the edge, so depth reads without hiding anything.
            float r = baseR * (0.55f + 0.45f * fade);
            float g = baseG * (0.65f + 0.35f * fade);
            float b = Math.min(1f, baseB * (0.8f + 0.2f * fade) + 0.15f * (1f - fade));
            float alpha = 0.25f + 0.65f * fade;
            // One pass per box: through the walls when asked, otherwise only where the cave is in view.
            DrawUtil.drawOutlinedBoxSafe(ModConfig.caveFinderThroughWalls ? linesNoDepth : lines, minX, minY, minZ,
                    minX + CELL, minY + CELL, minZ + CELL, r, g, b, ModConfig.caveFinderThroughWalls ? alpha * 0.7f : alpha,
                    1.0f);
        }

        BlockPos target = nearest;
        if (ModConfig.caveFinderTracer && target != null && nearestDistance > 6) {
            // A line from just below the eyes to the nearest cave.
            DrawUtil.drawLineSafe(linesNoDepth, 0, -0.25, 0, target.getX() + 0.5 - camera.x,
                    target.getY() + 0.5 - camera.y, target.getZ() + 0.5 - camera.z, baseR, baseG, baseB, 0.6f, 1.5f);
        }
    }

    private void schedule(ClientLevel world, BlockPos center, int radius) {
        int centerX = center.getX() >> 4;
        int centerZ = center.getZ() >> 4;
        long now = System.currentTimeMillis();
        Set<Long> wanted = new HashSet<>();
        List<ChunkPos> missing = new ArrayList<>();
        for (int x = centerX - radius; x <= centerX + radius; x++) {
            for (int z = centerZ - radius; z <= centerZ + radius; z++) {
                long key = ChunkPos.pack(x, z);
                wanted.add(key);
                Scanned known = chunks.get(key);
                if ((known == null || now - known.at() > RESCAN_MS) && !queued.contains(key)
                        && world.getChunkSource().getChunk(x, z, ChunkStatus.FULL, false) != null) {
                    missing.add(new ChunkPos(x, z));
                }
            }
        }
        if (chunks.keySet().removeIf(key -> !wanted.contains(key))) {
            version.incrementAndGet();
        }
        missing.sort(Comparator.comparingLong(pos -> {
            long dx = pos.x() - centerX;
            long dz = pos.z() - centerZ;
            return dx * dx + dz * dz;
        }));
        int gen = generation;
        for (ChunkPos pos : missing) {
            queued.add(pos.pack());
            WORKER.execute(() -> scan(world, pos, gen));
        }
    }

    private void scan(ClientLevel world, ChunkPos pos, int gen) {
        try {
            if (gen != generation) {
                return;
            }
            LevelChunk chunk = world.getChunkSource().getChunk(pos.x(), pos.z(), ChunkStatus.FULL, false);
            if (chunk == null) {
                return;
            }
            BitSet cells = scanChunk(world, chunk);
            if (gen != generation) {
                return;
            }
            Scanned previous = chunks.put(pos.pack(), new Scanned(cells, System.currentTimeMillis()));
            if (previous == null || !previous.cells().equals(cells)) {
                version.incrementAndGet();
            }
        } catch (RuntimeException e) {
            // A chunk changed under the scan; it is simply tried again at the next rescan.
        } finally {
            queued.remove(pos.pack());
        }
    }

    /**
     * Bit (layer, z, x) is set for a 4x4x4 cell with enough air below the surface. The surface of a column is its
     * highest solid block that is not foliage, found by walking down from the top, so it does not depend on the
     * heightmaps the client may not have, and treetops do not count as a roof.
     */
    private static BitSet scanChunk(ClientLevel world, LevelChunk chunk) {
        int minY = world.getMinY();
        int maxY = world.getMaxY();
        int layers = (maxY - minY + 1 + CELL - 1) / CELL;
        int[] counts = new int[layers * 16];
        if (!world.dimensionType().hasSkyLight()) {
            // Under a bedrock ceiling (the Nether) the whole world is a cave, which would only be noise.
            return new BitSet(counts.length);
        }
        int margin = Math.clamp(ModConfig.caveFinderSurfaceMargin, 0, 32);
        LevelChunkSection[] sections = chunk.getSections();
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        int baseX = chunk.getPos().getMinBlockX();
        int baseZ = chunk.getPos().getMinBlockZ();

        // The surface of every column, walking down from the top and skipping sections that hold only air.
        int[] limit = new int[256];
        int highest = minY - 1;
        for (int x = 0; x < 16; x++) {
            for (int z = 0; z < 16; z++) {
                int surface = minY - 1;
                search:
                for (int s = sections.length - 1; s >= 0; s--) {
                    LevelChunkSection section = sections[s];
                    if (section == null || section.hasOnlyAir()) {
                        continue;
                    }
                    int base = minY + s * 16;
                    for (int ly = 15; ly >= 0; ly--) {
                        BlockState state = section.getBlockState(x, ly, z);
                        if (!state.isAir() && state.getFluidState().isEmpty() && !state.is(BlockTags.LEAVES)) {
                            pos.set(baseX + x, base + ly, baseZ + z);
                            if (!state.getCollisionShape(chunk, pos).isEmpty()) {
                                surface = base + ly;
                                break search;
                            }
                        }
                    }
                }
                limit[z * 16 + x] = surface - margin;
                highest = Math.max(highest, surface - margin);
            }
        }

        // Air below the surface, counted per cell. Sections with no air at all are skipped outright.
        for (int s = 0; s < sections.length; s++) {
            LevelChunkSection section = sections[s];
            int base = minY + s * 16;
            if (section == null || base > highest || !section.maybeHas(BlockState::isAir)) {
                continue;
            }
            boolean allAir = section.hasOnlyAir();
            for (int x = 0; x < 16; x++) {
                for (int z = 0; z < 16; z++) {
                    int top = limit[z * 16 + x];
                    int cellColumn = (z / CELL) * 4 + x / CELL;
                    for (int ly = 0; ly < 16 && base + ly <= top; ly++) {
                        if (allAir || section.getBlockState(x, ly, z).isAir()) {
                            counts[((base + ly - minY) / CELL) * 16 + cellColumn]++;
                        }
                    }
                }
            }
        }
        int needed = Math.clamp(ModConfig.caveFinderSensitivity, 2, CELL * CELL * CELL);
        BitSet cells = new BitSet(counts.length);
        for (int i = 0; i < counts.length; i++) {
            if (counts[i] >= needed) {
                cells.set(i);
            }
        }
        return cells;
    }

    // ---- caves from cells -----------------------------------------------------------------------------------------

    private void maybeRebuild(Minecraft client, BlockPos center) {
        long now = System.currentTimeMillis();
        boolean moved = center.distSqr(builtFor) > 144;
        int current = version.get();
        if (current == builtVersion && !moved) {
            return;
        }
        if (now - builtAt < REBUILD_MS || !rebuilding.compareAndSet(false, true)) {
            return;
        }
        builtAt = now;
        builtVersion = current;
        builtFor = center;
        int minY = client.level.getMinY();
        int gen = generation;
        WORKER.execute(() -> {
            try {
                rebuild(minY, center, gen);
            } catch (RuntimeException e) {
                builtVersion = -1;
            } finally {
                rebuilding.set(false);
            }
        });
    }

    private static long key(int x, int y, int z) {
        return BlockPos.asLong(x, y, z);
    }

    private void rebuild(int minY, BlockPos center, int gen) {
        // Every flagged cell, in cell coordinates.
        LongOpenHashSet cells = new LongOpenHashSet();
        int minCellY = Math.floorDiv(minY, CELL);
        for (Map.Entry<Long, Scanned> entry : chunks.entrySet()) {
            ChunkPos pos = ChunkPos.unpack(entry.getKey());
            BitSet bits = entry.getValue().cells();
            for (int i = bits.nextSetBit(0); i >= 0; i = bits.nextSetBit(i + 1)) {
                int layer = i / 16;
                int column = i % 16;
                cells.add(key((pos.x() << 2) + column % 4, minCellY + layer, (pos.z() << 2) + column / 4));
            }
        }

        // Cells that touch (by a face) are one cave.
        int minSize = Math.clamp(ModConfig.caveFinderMinCells, 1, 500);
        LongOpenHashSet kept = new LongOpenHashSet();
        LongOpenHashSet seen = new LongOpenHashSet();
        int caves = 0;
        int[][] steps = {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};
        for (long start : cells.toLongArray()) {
            if (!seen.add(start)) {
                continue;
            }
            LongArrayList component = new LongArrayList();
            LongArrayFIFOQueue open = new LongArrayFIFOQueue();
            open.enqueue(start);
            while (!open.isEmpty()) {
                long current = open.dequeueLong();
                component.add(current);
                int cx = BlockPos.getX(current);
                int cy = BlockPos.getY(current);
                int cz = BlockPos.getZ(current);
                for (int[] step : steps) {
                    long next = key(cx + step[0], cy + step[1], cz + step[2]);
                    if (cells.contains(next) && seen.add(next)) {
                        open.enqueue(next);
                    }
                }
            }
            if (component.size() >= minSize) {
                kept.addAll(component);
                caves++;
            }
        }

        // Only the outside of a cave is drawn.
        List<long[]> outside = new ArrayList<>();
        double nearestSq = Double.MAX_VALUE;
        BlockPos nearestCell = null;
        for (long cell : kept.toLongArray()) {
            int cx = BlockPos.getX(cell);
            int cy = BlockPos.getY(cell);
            int cz = BlockPos.getZ(cell);
            boolean edge = false;
            for (int[] step : steps) {
                if (!kept.contains(key(cx + step[0], cy + step[1], cz + step[2]))) {
                    edge = true;
                    break;
                }
            }
            double dx = cx * CELL + 2 - center.getX();
            double dy = cy * CELL + 2 - center.getY();
            double dz = cz * CELL + 2 - center.getZ();
            double distanceSq = dx * dx + dy * dy + dz * dz;
            if (distanceSq < nearestSq && distanceSq > 16) {
                nearestSq = distanceSq;
                nearestCell = new BlockPos(cx * CELL + 2, cy * CELL + 2, cz * CELL + 2);
            }
            if (edge) {
                outside.add(new long[]{cx, cy, cz, (long) distanceSq});
            }
        }
        outside.sort(Comparator.comparingLong(box -> box[3]));
        int cap = Math.clamp(ModConfig.caveFinderMaxBoxes, 200, 20000);
        if (gen != generation) {
            return;
        }
        this.boxes = outside.size() > cap ? List.copyOf(outside.subList(0, cap)) : List.copyOf(outside);
        this.caveCount = caves;
        this.nearest = nearestCell;
        this.nearestDistance = nearestCell == null ? -1 : (int) Math.round(Math.sqrt(nearestSq));
    }

    public static String describe() {
        CaveFinderModule module = INSTANCE;
        if (!module.isEnabled()) {
            return "Cave Finder is off.";
        }
        if (module.nearest == null) {
            return "No cave found nearby yet.";
        }
        return String.format(Locale.ROOT, "%d caves; nearest %d blocks away (%s)", module.caveCount,
                module.nearestDistance, module.nearestDirection());
    }
}
