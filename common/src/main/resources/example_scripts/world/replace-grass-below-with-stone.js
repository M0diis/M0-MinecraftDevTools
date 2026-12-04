const Blocks = Packages.net.minecraft.world.level.block.Blocks;
const BlockPos = Packages.net.minecraft.core.BlockPos;

if (player == null || world == null || server == null) {
    "This example requires a loaded server world and player.";
} else {
    const radius = 5;   // horizontal reach around the player
    const depth = 10;   // how far below the player's feet to look
    const dimension = world.dimension();
    const origin = BlockPos.containing(player.getX(), player.getY() - 1.0, player.getZ());

    // World edits must run on the server thread.
    server.execute(() => {
        const level = server.getLevel(dimension);
        if (level != null) {
            const stone = Blocks.STONE.defaultBlockState();
            for (let dx = -radius; dx <= radius; dx++) {
                for (let dz = -radius; dz <= radius; dz++) {
                    for (let dy = 0; dy < depth; dy++) {
                        const pos = origin.offset(dx, -dy, dz);
                        if (level.getBlockState(pos).is(Blocks.GRASS_BLOCK)) {
                            level.setBlockAndUpdate(pos, stone);
                        }
                    }
                }
            }
        }
    });
    "Replacing grass blocks below the player with stone.";
}
