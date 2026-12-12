package me.m0dii.modules.map;

import net.minecraft.core.Holder;
import net.minecraft.world.level.levelgen.structure.StructureSet;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/** Lets the game test ask where the structures that give a seed away are, with the world's own generator. */
public final class SeedScanProbe {
    private static final List<String> WANTED = List.of("desert_pyramid", "jungle_temple", "igloo", "swamp_hut", "shipwreck");
    private static StructureFinder finder;
    private static List<Holder<StructureSet>> sets;
    private static List<StructureFinder.Found> found = List.of();

    private SeedScanProbe() {
    }

    public record Spot(String structure, int x, int z) {
    }

    public static void start() {
        SeedWorld world = SeedWorlds.get("minecraft:overworld").join();
        finder = new StructureFinder(world);
        sets = world.structureSets().stream()
                .filter(set -> WANTED.stream().anyMatch(SeedWorld.id(set)::contains))
                .toList();
    }

    /** Once per tick; true when the area is searched. */
    public static boolean step(int radiusChunks) {
        StructureFinder.Result result = finder.find(sets, -radiusChunks, -radiusChunks, radiusChunks, radiusChunks);
        found = result.found();
        return result.pending() == 0 && Set.copyOf(result.tooWide()).isEmpty();
    }

    public static List<Spot> spots() {
        List<Spot> spots = new ArrayList<>();
        for (StructureFinder.Found one : found) {
            spots.add(new Spot(one.structure(), one.x(), one.z()));
        }
        return spots;
    }
}
