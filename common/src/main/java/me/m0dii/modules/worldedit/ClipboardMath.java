package me.m0dii.modules.worldedit;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;

/**
 * Where a clipboard's minimum corner ends up, relative to the player, when it is turned or flipped around the
 * player's block.
 */
final class ClipboardMath {
    private ClipboardMath() {
    }

    static BlockPos rotate(BlockPos offset, int sizeX, int sizeZ, Rotation rotation) {
        int maxX = offset.getX() + sizeX - 1;
        int maxZ = offset.getZ() + sizeZ - 1;
        return switch (rotation) {
            case NONE -> offset;
            // Clockwise: (x, z) becomes (-z, x).
            case CLOCKWISE_90 -> new BlockPos(-maxZ, offset.getY(), offset.getX());
            case CLOCKWISE_180 -> new BlockPos(-maxX, offset.getY(), -maxZ);
            case COUNTERCLOCKWISE_90 -> new BlockPos(offset.getZ(), offset.getY(), -maxX);
        };
    }

    static BlockPos mirror(BlockPos offset, int sizeX, int sizeZ, Mirror mirror) {
        return switch (mirror) {
            case NONE -> offset;
            case FRONT_BACK -> new BlockPos(-(offset.getX() + sizeX - 1), offset.getY(), offset.getZ());
            case LEFT_RIGHT -> new BlockPos(offset.getX(), offset.getY(), -(offset.getZ() + sizeZ - 1));
        };
    }

    static BlockPos flipVertically(BlockPos offset, int sizeY) {
        return new BlockPos(offset.getX(), -(offset.getY() + sizeY - 1), offset.getZ());
    }
}
