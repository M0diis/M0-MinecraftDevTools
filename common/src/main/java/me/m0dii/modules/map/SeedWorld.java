package me.m0dii.modules.map;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeResolver;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.chunk.ChunkGeneratorStructureState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.LegacyRandomSource;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.WorldgenRandom;
import net.minecraft.world.level.levelgen.structure.StructureCheckResult;
import net.minecraft.world.level.levelgen.structure.StructureSet;
import net.minecraft.world.level.levelgen.structure.placement.StructurePlacement;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Executor;

/**
 * What the seed of one dimension predicts: biomes anywhere, and where structures are.
 *
 * <p>In singleplayer this is the game's own world generator, so the results are exact (also with data packs).
 * Otherwise it is vanilla world generation built from a seed the player entered: biomes and structure positions are
 * then estimates for servers that generate their world the vanilla way.
 */
final class SeedWorld {
    private final String dimension;
    private final long seed;
    private final ChunkGeneratorStructureState structures;
    private final ChunkGenerator generator;
    private final RandomState randomState;
    /** The server's structure check, or {@code null} for an estimate. */
    private final @Nullable StructureManager structureManager;
    /** Where structure checks have to run. */
    private final Executor executor;

    private SeedWorld(String dimension, long seed, ChunkGeneratorStructureState structures, ChunkGenerator generator,
                      RandomState randomState, @Nullable StructureManager structureManager, Executor executor) {
        this.dimension = dimension;
        this.seed = seed;
        this.structures = structures;
        this.generator = generator;
        this.randomState = randomState;
        this.structureManager = structureManager;
        this.executor = executor;
    }

    /** The world of the integrated server. */
    static SeedWorld ofServer(ServerLevel level) {
        var chunks = level.getChunkSource();
        return new SeedWorld(level.dimension().identifier().toString(), level.getSeed(), chunks.getGeneratorState(),
                chunks.getGenerator(), chunks.randomState(), level.structureManager(), level.getServer()::execute);
    }

    /**
     * Vanilla generation for a seed; {@code null} when the generator cannot be built.
     *
     * @param executor runs structure checks; any single background thread
     */
    static @Nullable SeedWorld ofVanilla(HolderLookup.Provider registries, String dimension, long seed,
                                         ChunkGenerator generator, Executor executor) {
        if (!(generator instanceof NoiseBasedChunkGenerator noise)) {
            return null;
        }
        RandomState randomState = RandomState.create(registries.lookupOrThrow(Registries.NOISE), seed,
                noise.generatorSettings().value());
        ChunkGeneratorStructureState state = generator.createState(
                registries.lookupOrThrow(Registries.STRUCTURE_SET), randomState, seed);
        return new SeedWorld(dimension, seed, state, generator, randomState, null, executor);
    }

    String dimension() {
        return dimension;
    }

    long seed() {
        return seed;
    }

    boolean exact() {
        return structureManager != null;
    }

    Executor executor() {
        return executor;
    }

    ChunkGeneratorStructureState structures() {
        return structures;
    }

    /** The structure sets that can occur in this dimension, by id. */
    List<Holder<StructureSet>> structureSets() {
        List<Holder<StructureSet>> result = new ArrayList<>(structures.possibleStructureSets());
        result.sort(java.util.Comparator.comparing(SeedWorld::id));
        return result;
    }

    static String id(Holder<?> holder) {
        return holder.unwrapKey().map(key -> key.identifier().toString()).orElse("unknown");
    }

    /** The height of the terrain's top (the block above the highest solid one) as the generator makes it, before features. */
    int baseHeight(int x, int z, Heightmap.Types type) {
        return generator.getBaseHeight(x, z, type, LevelHeightAccessor.create(generator.getMinY(), generator.getGenDepth()),
                randomState);
    }

    /** A freshly generated chunk of terrain, or {@code null} for a generator that is not the noise one. */
    net.minecraft.world.level.chunk.@Nullable ProtoChunk synthesize(int chunkX, int chunkZ,
            net.minecraft.world.level.chunk.PalettedContainerFactory containers, BiomeResolver resolver) {
        if (!(generator instanceof NoiseBasedChunkGenerator noise)) {
            return null;
        }
        return ChunkSynth.generate(noise, randomState, seed, chunkX, chunkZ, containers, resolver);
    }

    int seaLevel() {
        return generator.getSeaLevel();
    }

    int minY() {
        return generator.getMinY();
    }

    /** A biome lookup for one thread. */
    BiomeResolver biomes() {
        BiomeSource source = generator.getBiomeSource();
        return source.createUncachedResolver(randomState);
    }

    /**
     * The height at which to look up the biome that describes the surface: far above the ground, where only
     * surface biomes match.
     */
    int surfaceBiomeY() {
        return Level.OVERWORLD.identifier().toString().equals(dimension) ? 256 : 64;
    }

    /** The structure of a set that is in a chunk the set's placement picked, or {@code null} if none fits there. */
    @Nullable String structureAt(StructureSet set, ChunkPos chunk, BiomeResolver resolver) {
        List<StructureSet.StructureSelectionEntry> entries = set.structures();
        if (entries.size() == 1) {
            return fits(entries.getFirst(), set.placement(), chunk, resolver)
                    ? id(entries.getFirst().structure()) : null;
        }
        // The same weighted draw the generator makes: pick one, and another if that cannot be built there.
        List<StructureSet.StructureSelectionEntry> options = new ArrayList<>(entries);
        WorldgenRandom random = new WorldgenRandom(new LegacyRandomSource(0L));
        random.setLargeFeatureSeed(seed, chunk.x(), chunk.z());
        int total = options.stream().mapToInt(StructureSet.StructureSelectionEntry::weight).sum();
        while (!options.isEmpty()) {
            int choice = random.nextInt(total);
            int index = 0;
            for (StructureSet.StructureSelectionEntry option : options) {
                choice -= option.weight();
                if (choice < 0) {
                    break;
                }
                index++;
            }
            StructureSet.StructureSelectionEntry selected = options.get(index);
            if (fits(selected, set.placement(), chunk, resolver)) {
                return id(selected.structure());
            }
            options.remove(index);
            total -= selected.weight();
        }
        return null;
    }

    private boolean fits(StructureSet.StructureSelectionEntry entry, StructurePlacement placement, ChunkPos chunk,
                         BiomeResolver resolver) {
        if (structureManager != null) {
            return structureManager.checkStructurePresence(chunk, entry.structure().value(), placement, false)
                    != StructureCheckResult.START_NOT_PRESENT;
        }
        String name = id(entry.structure());
        BlockPos pos = placement.getLocatePos(chunk).offset(8, 0, 8);
        // Underground structures need their biome at their own depth.
        int y = name.endsWith("ancient_city") ? -27 : name.endsWith("trial_chambers") ? -30 : surfaceBiomeY();
        Holder<Biome> biome = resolver.getNoiseBiome(pos.getX() >> 2, y >> 2, pos.getZ() >> 2);
        if (!entry.structure().value().biomes().contains(biome)) {
            return false;
        }
        // End cities only stand on high ground; without this most of the void would be marked.
        return !name.endsWith("end_city") || generator.getBaseHeight(pos.getX(), pos.getZ(),
                Heightmap.Types.WORLD_SURFACE_WG, LevelHeightAccessor.create(0, 256), randomState) >= 60;
    }
}
