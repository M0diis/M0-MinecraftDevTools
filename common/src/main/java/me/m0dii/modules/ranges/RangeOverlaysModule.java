package me.m0dii.modules.ranges;

import net.minecraft.world.level.block.entity.SpawnerBlockEntity;
import net.minecraft.client.Camera;
import me.m0dii.render.WorldText;
import me.m0dii.mixin.BaseSpawnerAccessor;
import me.m0dii.utils.ModText;
import com.google.gson.JsonObject;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import me.m0dii.modules.Module;
import me.m0dii.modules.PersistentSettings;
import me.m0dii.modules.state.ModuleStateStore;
import me.m0dii.render.OverlayBufferSource;
import me.m0dii.render.OverlayRenderEvents;
import me.m0dii.utils.DrawUtil;
import me.m0dii.platform.command.ClientCommandRegistrationCallback;
import me.m0dii.platform.command.ClientCommands;
import me.m0dii.platform.command.ClientCommandSource;
import me.m0dii.platform.event.ClientTickEvents;
import me.m0dii.platform.event.ClientPlayConnectionEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BeaconBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.ConduitBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.*;

/**
 * Range overlays: beacon and conduit reach, spawner activation, the spawn chunk area, the random-tick distance and
 * the natural mob spawn/despawn spheres. The spheres and random-tick ring follow you, or a point pinned with
 * {@code /ranges pin} (your AFK spot). Vanilla measures all of these from the player's feet.
 */
public class RangeOverlaysModule extends Module implements PersistentSettings {
    public static final RangeOverlaysModule INSTANCE = new RangeOverlaysModule();

    public enum Layer {
        BEACONS("beacons", "Beacon ranges"),
        CONDUITS("conduits", "Conduit ranges"),
        SPAWN_CHUNKS("spawnchunks", "Spawn chunks"),
        RANDOM_TICK("randomtick", "Random tick range (128)"),
        SPAWN_SPHERES("spawnspheres", "Mob spawn spheres (24/32/128)"),
        SPAWNERS("spawners", "Spawner activation range");

        final String id;
        final String label;

        Layer(String id, String label) {
            this.id = id;
            this.label = label;
        }
    }

    private record Found(BlockPos pos, int range, String label) {
    }

    private record Spawner(BlockPos pos, int playerRange, int spawnRange) {
    }

    private static final int SCAN_CHUNK_RADIUS = 10;
    private static final int SCAN_INTERVAL_TICKS = 40;

    private final Map<Layer, Boolean> layers = new LinkedHashMap<>();
    private final List<Found> beacons = new ArrayList<>();
    private final List<Found> conduits = new ArrayList<>();
    private final List<Spawner> spawners = new ArrayList<>();
    private @Nullable Vec3 pinned;
    private int spawnChunkRadius = 2;
    private int scanTicker;

    private RangeOverlaysModule() {
        super("range_overlays", "Range Overlays", false);
        for (Layer layer : Layer.values()) {
            layers.put(layer, layer == Layer.BEACONS || layer == Layer.CONDUITS || layer == Layer.SPAWN_SPHERES
                    || layer == Layer.SPAWNERS);
        }
    }

    @Override
    public void register() {
        ClientTickEvents.END_CLIENT_TICK.register(this::tick);
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
            beacons.clear();
            conduits.clear();
            spawners.clear();
            pinned = null;
        });
        OverlayRenderEvents.AFTER_ENTITIES.register(context -> {
            if (!isEnabled() || isClientNull() || getClient().level == null) {
                return;
            }
            OverlayBufferSource consumers = context.consumers();
            if (consumers == null) {
                consumers = OverlayBufferSource.current();
            }
            if (consumers == null || context.gameRenderer() == null) {
                return;
            }
            Camera camera = context.gameRenderer().mainCamera();
            render(consumers.getBuffer(RenderTypes.LINES), camera.position());
            renderLabels(consumers, camera);
        });
        ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) -> {
            var root = ClientCommands.literal("ranges").executes(ctx -> reply(ctx.getSource(), status()));
            for (Layer layer : Layer.values()) {
                root.then(ClientCommands.literal(layer.id)
                        .executes(ctx -> reply(ctx.getSource(), toggle(layer, !layers.get(layer))))
                        .then(ClientCommands.literal("on").executes(ctx -> reply(ctx.getSource(), toggle(layer, true))))
                        .then(ClientCommands.literal("off").executes(ctx -> reply(ctx.getSource(), toggle(layer, false)))));
            }
            root.then(ClientCommands.literal("pin").executes(ctx -> {
                if (getClient().player == null) {
                    return 0;
                }
                pinned = getClient().player.position();
                return reply(ctx.getSource(), "Pinned the spawn spheres and random-tick ring at "
                        + BlockPos.containing(pinned).toShortString() + ".");
            }));
            root.then(ClientCommands.literal("unpin").executes(ctx -> {
                pinned = null;
                return reply(ctx.getSource(), "Rings follow you again.");
            }));
            root.then(ClientCommands.literal("spawnradius")
                    .then(ClientCommands.argument("chunks", IntegerArgumentType.integer(0, 32)).executes(ctx -> {
                        spawnChunkRadius = IntegerArgumentType.getInteger(ctx, "chunks");
                        ModuleStateStore.onSettingsChanged(this);
                        return reply(ctx.getSource(), "Spawn chunk radius " + spawnChunkRadius
                                + " (match the server's spawnChunkRadius gamerule).");
                    })));
            dispatcher.register(root);
        });
    }

    private static int reply(ClientCommandSource source, String text) {
        source.sendFeedback(ModText.line("Ranges", text));
        return 1;
    }

    private String toggle(Layer layer, boolean on) {
        layers.put(layer, on);
        if (on && !isEnabled()) {
            setEnabled(true);
        }
        ModuleStateStore.onSettingsChanged(this);
        return layer.label + ": " + (on ? "on" : "off");
    }

    private String status() {
        StringBuilder out = new StringBuilder(isEnabled() ? "On." : "Off (turn on in ClickHUD or with /ranges <layer> on).");
        for (Layer layer : Layer.values()) {
            out.append(" ").append(layer.id).append('=').append(layers.get(layer) ? "on" : "off");
        }
        out.append(". Found ").append(beacons.size()).append(" beacon(s), ").append(conduits.size())
                .append(" conduit(s), ").append(spawners.size()).append(" spawner(s).");
        return out.toString();
    }

    // ---- scanning ----------------------------------------------------------------------------------------

    private void tick(Minecraft client) {
        if (!isEnabled() || client.level == null || client.player == null) {
            return;
        }
        if (++scanTicker < SCAN_INTERVAL_TICKS && scanTicker > 1) {
            return;
        }
        scanTicker = 1;
        beacons.clear();
        conduits.clear();
        spawners.clear();
        if (!layers.get(Layer.BEACONS) && !layers.get(Layer.CONDUITS) && !layers.get(Layer.SPAWNERS)) {
            return;
        }
        ClientLevel level = client.level;
        int pcx = client.player.blockPosition().getX() >> 4;
        int pcz = client.player.blockPosition().getZ() >> 4;
        for (int cx = pcx - SCAN_CHUNK_RADIUS; cx <= pcx + SCAN_CHUNK_RADIUS; cx++) {
            for (int cz = pcz - SCAN_CHUNK_RADIUS; cz <= pcz + SCAN_CHUNK_RADIUS; cz++) {
                if (!level.getChunkSource().hasChunk(cx, cz)) {
                    continue;
                }
                for (BlockEntity blockEntity : level.getChunk(cx, cz).getBlockEntities().values()) {
                    if (blockEntity instanceof BeaconBlockEntity && layers.get(Layer.BEACONS)) {
                        addBeacon(level, blockEntity.getBlockPos());
                    } else if (blockEntity instanceof ConduitBlockEntity && layers.get(Layer.CONDUITS)) {
                        addConduit(level, blockEntity.getBlockPos());
                    } else if (blockEntity instanceof SpawnerBlockEntity spawner && layers.get(Layer.SPAWNERS)) {
                        BaseSpawnerAccessor ranges = (BaseSpawnerAccessor) spawner.getSpawner();
                        spawners.add(new Spawner(blockEntity.getBlockPos(), ranges.m0dev$requiredPlayerRange(),
                                ranges.m0dev$spawnRange()));
                    }
                }
            }
        }
    }

    private void addBeacon(ClientLevel level, BlockPos pos) {
        int levels = RangeMath.beaconLevels((dx, dy, dz) ->
                level.getBlockState(pos.offset(dx, dy, dz)).is(BlockTags.BEACON_BASE_BLOCKS));
        int range = RangeMath.beaconRange(levels);
        if (range > 0) {
            beacons.add(new Found(pos, range, "Beacon L" + levels + " · " + range));
        }
    }

    private void addConduit(ClientLevel level, BlockPos pos) {
        int frames = 0;
        for (int[] offset : RangeMath.conduitFrameOffsets()) {
            BlockState state = level.getBlockState(pos.offset(offset[0], offset[1], offset[2]));
            if (state.is(Blocks.PRISMARINE) || state.is(Blocks.PRISMARINE_BRICKS) || state.is(Blocks.SEA_LANTERN)
                    || state.is(Blocks.DARK_PRISMARINE)) {
                frames++;
            }
        }
        int range = RangeMath.conduitRange(frames);
        if (range > 0) {
            conduits.add(new Found(pos, range, "Conduit " + frames + "/42 · " + range));
        }
    }

    // ---- rendering ---------------------------------------------------------------------------------------

    private void render(VertexConsumer lines, Vec3 camera) {
        Minecraft client = getClient();
        if (client.player == null || client.level == null) {
            return;
        }
        double feetY = client.player.getY();
        int minY = client.level.getMinY();
        int maxY = client.level.getMaxY() + 1;

        if (layers.get(Layer.BEACONS)) {
            for (Found beacon : beacons) {
                BlockPos p = beacon.pos();
                int r = beacon.range();
                double x1 = p.getX() - r;
                double x2 = p.getX() + 1 + r;
                double z1 = p.getZ() - r;
                double z2 = p.getZ() + 1 + r;
                double y1 = Math.max(minY, p.getY() - r);
                double y2 = maxY;
                verticalCorners(lines, camera, x1, z1, x2, z2, y1, y2, 1.0f, 0.85f, 0.2f);
                rectangle(lines, camera, x1, z1, x2, z2, Math.clamp(feetY, y1, y2), 1.0f, 0.85f, 0.2f);
            }
        }
        if (layers.get(Layer.CONDUITS)) {
            for (Found conduit : conduits) {
                Vec3 c = Vec3.atCenterOf(conduit.pos());
                sphere(lines, camera, c, conduit.range(), 0.3f, 0.9f, 1.0f);
            }
        }
        if (layers.get(Layer.SPAWN_CHUNKS)) {
            BlockPos spawn = worldSpawn(client.level);
            if (spawn != null) {
                int cx = spawn.getX() >> 4;
                int cz = spawn.getZ() >> 4;
                double x1 = (cx - spawnChunkRadius) * 16.0;
                double z1 = (cz - spawnChunkRadius) * 16.0;
                double x2 = (cx + spawnChunkRadius + 1) * 16.0;
                double z2 = (cz + spawnChunkRadius + 1) * 16.0;
                verticalCorners(lines, camera, x1, z1, x2, z2, minY, maxY, 0.4f, 1.0f, 0.4f);
                rectangle(lines, camera, x1, z1, x2, z2, feetY, 0.4f, 1.0f, 0.4f);
            }
        }
        if (layers.get(Layer.SPAWNERS)) {
            for (Spawner spawner : spawners) {
                renderSpawner(lines, camera, client.level, spawner);
            }
        }
        Vec3 anchor = pinned != null ? pinned : client.player.position();
        if (layers.get(Layer.RANDOM_TICK)) {
            ring(lines, camera, anchor.x, anchor.y + 0.05, anchor.z, RangeMath.INSTANT_DESPAWN_DISTANCE, 0.8f, 0.5f, 1.0f);
        }
        if (layers.get(Layer.SPAWN_SPHERES)) {
            sphere(lines, camera, anchor, RangeMath.SPAWN_MIN_DISTANCE, 0.3f, 1.0f, 0.3f);
            sphere(lines, camera, anchor, RangeMath.RANDOM_DESPAWN_DISTANCE, 1.0f, 0.75f, 0.2f);
            sphere(lines, camera, anchor, RangeMath.INSTANT_DESPAWN_DISTANCE, 1.0f, 0.3f, 0.3f);
            if (pinned != null) {
                DrawUtil.drawOutlinedBoxSafe(lines, pinned.x - 0.3 - camera.x, pinned.y - camera.y, pinned.z - 0.3 - camera.z,
                        pinned.x + 0.3 - camera.x, pinned.y + 1.8 - camera.y, pinned.z + 0.3 - camera.z, 1f, 1f, 1f, 0.9f, 2f);
            }
        }
    }

    /** Whether a player stands close enough, as the spawner itself checks it. Spectators do not count. */
    private static boolean isActive(ClientLevel level, Spawner spawner) {
        BlockPos pos = spawner.pos();
        return level.hasNearbyAlivePlayer(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, spawner.playerRange());
    }

    /** The activation sphere, green while active, and the box mobs appear in. */
    private static void renderSpawner(VertexConsumer lines, Vec3 camera, ClientLevel level, Spawner spawner) {
        Vec3 centre = Vec3.atCenterOf(spawner.pos());
        if (isActive(level, spawner)) {
            sphere(lines, camera, centre, spawner.playerRange(), 0.35f, 1.0f, 0.55f);
        } else {
            sphere(lines, camera, centre, spawner.playerRange(), 0.75f, 0.75f, 0.8f);
        }
        BlockPos pos = spawner.pos();
        double reach = spawner.spawnRange();
        DrawUtil.drawOutlinedBoxSafe(lines,
                pos.getX() + 0.5 - reach - camera.x, pos.getY() - 1 - camera.y, pos.getZ() + 0.5 - reach - camera.z,
                pos.getX() + 0.5 + reach - camera.x, pos.getY() + 2 - camera.y, pos.getZ() + 0.5 + reach - camera.z,
                0.8f, 0.5f, 1.0f, 0.7f, 1.5f);
    }

    /** Says what each sphere means, where the player looks. */
    private void renderLabels(OverlayBufferSource consumers, Camera camera) {
        Minecraft client = getClient();
        if (client.player == null || client.level == null) {
            return;
        }
        if (layers.get(Layer.SPAWNERS)) {
            for (Spawner spawner : spawners) {
                Vec3 centre = Vec3.atCenterOf(spawner.pos());
                if (client.player.position().distanceTo(centre) > spawner.playerRange() * 3.0) {
                    continue;
                }
                boolean active = isActive(client.level, spawner);
                String distance = client.player.isSpectator() ? "spectators do not count"
                        : String.format(Locale.ROOT, "you: %.1f / %d", client.player.position().distanceTo(centre),
                        spawner.playerRange());
                WorldText.draw(consumers, camera, centre.add(0, 1.4, 0), List.of(
                        new WorldText.Line(active ? "Spawner active" : "Spawner idle",
                                active ? ModText.SUCCESS : ModText.MUTED),
                        new WorldText.Line(distance, ModText.TEXT)));
            }
        }
        if (layers.get(Layer.SPAWN_SPHERES)) {
            Vec3 anchor = pinned != null ? pinned : client.player.position();
            double yaw = Math.toRadians(camera.yRot());
            Vec3 ahead = new Vec3(-Math.sin(yaw), 0, Math.cos(yaw));
            sphereLabel(consumers, camera, anchor, ahead, RangeMath.SPAWN_MIN_DISTANCE,
                    "24: no natural spawns inside", ModText.SUCCESS);
            sphereLabel(consumers, camera, anchor, ahead, RangeMath.RANDOM_DESPAWN_DISTANCE,
                    "32: random despawns beyond", ModText.ARGUMENT);
            sphereLabel(consumers, camera, anchor, ahead, RangeMath.INSTANT_DESPAWN_DISTANCE,
                    "128: instant despawn beyond", ModText.DANGER);
        }
    }

    private static void sphereLabel(OverlayBufferSource consumers, Camera camera, Vec3 anchor, Vec3 ahead, int radius,
                                    String text, int color) {
        WorldText.draw(consumers, camera, anchor.add(ahead.scale(radius)).add(0, 0.6, 0),
                List.of(new WorldText.Line(text, color)));
    }

    private static void verticalCorners(VertexConsumer lines, Vec3 cam, double x1, double z1, double x2, double z2,
                                        double y1, double y2, float r, float g, float b) {
        double[][] corners = {{x1, z1}, {x2, z1}, {x1, z2}, {x2, z2}};
        for (double[] corner : corners) {
            DrawUtil.drawLineSafe(lines, corner[0] - cam.x, y1 - cam.y, corner[1] - cam.z,
                    corner[0] - cam.x, y2 - cam.y, corner[1] - cam.z, r, g, b, 0.8f, 2.0f);
        }
    }

    private static void rectangle(VertexConsumer lines, Vec3 cam, double x1, double z1, double x2, double z2, double y,
                                  float r, float g, float b) {
        double yy = y - cam.y;
        DrawUtil.drawLineSafe(lines, x1 - cam.x, yy, z1 - cam.z, x2 - cam.x, yy, z1 - cam.z, r, g, b, 0.8f, 2.0f);
        DrawUtil.drawLineSafe(lines, x2 - cam.x, yy, z1 - cam.z, x2 - cam.x, yy, z2 - cam.z, r, g, b, 0.8f, 2.0f);
        DrawUtil.drawLineSafe(lines, x2 - cam.x, yy, z2 - cam.z, x1 - cam.x, yy, z2 - cam.z, r, g, b, 0.8f, 2.0f);
        DrawUtil.drawLineSafe(lines, x1 - cam.x, yy, z2 - cam.z, x1 - cam.x, yy, z1 - cam.z, r, g, b, 0.8f, 2.0f);
    }

    private static void ring(VertexConsumer lines, Vec3 cam, double cx, double y, double cz, double radius,
                             float r, float g, float b) {
        List<double[]> points = RangeMath.circle(cx, cz, radius, RangeMath.segmentsFor(radius));
        for (int i = 1; i < points.size(); i++) {
            double[] a = points.get(i - 1);
            double[] c = points.get(i);
            DrawUtil.drawLineSafe(lines, a[0] - cam.x, y - cam.y, a[1] - cam.z, c[0] - cam.x, y - cam.y, c[1] - cam.z,
                    r, g, b, 0.85f, 2.0f);
        }
    }

    /** A sphere as three great circles (horizontal, and two upright ones). */
    private static void sphere(VertexConsumer lines, Vec3 cam, Vec3 c, double radius, float r, float g, float b) {
        ring(lines, cam, c.x, c.y, c.z, radius, r, g, b);
        List<double[]> points = RangeMath.circle(0, 0, radius, RangeMath.segmentsFor(radius));
        for (int i = 1; i < points.size(); i++) {
            double[] a = points.get(i - 1);
            double[] d = points.get(i);
            // x-y plane
            DrawUtil.drawLineSafe(lines, c.x + a[0] - cam.x, c.y + a[1] - cam.y, c.z - cam.z,
                    c.x + d[0] - cam.x, c.y + d[1] - cam.y, c.z - cam.z, r, g, b, 0.6f, 1.5f);
            // z-y plane
            DrawUtil.drawLineSafe(lines, c.x - cam.x, c.y + a[1] - cam.y, c.z + a[0] - cam.z,
                    c.x - cam.x, c.y + d[1] - cam.y, c.z + d[0] - cam.z, r, g, b, 0.6f, 1.5f);
        }
    }

    /** World spawn from the level data; looked up by name so it survives small API renames. */
    private static @Nullable BlockPos worldSpawn(ClientLevel level) {
        Object data = level.getLevelData();
        try {
            Object result = data.getClass().getMethod("getSpawnPos").invoke(data);
            if (result instanceof BlockPos pos) {
                return pos;
            }
        } catch (ReflectiveOperationException | RuntimeException ignored) {
            // try the newer shape below
        }
        try {
            Object respawn = data.getClass().getMethod("getRespawnData").invoke(data);
            Object pos = respawn == null ? null : respawn.getClass().getMethod("pos").invoke(respawn);
            if (pos instanceof BlockPos blockPos) {
                return blockPos;
            }
        } catch (ReflectiveOperationException | RuntimeException ignored) {
            // unknown shape
        }
        return null;
    }

    // ---- settings ----------------------------------------------------------------------------------------

    @Override
    public List<String> getSettingsDisplay() {
        List<String> settings = new ArrayList<>();
        settings.add("Toggle: " + (isEnabled() ? "ON" : "OFF"));
        for (Layer layer : Layer.values()) {
            settings.add(layer.label + ": " + (layers.get(layer) ? "ON" : "OFF"));
        }
        settings.add(pinned == null ? "Pin rings here" : String.format(Locale.ROOT, "Unpin rings (%.0f %.0f %.0f)", pinned.x, pinned.y, pinned.z));
        return settings;
    }

    @Override
    public void onSettingSelected(int settingIndex) {
        if (settingIndex == 0) {
            toggleEnabled();
            return;
        }
        Layer[] all = Layer.values();
        if (settingIndex - 1 < all.length) {
            Layer layer = all[settingIndex - 1];
            layers.put(layer, !layers.get(layer));
            scanTicker = 0;
            return;
        }
        if (settingIndex == all.length + 1) {
            pinned = pinned != null || getClient().player == null ? null : getClient().player.position();
        }
    }

    @Override
    public JsonObject saveSettings() {
        JsonObject json = new JsonObject();
        for (Layer layer : Layer.values()) {
            json.addProperty(layer.id, layers.get(layer));
        }
        json.addProperty("spawnChunkRadius", spawnChunkRadius);
        return json;
    }

    @Override
    public void loadSettings(JsonObject settings) {
        for (Layer layer : Layer.values()) {
            layers.put(layer, PersistentSettings.readBoolean(settings, layer.id, layers.get(layer)));
        }
        spawnChunkRadius = PersistentSettings.readInt(settings, "spawnChunkRadius", spawnChunkRadius, 0, 32);
    }
}
