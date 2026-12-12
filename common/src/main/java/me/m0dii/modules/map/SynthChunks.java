package me.m0dii.modules.map;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.protocol.game.ClientboundLevelChunkPacketData;
import net.minecraft.network.protocol.game.ClientboundLevelChunkWithLightPacket;
import net.minecraft.network.protocol.game.ClientboundLightUpdatePacketData;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeResolver;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.PalettedContainerFactory;
import net.minecraft.world.level.chunk.ProtoChunk;
import net.minecraft.world.level.levelgen.Heightmap;

import java.util.Arrays;
import java.util.BitSet;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;

/**
 * Terrain made from a seed alone, packed as the packet a server would send for the chunk, so that the game's own
 * renderer can show it. It has the terrain and the biome's surface blocks, with simple daylight; features, caves and
 * structures need the world itself.
 */
final class SynthChunks {
    private SynthChunks() {
    }

    /** Client registries' biome holders, which the chunk sections must use. */
    static BiomeResolver clientBiomes(ClientLevel level, BiomeResolver source) {
        var registry = level.registryAccess().lookupOrThrow(Registries.BIOME);
        return (x, y, z) -> {
            Holder<Biome> biome = source.getNoiseBiome(x, y, z);
            Holder<Biome> mapped = biome.unwrapKey().flatMap(registry::get).orElse(null);
            return mapped == null ? biome : mapped;
        };
    }

    static ClientboundLevelChunkWithLightPacket generate(SeedWorld world, ClientLevel level, PalettedContainerFactory containers,
                                                         BiomeResolver resolver, BiomeResolver clientResolver, int chunkX, int chunkZ) {
        ProtoChunk proto = world.synthesize(chunkX, chunkZ, containers, resolver);
        if (proto == null) {
            return null;
        }
        return pack(level, proto, chunkX, chunkZ, clientResolver);
    }

    /**
     * A picture of a chunk of the generator while it is still being made (the sections are only read), as a packet.
     * The biomes are the chunk's own.
     */
    static ClientboundLevelChunkWithLightPacket snapshot(ClientLevel level, ChunkAccess source, int chunkX, int chunkZ) {
        return pack(level, source, chunkX, chunkZ, null);
    }

    private static ClientboundLevelChunkWithLightPacket pack(ClientLevel level, ChunkAccess source, int chunkX, int chunkZ,
                                                             BiomeResolver biomesToFill) {
        LevelChunk chunk = new LevelChunk(level, new ChunkPos(chunkX, chunkZ));
        LevelChunkSection[] target = chunk.getSections();
        System.arraycopy(source.getSections(), 0, target, 0, Math.min(target.length, source.getSections().length));
        Heightmap.primeHeightmaps(chunk, EnumSet.of(Heightmap.Types.WORLD_SURFACE, Heightmap.Types.MOTION_BLOCKING));

        int[] surface = new int[256];
        int lowest = Integer.MAX_VALUE;
        int highest = Integer.MIN_VALUE;
        for (int z = 0; z < 16; z++) {
            for (int x = 0; x < 16; x++) {
                int h = chunk.getHeight(Heightmap.Types.WORLD_SURFACE, x, z);
                surface[z << 4 | x] = h;
                lowest = Math.min(lowest, h);
                highest = Math.max(highest, h);
            }
        }
        if (biomesToFill != null) {
            // The sections that hold surface blocks get their biomes (tints come from them); the rest keep the default.
            int from = Math.max(0, chunk.getSectionIndex(lowest) - 1);
            int to = Math.min(target.length - 1, chunk.getSectionIndex(highest) + 1);
            for (int i = from; i <= to; i++) {
                target[i].fillBiomesFromNoise(biomesToFill, chunkX * 4, chunk.getSectionYFromSectionIndex(i) * 4, chunkZ * 4);
            }
        }
        ClientboundLevelChunkPacketData data = new ClientboundLevelChunkPacketData(chunk);
        return new ClientboundLevelChunkWithLightPacket(chunkX, chunkZ, data, daylight(chunk, surface, lowest, highest));
    }

    /**
     * Sky light from the surface alone: full above the ground, fading below it. Close enough that caves read as dark
     * and mountainsides are lit.
     */
    private static ClientboundLightUpdatePacketData daylight(LevelChunk chunk, int[] surface, int lowest, int highest) {
        int sections = chunk.getSectionsCount() + 2;
        BitSet sky = new BitSet(sections);
        BitSet emptyBlock = new BitSet(sections);
        List<byte[]> skyData = new ArrayList<>();
        int minSection = chunk.getMinSectionY();
        for (int i = 0; i < sections; i++) {
            int baseY = (minSection + i - 1) * 16;
            byte[] nibbles = new byte[2048];
            if (baseY > highest) {
                Arrays.fill(nibbles, (byte) 0xFF);
            } else if (baseY + 15 <= lowest - 12) {
                // Deep under every column: all the same dim value, no need to work it out per block.
                Arrays.fill(nibbles, (byte) 0x22);
            } else {
                for (int y = 0; y < 16; y++) {
                    for (int z = 0; z < 16; z++) {
                        for (int x = 0; x < 16; x++) {
                            int depth = surface[z << 4 | x] - (baseY + y);
                            int light = depth < 0 ? 15 : Math.max(2, 14 - depth);
                            int index = y << 8 | z << 4 | x;
                            nibbles[index >> 1] |= (byte) ((index & 1) == 0 ? light : light << 4);
                        }
                    }
                }
            }
            sky.set(i);
            skyData.add(nibbles);
            emptyBlock.set(i);
        }
        return new ClientboundLightUpdatePacketData(sky, new BitSet(), new BitSet(), emptyBlock, skyData, new ArrayList<>());
    }
}
