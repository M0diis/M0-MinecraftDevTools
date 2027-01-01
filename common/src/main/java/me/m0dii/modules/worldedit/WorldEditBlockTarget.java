package me.m0dii.modules.worldedit;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;

interface WorldEditBlockTarget {
    /** Containers must not spill their items when replaced: the edit's undo and //move carry them already. */
    int PLACE_FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SKIP_BLOCK_ENTITY_SIDEEFFECTS;

    boolean apply(ServerLevel world, BlockPos pos);
}
