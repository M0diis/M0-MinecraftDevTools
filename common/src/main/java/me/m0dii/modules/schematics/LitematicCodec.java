package me.m0dii.modules.schematics;

import com.mojang.datafixers.DSL;
import com.mojang.serialization.Dynamic;
import net.minecraft.SharedConstants;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.DoubleTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.Identifier;
import net.minecraft.util.datafix.DataFixers;
import net.minecraft.util.datafix.fixes.References;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * Reads and writes the {@code .litematic} format. Several regions are merged into one box. Entities (item frames,
 * armor stands, minecarts, boats) are kept for counting materials; scheduled ticks are not.
 */
public final class LitematicCodec {
    private static final int FORMAT_VERSION = 7;
    private static final int MAX_ENTITIES = 100_000;
    /** Limit for the uncompressed NBT of one schematic. */
    private static final long MAX_NBT_BYTES = 256L * 1024 * 1024;

    /** A decoded schematic and the ids of blocks this game does not know, which became air. */
    public record Result(Schematic schematic, Set<String> unknownBlocks) {
    }

    private record Region(CompoundTag tag, int x, int y, int z, int sizeX, int sizeY, int sizeZ) {
    }

    private LitematicCodec() {
    }

    public static byte[] toBytes(Schematic schematic) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        NbtIo.writeCompressed(write(schematic), out);
        return out.toByteArray();
    }

    public static Result fromBytes(byte[] data, long maxCells) throws IOException {
        return read(NbtIo.readCompressed(new ByteArrayInputStream(data), NbtAccounter.create(MAX_NBT_BYTES)), maxCells);
    }

    static NbtAccounter accounter() {
        return NbtAccounter.create(MAX_NBT_BYTES);
    }

    public static CompoundTag write(Schematic schematic) {
        Map<BlockState, Integer> palette = new LinkedHashMap<>();
        // Entry 0 has to be air; it also fills the cells that are not part of the schematic.
        BlockState air = Blocks.AIR.defaultBlockState();
        palette.put(air, 0);
        int[] ids = new int[schematic.volume()];
        ListTag blockEntities = new ListTag();
        int index = 0;
        for (int y = 0; y < schematic.sizeY(); y++) {
            for (int z = 0; z < schematic.sizeZ(); z++) {
                for (int x = 0; x < schematic.sizeX(); x++) {
                    BlockState state = schematic.get(x, y, z);
                    ids[index++] = state == null ? 0 : palette.computeIfAbsent(state, ignored -> palette.size());
                    CompoundTag entity = schematic.blockEntity(x, y, z);
                    if (entity != null) {
                        CompoundTag copy = entity.copy();
                        copy.putInt("x", x);
                        copy.putInt("y", y);
                        copy.putInt("z", z);
                        blockEntities.add(copy);
                    }
                }
            }
        }
        int bits = PackedBits.bitsFor(palette.size());
        long[] packed = new long[PackedBits.length(ids.length, bits)];
        for (int i = 0; i < ids.length; i++) {
            PackedBits.put(packed, i, bits, ids[i]);
        }
        ListTag paletteTag = new ListTag();
        palette.keySet().forEach(state -> paletteTag.add(NbtUtils.writeBlockState(state)));

        CompoundTag region = new CompoundTag();
        region.put("Position", vector(0, 0, 0));
        region.put("Size", vector(schematic.sizeX(), schematic.sizeY(), schematic.sizeZ()));
        region.put("BlockStatePalette", paletteTag);
        region.putLongArray("BlockStates", packed);
        region.put("TileEntities", blockEntities);
        ListTag entityTags = new ListTag();
        for (Schematic.EntityData entity : schematic.entities()) {
            entityTags.add(entity.tag().copy());
        }
        region.put("Entities", entityTags);
        region.put("PendingBlockTicks", new ListTag());
        region.put("PendingFluidTicks", new ListTag());

        long now = System.currentTimeMillis();
        CompoundTag metadata = new CompoundTag();
        metadata.putString("Name", schematic.name());
        metadata.putString("Author", schematic.author());
        metadata.putString("Description", "");
        metadata.putInt("RegionCount", 1);
        metadata.putLong("TimeCreated", now);
        metadata.putLong("TimeModified", now);
        metadata.putInt("TotalBlocks", Math.toIntExact(schematic.countNonAir()));
        metadata.putInt("TotalVolume", schematic.volume());
        metadata.put("EnclosingSize", vector(schematic.sizeX(), schematic.sizeY(), schematic.sizeZ()));

        CompoundTag regions = new CompoundTag();
        regions.put(schematic.name(), region);
        CompoundTag root = new CompoundTag();
        root.putInt("MinecraftDataVersion", currentDataVersion());
        root.putInt("Version", FORMAT_VERSION);
        root.put("Metadata", metadata);
        root.put("Regions", regions);
        return root;
    }

    public static Result read(CompoundTag root, long maxCells) {
        CompoundTag regionsTag = root.getCompoundOrEmpty("Regions");
        List<Region> regions = new ArrayList<>();
        long minX = Long.MAX_VALUE, minY = Long.MAX_VALUE, minZ = Long.MAX_VALUE;
        long maxX = Long.MIN_VALUE, maxY = Long.MIN_VALUE, maxZ = Long.MIN_VALUE;
        for (String key : regionsTag.keySet()) {
            CompoundTag tag = regionsTag.getCompoundOrEmpty(key);
            CompoundTag position = tag.getCompoundOrEmpty("Position");
            CompoundTag size = tag.getCompoundOrEmpty("Size");
            int sizeX = size.getIntOr("x", 0);
            int sizeY = size.getIntOr("y", 0);
            int sizeZ = size.getIntOr("z", 0);
            Schematic.checkSize(Math.abs((long) sizeX), Math.abs((long) sizeY), Math.abs((long) sizeZ), maxCells);
            // A negative size means the region extends from its position towards smaller coordinates.
            Region region = new Region(tag,
                    position.getIntOr("x", 0) + Math.min(0, sizeX + 1),
                    position.getIntOr("y", 0) + Math.min(0, sizeY + 1),
                    position.getIntOr("z", 0) + Math.min(0, sizeZ + 1),
                    Math.abs(sizeX), Math.abs(sizeY), Math.abs(sizeZ));
            regions.add(region);
            minX = Math.min(minX, region.x());
            minY = Math.min(minY, region.y());
            minZ = Math.min(minZ, region.z());
            maxX = Math.max(maxX, (long) region.x() + region.sizeX());
            maxY = Math.max(maxY, (long) region.y() + region.sizeY());
            maxZ = Math.max(maxZ, (long) region.z() + region.sizeZ());
        }
        if (regions.isEmpty()) {
            throw new IllegalArgumentException("Not a litematic file: it has no regions.");
        }
        Schematic.checkSize(maxX - minX, maxY - minY, maxZ - minZ, maxCells);

        CompoundTag metadata = root.getCompoundOrEmpty("Metadata");
        Schematic schematic = new Schematic(metadata.getStringOr("Name", "schematic"), metadata.getStringOr("Author", ""),
                (int) (maxX - minX), (int) (maxY - minY), (int) (maxZ - minZ));
        int dataVersion = root.getIntOr("MinecraftDataVersion", currentDataVersion());
        Set<String> unknown = new TreeSet<>();
        for (Region region : regions) {
            readRegion(schematic, region, (int) (region.x() - minX), (int) (region.y() - minY),
                    (int) (region.z() - minZ), dataVersion, unknown);
        }
        return new Result(schematic, unknown);
    }

    private static void readRegion(Schematic schematic, Region region, int offsetX, int offsetY, int offsetZ,
                                   int dataVersion, Set<String> unknown) {
        ListTag paletteTag = region.tag().getListOrEmpty("BlockStatePalette");
        if (paletteTag.isEmpty()) {
            throw new IllegalArgumentException("A region has no block palette.");
        }
        List<BlockState> palette = new ArrayList<>(paletteTag.size());
        for (int i = 0; i < paletteTag.size(); i++) {
            palette.add(blockState(paletteTag.getCompoundOrEmpty(i), dataVersion, unknown));
        }
        int bits = PackedBits.bitsFor(palette.size());
        long cells = (long) region.sizeX() * region.sizeY() * region.sizeZ();
        long[] data = region.tag().getLongArray("BlockStates").orElse(new long[0]);
        if (data.length < PackedBits.length(cells, bits)) {
            throw new IllegalArgumentException("The block data of a region is incomplete.");
        }
        long index = 0;
        for (int y = 0; y < region.sizeY(); y++) {
            for (int z = 0; z < region.sizeZ(); z++) {
                for (int x = 0; x < region.sizeX(); x++) {
                    int id = PackedBits.get(data, index++, bits);
                    if (id >= palette.size()) {
                        throw new IllegalArgumentException("A block refers to a missing palette entry.");
                    }
                    BlockState state = palette.get(id);
                    // Where regions overlap, air does not erase blocks of another region.
                    if (!state.isAir() || schematic.get(offsetX + x, offsetY + y, offsetZ + z) == null) {
                        schematic.set(offsetX + x, offsetY + y, offsetZ + z, state);
                    }
                }
            }
        }
        ListTag entities = region.tag().getListOrEmpty("TileEntities");
        for (int i = 0; i < entities.size(); i++) {
            CompoundTag tag = upgrade(References.BLOCK_ENTITY, entities.getCompoundOrEmpty(i), dataVersion).copy();
            int x = tag.getIntOr("x", -1);
            int y = tag.getIntOr("y", -1);
            int z = tag.getIntOr("z", -1);
            if (x >= 0 && y >= 0 && z >= 0 && x < region.sizeX() && y < region.sizeY() && z < region.sizeZ()) {
                tag.remove("x");
                tag.remove("y");
                tag.remove("z");
                schematic.setBlockEntity(offsetX + x, offsetY + y, offsetZ + z, tag);
            }
        }
        ListTag entityTags = region.tag().getListOrEmpty("Entities");
        for (int i = 0; i < Math.min(entityTags.size(), MAX_ENTITIES); i++) {
            CompoundTag tag = upgrade(References.ENTITY, entityTags.getCompoundOrEmpty(i), dataVersion).copy();
            ListTag pos = tag.getListOrEmpty("Pos");
            if (pos.size() < 3) {
                continue;
            }
            double x = pos.getDoubleOr(0, 0) + offsetX;
            double y = pos.getDoubleOr(1, 0) + offsetY;
            double z = pos.getDoubleOr(2, 0) + offsetZ;
            ListTag moved = new ListTag();
            moved.add(DoubleTag.valueOf(x));
            moved.add(DoubleTag.valueOf(y));
            moved.add(DoubleTag.valueOf(z));
            tag.put("Pos", moved);
            schematic.addEntity(x, y, z, tag);
        }
    }

    /** The state of a block state tag from any game version; unknown blocks become air and are reported. */
    static BlockState blockState(CompoundTag tag, int dataVersion, Set<String> unknown) {
        CompoundTag entry = currentKeys(upgrade(References.BLOCK_STATE, tag, dataVersion));
        String name = entry.getStringOr(NAME_KEYS ? "Name" : "id", "");
        Identifier id = Identifier.tryParse(name);
        if (id == null || !BuiltInRegistries.BLOCK.containsKey(id)) {
            unknown.add(name);
            return Blocks.AIR.defaultBlockState();
        }
        return NbtUtils.readBlockState(BuiltInRegistries.BLOCK, entry);
    }

    /**
     * Whether this game version names the keys of a block state tag {@code Name} and {@code Properties} (before 26)
     * rather than {@code id} and {@code properties}.
     */
    private static final boolean NAME_KEYS = NbtUtils.writeBlockState(Blocks.AIR.defaultBlockState()).contains("Name");

    /** The block state tag with the keys of this game version, whichever version it was saved by. */
    private static CompoundTag currentKeys(CompoundTag entry) {
        String idKey = NAME_KEYS ? "Name" : "id";
        String otherId = NAME_KEYS ? "id" : "Name";
        if (entry.contains(idKey) || !entry.contains(otherId)) {
            return entry;
        }
        CompoundTag renamed = new CompoundTag();
        renamed.putString(idKey, entry.getStringOr(otherId, ""));
        entry.getCompound(NAME_KEYS ? "properties" : "Properties")
                .ifPresent(properties -> renamed.put(NAME_KEYS ? "Properties" : "properties", properties));
        return renamed;
    }

    /** Brings data saved by an older game version up to date (renamed blocks and block entity data). */
    static CompoundTag upgrade(DSL.TypeReference type, CompoundTag tag, int from) {
        int to = currentDataVersion();
        if (from >= to || (type == References.BLOCK_ENTITY && tag.getString("id").isEmpty())) {
            return tag;
        }
        Tag updated = DataFixers.getDataFixer()
                .update(type, new Dynamic<>(NbtOps.INSTANCE, (Tag) tag), from, to)
                .getValue();
        return updated instanceof CompoundTag compound ? compound : tag;
    }

    static int currentDataVersion() {
        return SharedConstants.getCurrentVersion().dataVersion().version();
    }

    private static CompoundTag vector(int x, int y, int z) {
        CompoundTag tag = new CompoundTag();
        tag.putInt("x", x);
        tag.putInt("y", y);
        tag.putInt("z", z);
        return tag;
    }
}
