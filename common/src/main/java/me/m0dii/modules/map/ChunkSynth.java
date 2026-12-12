package me.m0dii.modules.map;

import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.biome.BiomeManager;
import net.minecraft.world.level.biome.BiomeResolver;
import net.minecraft.world.level.chunk.PalettedContainerFactory;
import net.minecraft.world.level.chunk.ProtoChunk;
import net.minecraft.world.level.chunk.UpgradeData;
import net.minecraft.world.level.levelgen.Aquifer;
import net.minecraft.world.level.levelgen.Beardifier;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseChunk;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.NoiseSettings;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.blending.Blender;
import net.minecraft.world.level.levelgen.densityfunction.DensityVolume;

import java.lang.reflect.Method;
import java.util.Set;

/**
 * Generates the terrain of a chunk the way the game does (noise, then the biome's surface blocks), for any seed and
 * without a world. The game ties these steps to a chunk map and a region of neighbours, so they are called directly.
 * Carvers and features (caves, trees, structures) need those neighbours and are not part of this.
 */
final class ChunkSynth {
    private static final Method FLUID_PICKER = method("createFluidPicker", 1);
    private static final Method CHUNK_VOLUME = method("chunkVolume", 2);
    private static final Method FILL = method("doFill", 2);
    private static final Method SURFACE = method("buildSurface", 6);

    private ChunkSynth() {
    }

    private static Method method(String name, int parameters) {
        for (Method method : NoiseBasedChunkGenerator.class.getDeclaredMethods()) {
            if (method.getName().equals(name) && method.getParameterCount() == parameters) {
                method.setAccessible(true);
                return method;
            }
        }
        throw new IllegalStateException("The chunk generator has no " + name);
    }

    static ProtoChunk generate(NoiseBasedChunkGenerator generator, RandomState random, long seed, int chunkX,
                               int chunkZ, PalettedContainerFactory containers, BiomeResolver biomes) {
        try {
            NoiseGeneratorSettings settings = generator.generatorSettings().value();
            LevelHeightAccessor height = LevelHeightAccessor.create(generator.getMinY(), generator.getGenDepth());
            ProtoChunk chunk = new ProtoChunk(new ChunkPos(chunkX, chunkZ), UpgradeData.EMPTY, height, containers, null);
            NoiseSettings noise = settings.noiseSettings().clampToHeightAccessor(chunk.getHeightAccessorForGeneration());
            DensityVolume volume = (DensityVolume) CHUNK_VOLUME.invoke(null, chunk, noise);
            Aquifer.FluidPicker fluids = (Aquifer.FluidPicker) FLUID_PICKER.invoke(null, settings);
            // The biomes of the chunk, which the surface rules are matched against.
            Set<net.minecraft.core.Holder<net.minecraft.world.level.biome.Biome>> present = new java.util.HashSet<>();
            for (int qx = 0; qx < 4; qx++) {
                for (int qz = 0; qz < 4; qz++) {
                    for (int qy = generator.getMinY() >> 2; qy < (generator.getMinY() + generator.getGenDepth()) >> 2; qy += 2) {
                        present.add(biomes.getNoiseBiome(chunkX * 4 + qx, qy, chunkZ * 4 + qz));
                    }
                }
            }
            try (NoiseChunk noiseChunk = new NoiseChunk(random, Beardifier.EMPTY, settings, fluids, Blender.empty(), volume)) {
                FILL.invoke(generator, noiseChunk, chunk);
                SURFACE.invoke(generator, chunk, noiseChunk, random,
                        new BiomeManager(biomes, BiomeManager.obfuscateSeed(seed)), present,
                        settings.materialRule().value());
            }
            return chunk;
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e.getCause() == null ? e : e.getCause());
        }
    }
}
