package me.m0dii.modules.worldedit;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.AABB;

import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Terrain and utility operations: overlay, naturalize, smooth, drain, snow, fill, count, butcher and navigation. */
final class WorldEditTerrainOps {
    private WorldEditTerrainOps() {
    }

    static void register() {
        WorldEditOps.register("clear", WorldEditTerrainOps::clear);
        WorldEditOps.register("overlay", WorldEditTerrainOps::overlay);
        WorldEditOps.register("naturalize", WorldEditTerrainOps::naturalize);
        WorldEditOps.register("smooth", WorldEditTerrainOps::smooth);
        WorldEditOps.register("drain", WorldEditTerrainOps::drain);
        WorldEditOps.register("fixwater", ctx -> fixFluid(ctx, true));
        WorldEditOps.register("fixlava", ctx -> fixFluid(ctx, false));
        WorldEditOps.register("snow", WorldEditTerrainOps::snow);
        WorldEditOps.register("thaw", WorldEditTerrainOps::thaw);
        WorldEditOps.register("green", WorldEditTerrainOps::green);
        WorldEditOps.register("removeabove", ctx -> removeVertical(ctx, true));
        WorldEditOps.register("removebelow", ctx -> removeVertical(ctx, false));
        WorldEditOps.register("removenear", WorldEditTerrainOps::removeNear);
        WorldEditOps.register("replacenear", WorldEditTerrainOps::replaceNear);
        WorldEditOps.register("fill", ctx -> fill(ctx, false));
        WorldEditOps.register("fillr", ctx -> fill(ctx, true));
        WorldEditOps.register("count", WorldEditTerrainOps::count);
        WorldEditOps.register("distr", WorldEditTerrainOps::distr);
        WorldEditOps.register("butcher", WorldEditTerrainOps::butcher);
        WorldEditOps.register("remove", WorldEditTerrainOps::removeEntities);
        WorldEditOps.register("ascend", ctx -> vertical(ctx, true));
        WorldEditOps.register("descend", ctx -> vertical(ctx, false));
        WorldEditOps.register("ceil", WorldEditTerrainOps::ceil);
        WorldEditOps.register("thru", WorldEditTerrainOps::thru);
        WorldEditOps.register("jumpto", WorldEditTerrainOps::jumpto);
        WorldEditOps.register("up", WorldEditTerrainOps::up);
        WorldEditOps.register("unstuck", WorldEditTerrainOps::unstuck);
    }

    private static boolean isWater(BlockState s) {
        return s.getFluidState().is(Fluids.WATER) || s.getFluidState().is(Fluids.FLOWING_WATER);
    }

    private static boolean isLava(BlockState s) {
        return s.getFluidState().is(Fluids.LAVA) || s.getFluidState().is(Fluids.FLOWING_LAVA);
    }

    private static boolean solid(WorldEditOps.Ctx ctx, BlockPos pos) {
        BlockState s = ctx.state(pos);
        return !s.isAir() && !isWater(s);
    }

    /** Highest solid block in a column within [minY, maxY], or Integer.MIN_VALUE. */
    private static int top(WorldEditOps.Ctx ctx, int x, int z, int minY, int maxY) {
        for (int y = maxY; y >= minY; y--) {
            if (solid(ctx, new BlockPos(x, y, z))) {
                return y;
            }
        }
        return Integer.MIN_VALUE;
    }

    private static void validate(WorldEditOps.Ctx ctx, WorldEditSelection b) {
        WorldEditLimits.validate(List.of(b), ctx.world.getMinY(), ctx.world.getMaxY());
    }

    private static int radiusArg(WorldEditOps.Ctx ctx, String name, int fallback, int max) {
        return Math.max(1, Math.min(max, ctx.integer(name, fallback)));
    }

    /** Empties the selection; the second half of {@code //cut}. */
    private static void clear(WorldEditOps.Ctx ctx) {
        WorldEditRegionMask region = ctx.region();
        validate(ctx, region.bounds());
        region.forEach(p -> {
            if (!ctx.air(p)) {
                ctx.put(p, Blocks.AIR.defaultBlockState());
            }
        });
        ctx.commit("//cut");
    }

    // -------------------------------------------------------- region terrain

    private static void overlay(WorldEditOps.Ctx ctx) throws CommandSyntaxException {
        WorldEditBlockTarget pattern = ctx.pattern(ctx.word("//overlay <pattern>"));
        WorldEditRegionMask region = ctx.region();
        WorldEditSelection b = region.bounds();
        validate(ctx, b);
        for (int x = b.min().getX(); x <= b.max().getX(); x++) {
            for (int z = b.min().getZ(); z <= b.max().getZ(); z++) {
                int y = top(ctx, x, z, b.min().getY(), b.max().getY());
                if (y != Integer.MIN_VALUE && region.contains(x, y, z) && y + 1 < ctx.world.getMaxY()) {
                    ctx.put(new BlockPos(x, y + 1, z), pattern);
                }
            }
        }
        ctx.commit("//overlay");
    }

    private static void naturalize(WorldEditOps.Ctx ctx) {
        WorldEditRegionMask region = ctx.region();
        WorldEditSelection b = region.bounds();
        validate(ctx, b);
        for (int x = b.min().getX(); x <= b.max().getX(); x++) {
            for (int z = b.min().getZ(); z <= b.max().getZ(); z++) {
                int y = top(ctx, x, z, b.min().getY(), b.max().getY());
                for (int depth = 0; y != Integer.MIN_VALUE && y - depth >= b.min().getY(); depth++) {
                    BlockPos pos = new BlockPos(x, y - depth, z);
                    if (!region.contains(pos) || !solid(ctx, pos)) {
                        break;
                    }
                    ctx.put(pos, (depth == 0 ? Blocks.GRASS_BLOCK : depth <= 3 ? Blocks.DIRT : Blocks.STONE).defaultBlockState());
                }
            }
        }
        ctx.commit("//naturalize");
    }

    private static void smooth(WorldEditOps.Ctx ctx) throws CommandSyntaxException {
        int iterations = Math.max(1, Math.min(32, ctx.integer("iterations", 1)));
        WorldEditMasks.Mask only = ctx.hasMore() ? ctx.mask(ctx.word("mask")) : null;
        WorldEditRegionMask region = ctx.region();
        WorldEditSelection b = region.bounds();
        validate(ctx, b);
        int sx = b.sizeX();
        int sz = b.sizeZ();
        int floor = b.min().getY() - 1;
        int[][] original = new int[sx][sz];
        double[][] height = new double[sx][sz];
        BlockState[][] topState = new BlockState[sx][sz];
        for (int i = 0; i < sx; i++) {
            for (int j = 0; j < sz; j++) {
                int x = b.min().getX() + i;
                int z = b.min().getZ() + j;
                int y = floor;
                for (int yy = b.max().getY(); yy > floor; yy--) {
                    BlockPos p = new BlockPos(x, yy, z);
                    if (solid(ctx, p) && (only == null || only.test(ctx.world, p))) {
                        y = yy;
                        break;
                    }
                }
                original[i][j] = y;
                height[i][j] = y;
                topState[i][j] = y > floor ? ctx.state(new BlockPos(x, y, z)) : Blocks.STONE.defaultBlockState();
            }
        }
        for (int it = 0; it < iterations; it++) {
            double[][] next = new double[sx][sz];
            for (int i = 0; i < sx; i++) {
                for (int j = 0; j < sz; j++) {
                    double sum = 0;
                    int n = 0;
                    for (int di = -1; di <= 1; di++) {
                        for (int dj = -1; dj <= 1; dj++) {
                            int ni = i + di;
                            int nj = j + dj;
                            if (ni >= 0 && nj >= 0 && ni < sx && nj < sz) {
                                sum += height[ni][nj];
                                n++;
                            }
                        }
                    }
                    next[i][j] = sum / n;
                }
            }
            height = next;
        }
        for (int i = 0; i < sx; i++) {
            for (int j = 0; j < sz; j++) {
                int x = b.min().getX() + i;
                int z = b.min().getZ() + j;
                int old = original[i][j];
                int now = (int) Math.round(height[i][j]);
                for (int y = old + 1; y <= now && y <= b.max().getY(); y++) {
                    if (region.contains(x, y, z)) {
                        ctx.put(new BlockPos(x, y, z), topState[i][j]);
                    }
                }
                for (int y = now + 1; y <= old; y++) {
                    if (region.contains(x, y, z)) {
                        ctx.put(new BlockPos(x, y, z), Blocks.AIR.defaultBlockState());
                    }
                }
            }
        }
        ctx.commit("//smooth");
    }

    // ----------------------------------------------------------------- fluids

    private static void drain(WorldEditOps.Ctx ctx) {
        int radius = radiusArg(ctx, "radius", 10, 64);
        BlockPos c = ctx.anchor();
        for (BlockPos p : BlockPos.betweenClosed(c.offset(-radius, -radius, -radius), c.offset(radius, radius, radius))) {
            if (p.distSqr(c) > radius * radius) {
                continue;
            }
            BlockState s = ctx.state(p);
            if (isWater(s)) {
                if (s.hasProperty(BlockStateProperties.WATERLOGGED)) {
                    if (ctx.flag('w')) {
                        ctx.put(p, s.setValue(BlockStateProperties.WATERLOGGED, false));
                    }
                } else {
                    ctx.put(p, Blocks.AIR.defaultBlockState());
                }
            } else if (ctx.flag('l') && isLava(s)) {
                ctx.put(p, Blocks.AIR.defaultBlockState());
            }
        }
        ctx.commit("//drain");
    }

    /** Turns flowing fluid within the radius into still source blocks. */
    private static void fixFluid(WorldEditOps.Ctx ctx, boolean water) {
        int radius = radiusArg(ctx, "radius", 10, 64);
        BlockPos c = ctx.anchor();
        var block = water ? Blocks.WATER : Blocks.LAVA;
        for (BlockPos p : BlockPos.betweenClosed(c.offset(-radius, -radius, -radius), c.offset(radius, radius, radius))) {
            if (p.distSqr(c) > radius * radius) {
                continue;
            }
            BlockState s = ctx.state(p);
            if (s.getBlock() == block && !s.getFluidState().isSource()) {
                ctx.put(p, block.defaultBlockState());
            }
        }
        ctx.commit(water ? "//fixwater" : "//fixlava");
    }

    // ------------------------------------------------------- surface painters

    private static int surfaceY(WorldEditOps.Ctx ctx, int x, int z) {
        return ctx.world.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z) - 1;
    }

    private static void snow(WorldEditOps.Ctx ctx) {
        int size = radiusArg(ctx, "size", 10, 100);
        BlockPos c = ctx.anchor();
        for (int dx = -size; dx <= size; dx++) {
            for (int dz = -size; dz <= size; dz++) {
                if (dx * dx + dz * dz > size * size) {
                    continue;
                }
                int x = c.getX() + dx;
                int z = c.getZ() + dz;
                if (!ctx.world.hasChunk(x >> 4, z >> 4)) {
                    continue;
                }
                BlockPos ground = new BlockPos(x, surfaceY(ctx, x, z), z);
                BlockState s = ctx.state(ground);
                if (isWater(s) && s.getFluidState().isSource()) {
                    ctx.put(ground, Blocks.ICE.defaultBlockState());
                } else if (!s.isAir() && ctx.air(ground.above()) && !s.is(Blocks.SNOW) && !s.is(Blocks.ICE)) {
                    ctx.put(ground.above(), Blocks.SNOW.defaultBlockState());
                }
            }
        }
        ctx.commit("//snow");
    }

    private static void thaw(WorldEditOps.Ctx ctx) {
        int size = radiusArg(ctx, "size", 10, 100);
        BlockPos c = ctx.anchor();
        for (BlockPos p : BlockPos.betweenClosed(c.offset(-size, -size, -size), c.offset(size, size, size))) {
            if (p.distSqr(c) > size * size) {
                continue;
            }
            BlockState s = ctx.state(p);
            if (s.is(Blocks.SNOW) || s.is(Blocks.SNOW_BLOCK) || s.is(Blocks.POWDER_SNOW)) {
                ctx.put(p, Blocks.AIR.defaultBlockState());
            } else if (s.is(Blocks.ICE)) {
                ctx.put(p, Blocks.WATER.defaultBlockState());
            }
        }
        ctx.commit("//thaw");
    }

    private static void green(WorldEditOps.Ctx ctx) {
        int size = radiusArg(ctx, "size", 10, 100);
        BlockPos c = ctx.anchor();
        for (BlockPos p : BlockPos.betweenClosed(c.offset(-size, -size, -size), c.offset(size, size, size))) {
            if (p.distSqr(c) > size * size) {
                continue;
            }
            BlockState s = ctx.state(p);
            if ((s.is(Blocks.DIRT) || (ctx.flag('f') && s.is(Blocks.COARSE_DIRT)))
                    && (ctx.air(p.above()) || !ctx.state(p.above()).canOcclude())) {
                ctx.put(p, Blocks.GRASS_BLOCK.defaultBlockState());
            }
        }
        ctx.commit("//green");
    }

    // ---------------------------------------------------------- remove/replace

    private static void removeVertical(WorldEditOps.Ctx ctx, boolean above) {
        int size = radiusArg(ctx, "size", 1, 64);
        int height = ctx.integer("height", -1);
        BlockPos c = ctx.anchor();
        int from = c.getY();
        int limit = height < 0 ? (above ? ctx.world.getMaxY() - 1 : ctx.world.getMinY())
                : (above ? from + height - 1 : from - height + 1);
        int lo = Math.min(from, limit);
        int hi = Math.max(from, limit);
        int half = size - 1;
        for (int x = c.getX() - half; x <= c.getX() + half; x++) {
            for (int z = c.getZ() - half; z <= c.getZ() + half; z++) {
                for (int y = lo; y <= hi; y++) {
                    BlockPos p = new BlockPos(x, y, z);
                    if (!ctx.air(p)) {
                        ctx.put(p, Blocks.AIR.defaultBlockState());
                    }
                }
            }
        }
        ctx.commit(above ? "//removeabove" : "//removebelow");
    }

    private static void removeNear(WorldEditOps.Ctx ctx) throws CommandSyntaxException {
        WorldEditMasks.Mask mask = ctx.mask(ctx.word("//removenear <mask> [size]"));
        int size = radiusArg(ctx, "size", 50, 64);
        BlockPos c = ctx.anchor();
        for (BlockPos p : BlockPos.betweenClosed(c.offset(-size, -size, -size), c.offset(size, size, size))) {
            if (mask.test(ctx.world, p)) {
                ctx.put(p, Blocks.AIR.defaultBlockState());
            }
        }
        ctx.commit("//removenear");
    }

    private static void replaceNear(WorldEditOps.Ctx ctx) throws CommandSyntaxException {
        int size = Math.max(1, Math.min(64, ctx.integer("size")));
        WorldEditMasks.Mask from = ctx.mask(ctx.word("//replacenear <size> <from-mask> <pattern>"));
        WorldEditBlockTarget to = ctx.pattern(ctx.word("//replacenear <size> <from-mask> <pattern>"));
        BlockPos c = ctx.anchor();
        for (BlockPos p : BlockPos.betweenClosed(c.offset(-size, -size, -size), c.offset(size, size, size))) {
            if (from.test(ctx.world, p)) {
                ctx.put(p, to);
            }
        }
        ctx.commit("//replacenear");
    }

    private static void fill(WorldEditOps.Ctx ctx, boolean recursive) throws CommandSyntaxException {
        WorldEditBlockTarget pattern = ctx.pattern(ctx.word("//fill <pattern> <radius> [depth]"));
        int radius = Math.max(1, Math.min(64, ctx.integer("radius")));
        int depth = recursive ? 256 : Math.max(1, ctx.integer("depth", 1));
        BlockPos start = ctx.anchor();
        ArrayDeque<BlockPos> queue = new ArrayDeque<>();
        Set<BlockPos> seen = new HashSet<>();
        queue.add(start);
        seen.add(start);
        while (!queue.isEmpty()) {
            BlockPos p = queue.poll();
            if (!ctx.air(p)) {
                continue;
            }
            ctx.put(p, pattern);
            for (Direction d : new Direction[]{Direction.NORTH, Direction.SOUTH, Direction.EAST, Direction.WEST, Direction.DOWN}) {
                BlockPos n = p.relative(d);
                int dx = n.getX() - start.getX();
                int dz = n.getZ() - start.getZ();
                if (dx * dx + dz * dz > radius * radius || start.getY() - n.getY() >= depth || n.getY() < ctx.world.getMinY()) {
                    continue;
                }
                if (seen.add(n)) {
                    queue.add(n);
                }
            }
        }
        ctx.commit(recursive ? "//fillr" : "//fill");
    }

    // ---------------------------------------------------------------- reports

    private static void count(WorldEditOps.Ctx ctx) throws CommandSyntaxException {
        WorldEditMasks.Mask mask = ctx.mask(ctx.word("//count <mask>"));
        WorldEditRegionMask region = ctx.region();
        validate(ctx, region.bounds());
        long[] n = {0};
        region.forEach(p -> {
            if (mask.test(ctx.world, p)) {
                n[0]++;
            }
        });
        ctx.say("Counted " + n[0] + " block(s).");
    }

    private static void distr(WorldEditOps.Ctx ctx) {
        WorldEditRegionMask region = ctx.region();
        validate(ctx, region.bounds());
        Map<String, Long> counts = new HashMap<>();
        long[] total = {0};
        region.forEach(p -> {
            counts.merge(BuiltInRegistries.BLOCK.getKey(ctx.state(p).getBlock()).toString(), 1L, Long::sum);
            total[0]++;
        });
        ctx.say("Block distribution (" + total[0] + " total):");
        counts.entrySet().stream().sorted(Map.Entry.<String, Long>comparingByValue().reversed()).limit(25).forEach(e ->
                ctx.say(String.format("%,d (%.2f%%) %s", e.getValue(), e.getValue() * 100.0 / total[0], e.getKey())));
    }

    // --------------------------------------------------------------- entities

    private static AABB around(BlockPos c, double r) {
        return new AABB(c.getX() - r, c.getY() - r, c.getZ() - r, c.getX() + r + 1, c.getY() + r + 1, c.getZ() + r + 1);
    }

    private static String typePath(Entity e) {
        return BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).getPath();
    }

    private static void butcher(WorldEditOps.Ctx ctx) {
        double radius = Math.max(1, Math.min(256, ctx.number("radius", 32)));
        int killed = 0;
        for (LivingEntity e : ctx.world.getEntitiesOfClass(LivingEntity.class, around(ctx.player.blockPosition(), radius))) {
            if (e instanceof ServerPlayer) {
                continue;
            }
            String path = typePath(e);
            boolean golem = path.contains("golem");
            boolean npc = path.contains("villager") || path.contains("wandering_trader");
            boolean kill = e instanceof Enemy || (ctx.flag('a') && e instanceof Animal)
                    || (ctx.flag('n') && npc) || (ctx.flag('g') && golem);
            if (kill && (!e.hasCustomName() || ctx.flag('t'))) {
                e.discard();
                killed++;
            }
        }
        ctx.say("Killed " + killed + " mob(s).");
    }

    private static void removeEntities(WorldEditOps.Ctx ctx) {
        String type = ctx.word("//remove <items|arrows|xp|boats|minecarts|tnt|frames|paintings> <radius>").toLowerCase();
        double radius = Math.max(1, Math.min(256, ctx.number("radius", 32)));
        String needle = switch (type) {
            case "items", "item" -> "item";
            case "arrows", "arrow" -> "arrow";
            case "xp", "exp" -> "experience_orb";
            case "boats" -> "boat";
            case "minecarts" -> "minecart";
            case "tnt" -> "tnt";
            case "frames" -> "item_frame";
            case "paintings" -> "painting";
            default -> throw new IllegalArgumentException("Types: items, arrows, xp, boats, minecarts, tnt, frames, paintings.");
        };
        int removed = 0;
        for (Entity e : ctx.world.getEntities((Entity) null, around(ctx.player.blockPosition(), radius), x -> !(x instanceof ServerPlayer))) {
            String key = typePath(e);
            boolean match = needle.equals("item") ? key.equals("item") : key.contains(needle);
            if (match) {
                e.discard();
                removed++;
            }
        }
        ctx.say("Removed " + removed + " entit" + (removed == 1 ? "y." : "ies."));
    }

    // -------------------------------------------------------------- navigation

    private static boolean passable(WorldEditOps.Ctx ctx, BlockPos p) {
        return ctx.state(p).getCollisionShape(ctx.world, p).isEmpty();
    }

    private static boolean standable(WorldEditOps.Ctx ctx, BlockPos feet) {
        return passable(ctx, feet) && passable(ctx, feet.above()) && !passable(ctx, feet.below());
    }

    private static void teleport(WorldEditOps.Ctx ctx, BlockPos feet) {
        ctx.player.teleportTo(feet.getX() + 0.5, feet.getY(), feet.getZ() + 0.5);
    }

    private static void vertical(WorldEditOps.Ctx ctx, boolean up) {
        int levels = Math.max(1, ctx.integer("levels", 1));
        BlockPos p = ctx.player.blockPosition();
        int found = 0;
        for (int y = p.getY() + (up ? 1 : -1); up ? y < ctx.world.getMaxY() - 1 : y > ctx.world.getMinY(); y += up ? 1 : -1) {
            BlockPos feet = new BlockPos(p.getX(), y, p.getZ());
            if (standable(ctx, feet) && ++found == levels) {
                teleport(ctx, feet);
                ctx.say(up ? "Ascended." : "Descended.");
                return;
            }
        }
        throw new IllegalArgumentException("No free spot " + (up ? "above" : "below") + ".");
    }

    private static void ceil(WorldEditOps.Ctx ctx) {
        BlockPos p = ctx.player.blockPosition();
        for (int y = p.getY() + 2; y < ctx.world.getMaxY(); y++) {
            BlockPos block = new BlockPos(p.getX(), y, p.getZ());
            if (!passable(ctx, block)) {
                teleport(ctx, block.below(2));
                ctx.say("Whoosh!");
                return;
            }
        }
        throw new IllegalArgumentException("No ceiling above you.");
    }

    private static void thru(WorldEditOps.Ctx ctx) {
        var look = ctx.player.getLookAngle();
        boolean inWall = false;
        for (int i = 1; i <= 128; i++) {
            BlockPos feet = BlockPos.containing(ctx.player.getEyePosition().add(look.scale(i))).below();
            boolean free = passable(ctx, feet) && passable(ctx, feet.above());
            if (!free) {
                inWall = true;
            }
            if (inWall && free) {
                teleport(ctx, feet);
                ctx.say("Whoosh!");
                return;
            }
        }
        throw new IllegalArgumentException("Nothing to pass through.");
    }

    private static void jumpto(WorldEditOps.Ctx ctx) {
        if (!ctx.payload.hasAim()) {
            throw new IllegalArgumentException("Look at a block to jump to.");
        }
        BlockPos feet = ctx.payload.aim().above();
        for (int i = 0; i < 4 && !(passable(ctx, feet) && passable(ctx, feet.above())); i++) {
            feet = feet.above();
        }
        teleport(ctx, feet);
        ctx.say("Poof!");
    }

    private static void up(WorldEditOps.Ctx ctx) {
        int blocks = Math.max(1, Math.min(256, ctx.integer("blocks")));
        BlockPos feet = ctx.player.blockPosition().above(blocks);
        if (feet.getY() >= ctx.world.getMaxY()) {
            throw new IllegalArgumentException("That is above the build height.");
        }
        // As in WorldEdit, a glass platform appears under you.
        ctx.put(feet.below(), Blocks.GLASS.defaultBlockState());
        ctx.commit("//up");
        teleport(ctx, feet);
    }

    private static void unstuck(WorldEditOps.Ctx ctx) {
        BlockPos p = ctx.player.blockPosition();
        for (int dy = 0; dy < 64; dy++) {
            for (int sign : new int[]{1, -1}) {
                BlockPos feet = p.above(dy * sign);
                if (feet.getY() > ctx.world.getMinY() && feet.getY() < ctx.world.getMaxY() - 1
                        && passable(ctx, feet) && passable(ctx, feet.above())) {
                    teleport(ctx, feet);
                    ctx.say("There you go.");
                    return;
                }
            }
        }
        throw new IllegalArgumentException("No free space found nearby.");
    }
}
