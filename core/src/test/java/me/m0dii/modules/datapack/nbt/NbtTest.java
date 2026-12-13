package me.m0dii.modules.datapack.nbt;

import me.m0dii.modules.datapack.Structure;
import org.junit.jupiter.api.Test;

import java.io.IOException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class NbtTest {
    private static Tag sample() {
        Tag root = Tag.compound();
        root.map().put("DataVersion", Tag.ofInt(4000));
        root.map().put("name", Tag.ofString("with \"quotes\""));
        root.map().put("flag", Tag.ofByte(1));
        root.map().put("pi", Tag.ofDouble(3.5));
        root.map().put("ids", Tag.ofInts(new int[]{1, 2, 3}));
        Tag list = Tag.list(Tag.Type.INT);
        list.items().add(Tag.ofInt(7));
        list.items().add(Tag.ofInt(8));
        root.map().put("list", list);
        Tag child = Tag.compound();
        child.map().put("long", Tag.ofLong(9L));
        root.map().put("odd key", child);
        return root;
    }

    @Test
    void roundTripsCompressedAndPlain() throws IOException {
        for (boolean gzip : new boolean[]{true, false}) {
            byte[] bytes = NbtIo.write(new NbtIo.File("", sample(), gzip));
            NbtIo.File back = NbtIo.read(bytes);
            assertEquals(gzip, back.gzip());
            assertEquals(Snbt.format(sample(), false), Snbt.format(back.root(), false));
        }
    }

    @Test
    void formatsSnbt() {
        assertEquals("{DataVersion:4000,name:\"with \\\"quotes\\\"\",flag:1b,pi:3.5d,ids:[I;1,2,3],list:[7,8],\"odd key\":{long:9L}}",
                Snbt.format(sample(), false));
    }

    @Test
    void deepCopyIsIndependent() {
        Tag original = sample();
        Tag copy = original.deepCopy();
        copy.map().get("list").items().add(Tag.ofInt(9));
        assertEquals(2, original.map().get("list").size());
        assertEquals(3, copy.map().get("list").size());
    }

    @Test
    void rejectsGarbage() {
        assertThrows(IOException.class, () -> NbtIo.read(new byte[]{99, 0, 0}));
        assertThrows(IOException.class, () -> NbtIo.read(new byte[]{10, 0, 0, 1}));
    }

    @Test
    void readsAStructureWithJigsaws() {
        Tag root = Tag.compound();
        Tag size = Tag.list(Tag.Type.INT);
        size.items().add(Tag.ofInt(2));
        size.items().add(Tag.ofInt(1));
        size.items().add(Tag.ofInt(1));
        root.map().put("size", size);
        Tag palette = Tag.list(Tag.Type.COMPOUND);
        Tag stone = Tag.compound();
        stone.map().put("Name", Tag.ofString("minecraft:stone"));
        palette.items().add(stone);
        Tag jigsawState = Tag.compound();
        jigsawState.map().put("Name", Tag.ofString("minecraft:jigsaw"));
        Tag props = Tag.compound();
        props.map().put("orientation", Tag.ofString("north_up"));
        jigsawState.map().put("Properties", props);
        palette.items().add(jigsawState);
        root.map().put("palette", palette);
        Tag blocks = Tag.list(Tag.Type.COMPOUND);
        blocks.items().add(block(0, 0, 0, 0, null));
        Tag nbt = Tag.compound();
        nbt.map().put("id", Tag.ofString("minecraft:jigsaw"));
        nbt.map().put("pool", Tag.ofString("my:pool"));
        nbt.map().put("name", Tag.ofString("my:door"));
        blocks.items().add(block(1, 0, 0, 1, nbt));
        root.map().put("blocks", blocks);
        Structure structure = Structure.of(root);
        assertEquals(2, structure.blocks().size());
        assertEquals(1, structure.jigsaws().size());
        assertEquals("my:pool", structure.jigsaws().getFirst().pool());
        assertTrue(structure.palette().get(1).contains("orientation=north_up"));
    }

    private static Tag block(int x, int y, int z, int state, Tag nbt) {
        Tag block = Tag.compound();
        Tag pos = Tag.list(Tag.Type.INT);
        pos.items().add(Tag.ofInt(x));
        pos.items().add(Tag.ofInt(y));
        pos.items().add(Tag.ofInt(z));
        block.map().put("pos", pos);
        block.map().put("state", Tag.ofInt(state));
        if (nbt != null) {
            block.map().put("nbt", nbt);
        }
        return block;
    }
}
