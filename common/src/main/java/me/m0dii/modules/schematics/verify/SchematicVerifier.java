package me.m0dii.modules.schematics.verify;

import me.m0dii.modules.schematics.Schematic;
import me.m0dii.modules.schematics.materials.MaterialList;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Compares a schematic with the world and reports what is right, what is missing and what is wrong, as totals, per
 * layer, per block type and block by block. Nothing here reads the game: the world is a function, so that the same
 * code serves the client's loaded chunks and tests.
 * <p>
 * A comparison is a {@link Run}, which can be stepped a few thousand blocks per tick so that checking a large build
 * never stalls the game.
 */
public final class SchematicVerifier {
    public enum Status {
        /** The block is as expected (or acceptable by the equivalence rules). */
        CORRECT,
        /** The schematic wants a block and the spot is empty (or holds something that is replaced by placing). */
        MISSING,
        /** A different block stands there. */
        WRONG_BLOCK,
        /** The right block, in the wrong state (facing, half, open...). */
        WRONG_STATE,
        /** The schematic wants air and something stands there. */
        EXTRA,
        /** The chunk is not loaded, so nothing can be said. */
        UNLOADED
    }

    /** The world around the placement, in schematic coordinates; {@code null} where it is not loaded. */
    @FunctionalInterface
    public interface World {
        @Nullable BlockState stateAt(int x, int y, int z);
    }

    /** One block that differs. {@code actual} is null for unloaded chunks. */
    public record Error(int x, int y, int z, Status status, BlockState expected, @Nullable BlockState actual) {
    }

    /** What the schematic holds of one block type and how much of it is right. */
    public record BlockLine(String block, long total, long correct, long missing, long wrong) {
    }

    public record Report(long total, long correct, long missing, long wrongBlock, long wrongState, long extra,
                         long unloaded, long[] layerTotal, long[] layerCorrect, List<BlockLine> blocks,
                         List<Error> errors, Map<String, Long> placedItems, boolean complete) {
        /** Share of the required (non-air) blocks that are right, 0 to 1. */
        public double progress() {
            return total <= 0 ? 1.0 : (double) correct / total;
        }

        public long wrong() {
            return wrongBlock + wrongState;
        }

        /** The first (lowest) layer that is not finished, or -1 when every layer is. */
        public int firstUnfinishedLayer() {
            for (int y = 0; y < layerTotal.length; y++) {
                if (layerCorrect[y] < layerTotal[y]) {
                    return y;
                }
            }
            return -1;
        }
    }

    private SchematicVerifier() {
    }

    public static Status classify(BlockState expected, @Nullable BlockState actual, BlockEquivalence equivalence) {
        if (actual == null) {
            return Status.UNLOADED;
        }
        if (equivalence.matches(expected, actual)) {
            return Status.CORRECT;
        }
        if (expected.isAir()) {
            return Status.EXTRA;
        }
        if (equivalence.sameBlock(expected.getBlock(), actual.getBlock())) {
            return Status.WRONG_STATE;
        }
        return actual.isAir() || actual.canBeReplaced() ? Status.MISSING : Status.WRONG_BLOCK;
    }

    /** Compares everything at once; for small schematics and tests. */
    public static Report verify(Schematic schematic, World world, BlockEquivalence equivalence, int maxErrors) {
        Run run = new Run(schematic, world, equivalence, maxErrors);
        run.step(Long.MAX_VALUE);
        return run.report();
    }

    /** A comparison in progress. Cells are visited bottom layer first, so partial results fill up from the ground. */
    public static final class Run {
        private final Schematic schematic;
        private final World world;
        private final BlockEquivalence equivalence;
        private final int maxErrors;
        private final long cells;
        private long next;

        private long total;
        private long correct;
        private long missing;
        private long wrongBlock;
        private long wrongState;
        private long extra;
        private long unloaded;
        private final long[] layerTotal;
        private final long[] layerCorrect;
        private final Map<net.minecraft.world.level.block.Block, long[]> perBlock = new HashMap<>();
        private final Map<BlockState, String> itemCache = new HashMap<>();
        private final Map<String, Long> placed = new TreeMap<>();
        private final List<Error> errors = new ArrayList<>();

        public Run(Schematic schematic, World world, BlockEquivalence equivalence, int maxErrors) {
            this.schematic = schematic;
            this.world = world;
            this.equivalence = equivalence;
            this.maxErrors = maxErrors;
            this.cells = (long) schematic.sizeX() * schematic.sizeY() * schematic.sizeZ();
            this.layerTotal = new long[schematic.sizeY()];
            this.layerCorrect = new long[schematic.sizeY()];
        }

        public boolean isDone() {
            return next >= cells;
        }

        /** How far the comparison is, 0 to 1. */
        public double fraction() {
            return cells == 0 ? 1.0 : (double) next / cells;
        }

        /** Compares up to {@code budget} more cells. */
        public void step(long budget) {
            int sizeX = schematic.sizeX();
            int sizeZ = schematic.sizeZ();
            long end = budget >= cells - next ? cells : next + budget;
            while (next < end) {
                long index = next++;
                int x = (int) (index % sizeX);
                int z = (int) (index / sizeX % sizeZ);
                int y = (int) (index / ((long) sizeX * sizeZ));
                BlockState expected = schematic.get(x, y, z);
                if (expected == null) {
                    continue;
                }
                visit(x, y, z, expected);
            }
        }

        private void visit(int x, int y, int z, BlockState expected) {
            boolean wanted = !expected.isAir();
            if (wanted) {
                total++;
                layerTotal[y]++;
            }
            BlockState actual = world.stateAt(x, y, z);
            Status status = classify(expected, actual, equivalence);
            long[] line = wanted ? perBlock.computeIfAbsent(expected.getBlock(), block -> new long[4]) : null;
            if (line != null) {
                line[0]++;
            }
            switch (status) {
                case CORRECT -> {
                    if (wanted) {
                        correct++;
                        layerCorrect[y]++;
                        line[1]++;
                        String item = itemCache.computeIfAbsent(expected, state -> {
                            String id = MaterialList.itemOf(state);
                            return id == null ? "" : id;
                        });
                        int amount = MaterialList.blockItemCount(expected);
                        if (!item.isEmpty() && amount > 0) {
                            placed.merge(item, (long) amount, Long::sum);
                        }
                    }
                    return;
                }
                case MISSING -> {
                    missing++;
                    line[2]++;
                }
                case WRONG_BLOCK -> {
                    wrongBlock++;
                    line[3]++;
                }
                case WRONG_STATE -> {
                    wrongState++;
                    line[3]++;
                }
                case EXTRA -> extra++;
                case UNLOADED -> unloaded++;
            }
            if (errors.size() < maxErrors) {
                errors.add(new Error(x, y, z, status, expected, actual));
            }
        }


        /** The results so far; complete once {@link #isDone()}. */
        public Report report() {
            List<BlockLine> lines = new ArrayList<>();
            perBlock.forEach((block, counts) -> lines.add(new BlockLine(BuiltInRegistries.BLOCK.getKey(block)
                    .toString(), counts[0], counts[1], counts[2], counts[3])));
            lines.sort((a, b) -> {
                long errorsA = a.total() - a.correct();
                long errorsB = b.total() - b.correct();
                return errorsA != errorsB ? Long.compare(errorsB, errorsA) : Long.compare(b.total(), a.total());
            });
            return new Report(total, correct, missing, wrongBlock, wrongState, extra, unloaded, layerTotal.clone(),
                    layerCorrect.clone(), lines, List.copyOf(errors), Map.copyOf(placed), isDone());
        }
    }
}
