package me.m0dii.modules.map;

import me.m0dii.M0DevTools;
import net.minecraft.core.Holder;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.biome.BiomeResolver;
import net.minecraft.world.level.levelgen.structure.StructureSet;
import net.minecraft.world.level.levelgen.structure.placement.ConcentricRingsStructurePlacement;
import net.minecraft.world.level.levelgen.structure.placement.DimensionOriginStructurePlacement;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadStructurePlacement;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

/**
 * Finds the structures in an area, a little at a time so that nothing stutters: the answer grows over the following
 * frames. Results are kept for as long as the seed world is in use.
 */
final class StructureFinder {
    /** A set with more places to check than this in view is skipped; zooming in shows it. */
    private static final int MAX_CELLS = 2500;
    private static final long SLICE_NANOS = 4_000_000L;
    private static final long SUBMIT_INTERVAL_MS = 50L;

    record Found(String set, String structure, int x, int z) {
    }

    /** What is known about an area so far. */
    record Result(List<Found> found, int pending, Set<String> tooWide) {
    }

    private record Cell(String set, int x, int z) {
    }

    private record Task(Cell cell, Consumer<BiomeResolver> work) {
    }

    private final SeedWorld world;
    private final Map<Cell, List<Found>> results = new ConcurrentHashMap<>();
    private final Set<Cell> queued = ConcurrentHashMap.newKeySet();
    private final Deque<Task> queue = new ArrayDeque<>();
    private BiomeResolver resolver;
    private volatile boolean busy;
    private long lastSubmit;
    /** The last complete answer: asked for again every frame while nothing changes. */
    private Area lastArea;
    private Result lastResult;

    private record Area(List<Holder<StructureSet>> sets, int minX, int minZ, int maxX, int maxZ) {
    }

    StructureFinder(SeedWorld world) {
        this.world = world;
    }

    SeedWorld world() {
        return world;
    }

    /** Structures of the given sets between two chunks (inclusive); unknown places are queued, nearest first. */
    Result find(List<Holder<StructureSet>> sets, int minChunkX, int minChunkZ, int maxChunkX, int maxChunkZ) {
        Area area = new Area(sets, minChunkX, minChunkZ, maxChunkX, maxChunkZ);
        if (area.equals(lastArea)) {
            return lastResult;
        }
        List<Found> found = new ArrayList<>();
        Set<String> tooWide = new TreeSet<>();
        List<Task> missing = new ArrayList<>();
        Map<Cell, Double> distances = new HashMap<>();
        double centerX = (minChunkX + maxChunkX) / 2.0;
        double centerZ = (minChunkZ + maxChunkZ) / 2.0;
        int pending = 0;

        for (Holder<StructureSet> holder : sets) {
            StructureSet set = holder.value();
            String id = SeedWorld.id(holder);
            List<Cell> cells = new ArrayList<>();
            switch (set.placement()) {
                case RandomSpreadStructurePlacement spread -> {
                    int spacing = spread.spacing();
                    int fromX = Math.floorDiv(minChunkX, spacing);
                    int toX = Math.floorDiv(maxChunkX, spacing);
                    int fromZ = Math.floorDiv(minChunkZ, spacing);
                    int toZ = Math.floorDiv(maxChunkZ, spacing);
                    if ((long) (toX - fromX + 1) * (toZ - fromZ + 1) > MAX_CELLS) {
                        tooWide.add(id);
                        continue;
                    }
                    for (int x = fromX; x <= toX; x++) {
                        for (int z = fromZ; z <= toZ; z++) {
                            Cell cell = new Cell(id, x, z);
                            cells.add(cell);
                            distances.put(cell, Math.hypot((x + 0.5) * spacing - centerX, (z + 0.5) * spacing - centerZ));
                        }
                    }
                }
                // Strongholds and the like: all positions are known at once.
                case ConcentricRingsStructurePlacement ignored -> cells.add(new Cell(id, 0, 0));
                case DimensionOriginStructurePlacement ignored -> cells.add(new Cell(id, 0, 0));
                default -> {
                    // A placement added by a mod: nothing is known about where to look.
                }
            }
            for (Cell cell : cells) {
                List<Found> known = results.get(cell);
                if (known != null) {
                    for (Found structure : known) {
                        int chunkX = structure.x() >> 4;
                        int chunkZ = structure.z() >> 4;
                        if (chunkX >= minChunkX && chunkX <= maxChunkX && chunkZ >= minChunkZ && chunkZ <= maxChunkZ) {
                            found.add(structure);
                        }
                    }
                } else {
                    pending++;
                    if (!queued.contains(cell)) {
                        missing.add(new Task(cell, biomes -> search(set, cell, biomes)));
                    }
                }
            }
        }

        if (!missing.isEmpty()) {
            missing.sort(Comparator.comparingDouble(task -> distances.getOrDefault(task.cell(), 0.0)));
            synchronized (queue) {
                // What is wanted now goes ahead of what was queued for an earlier view.
                for (int i = missing.size() - 1; i >= 0; i--) {
                    queued.add(missing.get(i).cell());
                    queue.addFirst(missing.get(i));
                }
            }
        }
        pump();
        Result result = new Result(found, pending, tooWide);
        if (pending == 0) {
            lastArea = area;
            lastResult = result;
        }
        return result;
    }

    private void search(StructureSet set, Cell cell, BiomeResolver biomes) {
        var state = world.structures();
        List<ChunkPos> candidates = new ArrayList<>();
        switch (set.placement()) {
            case RandomSpreadStructurePlacement spread -> {
                ChunkPos chunk = spread.getPotentialStructureChunk(world.seed(),
                        cell.x() * spread.spacing(), cell.z() * spread.spacing());
                if (spread.isStructureChunk(state, chunk.x(), chunk.z())) {
                    candidates.add(chunk);
                }
            }
            case ConcentricRingsStructurePlacement rings -> {
                List<ChunkPos> positions = state.getRingPositionsFor(rings);
                if (positions != null) {
                    candidates.addAll(positions);
                }
            }
            case DimensionOriginStructurePlacement ignored -> candidates.add(state.getDimensionOrigin());
            default -> {
                // nothing to check
            }
        }
        List<Found> found = new ArrayList<>(candidates.size());
        for (ChunkPos chunk : candidates) {
            String structure = world.structureAt(set, chunk, biomes);
            if (structure != null) {
                var pos = set.placement().getLocatePos(chunk);
                found.add(new Found(cell.set(), structure, pos.getX() + 8, pos.getZ() + 8));
            }
        }
        results.put(cell, found);
    }

    /** Hands the next slice of work to the thread that has to do it. */
    private void pump() {
        long now = System.currentTimeMillis();
        synchronized (queue) {
            if (busy || queue.isEmpty() || now - lastSubmit < SUBMIT_INTERVAL_MS) {
                return;
            }
            busy = true;
            lastSubmit = now;
        }
        world.executor().execute(() -> {
            try {
                if (resolver == null) {
                    resolver = world.biomes();
                }
                long deadline = System.nanoTime() + SLICE_NANOS;
                do {
                    Task task;
                    synchronized (queue) {
                        task = queue.pollFirst();
                    }
                    if (task == null) {
                        break;
                    }
                    try {
                        task.work().accept(resolver);
                    } catch (RuntimeException e) {
                        M0DevTools.LOGGER.warn("Structure search failed for {}: {}", task.cell(), e.toString());
                        results.put(task.cell(), List.of());
                    }
                    queued.remove(task.cell());
                } while (System.nanoTime() < deadline);
            } finally {
                busy = false;
            }
        });
    }

    /** Drops what is still waiting, when the map is closed. */
    void cancel() {
        synchronized (queue) {
            queue.clear();
            queued.clear();
        }
    }
}
