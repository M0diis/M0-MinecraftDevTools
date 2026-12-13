package me.m0dii.modules.datapack;

import me.m0dii.modules.datapack.nbt.Tag;

import java.util.ArrayList;
import java.util.List;

/** A structure file (the {@code .nbt} a structure block saves): its size, palette and blocks, and its jigsaw blocks. */
public record Structure(int[] size, List<String> palette, List<Block> blocks, List<Jigsaw> jigsaws, int entities) {

    public record Block(int x, int y, int z, int state) {
    }

    /** A jigsaw block: a connection point that pulls in another piece from {@code pool}. */
    public record Jigsaw(int x, int y, int z, String name, String target, String pool, String joint, String finalState,
                         String orientation) {
    }

    /** @throws IllegalArgumentException when the tag does not look like a structure */
    public static Structure of(Tag root) {
        Tag size = root.get("size");
        Tag palette = root.get("palette");
        Tag blocks = root.get("blocks");
        if (size == null || size.type != Tag.Type.LIST || size.size() != 3 || blocks == null || blocks.type != Tag.Type.LIST) {
            throw new IllegalArgumentException("Not a structure: needs size and blocks.");
        }
        if (palette == null || palette.type != Tag.Type.LIST) {
            // Structures with several palettes (shipwrecks) keep them under "palettes"; show the first.
            Tag palettes = root.get("palettes");
            if (palettes != null && palettes.type == Tag.Type.LIST && !palettes.items().isEmpty()) {
                palette = palettes.items().getFirst();
            } else {
                throw new IllegalArgumentException("Not a structure: no palette.");
            }
        }
        List<String> names = new ArrayList<>();
        for (Tag entry : palette.items()) {
            // Older files say Name and Properties; the current game writes id and properties.
            String name = entry.string("Name", entry.string("id", "?"));
            Tag props = entry.get("Properties") != null ? entry.get("Properties") : entry.get("properties");
            if (props != null && props.type == Tag.Type.COMPOUND && !props.map().isEmpty()) {
                StringBuilder text = new StringBuilder(name).append('[');
                props.map().forEach((k, v) -> text.append(text.charAt(text.length() - 1) == '[' ? "" : ",")
                        .append(k).append('=').append(v.value));
                name = text.append(']').toString();
            }
            names.add(name);
        }
        List<Block> list = new ArrayList<>();
        List<Jigsaw> jigsaws = new ArrayList<>();
        for (Tag block : blocks.items()) {
            Tag pos = block.get("pos");
            if (pos == null || pos.type != Tag.Type.LIST || pos.size() != 3) {
                continue;
            }
            int x = (int) pos.items().get(0).number(0);
            int y = (int) pos.items().get(1).number(0);
            int z = (int) pos.items().get(2).number(0);
            int state = (int) block.get("state").number(0);
            list.add(new Block(x, y, z, state));
            Tag nbt = block.get("nbt");
            if (nbt != null && "minecraft:jigsaw".equals(nbt.string("id", ""))) {
                String orientation = state >= 0 && state < names.size() ? names.get(state) : "";
                jigsaws.add(new Jigsaw(x, y, z, nbt.string("name", "minecraft:empty"), nbt.string("target", "minecraft:empty"),
                        nbt.string("pool", "minecraft:empty"), nbt.string("joint", "rollable"),
                        nbt.string("final_state", "minecraft:air"), orientation));
            }
        }
        Tag entities = root.get("entities");
        return new Structure(new int[]{(int) size.items().get(0).number(0), (int) size.items().get(1).number(0),
                (int) size.items().get(2).number(0)}, List.copyOf(names), List.copyOf(list), List.copyOf(jigsaws),
                entities == null ? 0 : entities.size());
    }
}
