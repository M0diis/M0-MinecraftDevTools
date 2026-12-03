package me.m0dii.modules.worldedit;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Brush and tool operations. The client stores which item carries which brush or tool and sends the spec with the
 * aimed block on every use, so these run statelessly: {@code brush <type> ...} and {@code tool.<name> ...}.
 */
final class WorldEditBrushOps {
    static final List<String> BRUSH_TYPES = List.of("sphere", "cylinder", "clipboard", "smooth", "gravity", "surface",
            "paint", "flatten", "extinguish");
    static final List<String> TOOL_TYPES = List.of("tree", "deltree", "repl", "flood", "info", "lrbuild", "farwand", "navwand");

    private WorldEditBrushOps() {
    }

    static void register() {
        WorldEditOps.register("brush", WorldEditBrushOps::brush);
        WorldEditOps.register("tool.set", WorldEditBrushOps::toolSet);
        WorldEditOps.register("tool.flood", WorldEditBrushOps::toolFlood);
        WorldEditOps.register("tool.tree", WorldEditBrushOps::toolTree);
        WorldEditOps.register("tool.deltree", WorldEditBrushOps::toolDeltree);
        WorldEditOps.register("tool.info", WorldEditBrushOps::toolInfo);
    }

    private static void requireAim(WorldEditOps.Ctx ctx) {
        if (!ctx.payload.hasAim()) {
            throw new IllegalArgumentException("Aim at a block.");
        }
    }

    // ------------------------------------------------------------------ brushes

    private static void brush(WorldEditOps.Ctx ctx) throws CommandSyntaxException {
        requireAim(ctx);
        String type = ctx.word("brush type");
        BlockPos at = ctx.anchor();
        switch (type) {
            case "sphere" -> {
                WorldEditBlockTarget pattern = ctx.pattern(ctx.word("sphere <pattern> [radius]"));
                double radius = radius(ctx.number("radius", 3));
                int r = (int) Math.ceil(radius);
                for (int x = -r; x <= r; x++) for (int y = -r; y <= r; y++) for (int z = -r; z <= r; z++) {
                    double d = x * x + y * y + z * z;
                    if (d <= radius * radius && (!ctx.flag('h') || d > (radius - 1) * (radius - 1))) {
                        ctx.put(at.offset(x, y, z), pattern);
                    }
                }
            }
            case "cylinder" -> {
                WorldEditBlockTarget pattern = ctx.pattern(ctx.word("cylinder <pattern> [radius] [height]"));
                double radius = radius(ctx.number("radius", 3));
                int height = Math.max(1, Math.min(256, ctx.integer("height", 1)));
                int r = (int) Math.ceil(radius);
                for (int x = -r; x <= r; x++) for (int z = -r; z <= r; z++) {
                    double d = x * x + z * z;
                    if (d <= radius * radius && (!ctx.flag('h') || d > (radius - 1) * (radius - 1))) {
                        for (int y = 0; y < height; y++) ctx.put(at.offset(x, y, z), pattern);
                    }
                }
            }
            case "surface", "paint" -> {
                WorldEditBlockTarget pattern = ctx.pattern(ctx.word(type + " <pattern> [radius]"));
                double radius = radius(ctx.number("radius", 3));
                double density = type.equals("paint") ? Math.max(1, Math.min(100, ctx.number("density", 50))) : 100;
                int r = (int) Math.ceil(radius);
                for (int x = -r; x <= r; x++) for (int y = -r; y <= r; y++) for (int z = -r; z <= r; z++) {
                    BlockPos p = at.offset(x, y, z);
                    if (x * x + y * y + z * z <= radius * radius && !ctx.air(p) && ctx.air(p.above())
                            && ctx.random.nextDouble() * 100 < density) {
                        ctx.put(p, pattern);
                    }
                }
            }
            case "flatten" -> {
                double radius = radius(ctx.number("radius", 5));
                int r = (int) Math.ceil(radius);
                for (int x = -r; x <= r; x++) for (int z = -r; z <= r; z++) {
                    if (x * x + z * z > radius * radius) continue;
                    BlockPos column = at.offset(x, 0, z);
                    for (int y = at.getY() + 1; y <= at.getY() + r; y++) {
                        BlockPos p = new BlockPos(column.getX(), y, column.getZ());
                        if (!ctx.air(p)) ctx.put(p, Blocks.AIR.defaultBlockState());
                    }
                    BlockState fill = ctx.state(at);
                    for (int y = at.getY(); y >= at.getY() - r; y--) {
                        BlockPos p = new BlockPos(column.getX(), y, column.getZ());
                        if (ctx.air(p)) ctx.put(p, fill); else break;
                    }
                }
            }
            case "extinguish" -> {
                double radius = radius(ctx.number("radius", 5));
                int r = (int) Math.ceil(radius);
                for (int x = -r; x <= r; x++) for (int y = -r; y <= r; y++) for (int z = -r; z <= r; z++) {
                    BlockPos p = at.offset(x, y, z);
                    if (x * x + y * y + z * z <= radius * radius && ctx.state(p).is(Blocks.FIRE)) {
                        ctx.put(p, Blocks.AIR.defaultBlockState());
                    }
                }
            }
            case "gravity" -> gravity(ctx, at, radius(ctx.number("radius", 5)));
            case "smooth" -> smooth(ctx, at, radius(ctx.number("radius", 5)), Math.max(1, Math.min(16, ctx.integer("iterations", 1))));
            default -> throw new IllegalArgumentException("Brushes: " + String.join(", ", BRUSH_TYPES));
        }
        ctx.commit("brush " + type);
    }

    private static double radius(double value) {
        if (value < 1 || value > 64) {
            throw new IllegalArgumentException("Brush radius must be 1-64.");
        }
        return value;
    }

    private static void gravity(WorldEditOps.Ctx ctx, BlockPos at, double radius) {
        int r = (int) Math.ceil(radius);
        int lo = Math.max(ctx.world.getMinY(), at.getY() - r);
        int hi = Math.min(ctx.world.getMaxY() - 1, at.getY() + r);
        for (int x = -r; x <= r; x++) for (int z = -r; z <= r; z++) {
            if (x * x + z * z > radius * radius) continue;
            int cx = at.getX() + x;
            int cz = at.getZ() + z;
            List<WorldEditBlockSnapshot> blocks = new ArrayList<>();
            for (int y = lo; y <= hi; y++) {
                BlockPos p = new BlockPos(cx, y, cz);
                if (!ctx.air(p)) blocks.add(WorldEditBlockSnapshot.capture(ctx.world, p));
            }
            for (int y = lo; y <= hi; y++) {
                int index = y - lo;
                BlockPos p = new BlockPos(cx, y, cz);
                if (index < blocks.size()) {
                    if (!blocks.get(index).matches(ctx.world, p)) ctx.put(p, blocks.get(index));
                } else if (!ctx.air(p)) {
                    ctx.put(p, Blocks.AIR.defaultBlockState());
                }
            }
        }
    }

    private static void smooth(WorldEditOps.Ctx ctx, BlockPos at, double radius, int iterations) {
        int r = (int) Math.ceil(radius);
        int size = r * 2 + 1;
        int floor = at.getY() - r - 1;
        double[][] height = new double[size][size];
        int[][] original = new int[size][size];
        BlockState[][] top = new BlockState[size][size];
        for (int i = 0; i < size; i++) for (int j = 0; j < size; j++) {
            int x = at.getX() - r + i;
            int z = at.getZ() - r + j;
            int y = floor;
            for (int yy = at.getY() + r; yy > floor; yy--) {
                if (!ctx.air(new BlockPos(x, yy, z))) { y = yy; break; }
            }
            original[i][j] = y;
            height[i][j] = y;
            top[i][j] = y > floor ? ctx.state(new BlockPos(x, y, z)) : Blocks.STONE.defaultBlockState();
        }
        for (int it = 0; it < iterations; it++) {
            double[][] next = new double[size][size];
            for (int i = 0; i < size; i++) for (int j = 0; j < size; j++) {
                double sum = 0;
                int n = 0;
                for (int di = -1; di <= 1; di++) for (int dj = -1; dj <= 1; dj++) {
                    int ni = i + di;
                    int nj = j + dj;
                    if (ni >= 0 && nj >= 0 && ni < size && nj < size) { sum += height[ni][nj]; n++; }
                }
                next[i][j] = sum / n;
            }
            height = next;
        }
        for (int i = 0; i < size; i++) for (int j = 0; j < size; j++) {
            int dx = i - r;
            int dz = j - r;
            if (dx * dx + dz * dz > radius * radius) continue;
            int x = at.getX() + dx;
            int z = at.getZ() + dz;
            int now = (int) Math.round(height[i][j]);
            for (int y = original[i][j] + 1; y <= now; y++) ctx.put(new BlockPos(x, y, z), top[i][j]);
            for (int y = now + 1; y <= original[i][j]; y++) ctx.put(new BlockPos(x, y, z), Blocks.AIR.defaultBlockState());
        }
    }

    // -------------------------------------------------------------------- tools

    private static void toolSet(WorldEditOps.Ctx ctx) throws CommandSyntaxException {
        requireAim(ctx);
        ctx.put(ctx.anchor(), ctx.pattern(ctx.word("<pattern>")));
        ctx.commit("tool");
    }

    private static void toolFlood(WorldEditOps.Ctx ctx) throws CommandSyntaxException {
        requireAim(ctx);
        WorldEditBlockTarget pattern = ctx.pattern(ctx.word("flood <pattern> [radius]"));
        int radius = Math.max(1, Math.min(64, ctx.integer("radius", 5)));
        BlockPos start = ctx.anchor();
        BlockState origin = ctx.state(start);
        ArrayDeque<BlockPos> queue = new ArrayDeque<>();
        Set<BlockPos> seen = new HashSet<>();
        queue.add(start);
        seen.add(start);
        while (!queue.isEmpty()) {
            BlockPos p = queue.poll();
            ctx.put(p, pattern);
            for (Direction d : Direction.values()) {
                BlockPos n = p.relative(d);
                if (n.distSqr(start) <= radius * radius && ctx.state(n) == origin && seen.add(n)) queue.add(n);
            }
        }
        ctx.commit("tool flood");
    }

    private static void toolTree(WorldEditOps.Ctx ctx) {
        requireAim(ctx);
        String type = ctx.word("tree [type]", "oak");
        var feature = WorldEditGenerationOps.feature(ctx, type);
        BlockPos base = ctx.anchor().above();
        ctx.direct("tool tree", base.offset(-10, -1, -10), base.offset(10, 32, 10), () ->
                feature.place(ctx.world, ctx.world.getChunkSource().getGenerator(), ctx.world.getRandom(), base));
    }

    private static void toolDeltree(WorldEditOps.Ctx ctx) {
        requireAim(ctx);
        BlockPos start = ctx.anchor();
        ArrayDeque<BlockPos> queue = new ArrayDeque<>();
        Set<BlockPos> seen = new HashSet<>();
        queue.add(start);
        seen.add(start);
        while (!queue.isEmpty() && seen.size() < 4000) {
            BlockPos p = queue.poll();
            BlockState s = ctx.state(p);
            if (!s.is(BlockTags.LOGS) && !s.is(BlockTags.LEAVES)) continue;
            ctx.put(p, Blocks.AIR.defaultBlockState());
            for (int dx = -1; dx <= 1; dx++) for (int dy = -1; dy <= 1; dy++) for (int dz = -1; dz <= 1; dz++) {
                BlockPos n = p.offset(dx, dy, dz);
                if (Math.abs(n.getX() - start.getX()) <= 16 && Math.abs(n.getZ() - start.getZ()) <= 16 && seen.add(n)) queue.add(n);
            }
        }
        if (ctx.planSize() == 0) {
            throw new IllegalArgumentException("That is not a tree.");
        }
        ctx.commit("tool deltree");
    }

    private static void toolInfo(WorldEditOps.Ctx ctx) {
        requireAim(ctx);
        BlockPos p = ctx.anchor();
        BlockState s = ctx.state(p);
        StringBuilder props = new StringBuilder();
        for (var property : s.getProperties()) {
            props.append(props.isEmpty() ? "" : ",").append(property.getName()).append('=').append(s.getValue(property));
        }
        ctx.say(net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(s.getBlock())
                + (props.isEmpty() ? "" : "[" + props + "]") + " at " + p.toShortString());
    }
}
