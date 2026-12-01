package me.m0dii.modules.map;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.biome.BiomeResolver;

import java.util.*;
import java.util.concurrent.CompletableFuture;

/**
 * Lets the game test compare what the map predicts from the seed with the real world. Lives in the map package to
 * reach its package private classes.
 */
public final class OverlayProbe {
    private static final String OVERWORLD = "minecraft:overworld";

    private static StructureFinder exact;
    private static CompletableFuture<SeedWorld> vanilla;
    private static StructureFinder estimate;
    private static StructureFinder.Result exactResult;
    private static StructureFinder.Result estimateResult;
    private static long started;

    private OverlayProbe() {
    }

    public record Spot(String structure, int x, int z) {
    }

    /** Client thread: begins the exact search and builds vanilla generation from the same seed. */
    public static void start() {
        SeedWorld world = SeedWorlds.get(OVERWORLD).join();
        exact = new StructureFinder(world);
        estimate = null;
        started = System.currentTimeMillis();
        vanilla = SeedWorlds.createVanilla(OVERWORLD, world.seed(), SeedWorlds.WorldType.DEFAULT);
    }

    /** Client thread, once per tick: returns whether both searches of the area are complete. */
    public static boolean step(int chunkX, int chunkZ, int radius) {
        exactResult = exact.find(exact.world().structureSets(), chunkX - radius, chunkZ - radius,
                chunkX + radius, chunkZ + radius);
        if (estimate == null) {
            if (!vanilla.isDone()) {
                return false;
            }
            if (vanilla.join() == null) {
                throw new AssertionError("Vanilla world generation could not be built from the seed");
            }
            System.out.println("[Overlays] vanilla generation ready after "
                    + (System.currentTimeMillis() - started) + " ms");
            estimate = new StructureFinder(vanilla.join());
        }
        estimateResult = estimate.find(estimate.world().structureSets(), chunkX - radius, chunkZ - radius,
                chunkX + radius, chunkZ + radius);
        return exactResult.pending() == 0 && estimateResult.pending() == 0;
    }

    /** Checks the results; {@code located} are positions the game's own structure search returned. */
    public static void verify(List<Spot> located, int chunkX, int chunkZ, int radius) {
        System.out.println("[Overlays] searches done after " + (System.currentTimeMillis() - started) + " ms, "
                + exactResult.found().size() + " exact, " + estimateResult.found().size() + " estimated, too wide: "
                + exactResult.tooWide());
        for (Spot spot : located) {
            boolean inArea = Math.abs((spot.x() >> 4) - chunkX) < radius && Math.abs((spot.z() >> 4) - chunkZ) < radius;
            boolean listed = exactResult.found().stream().anyMatch(found -> found.structure().equals(spot.structure())
                    && Math.abs(found.x() - spot.x()) <= 16 && Math.abs(found.z() - spot.z()) <= 16);
            // "minecraft:mineshaft" belongs to the set "minecraft:mineshafts"; sets too dense for the area are skipped.
            boolean skipped = exactResult.tooWide().stream().anyMatch(set -> set.startsWith(spot.structure()));
            System.out.println("[Overlays] located " + spot + " inArea=" + inArea + " listed=" + listed
                    + (skipped ? " (set skipped at this size)" : ""));
            if (inArea && !listed && !skipped) {
                throw new AssertionError("The map misses " + spot);
            }
        }
        Set<String> real = keys(exactResult);
        Set<String> guessed = keys(estimateResult);
        long shared = real.stream().filter(guessed::contains).count();
        Map<String, int[]> perSet = new TreeMap<>();
        for (String key : real) {
            int[] counts = perSet.computeIfAbsent(key.split("@")[0], k -> new int[3]);
            counts[0]++;
            counts[1] += guessed.contains(key) ? 1 : 0;
        }
        for (String key : guessed) {
            if (!real.contains(key)) {
                perSet.computeIfAbsent(key.split("@")[0], k -> new int[3])[2]++;
            }
        }
        perSet.forEach((name, counts) -> System.out.println("[Overlays] estimate " + name + ": " + counts[1]
                + "/" + counts[0] + " found, " + counts[2] + " extra"));
        System.out.println("[Overlays] estimate overall: " + shared + "/" + real.size() + " found, "
                + (guessed.size() - shared) + " extra");

        BiomeResolver a = exact.world().biomes();
        BiomeResolver b = estimate.world().biomes();
        Random random = new Random(1);
        int differ = 0;
        for (int i = 0; i < 2000; i++) {
            BlockPos pos = new BlockPos(random.nextInt(20000) - 10000, 256, random.nextInt(20000) - 10000);
            String first = SeedWorld.id(a.getNoiseBiome(pos.getX() >> 2, 64, pos.getZ() >> 2));
            String second = SeedWorld.id(b.getNoiseBiome(pos.getX() >> 2, 64, pos.getZ() >> 2));
            differ += first.equals(second) ? 0 : 1;
        }
        System.out.println("[Overlays] biome samples differing between server and seed generation: " + differ
                + "/2000");
        if (differ != 0) {
            throw new AssertionError("Seed generation gives different biomes: " + differ);
        }
    }

    private static Set<String> keys(StructureFinder.Result result) {
        Set<String> keys = new HashSet<>();
        result.found().forEach(found -> keys.add(found.structure() + "@" + found.x() + "," + found.z()));
        return keys;
    }
}
