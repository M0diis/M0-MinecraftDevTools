package me.m0dii.modules.map;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.protocol.game.ClientboundLevelChunkWithLightPacket;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;

import org.jetbrains.annotations.Nullable;

import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * A finished chunk as it was after an earlier pass of the generator. Trees and ores are placed by several chunks'
 * decorations at once, so a picture of one chunk in the middle of its own decoration would be missing most of them. The
 * generator is measured instead: it is known which kinds of blocks each pass adds, and the picture of a stage is the
 * finished chunk without the blocks of the later passes. The terrain itself (stone, dirt, water ...) is in every picture.
 */
final class StagePictures {
    private StagePictures() {
    }

    /**
     * The finished chunk with some passes (and features) left out.
     *
     * @param log the writes the generator recorded for this chunk, or {@code null} for a chunk that was made before the
     *            timeline was open: the picture is then worked out from which passes add which kinds of blocks
     * @param visible whether each pass is shown
     * @param hiddenFeatures features of shown passes that are left out
     */
    static ClientboundLevelChunkWithLightPacket build(ClientLevel level, ClientboundLevelChunkWithLightPacket finished,
                                                      @Nullable GenerationMonitor.ChunkLog log, boolean[] visible,
                                                      Set<Short> hiddenFeatures) {
        int x = finished.x();
        int z = finished.z();
        LevelChunk chunk = new LevelChunk(level, new ChunkPos(x, z));
        chunk.replaceWithPacketData(x, z, finished.chunkData());
        if (log != null) {
            replay(level, chunk, log, visible, hiddenFeatures);
        } else {
            estimate(chunk, visible);
        }
        return SynthChunks.snapshot(level, chunk, x, z);
    }

    /** Every block the generator wrote, in order: each place ends up as what the last shown write made it, else as it was. */
    private static void replay(ClientLevel level, LevelChunk chunk, GenerationMonitor.ChunkLog log, boolean[] visible,
                               Set<Short> hiddenFeatures) {
        int size;
        int[] position;
        byte[] step;
        short[] feature;
        char[] before;
        char[] after;
        synchronized (log) {
            size = log.size;
            position = Arrays.copyOf(log.position, size);
            step = Arrays.copyOf(log.step, size);
            feature = Arrays.copyOf(log.feature, size);
            before = Arrays.copyOf(log.before, size);
            after = Arrays.copyOf(log.after, size);
        }
        // Only the places that a hidden pass or feature wrote change; everything else stays exactly as finished.
        Set<Integer> touched = new HashSet<>();
        for (int i = 0; i < size; i++) {
            if (!(visible[step[i]] && !hiddenFeatures.contains(feature[i]))) {
                touched.add(position[i]);
            }
        }
        Map<Integer, Integer> result = new HashMap<>(touched.size() * 2);
        for (int i = 0; i < size; i++) {
            if (!touched.contains(position[i])) {
                continue;
            }
            boolean shown = visible[step[i]] && !hiddenFeatures.contains(feature[i]);
            Integer current = result.get(position[i]);
            if (current == null) {
                current = (int) before[i];
            }
            if (shown) {
                current = (int) after[i];
            }
            result.put(position[i], current);
        }
        LevelChunkSection[] sections = chunk.getSections();
        for (Map.Entry<Integer, Integer> entry : result.entrySet()) {
            int y = entry.getKey() >> 8;
            int sectionIndex = y >> 4;
            if (sectionIndex < 0 || sectionIndex >= sections.length) {
                continue;
            }
            BlockState state = Block.BLOCK_STATE_REGISTRY.byId(entry.getValue());
            if (state != null) {
                sections[sectionIndex].setBlockState(entry.getKey() & 15, y & 15, entry.getKey() >> 4 & 15, state, false);
            }
        }
    }

    /** For a chunk without a record: leave out the kinds of blocks that mostly come from a pass that is hidden. */
    private static void estimate(LevelChunk chunk, boolean[] visible) {
        Map<Block, Boolean> removable = new HashMap<>();
        for (LevelChunkSection section : chunk.getSections()) {
            if (section == null || section.hasOnlyAir()) {
                continue;
            }
            Set<Block> present = new HashSet<>();
            section.getStates().count((state, count) -> present.add(state.getBlock()));
            boolean any = false;
            for (Block block : present) {
                any |= removable.computeIfAbsent(block, key -> {
                    int owner = GenerationMonitor.owner(key);
                    return owner >= 0 && !visible[owner];
                });
            }
            if (!any) {
                continue;
            }
            for (int y = 0; y < 16; y++) {
                for (int zz = 0; zz < 16; zz++) {
                    for (int xx = 0; xx < 16; xx++) {
                        BlockState state = section.getBlockState(xx, y, zz);
                        if (!state.isAir() && removable.getOrDefault(state.getBlock(), false)) {
                            section.setBlockState(xx, y, zz, without(state), false);
                        }
                    }
                }
            }
        }
    }

    /** What stands where a block of a later pass is taken away: its host stone for an ore, water in water, else air. */
    private static BlockState without(BlockState state) {
        String path = BuiltInRegistries.BLOCK.getKey(state.getBlock()).getPath();
        if (path.endsWith("_ore")) {
            return (path.startsWith("deepslate_") ? Blocks.DEEPSLATE : path.startsWith("nether_") ? Blocks.NETHERRACK : Blocks.STONE)
                    .defaultBlockState();
        }
        if (state.getFluidState().is(FluidTags.WATER) && !state.is(Blocks.WATER)) {
            return Blocks.WATER.defaultBlockState();
        }
        return Blocks.AIR.defaultBlockState();
    }
}
