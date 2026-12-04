import net.minecraft.core.BlockPos
import net.minecraft.world.level.block.Blocks

if (player == null || world == null || server == null) {
    "This example requires a loaded server world and player."
} else {
    val radius = 5   // horizontal reach around the player
    val depth = 10   // how far below the player's feet to look
    val dimension = world.dimension()
    val origin = BlockPos.containing(player.getX(), player.getY() - 1.0, player.getZ())

    // World edits must run on the server thread.
    server.execute {
        val level = server.getLevel(dimension)
        if (level != null) {
            val stone = Blocks.STONE.defaultBlockState()
            for (dx in -radius..radius) for (dz in -radius..radius) for (dy in 0 until depth) {
                val pos = origin.offset(dx, -dy, dz)
                if (level.getBlockState(pos).`is`(Blocks.GRASS_BLOCK)) {
                    level.setBlockAndUpdate(pos, stone)
                }
            }
        }
    }
    "Replacing grass blocks below the player with stone."
}
