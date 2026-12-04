package me.m0dii.compat;

import net.minecraft.core.Holder;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.levelgen.RandomState;

/** A biome lookup that needs no climate sampler argument (26.x resolvers carry their own; 1.21.11 takes one). */
@FunctionalInterface
public interface BiomeLookup {
    Holder<Biome> getNoiseBiome(int quartX, int quartY, int quartZ);

    static BiomeLookup of(BiomeSource source, RandomState randomState) {
        Climate.Sampler sampler = randomState.sampler();
        return (x, y, z) -> source.getNoiseBiome(x, y, z, sampler);
    }
}
