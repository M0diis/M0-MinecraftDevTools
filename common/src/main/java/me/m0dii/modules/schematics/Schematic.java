package me.m0dii.modules.schematics;

import net.minecraft.util.ProblemReporter;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.level.storage.TagValueOutput;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.AttachFace;
import net.minecraft.core.Direction;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.DoubleTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.decoration.HangingEntity;
import net.minecraft.world.entity.vehicle.VehicleEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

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
    private final List<EntityData> entities = new ArrayList<>();

    /** An entity (item frame, armor stand, chest minecart...) at a position inside the box; {@code tag} is its data. */
    public record EntityData(double x, double y, double z, CompoundTag tag) {
        EntityData moved(double newX, double newY, double newZ) {
            CompoundTag copy = tag.copy();
            return new EntityData(newX, newY, newZ, copy);
        }
    }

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

    /** The data of every block entity, without positions. */
    public java.util.Collection<CompoundTag> blockEntityTags() {
        return Collections.unmodifiableCollection(blockEntities.values());
    }

    /** Entities are only kept for counting what a build contains; pasting does not spawn them. */
    public List<EntityData> entities() {
        return Collections.unmodifiableList(entities);
    }

    public void addEntity(double x, double y, double z, CompoundTag tag) {
        entities.add(new EntityData(x, y, z, tag));
    }

    /** The palette, in order of first use. */
    public List<BlockState> palette() {
        return Collections.unmodifiableList(palette);
    }

    /** How many cells use each palette entry; absent cells are not counted. */
    public Map<BlockState, Long> countStates() {
        long[] counts = new long[palette.size()];
        for (int id : cells) {
            if (id != ABSENT) {
                counts[id]++;
            }
        }
        Map<BlockState, Long> result = new HashMap<>();
        for (int i = 0; i < counts.length; i++) {
            if (counts[i] > 0) {
                result.put(palette.get(i), counts[i]);
            }
        }
        return result;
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
        for (EntityData entity : entities) {
            double[] to = transformPoint(entity.x(), entity.z(), sizeX, sizeZ, mirror, rotation);
            result.entities.add(entity.moved(to[0], entity.y(), to[1]));
        }
        return result;
    }

    /** The continuous counterpart of {@link #transformPosition}: a point in a box that spans 0 to the size. */
    static double[] transformPoint(double x, double z, int sizeX, int sizeZ, Mirror mirror, Rotation rotation) {
        double mirroredX = mirror == Mirror.FRONT_BACK ? sizeX - x : x;
        double mirroredZ = mirror == Mirror.LEFT_RIGHT ? sizeZ - z : z;
        return switch (rotation) {
            case NONE -> new double[]{mirroredX, mirroredZ};
            case CLOCKWISE_90 -> new double[]{sizeZ - mirroredZ, mirroredX};
            case CLOCKWISE_180 -> new double[]{sizeX - mirroredX, sizeZ - mirroredZ};
            case COUNTERCLOCKWISE_90 -> new double[]{mirroredZ, sizeX - mirroredX};
        };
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
        for (EntityData entity : entities) {
            result.entities.add(entity.moved(entity.x(), sizeY - entity.y(), entity.z()));
        }
        return result;
    }

    private int idFor(BlockState state) {
        return paletteIds.computeIfAbsent(state, added -> {
            palette.add(added);
            return palette.size() - 1;
        });
    }

    /**
     * A copy with every distinct state replaced by what the function returns (the same state to keep it). Cells are
     * not visited one by one: the palette is mapped once and the cells follow, so this is cheap on big schematics.
     */
    public Schematic mapStates(Function<BlockState, BlockState> mapper) {
        Schematic result = new Schematic(name, author, sizeX, sizeY, sizeZ);
        int[] newIds = new int[palette.size()];
        for (int i = 0; i < newIds.length; i++) {
            newIds[i] = result.idFor(mapper.apply(palette.get(i)));
        }
        for (int i = 0; i < cells.length; i++) {
            result.cells[i] = cells[i] == ABSENT ? ABSENT : newIds[cells[i]];
        }
        blockEntities.forEach((index, tag) -> result.blockEntities.put(index, tag.copy()));
        for (EntityData entity : entities) {
            result.entities.add(entity.moved(entity.x(), entity.y(), entity.z()));
        }
        return result;
    }

    /** Only the layers from {@code fromY} to {@code toY} (inclusive, counted from the bottom), as a box of their own. */
    public Schematic slice(int fromY, int toY) {
        int from = Math.clamp(fromY, 0, sizeY - 1);
        int to = Math.clamp(toY, from, sizeY - 1);
        Schematic result = new Schematic(name, author, sizeX, to - from + 1, sizeZ);
        for (int y = from; y <= to; y++) {
            for (int z = 0; z < sizeZ; z++) {
                for (int x = 0; x < sizeX; x++) {
                    int id = cells[index(x, y, z)];
                    if (id == ABSENT) {
                        continue;
                    }
                    result.set(x, y - from, z, palette.get(id));
                    CompoundTag tag = blockEntities.get(index(x, y, z));
                    if (tag != null) {
                        result.setBlockEntity(x, y - from, z, tag.copy());
                    }
                }
            }
        }
        for (EntityData entity : entities) {
            if (entity.y() >= from && entity.y() < to + 1) {
                result.entities.add(entity.moved(entity.x(), entity.y() - from, entity.z()));
            }
        }
        return result;
    }

    /**
     * A copy turned on its side: quarter turns around the X axis (north goes down) or the Z axis (east goes up).
     * Blocks that can face up and down turn with it; those that cannot (stairs, doors, signs) keep their state.
     * Rotating around Y is {@link #transformed}.
     */
    public Schematic rotatedAround(Direction.Axis axis, int quarterTurns) {
        if (axis == Direction.Axis.Y) {
            throw new IllegalArgumentException("Turn around X or Z; use transformed for Y.");
        }
        Schematic current = this;
        for (int turn = Math.floorMod(quarterTurns, 4); turn > 0; turn--) {
            current = current.turnedOnce(axis);
        }
        return current;
    }

    private Schematic turnedOnce(Direction.Axis axis) {
        boolean aroundX = axis == Direction.Axis.X;
        Schematic result = new Schematic(name, author, aroundX ? sizeX : sizeY, aroundX ? sizeZ : sizeX,
                aroundX ? sizeY : sizeZ);
        List<BlockState> states = palette.stream().map(state -> turnState(state, axis)).toList();
        for (int y = 0; y < sizeY; y++) {
            for (int z = 0; z < sizeZ; z++) {
                for (int x = 0; x < sizeX; x++) {
                    int id = cells[index(x, y, z)];
                    if (id == ABSENT) {
                        continue;
                    }
                    int toX = aroundX ? x : sizeY - 1 - y;
                    int toY = aroundX ? z : x;
                    int toZ = aroundX ? sizeY - 1 - y : z;
                    result.set(toX, toY, toZ, states.get(id));
                    CompoundTag tag = blockEntities.get(index(x, y, z));
                    if (tag != null) {
                        result.setBlockEntity(toX, toY, toZ, tag.copy());
                    }
                }
            }
        }
        for (EntityData entity : entities) {
            result.entities.add(aroundX ? entity.moved(entity.x(), entity.z(), sizeY - entity.y())
                    : entity.moved(sizeY - entity.y(), entity.x(), entity.z()));
        }
        return result;
    }

    /**
     * A copy turned by any rotation, around the middle of its box. Every block of the result is looked up in the
     * original (nearest cell), so there are no holes at odd angles. Blocks with a facing or an axis turn to the
     * nearest direction. Returns {@code null} when the turned box would be too large.
     */
    public @Nullable Schematic rotatedFree(org.joml.Quaternionf rotation) {
        org.joml.Quaternionf inverse = new org.joml.Quaternionf(rotation).invert();
        double cx = sizeX / 2.0;
        double cy = sizeY / 2.0;
        double cz = sizeZ / 2.0;
        double[] lo = {Double.MAX_VALUE, Double.MAX_VALUE, Double.MAX_VALUE};
        double[] hi = {-Double.MAX_VALUE, -Double.MAX_VALUE, -Double.MAX_VALUE};
        org.joml.Vector3f v = new org.joml.Vector3f();
        for (int i = 0; i < 8; i++) {
            v.set((i & 1) == 0 ? -(float) cx : (float) cx, (i & 2) == 0 ? -(float) cy : (float) cy,
                    (i & 4) == 0 ? -(float) cz : (float) cz);
            rotation.transform(v);
            lo[0] = Math.min(lo[0], v.x);
            hi[0] = Math.max(hi[0], v.x);
            lo[1] = Math.min(lo[1], v.y);
            hi[1] = Math.max(hi[1], v.y);
            lo[2] = Math.min(lo[2], v.z);
            hi[2] = Math.max(hi[2], v.z);
        }
        int nx = Math.max(1, (int) Math.ceil(hi[0] - lo[0] - 1.0e-3));
        int ny = Math.max(1, (int) Math.ceil(hi[1] - lo[1] - 1.0e-3));
        int nz = Math.max(1, (int) Math.ceil(hi[2] - lo[2] - 1.0e-3));
        if ((long) nx * ny * nz > MAX_CELLS) {
            return null;
        }
        Schematic result = new Schematic(name, author, nx, ny, nz);
        List<BlockState> states = palette.stream().map(state -> rotateState(state, rotation)).toList();
        for (int y = 0; y < ny; y++) {
            for (int z = 0; z < nz; z++) {
                for (int x = 0; x < nx; x++) {
                    v.set((float) (x + 0.5 - nx / 2.0), (float) (y + 0.5 - ny / 2.0), (float) (z + 0.5 - nz / 2.0));
                    inverse.transform(v);
                    int sx = (int) Math.floor(v.x + cx);
                    int sy = (int) Math.floor(v.y + cy);
                    int sz = (int) Math.floor(v.z + cz);
                    if (!contains(sx, sy, sz)) {
                        continue;
                    }
                    int id = cells[index(sx, sy, sz)];
                    if (id == ABSENT) {
                        continue;
                    }
                    result.set(x, y, z, states.get(id));
                    CompoundTag tag = blockEntities.get(index(sx, sy, sz));
                    if (tag != null) {
                        result.setBlockEntity(x, y, z, tag.copy());
                    }
                }
            }
        }
        for (EntityData entity : entities) {
            v.set((float) (entity.x() - cx), (float) (entity.y() - cy), (float) (entity.z() - cz));
            rotation.transform(v);
            result.entities.add(entity.moved(v.x + nx / 2.0, v.y + ny / 2.0, v.z + nz / 2.0));
        }
        return result;
    }

    /** A state with its facing and axis turned by a rotation; the nearest allowed direction wins. */
    @SuppressWarnings({"unchecked", "rawtypes"})
    static BlockState rotateState(BlockState state, org.joml.Quaternionf rotation) {
        BlockState result = state;
        org.joml.Vector3f v = new org.joml.Vector3f();
        for (Property<?> property : state.getProperties()) {
            if (!(property instanceof EnumProperty<?> enumProperty)) {
                continue;
            }
            Object value = state.getValue(property);
            Object turned = null;
            if (value instanceof Direction direction) {
                v.set(direction.getStepX(), direction.getStepY(), direction.getStepZ());
                rotation.transform(v);
                double best = 0.3;
                for (Object candidate : enumProperty.getPossibleValues()) {
                    if (candidate instanceof Direction option) {
                        double dot = v.x * option.getStepX() + v.y * option.getStepY() + v.z * option.getStepZ();
                        if (dot > best) {
                            best = dot;
                            turned = option;
                        }
                    }
                }
            } else if (value instanceof Direction.Axis blockAxis && property == BlockStateProperties.AXIS) {
                v.set(blockAxis == Direction.Axis.X ? 1 : 0, blockAxis == Direction.Axis.Y ? 1 : 0,
                        blockAxis == Direction.Axis.Z ? 1 : 0);
                rotation.transform(v);
                float ax = Math.abs(v.x);
                float ay = Math.abs(v.y);
                float az = Math.abs(v.z);
                turned = ax >= ay && ax >= az ? Direction.Axis.X : ay >= az ? Direction.Axis.Y : Direction.Axis.Z;
            }
            if (turned != null && turned != value && enumProperty.getPossibleValues().contains(turned)) {
                result = result.setValue((Property) property, (Comparable) turned);
            }
        }
        // Turned upside down: stairs, slabs and the like flip to the other half.
        v.set(0, 1, 0);
        rotation.transform(v);
        if (v.y < -0.5f) {
            BlockState flipped = upsideDown(result);
            if (result.hasProperty(BlockStateProperties.FACING) && flipped.hasProperty(BlockStateProperties.FACING)) {
                flipped = flipped.setValue(BlockStateProperties.FACING, result.getValue(BlockStateProperties.FACING));
            }
            result = flipped;
        }
        return result;
    }

    /** Where a direction points after one quarter turn around X or Z; the same rule moves the blocks. */
    static Direction turnDirection(Direction direction, Direction.Axis axis) {
        if (axis == Direction.Axis.X) {
            return switch (direction) {
                case UP -> Direction.NORTH;
                case NORTH -> Direction.DOWN;
                case DOWN -> Direction.SOUTH;
                case SOUTH -> Direction.UP;
                default -> direction;
            };
        }
        return switch (direction) {
            case EAST -> Direction.UP;
            case UP -> Direction.WEST;
            case WEST -> Direction.DOWN;
            case DOWN -> Direction.EAST;
            default -> direction;
        };
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    static BlockState turnState(BlockState state, Direction.Axis around) {
        BlockState result = state;
        for (Property<?> property : state.getProperties()) {
            if (!(property instanceof EnumProperty<?> enumProperty)) {
                continue;
            }
            Object value = state.getValue(property);
            Object turned = null;
            if (value instanceof Direction direction) {
                turned = turnDirection(direction, around);
            } else if (value instanceof Direction.Axis blockAxis && property == BlockStateProperties.AXIS) {
                // Logs, pillars and chains lie along an axis: turning around X swaps Y and Z, around Z swaps X and Y.
                turned = around == Direction.Axis.X
                        ? (blockAxis == Direction.Axis.Y ? Direction.Axis.Z : blockAxis == Direction.Axis.Z
                        ? Direction.Axis.Y : blockAxis)
                        : (blockAxis == Direction.Axis.X ? Direction.Axis.Y : blockAxis == Direction.Axis.Y
                        ? Direction.Axis.X : blockAxis);
            }
            if (turned != null && turned != value && enumProperty.getPossibleValues().contains(turned)) {
                result = result.setValue((Property) property, (Comparable) turned);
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
                if (!level.getChunkSource().hasChunk(chunkX, chunkZ)) {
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
        captureEntities(level, schematic, min, max);
        return schematic;
    }

    /** Entities that are part of a build: item frames and paintings, armor stands, minecarts and boats. */
    static boolean isBuildEntity(Entity entity) {
        return entity instanceof HangingEntity || entity instanceof ArmorStand || entity instanceof VehicleEntity;
    }

    private static void captureEntities(Level level, Schematic schematic, BlockPos min, BlockPos max) {
        AABB box = new AABB(min.getX(), min.getY(), min.getZ(), max.getX() + 1, max.getY() + 1, max.getZ() + 1);
        for (Entity entity : level.getEntities((Entity) null, box, Schematic::isBuildEntity)) {
            TagValueOutput output = TagValueOutput.createWithContext(ProblemReporter.DISCARDING,
                    level.registryAccess());
            if (!entity.saveAsPassenger(output)) {
                continue;
            }
            CompoundTag tag = output.buildResult();
            double x = entity.getX() - min.getX();
            double y = entity.getY() - min.getY();
            double z = entity.getZ() - min.getZ();
            tag.remove("UUID");
            ListTag pos = new ListTag();
            pos.add(DoubleTag.valueOf(x));
            pos.add(DoubleTag.valueOf(y));
            pos.add(DoubleTag.valueOf(z));
            tag.put("Pos", pos);
            schematic.addEntity(x, y, z, tag);
        }
    }
}
