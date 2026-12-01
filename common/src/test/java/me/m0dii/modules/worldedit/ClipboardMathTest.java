package me.m0dii.modules.worldedit;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ClipboardMathTest {
    /** A 3 × 2 box whose minimum corner is 5 east and 1 south of the player. */
    private static final BlockPos OFFSET = new BlockPos(5, 2, 1);

    @Test
    void turnsAroundThePlayer() {
        // Clockwise, east becomes south: the box ends up west and south.
        assertEquals(new BlockPos(-2, 2, 5), ClipboardMath.rotate(OFFSET, 3, 2, Rotation.CLOCKWISE_90));
        assertEquals(new BlockPos(-7, 2, -2), ClipboardMath.rotate(OFFSET, 3, 2, Rotation.CLOCKWISE_180));
        assertEquals(new BlockPos(1, 2, -7), ClipboardMath.rotate(OFFSET, 3, 2, Rotation.COUNTERCLOCKWISE_90));
    }

    @Test
    void fourQuarterTurnsChangeNothing() {
        BlockPos offset = OFFSET;
        int sizeX = 3;
        int sizeZ = 2;
        for (int i = 0; i < 4; i++) {
            offset = ClipboardMath.rotate(offset, sizeX, sizeZ, Rotation.CLOCKWISE_90);
            int swap = sizeX;
            sizeX = sizeZ;
            sizeZ = swap;
        }
        assertEquals(OFFSET, offset);
    }

    @Test
    void flipsAcrossThePlayer() {
        assertEquals(new BlockPos(-7, 2, 1), ClipboardMath.mirror(OFFSET, 3, 2, Mirror.FRONT_BACK));
        assertEquals(new BlockPos(5, 2, -2), ClipboardMath.mirror(OFFSET, 3, 2, Mirror.LEFT_RIGHT));
        assertEquals(new BlockPos(5, -5, 1), ClipboardMath.flipVertically(OFFSET, 4));
    }
}
