import net.minecraft.core.BlockPos
import net.minecraft.world.level.block.Blocks

if (player == null || world == null || server == null) {
    return "This example requires a loaded server world and player."
}

int radius = 5   // horizontal reach around the player
int depth = 10   // how far below the player's feet to look

def dimension = world.dimension()
def origin = BlockPos.containing(player.getX(), player.getY() - 1.0, player.getZ())

// World edits must run on the server thread.
server.execute {
    def level = server.getLevel(dimension)
    if (level == null) return
    def stone = Blocks.STONE.defaultBlockState()
    int count = 0
    for (int dx = -radius; dx <= radius; dx++) {
        for (int dz = -radius; dz <= radius; dz++) {
            for (int dy = 0; dy < depth; dy++) {
                def pos = origin.offset(dx, -dy, dz)
                if (level.getBlockState(pos).is(Blocks.GRASS_BLOCK)) {
                    level.setBlockAndUpdate(pos, stone)
                    count++
                }
            }
        }
    }
}

"Replacing grass blocks below the player with stone."
