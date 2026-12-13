package me.m0dii.modules.map;

import me.m0dii.modules.overlays.SlimeChunkOverlayModule;
import me.m0dii.modules.waypoints.WaypointMath;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.biome.BiomeResolver;
import net.minecraft.world.level.levelgen.structure.StructureSet;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.*;
import java.util.concurrent.CompletableFuture;

/**
 * Everything drawn on top of the world map: biomes, slime chunks and structures predicted from the seed, mobs,
 * spawn ranges and the world spawn. One instance per open map.
 */
final class WorldMapOverlays {
    /** Which part of the world the screen shows. */
    record View(int width, int height, double zoom, double centerX, double centerZ) {
        double worldX(double screenX) {
            return centerX + (screenX - width / 2.0) / zoom;
        }

        double worldZ(double screenY) {
            return centerZ + (screenY - height / 2.0) / zoom;
        }

        int screenX(double worldX) {
            return (int) Math.round(width / 2.0 + (worldX - centerX) * zoom);
        }

        int screenY(double worldZ) {
            return (int) Math.round(height / 2.0 + (worldZ - centerZ) * zoom);
        }
    }

    private static final int MAX_HEADS = 300;
    private static final int MAX_SLIME_CACHE = 200_000;
    private static final Map<String, String> STRUCTURE_ICONS = Map.ofEntries(
            Map.entry("villages", "emerald"),
            Map.entry("abandoned_camp", "campfire"),
            Map.entry("desert_pyramids", "chiseled_sandstone"),
            Map.entry("jungle_temples", "mossy_cobblestone"),
            Map.entry("igloos", "snow_block"),
            Map.entry("swamp_huts", "cauldron"),
            Map.entry("pillager_outposts", "crossbow"),
            Map.entry("ocean_monuments", "prismarine_bricks"),
            Map.entry("woodland_mansions", "totem_of_undying"),
            Map.entry("buried_treasures", "chest"),
            Map.entry("ruined_portals", "crying_obsidian"),
            Map.entry("shipwrecks", "oak_boat"),
            Map.entry("mineshafts", "rail"),
            Map.entry("ocean_ruins", "mossy_stone_bricks"),
            Map.entry("strongholds", "ender_eye"),
            Map.entry("ancient_cities", "echo_shard"),
            Map.entry("trail_ruins", "brush"),
            Map.entry("trial_chambers", "trial_key"),
            Map.entry("fortress", "blaze_rod"),
            Map.entry("bastion_remnant", "gilded_blackstone"),
            Map.entry("nether_fossils", "bone_block"),
            Map.entry("end_cities", "purpur_block"));

    private final Map<String, ItemStack> icons = new HashMap<>();
    private final Map<Long, Boolean> slime = new HashMap<>();
    private SeedWorld world;
    private StructureFinder finder;
    private BiomeTiles biomes;
    private BiomeResolver hoverResolver;
    private boolean seedKnown;
    private boolean unavailable;
    private StructureFinder.@Nullable Result structures;
    private boolean structuresShown;

    /** Follows the viewed dimension and the entered seed. */
    void update(String dimension) {
        CompletableFuture<SeedWorld> future = SeedWorlds.get(dimension);
        seedKnown = future != null;
        SeedWorld ready = future == null || !future.isDone() ? null : future.join();
        unavailable = future != null && future.isDone() && ready == null;
        if (ready != world) {
            release();
            world = ready;
            if (ready != null) {
                finder = new StructureFinder(ready);
                biomes = new BiomeTiles(ready);
                hoverResolver = ready.biomes();
            }
        }
        structuresShown = false;
    }

    @Nullable SeedWorld world() {
        return world;
    }

    StructureFinder.@Nullable Result structures() {
        return structures;
    }

    private void release() {
        if (finder != null) {
            finder.cancel();
        }
        if (biomes != null) {
            biomes.close();
        }
        finder = null;
        biomes = null;
        world = null;
        hoverResolver = null;
        structures = null;
        slime.clear();
    }

    void close() {
        release();
    }

    /** The biome the seed predicts at a place, if a seed is known. */
    @Nullable String biomeAt(int blockX, int blockZ) {
        if (world == null) {
            return null;
        }
        return SeedWorld.id(hoverResolver.getNoiseBiome(blockX >> 2, world.surfaceBiomeY() >> 2, blockZ >> 2));
    }

    boolean isSlimeChunk(int chunkX, int chunkZ) {
        if (world == null || !WaypointMath.OVERWORLD.equals(world.dimension())) {
            return false;
        }
        if (slime.size() > MAX_SLIME_CACHE) {
            slime.clear();
        }
        long seed = world.seed();
        return slime.computeIfAbsent(ChunkPos.pack(chunkX, chunkZ),
                key -> SlimeChunkOverlayModule.isSlimeChunk(seed, new ChunkPos(chunkX, chunkZ)));
    }

    /** What to tell the player about the overlays, or an empty string. */
    String status() {
        WorldMapModule settings = WorldMapModule.INSTANCE;
        boolean wanted = settings.isSlimeChunks() || settings.isStructures()
                || settings.getBiomes() != WorldMapModule.Biomes.OFF;
        if (!wanted) {
            return "";
        }
        if (!seedKnown) {
            return SeedWorlds.singleplayer() ? "No world generation here"
                    : "Enter the world seed under Overlays > Seed";
        }
        if (unavailable) {
            return "The seed cannot be used in this dimension";
        }
        if (world == null) {
            return "Preparing world generation...";
        }
        if (structuresShown && structures != null) {
            if (structures.pending() > 0) {
                return "Searching structures... " + structures.pending() + " places left";
            }
            if (!structures.tooWide().isEmpty()) {
                return "Zoom in to see " + String.join(", ",
                        structures.tooWide().stream().map(WorldMapOverlays::pretty).toList());
            }
        }
        return biomes.pending() > 0 && settings.getBiomes() != WorldMapModule.Biomes.OFF ? "Computing biomes..." : "";
    }

    /** "minecraft:desert_pyramids" as "Desert pyramids". */
    static String pretty(String id) {
        String path = id.substring(id.indexOf(':') + 1).replace('_', ' ').replace('/', ' ');
        return path.isEmpty() ? id : Character.toUpperCase(path.charAt(0)) + path.substring(1);
    }

    // ---- drawing ------------------------------------------------------------------------------------------------

    void drawBiomes(GuiGraphicsExtractor context, View view, boolean translucent) {
        if (biomes == null) {
            return;
        }
        int step = BiomeTiles.step(view.zoom());
        int size = BiomeTiles.SAMPLES * step;
        int baseX = (int) Math.floor(view.centerX());
        int baseZ = (int) Math.floor(view.centerZ());
        context.pose().pushMatrix();
        context.pose().translate(view.width() / 2.0f, view.height() / 2.0f);
        context.pose().scale((float) view.zoom(), (float) view.zoom());
        context.pose().translate((float) (baseX - view.centerX()), (float) (baseZ - view.centerZ()));
        int toX = Math.floorDiv((int) view.worldX(view.width()), size);
        int toZ = Math.floorDiv((int) view.worldZ(view.height()), size);
        for (int x = Math.floorDiv((int) view.worldX(0), size); x <= toX; x++) {
            for (int z = Math.floorDiv((int) view.worldZ(0), size); z <= toZ; z++) {
                Identifier tile = biomes.get(step, x, z);
                if (tile != null) {
                    context.blit(RenderPipelines.GUI_TEXTURED, tile, x * size - baseX, z * size - baseZ, 0, 0,
                            size, size, BiomeTiles.SAMPLES, BiomeTiles.SAMPLES, BiomeTiles.SAMPLES,
                            BiomeTiles.SAMPLES, translucent ? 0x78FFFFFF : 0xFFFFFFFF);
                }
            }
        }
        context.pose().popMatrix();
    }

    void drawSlimeChunks(GuiGraphicsExtractor context, View view) {
        if (world == null || view.zoom() * 16 < 3.9) {
            return;
        }
        int toX = (int) Math.floor(view.worldX(view.width())) >> 4;
        int toZ = (int) Math.floor(view.worldZ(view.height())) >> 4;
        for (int x = (int) Math.floor(view.worldX(0)) >> 4; x <= toX; x++) {
            for (int z = (int) Math.floor(view.worldZ(0)) >> 4; z <= toZ; z++) {
                if (isSlimeChunk(x, z)) {
                    int left = view.screenX(x * 16.0);
                    int top = view.screenY(z * 16.0);
                    int right = view.screenX(x * 16.0 + 16);
                    int bottom = view.screenY(z * 16.0 + 16);
                    context.fill(left, top, right, bottom, 0x6030FF40);
                    if (right - left >= 8) {
                        context.outline(left, top, right - left, bottom - top, 0xC030FF40);
                    }
                }
            }
        }
    }

    /** Draws the structures of the sets that are switched on; returns the one under the mouse. */
    StructureFinder.@Nullable Found drawStructures(GuiGraphicsExtractor context, View view, Set<String> hidden,
                                                   int mouseX, int mouseY) {
        if (finder == null) {
            return null;
        }
        List<Holder<StructureSet>> wanted = world.structureSets().stream()
                .filter(set -> !hidden.contains(SeedWorld.id(set)))
                .toList();
        structures = finder.find(wanted, (int) Math.floor(view.worldX(-10)) >> 4,
                (int) Math.floor(view.worldZ(-10)) >> 4, (int) Math.floor(view.worldX(view.width() + 10)) >> 4,
                (int) Math.floor(view.worldZ(view.height() + 10)) >> 4);
        structuresShown = true;
        StructureFinder.Found hovered = null;
        for (StructureFinder.Found found : structures.found()) {
            int x = view.screenX(found.x());
            int y = view.screenY(found.z());
            boolean under = Math.abs(mouseX - x) <= 7 && Math.abs(mouseY - y) <= 7;
            if (under) {
                hovered = found;
            }
            drawIcon(context, found, x, y, under);
        }
        return hovered;
    }

    private void drawIcon(GuiGraphicsExtractor context, StructureFinder.Found found, int x, int y, boolean highlighted) {
        context.fill(x - 8, y - 8, x + 8, y + 8, highlighted ? 0xFFFFFFFF : 0xFF000000);
        context.fill(x - 7, y - 7, x + 7, y + 7, 0xFF262C37);
        context.pose().pushMatrix();
        context.pose().translate(x - 6, y - 6);
        context.pose().scale(0.75f, 0.75f);
        context.item(icon(found), 0, 0);
        context.pose().popMatrix();
    }

    /** The structures of the switched on sets within a number of chunks of a point, for the 3D view. */
    List<StructureFinder.Found> structuresAround(Set<String> hidden, double x, double z, int chunks) {
        if (finder == null) {
            return List.of();
        }
        List<Holder<StructureSet>> wanted = world.structureSets().stream()
                .filter(set -> !hidden.contains(SeedWorld.id(set)))
                .toList();
        int cx = (int) Math.floor(x) >> 4;
        int cz = (int) Math.floor(z) >> 4;
        structures = finder.find(wanted, cx - chunks, cz - chunks, cx + chunks, cz + chunks);
        structuresShown = true;
        return structures.found();
    }

    /** Draws a structure's icon at a screen position, for the 3D view. */
    void drawStructureIcon(GuiGraphicsExtractor context, StructureFinder.Found found, int x, int y, boolean highlighted) {
        drawIcon(context, found, x, y, highlighted);
    }

    private ItemStack icon(StructureFinder.Found found) {
        String structure = found.structure().substring(found.structure().indexOf(':') + 1);
        String set = found.set().substring(found.set().indexOf(':') + 1);
        // A few sets hold quite different buildings: those have an icon per structure.
        String key = STRUCTURE_ICONS.containsKey(structure) ? structure : set;
        return icons.computeIfAbsent(key, name -> {
            Item item = BuiltInRegistries.ITEM.getValue(
                    Identifier.withDefaultNamespace(STRUCTURE_ICONS.getOrDefault(name, "filled_map")));
            return new ItemStack(item == Items.AIR ? Items.FILLED_MAP : item);
        });
    }

    ItemStack iconFor(String set) {
        return icon(new StructureFinder.Found(set, set.endsWith("nether_complexes") ? "minecraft:fortress" : set, 0, 0));
    }

    /** Draws the chosen kinds of entities in this dimension; returns the one under the mouse. */
    @Nullable Entity drawEntities(GuiGraphicsExtractor context, View view, float partialTick, int mouseX, int mouseY) {
        Minecraft client = Minecraft.getInstance();
        if (!MapPermissions.entities() || client.level == null) {
            return null;
        }
        WorldMapModule settings = WorldMapModule.INSTANCE;
        Entity hovered = null;
        int heads = 0;
        for (Entity entity : client.level.entitiesForRendering()) {
            if (entity == client.player) {
                continue;
            }
            MapEntities.Kind kind = MapEntities.kind(entity);
            if (kind == null || !settings.shows(kind)) {
                continue;
            }
            Vec3 position = entity.getPosition(partialTick);
            int x = view.screenX(position.x);
            int y = view.screenY(position.z);
            if (x < -8 || y < -8 || x > view.width() + 8 || y > view.height() + 8) {
                continue;
            }
            if (MapEntities.draw(context, entity, kind, x, y, 10, settings.isMobHeads() && heads < MAX_HEADS)) {
                heads++;
            }
            if (kind == MapEntities.Kind.PLAYER) {
                label(context, client.font, entity.getScoreboardName(), x, y + 7, 0xFFFFFFFF);
            }
            if (Math.abs(mouseX - x) <= 5 && Math.abs(mouseY - y) <= 5) {
                hovered = entity;
            }
        }
        return hovered;
    }

    /** The distances around the player that mob spawning cares about. */
    void drawSpawnRanges(GuiGraphicsExtractor context, View view, Vec3 player) {
        int x = view.screenX(player.x);
        int y = view.screenY(player.z);
        circle(context, view, x, y, 24 * view.zoom(), 0xFFFF5555);
        circle(context, view, x, y, 32 * view.zoom(), 0xFFFFAA00);
        circle(context, view, x, y, 128 * view.zoom(), 0xFFFFFFFF);
    }

    private static void circle(GuiGraphicsExtractor context, View view, int centerX, int centerY, double radius,
                               int color) {
        int points = (int) Math.clamp(radius * 4, 48, 1400);
        for (int i = 0; i < points; i++) {
            double angle = Math.PI * 2 * i / points;
            int x = centerX + (int) Math.round(Math.cos(angle) * radius);
            int y = centerY + (int) Math.round(Math.sin(angle) * radius);
            if (x >= 0 && y >= 0 && x < view.width() && y < view.height()) {
                context.fill(x, y, x + 1, y + 1, color);
            }
        }
    }

    /** The world border: the forbidden outside is tinted and the edge drawn solid (it pulses while it moves). */
    void drawWorldBorder(GuiGraphicsExtractor context, View view) {
        var border = Minecraft.getInstance().level.getWorldBorder();
        double size = border.getSize();
        if (size > 5.9E7) {
            return; // the default border is too far away to matter
        }
        int left = view.screenX(border.getMinX());
        int right = view.screenX(border.getMaxX());
        int top = view.screenY(border.getMinZ());
        int bottom = view.screenY(border.getMaxZ());
        int tint = 0x40FF2020;
        // Four strips around the inside rectangle.
        context.fill(0, 0, view.width(), Math.clamp(top, 0, view.height()), tint);
        context.fill(0, Math.clamp(bottom, 0, view.height()), view.width(), view.height(), tint);
        int stripTop = Math.clamp(top, 0, view.height());
        int stripBottom = Math.clamp(bottom, 0, view.height());
        context.fill(0, stripTop, Math.clamp(left, 0, view.width()), stripBottom, tint);
        context.fill(Math.clamp(right, 0, view.width()), stripTop, view.width(), stripBottom, tint);
        boolean moving = border.getLerpTime() > 0;
        int edge = moving ? 0xFFFFA020 : 0xFFFF4040;
        if (top >= 0 && top < view.height()) {
            context.fill(Math.max(left, 0), top - 1, Math.min(right, view.width()), top + 1, edge);
        }
        if (bottom >= 0 && bottom < view.height()) {
            context.fill(Math.max(left, 0), bottom - 1, Math.min(right, view.width()), bottom + 1, edge);
        }
        if (left >= 0 && left < view.width()) {
            context.fill(left - 1, Math.max(top, 0), left + 1, Math.min(bottom, view.height()), edge);
        }
        if (right >= 0 && right < view.width()) {
            context.fill(right - 1, Math.max(top, 0), right + 1, Math.min(bottom, view.height()), edge);
        }
    }

    void drawWorldSpawn(GuiGraphicsExtractor context, View view, String dimension) {
        Minecraft client = Minecraft.getInstance();
        var spawn = client.level.getRespawnData();
        if (!spawn.globalPos().dimension().identifier().toString().equals(dimension)) {
            return;
        }
        BlockPos pos = spawn.globalPos().pos();
        int x = view.screenX(pos.getX() + 0.5);
        int y = view.screenY(pos.getZ() + 0.5);
        context.pose().pushMatrix();
        context.pose().translate(x - 6, y - 6);
        context.pose().scale(0.75f, 0.75f);
        context.item(new ItemStack(Items.COMPASS), 0, 0);
        context.pose().popMatrix();
        label(context, client.font, Component.translatable("World spawn").getString(), x, y + 8, 0xFFFFFFAA);
    }

    static void label(GuiGraphicsExtractor context, Font font, String text, int x, int y, int color) {
        int half = font.width(text) / 2;
        context.fill(x - half - 2, y - 1, x + half + 2, y + 9, 0xA0000000);
        context.centeredText(font, text, x, y, color);
    }
}
