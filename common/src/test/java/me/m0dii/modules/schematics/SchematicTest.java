package me.m0dii.modules.schematics;

import net.minecraft.world.level.block.state.properties.Half;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertFalse;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.FenceBlock;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class SchematicTest {
    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    void aPlacementPutInFrontStartsAheadOfThePlayer() {
        BlockPos player = new BlockPos(10, 64, 10);
        // Three empty blocks lie between the player and the box whichever way they look.
        assertEquals(new BlockPos(8, 64, 13), SchematicSession.frontOrigin(player, Direction.SOUTH, 5, 7));
        assertEquals(new BlockPos(8, 64, 1), SchematicSession.frontOrigin(player, Direction.NORTH, 5, 7));
        assertEquals(new BlockPos(13, 64, 7), SchematicSession.frontOrigin(player, Direction.EAST, 5, 7));
        assertEquals(new BlockPos(3, 64, 7), SchematicSession.frontOrigin(player, Direction.WEST, 5, 7));
    }

    @Test
    void turningAPlacementKeepsItsCentreAndTurnsBackExactly() {
        BlockPos origin = new BlockPos(0, 0, 0);
        BlockPos turned = SchematicSession.centredOrigin(origin, 8, 3, 3, 8);
        assertEquals(new BlockPos(2, 0, -2), turned);
        assertEquals(origin, SchematicSession.centredOrigin(turned, 3, 8, 8, 3));
    }

    @Test
    void nudgesFollowTheViewDirection() {
        assertEquals(Direction.EAST, SchematicSession.Nudge.FORWARD.from(Direction.EAST));
        assertEquals(Direction.WEST, SchematicSession.Nudge.BACK.from(Direction.EAST));
        assertEquals(Direction.NORTH, SchematicSession.Nudge.LEFT.from(Direction.EAST));
        assertEquals(Direction.SOUTH, SchematicSession.Nudge.RIGHT.from(Direction.EAST));
        assertEquals(Direction.UP, SchematicSession.Nudge.UP.from(Direction.EAST));
    }

    @Test
    void packedEntriesCrossingLongsSurvive() {
        int bits = 5;
        long[] data = new long[PackedBits.length(100, bits)];
        for (int i = 0; i < 100; i++) {
            PackedBits.put(data, i, bits, i % 32);
        }
        for (int i = 0; i < 100; i++) {
            assertEquals(i % 32, PackedBits.get(data, i, bits));
        }
        assertEquals(2, PackedBits.bitsFor(1));
        assertEquals(2, PackedBits.bitsFor(4));
        assertEquals(3, PackedBits.bitsFor(5));
    }

    @Test
    void aLitematicKeepsBlocksAndBlockEntities() throws IOException {
        Schematic schematic = new Schematic("house", "me", 3, 2, 4);
        BlockState stairs = Blocks.OAK_STAIRS.defaultBlockState().setValue(StairBlock.FACING, Direction.EAST);
        schematic.set(0, 0, 0, Blocks.STONE.defaultBlockState());
        schematic.set(2, 1, 3, stairs);
        schematic.set(1, 0, 0, Blocks.CHEST.defaultBlockState());
        CompoundTag chest = new CompoundTag();
        chest.putString("id", "minecraft:chest");
        schematic.setBlockEntity(1, 0, 0, chest);

        Schematic read = LitematicCodec.fromBytes(LitematicCodec.toBytes(schematic), 1000).schematic();

        assertEquals("house", read.name());
        assertEquals(Blocks.STONE.defaultBlockState(), read.get(0, 0, 0));
        assertEquals(stairs, read.get(2, 1, 3));
        assertEquals(chest, read.blockEntity(1, 0, 0));
        assertEquals(3, read.countNonAir());
    }

    @Test
    void negativeRegionSizesExtendTowardsSmallerCoordinates() {
        Schematic schematic = new Schematic("a", "", 2, 1, 1);
        schematic.set(0, 0, 0, Blocks.STONE.defaultBlockState());
        schematic.set(1, 0, 0, Blocks.DIRT.defaultBlockState());
        CompoundTag root = LitematicCodec.write(schematic);
        CompoundTag region = root.getCompoundOrEmpty("Regions").getCompoundOrEmpty("a");
        region.getCompoundOrEmpty("Position").putInt("x", 1);
        region.getCompoundOrEmpty("Size").putInt("x", -2);

        Schematic read = LitematicCodec.read(root, 1000).schematic();

        assertEquals(Blocks.STONE.defaultBlockState(), read.get(0, 0, 0));
        assertEquals(Blocks.DIRT.defaultBlockState(), read.get(1, 0, 0));
    }

    @Test
    void filesFromOlderGameVersionsAreUnderstood() {
        Schematic schematic = new Schematic("a", "", 1, 1, 1);
        schematic.set(0, 0, 0, Blocks.STONE.defaultBlockState());
        // 3955 is Minecraft 1.21.1, which used the old key names and still called short grass "grass".
        for (int version : new int[]{3465, 3955, SharedConstants.getCurrentVersion().dataVersion().version()}) {
            CompoundTag root = LitematicCodec.write(schematic);
            root.putInt("MinecraftDataVersion", version);
            ListTag palette = root.getCompoundOrEmpty("Regions").getCompoundOrEmpty("a")
                    .getListOrEmpty("BlockStatePalette");
            CompoundTag properties = new CompoundTag();
            properties.putString("facing", "east");
            CompoundTag old = new CompoundTag();
            old.putString("Name", version == 3465 ? "minecraft:grass" : "minecraft:oak_stairs");
            if (version != 3465) {
                old.put("Properties", properties);
            }
            palette.set(1, old);

            LitematicCodec.Result result = LitematicCodec.read(root, 10);

            assertEquals(Set.of(), result.unknownBlocks());
            BlockState read = result.schematic().get(0, 0, 0);
            if (version == 3465) {
                assertEquals(Blocks.SHORT_GRASS.defaultBlockState(), read);
            } else {
                assertEquals(Direction.EAST, read.getValue(StairBlock.FACING));
            }
        }
    }

    @Test
    void aSchemKeepsBlocksAndBlockEntities() {
        Schematic schematic = new Schematic("house", "", 20, 2, 10);
        BlockState stairs = Blocks.OAK_STAIRS.defaultBlockState().setValue(StairBlock.FACING, Direction.WEST);
        schematic.set(0, 0, 0, Blocks.STONE.defaultBlockState());
        schematic.set(19, 1, 9, stairs);
        schematic.set(1, 0, 0, Blocks.CHEST.defaultBlockState());
        CompoundTag chest = new CompoundTag();
        chest.putString("id", "minecraft:chest");
        chest.putString("CustomName", "loot");
        schematic.setBlockEntity(1, 0, 0, chest);

        Schematic read = SpongeSchematicCodec.read(SpongeSchematicCodec.write(schematic), "house", 1000).schematic();

        assertEquals(Blocks.STONE.defaultBlockState(), read.get(0, 0, 0));
        assertEquals(stairs, read.get(19, 1, 9));
        assertEquals(chest, read.blockEntity(1, 0, 0));
        // Cells that were not part of the schematic stay that way.
        assertNull(read.get(5, 0, 0));
    }

    @Test
    void aVersionTwoSchemWithLargePaletteIdsIsRead() {
        CompoundTag palette = new CompoundTag();
        palette.putInt("minecraft:air", 0);
        palette.putInt("minecraft:oak_stairs[facing=east,half=top]", 200);
        palette.putInt("somemod:gadget", 1);
        CompoundTag root = new CompoundTag();
        root.putInt("Version", 2);
        root.putInt("DataVersion", 3955);
        root.putShort("Width", (short) 3);
        root.putShort("Height", (short) 1);
        root.putShort("Length", (short) 1);
        root.put("Palette", palette);
        // 200 takes two bytes as a variable length number.
        root.putByteArray("BlockData", new byte[]{(byte) 0xC8, 0x01, 0x00, 0x01});

        LitematicCodec.Result result = SpongeSchematicCodec.read(root, "a", 10);

        assertEquals(Direction.EAST, result.schematic().get(0, 0, 0).getValue(StairBlock.FACING));
        assertEquals(Set.of("somemod:gadget"), result.unknownBlocks());
        root.putByteArray("BlockData", new byte[]{0x00});
        assertThrows(IllegalArgumentException.class, () -> SpongeSchematicCodec.read(root, "a", 10));
    }

    @Test
    void placementComparesOnlyWhatThePlayerChooses() {
        BlockState fence = Blocks.OAK_FENCE.defaultBlockState();
        assertTrue(PlacementSolver.matches(fence, fence.setValue(FenceBlock.NORTH, true)));
        BlockState stairs = Blocks.OAK_STAIRS.defaultBlockState();
        assertFalse(PlacementSolver.matches(stairs, stairs.setValue(StairBlock.FACING, Direction.EAST)));
        BlockState slab = Blocks.OAK_SLAB.defaultBlockState();
        BlockState both = slab.setValue(SlabBlock.TYPE, SlabType.DOUBLE);
        assertTrue(PlacementSolver.matches(slab, both));
        assertTrue(PlacementSolver.needsSecondSlab(both, slab));
        assertFalse(PlacementSolver.needsSecondSlab(both, both));
    }

    @Test
    void flippingUpsideDownSwapsLayersAndHalves() {
        Schematic schematic = new Schematic("a", "", 1, 2, 1);
        schematic.set(0, 0, 0, Blocks.OAK_SLAB.defaultBlockState());
        schematic.set(0, 1, 0, Blocks.OAK_STAIRS.defaultBlockState());

        Schematic flipped = schematic.flippedVertically();

        assertEquals(SlabType.TOP, flipped.get(0, 1, 0).getValue(SlabBlock.TYPE));
        assertEquals(Half.TOP, flipped.get(0, 0, 0).getValue(StairBlock.HALF));
        assertEquals(schematic.get(0, 0, 0), flipped.flippedVertically().get(0, 0, 0));
    }

    @Test
    void oversizedAndTruncatedFilesAreRejected() {
        Schematic schematic = new Schematic("a", "", 10, 10, 10);
        schematic.set(0, 0, 0, Blocks.STONE.defaultBlockState());
        CompoundTag root = LitematicCodec.write(schematic);
        assertThrows(IllegalArgumentException.class, () -> LitematicCodec.read(root, 999));
        root.getCompoundOrEmpty("Regions").getCompoundOrEmpty("a").putLongArray("BlockStates", new long[1]);
        assertThrows(IllegalArgumentException.class, () -> LitematicCodec.read(root, 1000));
    }

    @Test
    void rotationMovesBlocksAndTurnsThem() {
        Schematic schematic = new Schematic("a", "", 3, 1, 2);
        schematic.set(2, 0, 0, Blocks.OAK_STAIRS.defaultBlockState().setValue(StairBlock.FACING, Direction.EAST));

        Schematic turned = schematic.transformed(Mirror.NONE, Rotation.CLOCKWISE_90);

        assertEquals(2, turned.sizeX());
        assertEquals(3, turned.sizeZ());
        assertEquals(Direction.SOUTH, turned.get(1, 0, 2).getValue(StairBlock.FACING));
        assertNull(turned.get(0, 0, 0));
        assertArrayEquals(new int[]{0, 0},
                Schematic.transformPosition(2, 0, 3, 2, Mirror.FRONT_BACK, Rotation.NONE));
    }

    @Test
    void secondHalvesNeedNoItem() {
        assertEquals(0, SchematicSession.itemCount(Blocks.AIR.defaultBlockState()));
        assertEquals(1, SchematicSession.itemCount(Blocks.STONE.defaultBlockState()));
    }

    @Test
    void namesCannotLeaveTheFolder() {
        Path folder = Path.of("schematics");
        assertEquals(folder.resolve("sub/house.litematic"), SchematicFiles.resolve(folder, "sub/house.litematic"));
        assertNull(SchematicFiles.resolve(folder, "../house"));
        assertNull(SchematicFiles.resolve(folder, "a/../../house"));
        assertNull(SchematicFiles.resolve(folder, "/house"));
        assertNull(SchematicFiles.resolve(folder, "C:\\house"));
        assertNull(SchematicFiles.resolve(folder, " "));
        assertEquals(folder.resolve("a.schem"), SchematicFiles.resolve(folder, "a.schem"));
    }
}
