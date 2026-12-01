package me.m0dii.modules.schematics;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.util.datafix.fixes.References;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;

import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * Reads the Sponge {@code .schem} format (versions 1 to 3, as written by WorldEdit) and writes version 3. Biomes and
 * entities are not kept, and neither is the offset to the copying player: a placement starts at its minimum corner.
 */
public final class SpongeSchematicCodec {
    private SpongeSchematicCodec() {
    }

    public static LitematicCodec.Result read(CompoundTag file, String name, long maxCells) {
        // Version 3 wraps everything in a "Schematic" tag.
        CompoundTag root = file.getCompound("Schematic").orElse(file);
        int version = root.getIntOr("Version", 0);
        if (version < 1 || version > 3) {
            throw new IllegalArgumentException("Not a supported .schem file (version " + version + ").");
        }
        // The sizes are unsigned shorts.
        int sizeX = root.getShortOr("Width", (short) 0) & 0xFFFF;
        int sizeY = root.getShortOr("Height", (short) 0) & 0xFFFF;
        int sizeZ = root.getShortOr("Length", (short) 0) & 0xFFFF;
        Schematic.checkSize(sizeX, sizeY, sizeZ, maxCells);

        CompoundTag blocks = version == 3 ? root.getCompoundOrEmpty("Blocks") : root;
        CompoundTag paletteTag = blocks.getCompoundOrEmpty("Palette");
        byte[] data = blocks.getByteArray(version == 3 ? "Data" : "BlockData")
                .orElseThrow(() -> new IllegalArgumentException("The file has no block data."));
        // Version 1 predates the data version; it was made for 1.13.2.
        int dataVersion = root.getIntOr("DataVersion", 1631);

        Map<Integer, BlockState> palette = new LinkedHashMap<>();
        Set<String> unknown = new TreeSet<>();
        for (String key : paletteTag.keySet()) {
            BlockState state = LitematicCodec.blockState(stateTag(key), dataVersion, unknown);
            palette.put(paletteTag.getIntOr(key, -1), state);
        }

        Schematic schematic = new Schematic(name, "", sizeX, sizeY, sizeZ);
        int at = 0;
        for (int y = 0; y < sizeY; y++) {
            for (int z = 0; z < sizeZ; z++) {
                for (int x = 0; x < sizeX; x++) {
                    int id = 0;
                    int shift = 0;
                    byte next;
                    do {
                        if (at >= data.length || shift > 28) {
                            throw new IllegalArgumentException("The block data is incomplete or damaged.");
                        }
                        next = data[at++];
                        id |= (next & 0x7F) << shift;
                        shift += 7;
                    } while (next < 0);
                    BlockState state = palette.get(id);
                    if (state == null) {
                        throw new IllegalArgumentException("A block refers to a missing palette entry.");
                    }
                    if (!state.is(Blocks.STRUCTURE_VOID)) {
                        schematic.set(x, y, z, state);
                    }
                }
            }
        }

        ListTag entities = blocks.getListOrEmpty(version == 1 ? "TileEntities" : "BlockEntities");
        for (int i = 0; i < entities.size(); i++) {
            CompoundTag entry = entities.getCompoundOrEmpty(i);
            int[] pos = entry.getIntArray("Pos").orElse(new int[0]);
            String id = entry.getStringOr("Id", "");
            if (pos.length != 3 || id.isEmpty()) {
                continue;
            }
            CompoundTag tag = version == 3 ? entry.getCompoundOrEmpty("Data").copy() : entry.copy();
            tag.remove("Pos");
            tag.remove("Id");
            tag.putString("id", id);
            schematic.setBlockEntity(pos[0], pos[1], pos[2],
                    LitematicCodec.upgrade(References.BLOCK_ENTITY, tag, dataVersion));
        }
        return new LitematicCodec.Result(schematic, unknown);
    }

    public static CompoundTag write(Schematic schematic) {
        if (schematic.sizeX() > 0xFFFF || schematic.sizeY() > 0xFFFF || schematic.sizeZ() > 0xFFFF) {
            throw new IllegalArgumentException("Too large for the .schem format.");
        }
        Map<BlockState, Integer> palette = new LinkedHashMap<>();
        ByteArrayOutputStream data = new ByteArrayOutputStream();
        List<CompoundTag> entities = new ArrayList<>();
        for (int y = 0; y < schematic.sizeY(); y++) {
            for (int z = 0; z < schematic.sizeZ(); z++) {
                for (int x = 0; x < schematic.sizeX(); x++) {
                    BlockState state = schematic.get(x, y, z);
                    if (state == null) {
                        state = Blocks.STRUCTURE_VOID.defaultBlockState();
                    }
                    int id = palette.computeIfAbsent(state, ignored -> palette.size());
                    while ((id & ~0x7F) != 0) {
                        data.write(id & 0x7F | 0x80);
                        id >>>= 7;
                    }
                    data.write(id);
                    CompoundTag entity = schematic.blockEntity(x, y, z);
                    if (entity != null && !entity.getStringOr("id", "").isEmpty()) {
                        CompoundTag copy = entity.copy();
                        copy.remove("id");
                        CompoundTag entry = new CompoundTag();
                        entry.putIntArray("Pos", new int[]{x, y, z});
                        entry.putString("Id", entity.getStringOr("id", ""));
                        entry.put("Data", copy);
                        entities.add(entry);
                    }
                }
            }
        }
        CompoundTag paletteTag = new CompoundTag();
        palette.forEach((state, id) -> paletteTag.putInt(stateName(state), id));
        ListTag entityList = new ListTag();
        entityList.addAll(entities);

        CompoundTag blocks = new CompoundTag();
        blocks.put("Palette", paletteTag);
        blocks.putByteArray("Data", data.toByteArray());
        blocks.put("BlockEntities", entityList);
        CompoundTag root = new CompoundTag();
        root.putInt("Version", 3);
        root.putInt("DataVersion", LitematicCodec.currentDataVersion());
        root.putShort("Width", (short) schematic.sizeX());
        root.putShort("Height", (short) schematic.sizeY());
        root.putShort("Length", (short) schematic.sizeZ());
        root.put("Blocks", blocks);
        CompoundTag file = new CompoundTag();
        file.put("Schematic", root);
        return file;
    }

    /** {@code minecraft:oak_stairs[facing=east,half=top]} as a block state tag with the old key names. */
    static CompoundTag stateTag(String text) {
        int bracket = text.indexOf('[');
        CompoundTag tag = new CompoundTag();
        tag.putString("Name", bracket < 0 ? text : text.substring(0, bracket));
        if (bracket >= 0 && text.endsWith("]")) {
            CompoundTag properties = new CompoundTag();
            for (String pair : text.substring(bracket + 1, text.length() - 1).split(",")) {
                int equals = pair.indexOf('=');
                if (equals > 0) {
                    properties.putString(pair.substring(0, equals).trim(), pair.substring(equals + 1).trim());
                }
            }
            tag.put("Properties", properties);
        }
        return tag;
    }

    private static String stateName(BlockState state) {
        String id = net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString();
        if (state.getProperties().isEmpty()) {
            return id;
        }
        List<String> pairs = new ArrayList<>();
        for (Property<?> property : state.getProperties()) {
            pairs.add(property.getName() + "=" + valueName(state, property));
        }
        return id + "[" + String.join(",", pairs) + "]";
    }

    private static <T extends Comparable<T>> String valueName(BlockState state, Property<T> property) {
        return property.getName(state.getValue(property));
    }
}
