package me.m0dii.modules.worldedit;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;

import java.util.ArrayList;
import java.util.List;

/** Shape and procedural generators: pyramid, line, curve, generate, deform, revolve, hollow, center, forestgen, flora. */
final class WorldEditGenerationOps {
    private WorldEditGenerationOps() {
    }

    static void register() {
        WorldEditOps.register("pyramid", ctx -> pyramid(ctx, false));
        WorldEditOps.register("hpyramid", ctx -> pyramid(ctx, true));
        WorldEditOps.register("line", ctx -> line(ctx, false));
        WorldEditOps.register("curve", ctx -> line(ctx, true));
        WorldEditOps.register("generate", WorldEditGenerationOps::generate);
        WorldEditOps.register("deform", WorldEditGenerationOps::deform);
        WorldEditOps.register("revolve", WorldEditGenerationOps::revolve);
        WorldEditOps.register("hollow", WorldEditGenerationOps::hollow);
        WorldEditOps.register("center", WorldEditGenerationOps::center);
        WorldEditOps.register("forestgen", WorldEditGenerationOps::forestgen);
        WorldEditOps.register("flora", WorldEditGenerationOps::flora);
    }

    // ---------------------------------------------------------------- pyramid

    private static void pyramid(WorldEditOps.Ctx ctx, boolean hollow) throws Exception {
        WorldEditBlockTarget pattern = ctx.pattern(ctx.word("//" + (hollow ? "hpyramid" : "pyramid") + " <pattern> <size>"));
        int size = ctx.integer("size");
        if (size < 1 || size > 100) {
            throw new IllegalArgumentException("Pyramid size must be 1-100.");
        }
        BlockPos base = ctx.anchor();
        for (int layer = 0; layer < size; layer++) {
            int half = size - 1 - layer;
            for (int dx = -half; dx <= half; dx++) {
                for (int dz = -half; dz <= half; dz++) {
                    boolean edge = Math.abs(dx) == half || Math.abs(dz) == half;
                    if (!hollow || edge) {
                        ctx.put(base.offset(dx, layer, dz), pattern);
                    }
                }
            }
        }
        ctx.commit(hollow ? "//hpyramid" : "//pyramid");
    }

    // ------------------------------------------------------------- line/curve

    private static void line(WorldEditOps.Ctx ctx, boolean curve) throws Exception {
        WorldEditBlockTarget pattern = ctx.pattern(ctx.word("//" + (curve ? "curve" : "line") + " <pattern> [thickness]"));
        int thickness = ctx.integer("thickness", 0);
        List<BlockPos> points = new ArrayList<>();
        if (curve) {
            String shape = ctx.payload.selectionShape();
            int colon = shape.indexOf(':');
            if (colon < 0 || (!shape.startsWith("POLY") && !shape.startsWith("CONVEX"))) {
                throw new IllegalArgumentException("//curve needs a poly or convex selection; its points are the curve's control points.");
            }
            points = RegionPoints.parse(shape.substring(colon + 1));
            if (points.size() < 2) {
                throw new IllegalArgumentException("//curve needs at least 2 points.");
            }
        } else {
            if (!ctx.payload.hasSelection()) {
                throw new IllegalArgumentException("Select two points first.");
            }
            points.add(ctx.payload.min());
            points.add(ctx.payload.max());
        }
        List<BlockPos> path = curve ? catmullRom(points) : List.of(points.get(0), points.get(1));
        for (int i = 0; i + 1 < path.size(); i++) {
            drawLine(ctx, path.get(i), path.get(i + 1), thickness, pattern);
        }
        ctx.commit(curve ? "//curve" : "//line");
    }

    private static List<BlockPos> catmullRom(List<BlockPos> pts) {
        List<BlockPos> out = new ArrayList<>();
        for (int i = 0; i < pts.size() - 1; i++) {
            BlockPos p0 = pts.get(Math.max(0, i - 1));
            BlockPos p1 = pts.get(i);
            BlockPos p2 = pts.get(i + 1);
            BlockPos p3 = pts.get(Math.min(pts.size() - 1, i + 2));
            int steps = Math.max(4, (int) Math.ceil(Math.sqrt(p1.distSqr(p2))) * 2);
            for (int s = 0; s <= steps; s++) {
                double t = s / (double) steps;
                out.add(new BlockPos(
                        (int) Math.round(spline(p0.getX(), p1.getX(), p2.getX(), p3.getX(), t)),
                        (int) Math.round(spline(p0.getY(), p1.getY(), p2.getY(), p3.getY(), t)),
                        (int) Math.round(spline(p0.getZ(), p1.getZ(), p2.getZ(), p3.getZ(), t))));
            }
        }
        return out;
    }

    private static double spline(double a, double b, double c, double d, double t) {
        return 0.5 * ((2 * b) + (-a + c) * t + (2 * a - 5 * b + 4 * c - d) * t * t + (-a + 3 * b - 3 * c + d) * t * t * t);
    }

    private static void drawLine(WorldEditOps.Ctx ctx, BlockPos a, BlockPos b, int thickness, WorldEditBlockTarget pattern) {
        int dx = b.getX() - a.getX();
        int dy = b.getY() - a.getY();
        int dz = b.getZ() - a.getZ();
        int steps = Math.max(Math.abs(dx), Math.max(Math.abs(dy), Math.abs(dz)));
        for (int i = 0; i <= steps; i++) {
            double t = steps == 0 ? 0 : i / (double) steps;
            BlockPos center = new BlockPos(
                    (int) Math.round(a.getX() + dx * t), (int) Math.round(a.getY() + dy * t), (int) Math.round(a.getZ() + dz * t));
            if (thickness <= 1) {
                ctx.put(center, pattern);
                continue;
            }
            double radius = thickness / 2.0;
            int r = (int) Math.ceil(radius);
            for (int x = -r; x <= r; x++) {
                for (int y = -r; y <= r; y++) {
                    for (int z = -r; z <= r; z++) {
                        if (x * x + y * y + z * z <= radius * radius) {
                            ctx.put(center.offset(x, y, z), pattern);
                        }
                    }
                }
            }
        }
    }

    // --------------------------------------------------------- generate/deform

    private static final List<String> XYZ = List.of("x", "y", "z");

    private static void generate(WorldEditOps.Ctx ctx) throws Exception {
        WorldEditBlockTarget pattern = ctx.pattern(ctx.word("//generate [-hro] <pattern> <expression>"));
        WorldEditExpression expression = WorldEditExpression.compile(ctx.rest(), XYZ);
        WorldEditRegionMask region = ctx.region();
        WorldEditSelection b = region.bounds();
        Mapper mapper = new Mapper(b, ctx.flag('r'), ctx.flag('o'));
        validate(ctx, b);
        region.forEach(pos -> {
            if (ctx.flag('h') && !region.matchesSurface(pos, WorldEditRegionSurface.SHELL)) {
                return;
            }
            expression.set("x", mapper.x(pos.getX()));
            expression.set("y", mapper.y(pos.getY()));
            expression.set("z", mapper.z(pos.getZ()));
            if (expression.eval() > 0) {
                ctx.put(pos, pattern);
            }
        });
        ctx.commit("//generate");
    }

    private static void deform(WorldEditOps.Ctx ctx) {
        WorldEditExpression expression = WorldEditExpression.compile(ctx.rest(), XYZ);
        WorldEditRegionMask region = ctx.region();
        WorldEditSelection b = region.bounds();
        Mapper mapper = new Mapper(b, ctx.flag('r'), ctx.flag('o'));
        validate(ctx, b);
        region.forEach(pos -> {
            expression.set("x", mapper.x(pos.getX()));
            expression.set("y", mapper.y(pos.getY()));
            expression.set("z", mapper.z(pos.getZ()));
            expression.eval();
            BlockPos source = new BlockPos(
                    (int) Math.round(mapper.unx(expression.get("x"))),
                    (int) Math.round(mapper.uny(expression.get("y"))),
                    (int) Math.round(mapper.unz(expression.get("z"))));
            if (!source.equals(pos) && ctx.world.hasChunk(source.getX() >> 4, source.getZ() >> 4)) {
                ctx.put(pos, WorldEditBlockSnapshot.capture(ctx.world, source));
            }
        });
        ctx.commit("//deform");
    }

    /** Maps world coordinates to the expression's coordinates: -1..1 over the region, raw, or offset from the min corner. */
    private record Mapper(WorldEditSelection b, boolean raw, boolean offset) {
        double x(int v) { return map(v, b.min().getX(), b.sizeX()); }
        double y(int v) { return map(v, b.min().getY(), b.sizeY()); }
        double z(int v) { return map(v, b.min().getZ(), b.sizeZ()); }
        double unx(double v) { return unmap(v, b.min().getX(), b.sizeX()); }
        double uny(double v) { return unmap(v, b.min().getY(), b.sizeY()); }
        double unz(double v) { return unmap(v, b.min().getZ(), b.sizeZ()); }

        private double map(int v, int min, int size) {
            if (raw) return v;
            if (offset) return v - min;
            return size <= 1 ? 0 : (v - min) / (size - 1.0) * 2 - 1;
        }

        private double unmap(double v, int min, int size) {
            if (raw) return v;
            if (offset) return v + min;
            return size <= 1 ? min : (v + 1) / 2 * (size - 1.0) + min;
        }
    }

    private static void validate(WorldEditOps.Ctx ctx, WorldEditSelection b) {
        WorldEditLimits.validate(List.of(b), ctx.world.getMinY(), ctx.world.getMaxY());
    }

    // ------------------------------------------------------------------ revolve

    private static void revolve(WorldEditOps.Ctx ctx) {
        String axisText = ctx.word("//revolve [x|y|z] [angle]", "y").toLowerCase();
        int axis = switch (axisText) {
            case "x" -> 0;
            case "y" -> 1;
            case "z" -> 2;
            default -> throw new IllegalArgumentException("Axis must be x, y or z.");
        };
        double degrees = ctx.number("angle", 360);
        if (degrees <= 0 || degrees > 360) {
            throw new IllegalArgumentException("Angle must be 1-360.");
        }
        WorldEditRegionMask region = ctx.region();
        validate(ctx, region.bounds());
        BlockPos center = ctx.anchor();
        double total = Math.toRadians(degrees);
        region.forEach(pos -> {
            BlockState state = ctx.state(pos);
            if (state.isAir()) {
                return;
            }
            WorldEditBlockSnapshot snapshot = WorldEditBlockSnapshot.capture(ctx.world, pos);
            double u, v;
            switch (axis) {
                case 0 -> { u = pos.getY() - center.getY(); v = pos.getZ() - center.getZ(); }
                case 1 -> { u = pos.getX() - center.getX(); v = pos.getZ() - center.getZ(); }
                default -> { u = pos.getX() - center.getX(); v = pos.getY() - center.getY(); }
            }
            double radius = Math.hypot(u, v);
            double base = Math.atan2(v, u);
            int samples = radius < 0.5 ? 1 : (int) Math.ceil(total * radius * 2) + 1;
            for (int i = 0; i <= samples; i++) {
                double angle = base + total * i / Math.max(1, samples);
                double nu = Math.cos(angle) * radius;
                double nv = Math.sin(angle) * radius;
                BlockPos target = switch (axis) {
                    case 0 -> new BlockPos(pos.getX(), center.getY() + (int) Math.round(nu), center.getZ() + (int) Math.round(nv));
                    case 1 -> new BlockPos(center.getX() + (int) Math.round(nu), pos.getY(), center.getZ() + (int) Math.round(nv));
                    default -> new BlockPos(center.getX() + (int) Math.round(nu), center.getY() + (int) Math.round(nv), pos.getZ());
                };
                WorldEditBlockSnapshot placed = snapshot;
                if (axis == 1) {
                    int quarter = Math.floorMod((int) Math.round((angle - base) / (Math.PI / 2)), 4);
                    placed = snapshot.transformed(net.minecraft.world.level.block.Mirror.NONE, Rotation.values()[quarter]);
                }
                ctx.put(target, placed);
            }
        });
        ctx.commit("//revolve");
    }

    // ------------------------------------------------------------------- hollow

    private static void hollow(WorldEditOps.Ctx ctx) throws Exception {
        int thickness = Math.max(1, ctx.integer("thickness", 1));
        WorldEditBlockTarget pattern = ctx.hasMore() ? ctx.pattern(ctx.word("pattern")) : WorldEditBlockSnapshot.air();
        WorldEditRegionMask region = ctx.region();
        WorldEditSelection b = region.bounds();
        validate(ctx, b);
        int sx = b.sizeX(), sy = b.sizeY(), sz = b.sizeZ();
        int[] dist = new int[sx * sy * sz];
        java.util.ArrayDeque<int[]> queue = new java.util.ArrayDeque<>();
        java.util.Arrays.fill(dist, Integer.MAX_VALUE);
        for (int x = 0; x < sx; x++) for (int y = 0; y < sy; y++) for (int z = 0; z < sz; z++) {
            BlockPos pos = b.min().offset(x, y, z);
            boolean solid = region.contains(pos) && !ctx.state(pos).isAir();
            if (!solid) {
                dist[(x * sy + y) * sz + z] = 0;
                queue.add(new int[]{x, y, z});
            }
        }
        int[][] dirs = {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};
        while (!queue.isEmpty()) {
            int[] c = queue.poll();
            int d = dist[(c[0] * sy + c[1]) * sz + c[2]];
            for (int[] dir : dirs) {
                int nx = c[0] + dir[0], ny = c[1] + dir[1], nz = c[2] + dir[2];
                if (nx < 0 || ny < 0 || nz < 0 || nx >= sx || ny >= sy || nz >= sz) continue;
                int idx = (nx * sy + ny) * sz + nz;
                if (dist[idx] > d + 1) {
                    dist[idx] = d + 1;
                    queue.add(new int[]{nx, ny, nz});
                }
            }
        }
        // The edge of the selection counts as open air, as in WorldEdit.
        for (int x = 0; x < sx; x++) for (int y = 0; y < sy; y++) for (int z = 0; z < sz; z++) {
            int d = dist[(x * sy + y) * sz + z];
            int edge = Math.min(Math.min(Math.min(x, sx - 1 - x), Math.min(y, sy - 1 - y)), Math.min(z, sz - 1 - z)) + 1;
            if (Math.min(d, edge) > thickness) {
                BlockPos pos = b.min().offset(x, y, z);
                if (region.contains(pos)) ctx.put(pos, pattern);
            }
        }
        ctx.commit("//hollow");
    }

    // ------------------------------------------------------------------- center

    private static void center(WorldEditOps.Ctx ctx) throws Exception {
        WorldEditBlockTarget pattern = ctx.pattern(ctx.word("//center <pattern>"));
        WorldEditSelection b = ctx.region().bounds();
        int[] lo = {b.min().getX() + (b.sizeX() - 1) / 2, b.min().getY() + (b.sizeY() - 1) / 2, b.min().getZ() + (b.sizeZ() - 1) / 2};
        int[] hi = {b.min().getX() + b.sizeX() / 2, b.min().getY() + b.sizeY() / 2, b.min().getZ() + b.sizeZ() / 2};
        for (int x = lo[0]; x <= hi[0]; x++) for (int y = lo[1]; y <= hi[1]; y++) for (int z = lo[2]; z <= hi[2]; z++) {
            ctx.put(new BlockPos(x, y, z), pattern);
        }
        ctx.commit("//center");
    }

    // -------------------------------------------------------------- forest/flora

    private static void forestgen(WorldEditOps.Ctx ctx) {
        int size = Math.max(1, Math.min(40, ctx.integer("size", 10)));
        String type = ctx.word("type", "oak");
        double density = Math.max(0, Math.min(100, ctx.number("density", 5)));
        var feature = feature(ctx, type);
        BlockPos center = ctx.anchor();
        List<BlockPos> spots = new ArrayList<>();
        for (int dx = -size; dx <= size; dx++) {
            for (int dz = -size; dz <= size; dz++) {
                if (dx * dx + dz * dz > size * size || ctx.random.nextDouble() * 100 >= density) continue;
                int x = center.getX() + dx;
                int z = center.getZ() + dz;
                if (!ctx.world.hasChunk(x >> 4, z >> 4)) continue;
                int top = ctx.world.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
                BlockPos ground = new BlockPos(x, top - 1, z);
                BlockState below = ctx.state(ground);
                if (below.is(Blocks.GRASS_BLOCK) || below.is(Blocks.DIRT) || below.is(Blocks.PODZOL) || below.is(Blocks.COARSE_DIRT)) {
                    spots.add(new BlockPos(x, top, z));
                }
            }
        }
        if (spots.isEmpty()) {
            throw new IllegalArgumentException("No grass or dirt to plant on.");
        }
        BlockPos lo = new BlockPos(center.getX() - size - 8, spots.stream().mapToInt(BlockPos::getY).min().getAsInt() - 1, center.getZ() - size - 8);
        BlockPos hi = new BlockPos(center.getX() + size + 8, spots.stream().mapToInt(BlockPos::getY).max().getAsInt() + 32, center.getZ() + size + 8);
        ctx.direct("//forestgen", lo, hi, () -> {
            for (BlockPos spot : spots) {
                feature.place(ctx.world, ctx.world.getChunkSource().getGenerator(), ctx.world.getRandom(), spot);
            }
        });
    }

    /** Looks up a feature (tree) such as {@code oak} or {@code minecraft:birch}. */
    static net.minecraft.world.level.levelgen.feature.Feature feature(WorldEditOps.Ctx ctx, String type) {
        Identifier id = Identifier.tryParse(type.contains(":") ? type : "minecraft:" + type);
        var holder = id == null ? java.util.Optional.<net.minecraft.core.Holder.Reference<net.minecraft.world.level.levelgen.feature.Feature>>empty()
                : ctx.world.registryAccess().lookupOrThrow(Registries.FEATURE)
                .get(net.minecraft.resources.ResourceKey.create(Registries.FEATURE, id));
        return holder.map(net.minecraft.core.Holder.Reference::value).orElseThrow(() ->
                new IllegalArgumentException("Unknown tree/feature: " + type + " (try oak, birch, spruce, jungle_tree, acacia, dark_oak, cherry)."));
    }

    private static final String[] FLOWERS = {"dandelion", "poppy", "azure_bluet", "cornflower", "oxeye_daisy", "allium"};

    private static void flora(WorldEditOps.Ctx ctx) {
        double density = Math.max(0, Math.min(100, ctx.number("density", 10)));
        WorldEditRegionMask region = ctx.region();
        validate(ctx, region.bounds());
        region.forEach(pos -> {
            if (!ctx.state(pos).is(Blocks.GRASS_BLOCK) || !ctx.air(pos.above())
                    || ctx.random.nextDouble() * 100 >= density) {
                return;
            }
            BlockState plant = ctx.random.nextInt(4) == 0
                    ? net.minecraft.core.registries.BuiltInRegistries.BLOCK.getValue(Identifier.withDefaultNamespace(FLOWERS[ctx.random.nextInt(FLOWERS.length)])).defaultBlockState()
                    : Blocks.SHORT_GRASS.defaultBlockState();
            ctx.put(pos.above(), plant);
        });
        ctx.commit("//flora");
    }
}
