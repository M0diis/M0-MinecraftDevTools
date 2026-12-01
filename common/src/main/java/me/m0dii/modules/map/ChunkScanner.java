package me.m0dii.modules.map;

import net.minecraft.client.Minecraft;
import net.minecraft.client.color.block.BlockTintSource;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;

/** Turns one loaded chunk into map data: either the surface seen from above, or the cave level around a height. */
final class ChunkScanner {
    private static final int CAVE_SEARCH_UP = 12;
    private static final int CAVE_SEARCH_DOWN = 24;
    private static final int CAVE_WALL = 0xFF101014;
    private static final int MAX_WATER_DEPTH = 24;

    private ChunkScanner() {
    }

    static @Nullable LevelChunk loadedChunk(ClientLevel level, int chunkX, int chunkZ) {
        return level.getChunkSource().getChunk(chunkX, chunkZ, ChunkStatus.FULL, false);
    }

    static void scanSurface(ClientLevel level, LevelChunk chunk, MapRegion region, MapDetail detail) {
        int minX = chunk.getPos().getMinBlockX();
        int minZ = chunk.getPos().getMinBlockZ();
        LevelChunk north = loadedChunk(level, chunk.getPos().x(), chunk.getPos().z() - 1);
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();

        for (int x = 0; x < 16; x++) {
            // Height of the block north of the first row; flat when that chunk is not loaded.
            int previous = north == null ? Integer.MIN_VALUE : surfaceHeight(north, x, 15, pos);
            for (int z = 0; z < 16; z++) {
                int y = surfaceHeight(chunk, x, z, pos);
                pos.set(minX + x, y, minZ + z);
                BlockState state = chunk.getBlockState(pos);
                double slope = previous == Integer.MIN_VALUE ? 1.0 : MapMath.slopeShade(y, previous);
                int color = colorOf(level, chunk, pos, state);
                if (!state.getFluidState().is(FluidTags.WATER)) {
                    color = MapMath.shade(color, slope);
                }

                MapDetail.Column column = surfaceColumn(level, chunk, minX + x, minZ + z, pos);
                int textureColor = textureColor(column, color);
                if (column.waterDepth() == 0) {
                    textureColor = MapMath.shade(textureColor, slope);
                }
                region.set(minX + x, minZ + z, color, textureColor, y);
                detail.set(minX + x, minZ + z, column);
                previous = y;
            }
        }
    }

    /** The highest block of a column that has a map colour (glass and similar are looked through). */
    private static int surfaceHeight(LevelChunk chunk, int x, int z, BlockPos.MutableBlockPos pos) {
        int minY = chunk.getMinY();
        int y = chunk.getHeight(Heightmap.Types.WORLD_SURFACE, x, z);
        for (; y > minY; y--) {
            pos.set(chunk.getPos().getMinBlockX() + x, y, chunk.getPos().getMinBlockZ() + z);
            BlockState state = chunk.getBlockState(pos);
            if (state.getMapColor(chunk, pos) != MapColor.NONE && !isGroundCover(chunk, pos, state)) {
                break;
            }
        }
        return y;
    }

    /**
     * Grass tufts, flowers and other small plants would speckle every meadow; the ground below them is drawn
     * instead. Crops stay, so that fields are recognisable.
     */
    private static boolean isGroundCover(LevelChunk chunk, BlockPos pos, BlockState state) {
        return state.getMapColor(chunk, pos) == MapColor.PLANT && state.getFluidState().isEmpty()
                && !(state.getBlock() instanceof CropBlock) && state.getCollisionShape(chunk, pos).isEmpty();
    }

    /** Whether a block hides everything below it when seen from above. */
    private static boolean covers(LevelChunk chunk, BlockPos pos, BlockState state) {
        if (state.getMapColor(chunk, pos) == MapColor.NONE) {
            return false;
        }
        VoxelShape shape = state.getShape(chunk, pos);
        if (shape.isEmpty()) {
            return false;
        }
        var bounds = shape.bounds();
        return bounds.minX <= 0.07 && bounds.maxX >= 0.93 && bounds.minZ <= 0.07 && bounds.maxZ >= 0.93;
    }

    /** What the textured view shows for a column: the ground, water above it and whatever stands on top. */
    private static MapDetail.Column surfaceColumn(ClientLevel level, LevelChunk chunk, int blockX, int blockZ,
                                                  BlockPos.MutableBlockPos pos) {
        int minY = chunk.getMinY();
        String top = "";
        int topTint = MapDetail.NO_TINT;
        for (int y = chunk.getHeight(Heightmap.Types.WORLD_SURFACE, blockX & 15, blockZ & 15); y > minY; y--) {
            pos.set(blockX, y, blockZ);
            BlockState state = chunk.getBlockState(pos);
            if (state.isAir()) {
                continue;
            }
            boolean covers = covers(chunk, pos, state);
            if (!covers && !state.getFluidState().isEmpty()) {
                return fluidColumn(level, chunk, pos, state, top, topTint);
            }
            if (covers) {
                BlockStyles.Style style = BlockStyles.of(state);
                return new MapDetail.Column(style.name(), tintOf(level, pos, state, style), top, topTint, 0);
            }
            // The highest thing that leaves gaps; tufts of grass would only add noise.
            if (top.isEmpty() && !isTuft(state)) {
                BlockStyles.Style style = BlockStyles.of(state);
                top = style.name();
                topTint = tintOf(level, pos, state, style);
            }
        }
        return new MapDetail.Column("", MapDetail.NO_TINT, top, topTint, 0);
    }

    private static boolean isTuft(BlockState state) {
        return state.is(Blocks.SHORT_GRASS) || state.is(Blocks.TALL_GRASS) || state.is(Blocks.FERN)
                || state.is(Blocks.LARGE_FERN) || state.is(Blocks.BUSH) || state.is(Blocks.SHORT_DRY_GRASS)
                || state.is(Blocks.TALL_DRY_GRASS) || state.is(Blocks.SEAGRASS) || state.is(Blocks.TALL_SEAGRASS);
    }

    /** Water with the floor below it; other fluids hide their floor. */
    private static MapDetail.Column fluidColumn(ClientLevel level, LevelChunk chunk, BlockPos.MutableBlockPos pos,
                                                BlockState state, String top, int topTint) {
        if (!state.getFluidState().is(FluidTags.WATER)) {
            BlockStyles.Style style = BlockStyles.of(state.getFluidState().createLegacyBlock());
            return new MapDetail.Column(style.name(), tintOf(level, pos, state, style), top, topTint, 0);
        }
        int surface = pos.getY();
        int waterTint = level.getBiome(pos).value().getWaterColor() & 0xFFFFFF;
        int depth = 0;
        BlockState floor = state;
        while (depth < MAX_WATER_DEPTH && pos.getY() > chunk.getMinY()
                && !floor.getFluidState().isEmpty() && !covers(chunk, pos, floor)) {
            pos.setY(pos.getY() - 1);
            floor = chunk.getBlockState(pos);
            depth++;
        }
        boolean solidFloor = floor.getFluidState().isEmpty() || covers(chunk, pos, floor);
        String ground = solidFloor ? BlockStyles.of(floor).name() : "";
        pos.setY(surface);
        return new MapDetail.Column(ground, waterTint, top, topTint, depth);
    }

    private static int tintOf(ClientLevel level, BlockPos pos, BlockState state, BlockStyles.Style style) {
        if (style.tintIndex() < 0) {
            return MapDetail.NO_TINT;
        }
        BlockTintSource source = Minecraft.getInstance().getBlockColors().getTintSource(state, style.tintIndex());
        return source == null ? MapDetail.NO_TINT : source.colorInWorld(state, level, pos) & 0xFFFFFF;
    }

    /** One colour for a column from its textures, for the textured view when zoomed out. */
    private static int textureColor(MapDetail.Column column, int fallback) {
        BlockStyles.Style ground = BlockStyles.of(column.ground());
        int color = ground.average() == 0 ? fallback : ground.average();
        if (column.waterDepth() > 0) {
            int water = MapMath.multiply(BlockStyles.of(Blocks.WATER.defaultBlockState()).average(), column.tint());
            color = MapMath.shade(MapMath.mix(color, water, MapMath.waterOpacity(column.waterDepth())),
                    MapMath.waterShade(column.waterDepth()));
        } else if (ground.average() != 0) {
            color = MapMath.multiply(color, column.tint());
        }
        BlockStyles.Style top = BlockStyles.of(column.top());
        if (top.average() != 0) {
            color = MapMath.mix(color, MapMath.multiply(top.average(), column.topTint()),
                    Math.min(0.85, top.coverage()));
        }
        return color;
    }

    static void scanCave(ClientLevel level, LevelChunk chunk, MapRegion region, MapDetail detail, int centerY) {
        int minX = chunk.getPos().getMinBlockX();
        int minZ = chunk.getPos().getMinBlockZ();
        int top = Math.min(level.getMaxY(), centerY + 1);
        int bottom = Math.max(level.getMinY(), centerY - CAVE_SEARCH_DOWN);
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();

        for (int x = 0; x < 16; x++) {
            for (int z = 0; z < 16; z++) {
                int y = top;
                pos.set(minX + x, y, minZ + z);
                // Standing next to a wall: look a bit higher for the open space above it.
                while (isSolid(chunk, pos) && y < Math.min(level.getMaxY(), top + CAVE_SEARCH_UP)) {
                    pos.setY(++y);
                }
                if (isSolid(chunk, pos)) {
                    wall(region, detail, minX + x, minZ + z, centerY);
                    continue;
                }
                BlockState floor = chunk.getBlockState(pos);
                while (y > bottom && floor.getMapColor(chunk, pos) == MapColor.NONE) {
                    pos.setY(--y);
                    floor = chunk.getBlockState(pos);
                }
                if (floor.getMapColor(chunk, pos) == MapColor.NONE) {
                    wall(region, detail, minX + x, minZ + z, y);
                    continue;
                }
                double depth = Math.clamp((centerY - y) / (double) CAVE_SEARCH_DOWN, -0.25, 1.0);
                double shade = 1.0 - depth * 0.6;
                int color = MapMath.shade(colorOf(level, chunk, pos, floor), shade);
                MapDetail.Column column;
                if (!floor.getFluidState().isEmpty() && !covers(chunk, pos, floor)) {
                    column = fluidColumn(level, chunk, pos, floor, "", MapDetail.NO_TINT);
                } else {
                    BlockStyles.Style style = BlockStyles.of(floor);
                    column = new MapDetail.Column(style.name(), tintOf(level, pos, floor, style), "",
                            MapDetail.NO_TINT, 0);
                }
                region.set(minX + x, minZ + z, color, MapMath.shade(textureColor(column, color), shade), y);
                detail.set(minX + x, minZ + z, column);
            }
        }
    }

    private static void wall(MapRegion region, MapDetail detail, int blockX, int blockZ, int y) {
        region.set(blockX, blockZ, CAVE_WALL, CAVE_WALL, y);
        detail.set(blockX, blockZ, MapDetail.Column.EMPTY);
    }

    private static boolean isSolid(LevelChunk chunk, BlockPos pos) {
        BlockState state = chunk.getBlockState(pos);
        return !state.getCollisionShape(chunk, pos).isEmpty() && state.getFluidState().isEmpty();
    }

    /** Vanilla map colours, with grass, leaves and water tinted by their biome. */
    private static int colorOf(ClientLevel level, LevelChunk chunk, BlockPos.MutableBlockPos pos, BlockState state) {
        MapColor mapColor = state.getMapColor(chunk, pos);
        if (mapColor == MapColor.NONE) {
            return 0xFF000000;
        }
        if (state.getFluidState().is(FluidTags.WATER)) {
            return waterColor(level, chunk, pos);
        }
        // Leaves with their own colour (cherry, pale oak) keep it.
        if (state.is(BlockTags.LEAVES) && mapColor == MapColor.PLANT) {
            Biome biome = level.getBiome(pos).value();
            return MapMath.shade(0xFF000000 | biome.getFoliageColor(), 0.78);
        }
        if (mapColor == MapColor.GRASS) {
            Biome biome = level.getBiome(pos).value();
            return MapMath.shade(0xFF000000 | biome.getGrassColor(pos.getX(), pos.getZ()), 0.92);
        }
        return 0xFF000000 | mapColor.col;
    }

    /** Water gets darker and hides the ground more the deeper it is. */
    private static int waterColor(ClientLevel level, LevelChunk chunk, BlockPos.MutableBlockPos pos) {
        int surface = pos.getY();
        int water = 0xFF000000 | level.getBiome(pos).value().getWaterColor();
        int depth = 0;
        int y = surface;
        BlockState state = chunk.getBlockState(pos);
        while (depth < MAX_WATER_DEPTH && y > chunk.getMinY() && !state.getFluidState().isEmpty()) {
            pos.setY(--y);
            state = chunk.getBlockState(pos);
            depth++;
        }
        MapColor ground = state.getMapColor(chunk, pos);
        int groundColor = ground == MapColor.NONE ? water : 0xFF000000 | ground.col;
        pos.setY(surface);
        return MapMath.shade(MapMath.mix(groundColor, water, MapMath.waterOpacity(depth)), MapMath.waterShade(depth));
    }
}
