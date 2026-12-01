package me.m0dii.modules.map;

import me.m0dii.M0DevToolsClient;
import me.m0dii.modules.waypoints.WaypointHandler;
import me.m0dii.platform.event.ClientLifecycleEvents;
import me.m0dii.platform.event.ClientPlayConnectionEvents;
import me.m0dii.platform.event.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.*;

/**
 * Writes the map while you play: scans a few loaded chunks each tick (new ones first, then refreshes nearest
 * outwards), decides between surface and cave mode, and saves periodically.
 */
public final class MapTracker {
    public static final MapStorage STORAGE = new MapStorage(M0DevToolsClient.SETTINGS_FOLDER.toPath().resolve("map"));

    private static final int NEW_CHUNKS_PER_TICK = 8;
    private static final int REFRESH_CHUNKS_PER_TICK = 2;
    private static final int AUTOSAVE_TICKS = 20 * 30;
    private static final int CAVE_RESCAN_HEIGHT = 4;

    private static final Set<Long> scanned = new HashSet<>();
    private static List<int[]> offsets = List.of();
    private static int offsetRadius = -1;
    private static int refreshCursor;
    private static int ticks;
    private static MapStorage.Key key;
    private static int caveY;

    private MapTracker() {
    }

    public static void register() {
        ClientTickEvents.END_CLIENT_TICK.register(MapTracker::onTick);
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> reset());
        ClientLifecycleEvents.CLIENT_STOPPING.register(client -> {
            reset();
            STORAGE.flush();
        });
    }

    /** The layer being recorded and shown on the minimap; {@code null} outside a world. */
    public static MapStorage.@Nullable Key currentKey() {
        return key;
    }

    private static void reset() {
        STORAGE.unloadAll();
        MobIcons.clear();
        BlockStyles.clear();
        SeedWorlds.clear();
        scanned.clear();
        key = null;
    }

    private static void onTick(Minecraft client) {
        STORAGE.applyLoaded();
        ClientLevel level = client.level;
        LocalPlayer player = client.player;
        if (level == null || player == null) {
            return;
        }
        ticks++;
        DeathWaypoints.tick(level, player);
        if (!WorldMapModule.INSTANCE.isEnabled() && !MinimapModule.INSTANCE.isEnabled()) {
            key = null;
            return;
        }
        String world = WaypointHandler.currentWorldKey();
        if (world == null) {
            return;
        }

        // The camera, so that freecam does not move the recorded level; positions come from the player.
        boolean cave = MapPermissions.caves() && MinimapModule.INSTANCE.useCaveMode(isUnderground(level, player));
        MapStorage.Key next = new MapStorage.Key(world, level.dimension().identifier().toString(), cave);
        boolean moved = cave && Math.abs(player.getBlockY() - caveY) >= CAVE_RESCAN_HEIGHT;
        if (!next.equals(key) || moved) {
            key = next;
            caveY = player.getBlockY();
            scanned.clear();
        }

        scan(client, level, player);
        if (ticks % AUTOSAVE_TICKS == 0) {
            STORAGE.saveAll();
        }
    }

    private static boolean isUnderground(ClientLevel level, LocalPlayer player) {
        if (level.dimensionType().hasCeiling()) {
            return true;
        }
        BlockPos eyes = BlockPos.containing(player.getX(), player.getEyeY(), player.getZ());
        int roof = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, eyes.getX(), eyes.getZ());
        return roof - eyes.getY() > 4 && level.getBrightness(LightLayer.SKY, eyes) == 0;
    }

    private static void scan(Minecraft client, ClientLevel level, LocalPlayer player) {
        int radius = client.options.getEffectiveRenderDistance();
        if (radius != offsetRadius) {
            offsets = spiral(radius);
            offsetRadius = radius;
        }
        int centerX = player.chunkPosition().x();
        int centerZ = player.chunkPosition().z();

        int fresh = 0;
        for (int[] offset : offsets) {
            if (fresh >= NEW_CHUNKS_PER_TICK) {
                break;
            }
            long id = (((long) (centerX + offset[0])) << 32) | ((centerZ + offset[1]) & 0xFFFFFFFFL);
            if (!scanned.contains(id) && scanChunk(level, centerX + offset[0], centerZ + offset[1])) {
                scanned.add(id);
                fresh++;
            }
        }
        // Block changes: the chunks next to the player often, everything else in turn (faster while the world map
        // is open, so that it follows what happens).
        int[] near = offsets.get(ticks % Math.min(9, offsets.size()));
        scanChunk(level, centerX + near[0], centerZ + near[1]);
        int refresh = client.gui.screen() instanceof WorldMapScreen
                ? REFRESH_CHUNKS_PER_TICK * 4 : REFRESH_CHUNKS_PER_TICK;
        for (int i = 0; i < refresh; i++) {
            int[] offset = offsets.get(Math.floorMod(refreshCursor++, offsets.size()));
            scanChunk(level, centerX + offset[0], centerZ + offset[1]);
        }
    }

    private static boolean scanChunk(ClientLevel level, int chunkX, int chunkZ) {
        LevelChunk chunk = ChunkScanner.loadedChunk(level, chunkX, chunkZ);
        if (chunk == null || chunk.isEmpty()) {
            return false;
        }
        int regionX = chunkX >> (MapData.SHIFT - 4);
        int regionZ = chunkZ >> (MapData.SHIFT - 4);
        MapRegion region = STORAGE.region(key, regionX, regionZ);
        MapDetail detail = STORAGE.detail(key, regionX, regionZ);
        // Both have to be loaded first, or scanning would overwrite what is saved.
        if (!region.isReady() || !detail.isReady()) {
            return false;
        }
        if (key.cave()) {
            ChunkScanner.scanCave(level, chunk, region, detail, caveY);
        } else {
            ChunkScanner.scanSurface(level, chunk, region, detail);
        }
        return true;
    }

    /** Chunk offsets within the radius, nearest first. */
    private static List<int[]> spiral(int radius) {
        List<int[]> result = new ArrayList<>();
        for (int x = -radius; x <= radius; x++) {
            for (int z = -radius; z <= radius; z++) {
                result.add(new int[]{x, z});
            }
        }
        result.sort(Comparator.comparingInt(o -> o[0] * o[0] + o[1] * o[1]));
        return result;
    }

    /** Colour at a block of a layer; 0 when unexplored or still loading. */
    static int colorAt(MapStorage.Key layer, int blockX, int blockZ) {
        MapRegion region = STORAGE.region(layer, blockX >> MapRegion.SHIFT, blockZ >> MapRegion.SHIFT);
        return region.isReady() ? region.color(blockX, blockZ) : 0;
    }

    /** Position of the player's feet, used by both maps. */
    static Vec3 playerPosition(LocalPlayer player, float partialTick) {
        return player.getPosition(partialTick);
    }
}
