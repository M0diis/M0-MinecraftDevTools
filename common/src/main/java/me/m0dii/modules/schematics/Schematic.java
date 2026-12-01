package me.m0dii.modules.schematics;

import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.AttachFace;
import net.minecraft.core.Direction;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * A box of blocks, relative to its own minimum corner. A cell may be absent (not part of the schematic), which is
 * different from air (expected to be empty). Block entity data is stored without a position.
 */
public final class Schematic {
    public static final int MAX_CELLS = 16 * 1024 * 1024;
    private static final int ABSENT = -1;

    private final String name;
    private final String author;
    private final int sizeX;
    private final int sizeY;
    private final int sizeZ;
    private final List<BlockState> palette = new ArrayList<>();
    private final Map<BlockState, Integer> paletteIds = new HashMap<>();
    private final int[] cells;
    private final Map<Integer, CompoundTag> blockEntities = new HashMap<>();

    public Schematic(String name, String author, int sizeX, int sizeY, int sizeZ) {
        checkSize(sizeX, sizeY, sizeZ, MAX_CELLS);
        this.name = name;
        this.author = author;
        this.sizeX = sizeX;
        this.sizeY = sizeY;
        this.sizeZ = sizeZ;
        this.cells = new int[sizeX * sizeY * sizeZ];
        Arrays.fill(cells, ABSENT);
    }

    static void checkSize(long x, long y, long z, long maxCells) {
        // Checked one factor at a time so that the product cannot overflow.
        if (x < 1 || y < 1 || z < 1 || x > maxCells || y > maxCells / x || z > maxCells / (x * y)) {
            throw new IllegalArgumentException("Schematic size " + x + "x" + y + "x" + z + " is not supported (up to "
                    + maxCells + " blocks).");
        }
    }

    public String name() {
        return name;
    }

    public String author() {
        return author;
    }

    public int sizeX() {
        return sizeX;
    }

    public int sizeY() {
        return sizeY;
    }

    public int sizeZ() {
        return sizeZ;
    }

    public int volume() {
        return cells.length;
    }

    /** X runs fastest, then Z, then Y: the order of the litematic format. */
    private int index(int x, int y, int z) {
        return (y * sizeZ + z) * sizeX + x;
    }

    public boolean contains(int x, int y, int z) {
        return x >= 0 && y >= 0 && z >= 0 && x < sizeX && y < sizeY && z < sizeZ;
    }

    /** The block at a position, or {@code null} when the position is outside or not part of the schematic. */
    public @Nullable BlockState get(int x, int y, int z) {
        if (!contains(x, y, z)) {
            return null;
        }
        int id = cells[index(x, y, z)];
        return id == ABSENT ? null : palette.get(id);
    }

    public void set(int x, int y, int z, BlockState state) {
        if (!contains(x, y, z)) {
            throw new IllegalArgumentException("Outside the schematic");
        }
        cells[index(x, y, z)] = paletteIds.computeIfAbsent(state, added -> {
            palette.add(added);
            return palette.size() - 1;
        });
    }

    public @Nullable CompoundTag blockEntity(int x, int y, int z) {
        return contains(x, y, z) ? blockEntities.get(index(x, y, z)) : null;
    }

    public void setBlockEntity(int x, int y, int z, CompoundTag tag) {
        if (contains(x, y, z)) {
            blockEntities.put(index(x, y, z), tag);
        }
    }

    public long countNonAir() {
        long count = 0;
        for (int id : cells) {
            if (id != ABSENT && !palette.get(id).isAir()) {
                count++;
            }
        }
        return count;
    }

    /** A copy mirrored and then rotated, as vanilla structure placement does. */
    public Schematic transformed(Mirror mirror, Rotation rotation) {
        if (mirror == Mirror.NONE && rotation == Rotation.NONE) {
            return this;
        }
        boolean swap = rotation == Rotation.CLOCKWISE_90 || rotation == Rotation.COUNTERCLOCKWISE_90;
        Schematic result = new Schematic(name, author, swap ? sizeZ : sizeX, sizeY, swap ? sizeX : sizeZ);
        // Each palette entry is transformed once.
        List<BlockState> states = palette.stream().map(state -> state.mirror(mirror).rotate(rotation)).toList();
        for (int y = 0; y < sizeY; y++) {
            for (int z = 0; z < sizeZ; z++) {
                for (int x = 0; x < sizeX; x++) {
                    int id = cells[index(x, y, z)];
                    if (id == ABSENT) {
                        continue;
                    }
                    int[] to = transformPosition(x, z, sizeX, sizeZ, mirror, rotation);
                    result.set(to[0], y, to[1], states.get(id));
                    CompoundTag tag = blockEntities.get(index(x, y, z));
                    if (tag != null) {
                        result.setBlockEntity(to[0], y, to[1], tag.copy());
                    }
                }
            }
        }
        return result;
    }

    /** A copy turned upside down: layers swap, and so do top and bottom states. */
    public Schematic flippedVertically() {
        Schematic result = new Schematic(name, author, sizeX, sizeY, sizeZ);
        List<BlockState> states = palette.stream().map(Schematic::upsideDown).toList();
        for (int y = 0; y < sizeY; y++) {
            for (int z = 0; z < sizeZ; z++) {
                for (int x = 0; x < sizeX; x++) {
                    int id = cells[index(x, y, z)];
                    if (id == ABSENT) {
                        continue;
                    }
                    result.set(x, sizeY - 1 - y, z, states.get(id));
                    CompoundTag tag = blockEntities.get(index(x, y, z));
                    if (tag != null) {
                        result.setBlockEntity(x, sizeY - 1 - y, z, tag.copy());
                    }
                }
            }
        }
        return result;
    }

    static BlockState upsideDown(BlockState state) {
        BlockState result = state;
        if (result.hasProperty(BlockStateProperties.HALF)) {
            result = result.cycle(BlockStateProperties.HALF);
        }
        if (result.hasProperty(BlockStateProperties.DOUBLE_BLOCK_HALF)) {
            result = result.cycle(BlockStateProperties.DOUBLE_BLOCK_HALF);
        }
        if (result.hasProperty(BlockStateProperties.SLAB_TYPE)
                && result.getValue(BlockStateProperties.SLAB_TYPE) != SlabType.DOUBLE) {
            result = result.setValue(BlockStateProperties.SLAB_TYPE,
                    result.getValue(BlockStateProperties.SLAB_TYPE) == SlabType.TOP ? SlabType.BOTTOM : SlabType.TOP);
        }
        if (result.hasProperty(BlockStateProperties.HANGING)) {
            result = result.cycle(BlockStateProperties.HANGING);
        }
        if (result.hasProperty(BlockStateProperties.VERTICAL_DIRECTION)) {
            result = result.setValue(BlockStateProperties.VERTICAL_DIRECTION,
                    result.getValue(BlockStateProperties.VERTICAL_DIRECTION).getOpposite());
        }
        if (result.hasProperty(BlockStateProperties.ATTACH_FACE)) {
            AttachFace face = result.getValue(BlockStateProperties.ATTACH_FACE);
            result = result.setValue(BlockStateProperties.ATTACH_FACE, face == AttachFace.FLOOR ? AttachFace.CEILING
                    : face == AttachFace.CEILING ? AttachFace.FLOOR : face);
        }
        // Not every "facing" can point up or down.
        if (result.hasProperty(BlockStateProperties.FACING)
                && result.getValue(BlockStateProperties.FACING).getAxis() == Direction.Axis.Y) {
            result = result.setValue(BlockStateProperties.FACING,
                    result.getValue(BlockStateProperties.FACING).getOpposite());
        }
        return result;
    }

    /** Where a column of a box of the given size ends up; the result is again relative to the minimum corner. */
    static int[] transformPosition(int x, int z, int sizeX, int sizeZ, Mirror mirror, Rotation rotation) {
        int mirroredX = mirror == Mirror.FRONT_BACK ? sizeX - 1 - x : x;
        int mirroredZ = mirror == Mirror.LEFT_RIGHT ? sizeZ - 1 - z : z;
        return switch (rotation) {
            case NONE -> new int[]{mirroredX, mirroredZ};
            case CLOCKWISE_90 -> new int[]{sizeZ - 1 - mirroredZ, mirroredX};
            case CLOCKWISE_180 -> new int[]{sizeX - 1 - mirroredX, sizeZ - 1 - mirroredZ};
            case COUNTERCLOCKWISE_90 -> new int[]{mirroredZ, sizeX - 1 - mirroredX};
        };
    }

    /**
     * Copies the blocks between two corners. Structure voids are left out of the schematic. On a client level, block
     * entities only hold what the server sent (container contents are missing).
     */
    public static Schematic capture(Level level, BlockPos min, BlockPos max, String name, String author) {
        long x = (long) max.getX() - min.getX() + 1;
        long y = (long) max.getY() - min.getY() + 1;
        long z = (long) max.getZ() - min.getZ() + 1;
        checkSize(x, y, z, MAX_CELLS);
        for (int chunkX = min.getX() >> 4; chunkX <= max.getX() >> 4; chunkX++) {
            for (int chunkZ = min.getZ() >> 4; chunkZ <= max.getZ() >> 4; chunkZ++) {
                if (!level.hasChunk(chunkX, chunkZ)) {
                    throw new IllegalStateException("Part of the selection is not loaded. Move closer and try again.");
                }
            }
        }
        Schematic schematic = new Schematic(name, author, (int) x, (int) y, (int) z);
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int dy = 0; dy < y; dy++) {
            for (int dz = 0; dz < z; dz++) {
                for (int dx = 0; dx < x; dx++) {
                    pos.set(min.getX() + dx, min.getY() + dy, min.getZ() + dz);
                    BlockState state = level.getBlockState(pos);
                    if (state.is(Blocks.STRUCTURE_VOID)) {
                        continue;
                    }
                    schematic.set(dx, dy, dz, state);
                    BlockEntity entity = state.hasBlockEntity() ? level.getBlockEntity(pos) : null;
                    if (entity != null) {
                        CompoundTag tag = entity.saveWithFullMetadata(level.registryAccess());
                        tag.remove("x");
                        tag.remove("y");
                        tag.remove("z");
                        schematic.setBlockEntity(dx, dy, dz, tag);
                    }
                }
            }
        }
        return schematic;
    }
}
