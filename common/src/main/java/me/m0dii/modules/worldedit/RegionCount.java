package me.m0dii.modules.worldedit;

import net.minecraft.core.BlockPos;

/** How many blocks an edit on a selection would cover. */
public final class RegionCount {
    /** Counting walks every block of the bounds, so very large selections are not counted. */
    private static final long MAX_COUNTED = 2_000_000;

    private RegionCount() {
    }

    /**
     * @param shape the shape as sent to the server, such as {@code BOX} or {@code POLY:...}
     * @return the number of blocks, or -1 when the selection is too big to count
     */
    public static long count(BlockPos min, BlockPos max, String shape) {
        WorldEditSelection bounds = new WorldEditSelection(min, max);
        if (WorldEditRegionShape.BOX.name().equals(shape)) {
            return bounds.volume();
        }
        if (bounds.volume() > MAX_COUNTED) {
            return -1;
        }
        WorldEditRegionMask mask = WorldEditRegionMask.fromSelection(bounds, shape);
        long count = 0;
        for (int y = min.getY(); y <= max.getY(); y++) {
            for (int z = min.getZ(); z <= max.getZ(); z++) {
                for (int x = min.getX(); x <= max.getX(); x++) {
                    if (mask.contains(x, y, z)) {
                        count++;
                    }
                }
            }
        }
        return count;
    }
}
