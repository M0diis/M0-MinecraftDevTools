package me.m0dii.selftest;

import me.m0dii.modules.debugdraw.DebugDrawManager;
import me.m0dii.modules.worldedit.WorldEditClientOps;
import me.m0dii.modules.worldedit.WorldEditClipboard;
import me.m0dii.modules.worldedit.WorldEditFaceDrag;
import me.m0dii.modules.worldedit.WorldEditGizmo;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.function.BooleanSupplier;
import java.util.function.Predicate;

import static me.m0dii.selftest.SelfTest.await;
import static me.m0dii.selftest.SelfTest.chatLines;
import static me.m0dii.selftest.SelfTest.check;
import static me.m0dii.selftest.SelfTest.invoke;
import static me.m0dii.selftest.SelfTest.mc;
import static me.m0dii.selftest.SelfTest.pause;
import static me.m0dii.selftest.SelfTest.require;
import static me.m0dii.selftest.SelfTest.run;
import static me.m0dii.selftest.SelfTest.server;

/**
 * End-to-end checks of the WorldEdit module in a real client with an integrated server: every command is sent the way a
 * player sends it and the resulting blocks, chat lines and undo are checked. The test area is a stone platform at
 * y = 199 around (1000, 200, 1000); {@link #reset()} rebuilds it before every case.
 */
final class WorldEditSelfTest {
    private static final BlockPos O = new BlockPos(1000, 200, 1000);

    private WorldEditSelfTest() {
    }

    // ------------------------------------------------------------------ helpers

    private static BlockPos at(int x, int y, int z) {
        return O.offset(x, y, z);
    }

    private static BlockState block(int x, int y, int z) {
        return mc().level.getBlockState(at(x, y, z));
    }

    private static boolean is(int x, int y, int z, net.minecraft.world.level.block.Block expected) {
        return block(x, y, z).is(expected);
    }

    private static boolean air(int x, int y, int z) {
        return block(x, y, z).isAir();
    }

    private static void fill(int x1, int y1, int z1, int x2, int y2, int z2, String block) {
        BlockPos a = at(x1, y1, z1);
        BlockPos b = at(x2, y2, z2);
        server("fill %d %d %d %d %d %d %s".formatted(a.getX(), a.getY(), a.getZ(), b.getX(), b.getY(), b.getZ(), block));
    }

    private static void set(int x, int y, int z, String block) {
        BlockPos p = at(x, y, z);
        server("setblock %d %d %d %s".formatted(p.getX(), p.getY(), p.getZ(), block));
    }

    private static void select(int x1, int y1, int z1, int x2, int y2, int z2) {
        DebugDrawManager.setSelectionPos(false, at(x1, y1, z1));
        DebugDrawManager.setSelectionPos(true, at(x2, y2, z2));
    }

    private static void command(String command) {
        mc().player.connection.sendCommand(command);
    }

    private static long count(Predicate<BlockState> match, int x1, int y1, int z1, int x2, int y2, int z2) {
        long n = 0;
        for (BlockPos p : BlockPos.betweenClosed(at(x1, y1, z1), at(x2, y2, z2))) {
            if (match.test(mc().level.getBlockState(p))) {
                n++;
            }
        }
        return n;
    }

    private static boolean chat(String text) {
        return chatLines().stream().anyMatch(line -> line.contains(text));
    }

    private static long entities(String path) {
        long n = 0;
        for (Entity entity : mc().level.entitiesForRendering()) {
            if (net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType()).getPath().equals(path)) {
                n++;
            }
        }
        return n;
    }

    /** Rebuilds the platform, clears the air above it, and puts the player back at the origin. */
    private static void reset() {
        run("~we reset", () -> {
            fill(-16, -1, -16, 16, -1, 16, "minecraft:stone");
            // /fill is limited to 32768 blocks per command.
            fill(-16, 0, -16, 16, 15, 16, "minecraft:air");
            fill(-16, 16, -16, 16, 31, 16, "minecraft:air");
            fill(-16, 32, -16, 16, 45, 16, "minecraft:air");
            server("kill @e[type=!player]");
            server("tp @a %d.5 %d %d.5 0 0".formatted(O.getX(), O.getY(), O.getZ()));
            // The gizmo takes clicks aimed at its handles and //paste goes to it: only the gizmo cases want it up.
            command("gizmo cancel");
            command("sym off");
            command("/gmask");
            command("/limit off");
            command("mask");
            DebugDrawManager.clearSelectionPositions();
        });
        pause(10);
    }

    /** One case: reset, set up, send the command, wait for the check. */
    private static void test(String name, Runnable setup, String command, BooleanSupplier verify) {
        reset();
        run("~setup " + name, setup);
        pause(8);
        run("~send " + name, () -> command(command));
        await(name, verify);
    }

    /** Where the crosshair pointed when the brush or tool was used; the edit changes what the crosshair sees. */
    private static BlockPos clicked;

    private static BlockPos aim() {
        HitResult hit = mc().player.pick(128, 1.0F, false);
        require(hit instanceof BlockHitResult && hit.getType() == HitResult.Type.BLOCK, "crosshair misses");
        return ((BlockHitResult) hit).getBlockPos();
    }

    // --------------------------------------------------------------------- plan

    static void plan() {
        run("~we: fly to the test platform", () -> server("tp @a %d %d %d".formatted(O.getX(), O.getY() + 20, O.getZ())));
        pause(60);
        planPatternsAndMasks();
        planGeneration();
        planTerrain();
        planReports();
        planSession();
        planSymmetry();
        planNavigation();
        planBrushes();
        planTools();
        planGizmo();
        reset();
    }

    private static void planPatternsAndMasks() {
        test("//set takes a weighted pattern", () -> select(3, 0, 3, 12, 0, 12), "/set 50%stone,50%dirt",
                () -> count(s -> s.is(Blocks.STONE), 3, 0, 3, 12, 0, 12) > 20
                        && count(s -> s.is(Blocks.DIRT), 3, 0, 3, 12, 0, 12) > 20
                        && count(s -> s.isAir(), 3, 0, 3, 12, 0, 12) == 0);
        run("~undo pattern", () -> command("/undo"));
        await("//undo clears the pattern fill", () -> count(s -> !s.isAir(), 3, 0, 3, 12, 0, 12) == 0);

        test("//move -a leaves no copies where source and destination overlap", () -> {
            set(3, 0, 3, "minecraft:stone");
            set(5, 0, 3, "minecraft:stone");
            select(3, 0, 3, 5, 0, 3);
        }, "/move 1 east -a", () -> air(3, 0, 3) && is(4, 0, 3, Blocks.STONE) && air(5, 0, 3) && is(6, 0, 3, Blocks.STONE));

        test("//move takes a chest's items along", () -> {
            set(3, 0, 3, "minecraft:chest{Items:[{Slot:0b,id:\"minecraft:diamond\",count:5}]}");
            select(3, 0, 3, 3, 0, 3);
        }, "/move 3 east", () -> air(3, 0, 3) && is(6, 0, 3, Blocks.CHEST));
        pause(10);
        check("//move spills nothing on the ground", () -> entities("item") == 0);

        test("//replace takes a mask union", () -> {
            fill(3, 0, 3, 5, 0, 3, "minecraft:stone");
            fill(3, 0, 4, 5, 0, 4, "minecraft:dirt");
            fill(3, 0, 5, 5, 0, 5, "minecraft:sand");
            select(3, 0, 3, 5, 0, 5);
        }, "/replace stone,dirt gold_block",
                () -> count(s -> s.is(Blocks.GOLD_BLOCK), 3, 0, 3, 5, 0, 5) == 6
                        && count(s -> s.is(Blocks.SAND), 3, 0, 3, 5, 0, 5) == 3);

        test("//replace takes #existing and a pattern", () -> {
            fill(3, 0, 3, 5, 0, 3, "minecraft:stone");
            select(3, 0, 3, 5, 0, 4);
        }, "/replace #existing 50%glass,glass", () -> count(s -> s.is(Blocks.GLASS), 3, 0, 3, 5, 0, 5) == 3);

        test("//replace takes a negated mask", () -> {
            fill(3, 0, 3, 5, 0, 3, "minecraft:stone");
            fill(3, 0, 4, 5, 0, 4, "minecraft:dirt");
            select(3, 0, 3, 5, 0, 4);
        }, "/replace !stone gold_block", () -> count(s -> s.is(Blocks.GOLD_BLOCK), 3, 0, 3, 5, 0, 4) == 3
                && count(s -> s.is(Blocks.STONE), 3, 0, 3, 5, 0, 4) == 3);

        test("//replace takes an above-mask", () -> {
            fill(3, 0, 3, 5, 0, 3, "minecraft:stone");
            fill(3, 1, 3, 5, 1, 3, "minecraft:dirt");
            select(3, 1, 3, 5, 1, 3);
        }, "/replace >stone gold_block", () -> count(s -> s.is(Blocks.GOLD_BLOCK), 3, 1, 3, 5, 1, 3) == 3
                && count(s -> s.is(Blocks.STONE), 3, 0, 3, 5, 0, 3) == 3);
    }

    private static void planGeneration() {
        test("//pyramid builds a solid pyramid at the player", () -> {
        }, "/pyramid stone 4", () -> is(0, 3, 0, Blocks.STONE) && is(3, 0, 3, Blocks.STONE) && is(0, 1, 2, Blocks.STONE)
                && air(4, 0, 0) && air(3, 1, 0));
        run("~undo pyramid", () -> command("/undo"));
        await("//undo removes the pyramid", () -> air(0, 3, 0) && air(3, 0, 3));

        test("//hpyramid builds a hollow pyramid", () -> {
        }, "/hpyramid stone 5", () -> is(0, 4, 0, Blocks.STONE) && is(4, 0, 0, Blocks.STONE) && is(3, 1, 0, Blocks.STONE)
                && air(0, 1, 0) && air(0, 0, 0));

        test("//line draws between the selection corners", () -> select(2, 0, 2, 8, 0, 2), "/line stone",
                () -> is(2, 0, 2, Blocks.STONE) && is(5, 0, 2, Blocks.STONE) && is(8, 0, 2, Blocks.STONE) && air(5, 1, 2));

        test("//line takes a thickness", () -> select(2, 3, 2, 8, 3, 2), "/line glass 3",
                () -> is(5, 3, 2, Blocks.GLASS) && is(5, 4, 2, Blocks.GLASS) && is(5, 2, 2, Blocks.GLASS));

        reset();
        run("~curve points", () -> {
            command("/sel poly");
            BlockPos p = at(2, 2, 2);
            DebugDrawManager.setSelectionPos(false, p);
            DebugDrawManager.setSelectionPos(true, p.offset(6, 4, 0));
            DebugDrawManager.setSelectionPos(true, p.offset(12, 0, 6));
        });
        pause(8);
        run("~send curve", () -> command("/curve glass"));
        await("//curve passes through its control points", () -> is(2, 2, 2, Blocks.GLASS) && is(8, 6, 2, Blocks.GLASS)
                && is(14, 2, 8, Blocks.GLASS));
        run("~curve done", () -> command("/sel cuboid"));
        pause(5);

        test("//generate fills where the expression is true", () -> select(-5, 0, -5, 5, 10, 5),
                "/generate stone x*x + y*y + z*z < 0.3",
                () -> is(0, 5, 0, Blocks.STONE) && air(-5, 0, -5) && count(s -> s.is(Blocks.STONE), -5, 0, -5, 5, 10, 5) > 5);

        test("//generate -h keeps the shell only", () -> select(3, 0, 3, 9, 6, 9), "/generate -h stone 1",
                () -> is(3, 3, 3, Blocks.STONE) && air(6, 3, 6));

        test("//deform copies blocks from the transformed position", () -> {
            fill(3, 0, 3, 7, 0, 3, "minecraft:stone");
            select(3, 0, 3, 7, 0, 7);
        }, "/deform z=-1", () -> is(5, 0, 7, Blocks.STONE) && is(3, 0, 5, Blocks.STONE));

        test("//revolve turns a profile around the player", () -> {
            set(3, 0, 0, "minecraft:stone");
            select(3, 0, 0, 3, 0, 0);
        }, "/revolve y 360", () -> is(-3, 0, 0, Blocks.STONE) && is(0, 0, 3, Blocks.STONE) && is(0, 0, -3, Blocks.STONE));

        test("//hollow empties the inside of an object", () -> {
            fill(3, 0, 3, 9, 6, 9, "minecraft:stone");
            select(3, 0, 3, 9, 6, 9);
        }, "/hollow", () -> air(6, 3, 6) && is(3, 3, 6, Blocks.STONE) && air(4, 3, 6) && air(5, 3, 6));

        test("//hollow 2 leaves a thicker wall and takes a pattern", () -> {
            fill(3, 0, 3, 11, 8, 11, "minecraft:stone");
            select(3, 0, 3, 11, 8, 11);
        }, "/hollow 2 glass", () -> is(7, 4, 7, Blocks.GLASS) && is(4, 4, 7, Blocks.STONE) && is(5, 4, 7, Blocks.GLASS));

        test("//center marks the middle block", () -> select(3, 0, 3, 7, 2, 7), "/center gold_block",
                () -> is(5, 1, 5, Blocks.GOLD_BLOCK) && air(4, 1, 5));

        test("//center marks four blocks on even sizes", () -> select(3, 0, 3, 6, 0, 6), "/center gold_block",
                () -> count(s -> s.is(Blocks.GOLD_BLOCK), 3, 0, 3, 6, 0, 6) == 4);

        test("//forestgen plants trees", () -> fill(-8, -1, -8, 8, -1, 8, "minecraft:grass_block"), "/forestgen 6 oak 40",
                () -> count(s -> s.is(Blocks.OAK_LOG), -14, 0, -14, 14, 25, 14) > 3);
        run("~undo forest", () -> command("/undo"));
        await("//undo removes the forest", () -> count(s -> s.is(Blocks.OAK_LOG) || s.is(Blocks.OAK_LEAVES), -14, 0, -14, 14, 25, 14) == 0);

        test("//flora covers grass with plants", () -> {
            fill(-8, -1, -8, 8, -1, 8, "minecraft:grass_block");
            select(-8, -1, -8, 8, -1, 8);
        }, "/flora 100", () -> count(s -> !s.isAir(), -8, 0, -8, 8, 0, 8) > 100);
    }

    private static void planTerrain() {
        test("//overlay covers the top surface", () -> {
            fill(3, 0, 3, 8, 1, 8, "minecraft:stone");
            select(3, 0, 3, 8, 1, 8);
        }, "/overlay gold_block", () -> is(5, 2, 5, Blocks.GOLD_BLOCK) && is(3, 2, 8, Blocks.GOLD_BLOCK));

        test("//naturalize makes grass, dirt and stone layers", () -> {
            fill(3, 0, 3, 8, 4, 8, "minecraft:stone");
            select(3, 0, 3, 8, 4, 8);
        }, "/naturalize", () -> is(5, 4, 5, Blocks.GRASS_BLOCK) && is(5, 2, 5, Blocks.DIRT) && is(5, 0, 5, Blocks.STONE));

        test("//smooth levels a spike", () -> {
            fill(3, 0, 3, 3, 2, 3, "minecraft:stone");
            select(0, -1, 0, 6, 5, 6);
        }, "/smooth 4", () -> air(3, 2, 3) && air(3, 1, 3));

        test("//drain removes water", () -> fill(-3, 0, -3, 3, 3, 3, "minecraft:water"), "/drain 8",
                () -> count(s -> !s.getFluidState().isEmpty(), -3, 0, -3, 3, 3, 3) == 0);

        test("//fixwater makes flowing water still", () -> {
            set(4, 0, 4, "minecraft:water");
            set(5, 0, 4, "minecraft:water[level=1]");
        }, "/fixwater 9", () -> block(5, 0, 4).getFluidState().isSource());

        test("//fixlava makes flowing lava still", () -> {
            set(4, 0, 4, "minecraft:lava");
            set(5, 0, 4, "minecraft:lava[level=1]");
        }, "/fixlava 9", () -> block(5, 0, 4).getFluidState().isSource());

        test("//fillr fills a deep hole", () -> set(1, -1, 0, "minecraft:air"), "/fillr gold_block 2",
                () -> is(1, -1, 0, Blocks.GOLD_BLOCK) && is(1, -5, 0, Blocks.GOLD_BLOCK) && is(2, 0, 0, Blocks.GOLD_BLOCK));

        test("//snow covers the ground", () -> fill(-8, -1, -8, 8, -1, 8, "minecraft:grass_block"), "/snow 6",
                () -> count(s -> s.is(Blocks.SNOW), -6, 0, -6, 6, 0, 6) > 20);
        run("~thaw", () -> command("/thaw 8"));
        await("//thaw melts it again", () -> count(s -> s.is(Blocks.SNOW), -6, 0, -6, 6, 0, 6) == 0);

        test("//green turns dirt to grass", () -> fill(-8, -1, -8, 8, -1, 8, "minecraft:dirt"), "/green 6",
                () -> is(3, -1, 3, Blocks.GRASS_BLOCK) && is(-4, -1, 2, Blocks.GRASS_BLOCK));

        test("//removeabove clears the column above", () -> fill(1, 1, 1, 2, 5, 2, "minecraft:stone"), "/removeabove 3",
                () -> air(2, 3, 2) && air(1, 5, 1));

        test("//removebelow clears the column below", () -> {
        }, "/removebelow 1 3", () -> air(0, -1, 0) && is(5, -1, 5, Blocks.STONE));

        test("//removenear removes matching blocks only nearby", () -> {
            set(3, 2, 3, "minecraft:gold_block");
            set(9, 2, 9, "minecraft:gold_block");
        }, "/removenear gold_block 5", () -> air(3, 2, 3) && is(9, 2, 9, Blocks.GOLD_BLOCK));

        test("//replacenear swaps matching blocks nearby", () -> set(3, 2, 3, "minecraft:gold_block"),
                "/replacenear 5 gold_block dirt", () -> is(3, 2, 3, Blocks.DIRT));

        test("//fill fills the hole around the player", () -> {
        }, "/fill gold_block 3 1", () -> is(2, 0, 0, Blocks.GOLD_BLOCK) && air(4, 0, 0));

        test("//cut copies and clears", () -> {
            fill(3, 0, 3, 5, 0, 5, "minecraft:gold_block");
            select(3, 0, 3, 5, 0, 5);
        }, "/cut", () -> air(4, 0, 4) && WorldEditClipboard.content() != null);
        run("~undo cut", () -> command("/undo"));
        await("//undo restores a cut", () -> is(4, 0, 4, Blocks.GOLD_BLOCK));
        run("~clear clipboard", () -> command("/clearclipboard"));
    }

    private static void planReports() {
        test("//count reports matching blocks", () -> {
            fill(4, 0, 4, 6, 2, 6, "minecraft:stone");
            select(4, 0, 4, 6, 2, 6);
        }, "/count stone", () -> chat("Counted 27 block"));

        test("//distr reports the distribution", () -> {
            fill(4, 0, 4, 5, 0, 5, "minecraft:dirt");
            select(4, 0, 4, 5, 0, 5);
        }, "/distr", () -> chat("Block distribution (4 total)"));

        test("//calc evaluates", () -> {
        }, "/calc 6*7", () -> chat("6*7 = 42"));

        test("//help lists the commands", () -> {
        }, "/help", () -> chat("Region/shape:"));

        test("//chunk selects the chunk", () -> {
        }, "/chunk", () -> {
            var bounds = DebugDrawManager.getSelectionBounds();
            return bounds != null && bounds.max().getX() - bounds.min().getX() == 15
                    && bounds.max().getZ() - bounds.min().getZ() == 15 && bounds.min().getX() % 16 == 0;
        });

        reset();
        run("~summon zombie", () -> server("summon minecraft:zombie %d %d %d {NoAI:1b,PersistenceRequired:1b}"
                .formatted(O.getX() + 2, O.getY(), O.getZ() + 2)));
        await("~zombie appears", () -> entities("zombie") == 1);
        run("~send butcher", () -> command("/butcher 10"));
        await("//butcher kills hostile mobs", () -> entities("zombie") == 0);

        reset();
        run("~summon item", () -> server("summon minecraft:item %d %d %d {Item:{id:\"minecraft:stone\",count:1},PickupDelay:32767s}"
                .formatted(O.getX() + 2, O.getY() + 1, O.getZ() + 2)));
        await("~item appears", () -> entities("item") == 1);
        run("~send remove", () -> command("/remove items 10"));
        await("//remove clears dropped items", () -> entities("item") == 0);
    }

    private static void planSession() {
        test("//gmask limits every edit to matching blocks", () -> {
            fill(3, 0, 3, 7, 0, 3, "minecraft:dirt");
            set(3, 0, 3, "minecraft:stone");
            set(5, 0, 3, "minecraft:stone");
            set(7, 0, 3, "minecraft:stone");
            select(3, 0, 3, 7, 0, 3);
            command("/gmask stone");
        }, "/set gold_block", () -> is(3, 0, 3, Blocks.GOLD_BLOCK) && is(4, 0, 3, Blocks.DIRT) && is(7, 0, 3, Blocks.GOLD_BLOCK));

        test("//gmask also limits //sphere", () -> command("/gmask stone"), "/sphere gold_block 3",
                // The sphere is centred on the block the player looks at, five blocks south of the origin.
                () -> count(s -> s.is(Blocks.GOLD_BLOCK), -4, -1, 0, 4, -1, 10) > 5
                        && count(s -> s.is(Blocks.GOLD_BLOCK), -4, 0, 0, 4, 8, 10) == 0);

        test("//limit refuses edits that are too big", () -> {
            select(3, 0, 3, 7, 0, 7);
            command("/limit 3");
        }, "/set gold_block", () -> chat("Edit limit of 3") && air(5, 0, 5));
    }

    private static void planSymmetry() {
        test("/sym x mirrors an edit across the player", () -> {
            select(3, 0, 0, 3, 0, 0);
            command("sym x");
        }, "/set stone", () -> is(3, 0, 0, Blocks.STONE) && is(-3, 0, 0, Blocks.STONE));

        test("/sym radial 4 copies an edit around the player", () -> {
            select(3, 0, 0, 3, 0, 0);
            command("sym radial 4");
        }, "/set stone", () -> is(3, 0, 0, Blocks.STONE) && is(0, 0, 3, Blocks.STONE) && is(-3, 0, 0, Blocks.STONE)
                && is(0, 0, -3, Blocks.STONE));

        test("/sym off stops mirroring", () -> {
            command("sym x");
            command("sym off");
            select(3, 0, 0, 3, 0, 0);
        }, "/set stone", () -> is(3, 0, 0, Blocks.STONE) && air(-3, 0, 0));
    }

    private static void planNavigation() {
        reset();
        run("~up", () -> command("up 5"));
        await("/up lifts the player onto a glass platform", () -> mc().player.getY() >= O.getY() + 4.9
                && is(0, 4, 0, Blocks.GLASS));

        reset();
        run("~ceiling", () -> fill(-2, 6, -2, 2, 6, 2, "minecraft:stone"));
        pause(8);
        run("~ascend", () -> command("ascend"));
        await("/ascend goes through the ceiling", () -> mc().player.getY() >= O.getY() + 6.9);
        run("~descend", () -> command("descend"));
        await("/descend goes back down", () -> mc().player.getY() <= O.getY() + 0.1);
        run("~ceil", () -> command("ceil"));
        await("/ceil goes to the ceiling", () -> Math.abs(mc().player.getY() - (O.getY() + 4)) < 0.5);

        reset();
        run("~stuck", () -> {
            set(0, 0, 0, "minecraft:stone");
            set(0, 1, 0, "minecraft:stone");
        });
        pause(8);
        run("~unstuck", () -> command("unstuck"));
        await("/unstuck frees the player", () -> chat("There you go.")
                && mc().level.getBlockState(mc().player.blockPosition()).getCollisionShape(mc().level, mc().player.blockPosition()).isEmpty());

        reset();
        run("~wall", () -> {
            fill(3, 0, -2, 4, 2, 2, "minecraft:stone");
            mc().player.lookAt(EntityAnchorArgument.Anchor.EYES, Vec3.atCenterOf(at(8, 1, 0)));
        });
        pause(8);
        run("~thru", () -> command("thru"));
        await("/thru passes through a wall", () -> mc().player.getX() > O.getX() + 5);

        reset();
        run("~jump aim", () -> mc().player.lookAt(EntityAnchorArgument.Anchor.EYES, Vec3.atCenterOf(at(9, -1, 9))));
        pause(8);
        run("~jumpto", () -> command("jumpto"));
        await("/jumpto teleports to the aimed block", () -> {
            Vec3 p = mc().player.position();
            return p.distanceTo(Vec3.atCenterOf(at(9, -1, 9))) < 6 && p.x() > O.getX() + 4;
        });
    }

    private static void brushTest(String name, String bind, Runnable setup, BooleanSupplier verify) {
        reset();
        run("~setup " + name, () -> {
            setup.run();
            server("item replace entity @a weapon.mainhand with minecraft:stick");
            mc().player.lookAt(EntityAnchorArgument.Anchor.EYES, Vec3.atCenterOf(at(6, -1, 0)));
        });
        pause(10);
        run("~bind " + name, () -> command(bind));
        pause(4);
        run("~click " + name, () -> {
            clicked = aim();
            require(WorldEditClientOps.handleClick(false), "the bound click was not taken");
        });
        await(name, verify);
    }

    private static void planBrushes() {
        brushTest("sphere brush paints a ball", "brush sphere gold_block 3", () -> {
        }, () -> {
            BlockPos hit = clicked;
            return mc().level.getBlockState(hit.above(2)).is(Blocks.GOLD_BLOCK) && mc().level.getBlockState(hit.east(2)).is(Blocks.GOLD_BLOCK);
        });
        brushTest("sphere brush -h makes a shell", "brush -h sphere glass 4", () -> {
        }, () -> {
            BlockPos hit = clicked;
            return mc().level.getBlockState(hit.above(4)).is(Blocks.GLASS) && mc().level.getBlockState(hit.above(1)).isAir();
        });
        brushTest("cylinder brush builds a column", "brush cylinder gold_block 2 3", () -> {
        }, () -> mc().level.getBlockState(clicked.above(2)).is(Blocks.GOLD_BLOCK));
        brushTest("surface brush paints the top surface", "brush surface glass 2", () -> {
        }, () -> mc().level.getBlockState(clicked).is(Blocks.GLASS));
        brushTest("paint brush paints with density", "brush paint glass 3 100", () -> {
        }, () -> mc().level.getBlockState(clicked).is(Blocks.GLASS));
        brushTest("smooth brush lowers a spike", "brush smooth 4 3", () -> fill(6, 0, 1, 6, 3, 1, "minecraft:stone"), () ->
                mc().level.getBlockState(at(6, 3, 1)).isAir());
        brushTest("flatten brush removes what is above", "brush flatten 3", () -> fill(5, 0, 1, 7, 2, 1, "minecraft:stone"), () ->
                mc().level.getBlockState(at(6, 2, 1)).isAir());
        brushTest("extinguish brush puts fires out", "brush extinguish 4", () -> set(5, 0, 1, "minecraft:fire"), () ->
                mc().level.getBlockState(at(5, 0, 1)).isAir());
        brushTest("gravity brush drops floating blocks", "brush gravity 6", () -> set(6, 5, 0, "minecraft:gold_block"), () ->
                mc().level.getBlockState(at(6, 5, 0)).isAir());
        brushTest("the brush uses the session size and material", "brush sphere", () -> command("size 2"), () ->
                mc().level.getBlockState(clicked.above(1)).is(Blocks.STONE));

        brushTest("/mask limits a brush", "brush sphere gold_block 4", () -> {
            command("mask stone");
        }, () -> mc().level.getBlockState(clicked).is(Blocks.GOLD_BLOCK) && mc().level.getBlockState(clicked.above(2)).isAir());
        run("~clear brush mask", () -> command("mask"));

        // Clipboard brush: copy a gold block, then paste it where the crosshair points.
        reset();
        run("~clipboard source", () -> {
            set(10, 3, 10, "minecraft:gold_block");
            select(10, 3, 10, 10, 3, 10);
        });
        pause(8);
        run("~copy", () -> command("/copy"));
        await("~clipboard filled", () -> WorldEditClipboard.content() != null);
        run("~clipboard brush", () -> {
            server("item replace entity @a weapon.mainhand with minecraft:stick");
            mc().player.lookAt(EntityAnchorArgument.Anchor.EYES, Vec3.atCenterOf(at(6, -1, 0)));
            command("brush clipboard");
        });
        pause(10);
        run("~click clipboard", () -> require(WorldEditClientOps.handleClick(false), "the click was not taken"));
        await("the clipboard brush pastes at the crosshair", () -> count(s -> s.is(Blocks.GOLD_BLOCK), -16, 0, -16, 16, 20, 16) >= 2);
        run("~clear clipboard", () -> command("/clearclipboard"));

        // The real right-click path goes through the Minecraft.startUseItem mixin.
        brushTest("a real right-click reaches the brush", "brush sphere gold_block 2", () -> {
        }, () -> true);
        run("~real click", () -> {
            invoke(mc(), "startUseItem");
        });
        await("the use-item mixin runs the brush", () -> count(s -> s.is(Blocks.GOLD_BLOCK), -16, 0, -16, 16, 6, 16) > 6);

        run("~unbind", () -> command("none"));
        pause(4);
        run("an unbound item is left alone", () -> require(!WorldEditClientOps.handleClick(false), "still bound"));
    }

    private static void toolTest(String name, String bind, boolean left, Runnable setup, BooleanSupplier verify) {
        reset();
        run("~setup " + name, () -> {
            setup.run();
            server("item replace entity @a weapon.mainhand with minecraft:stick");
            mc().player.lookAt(EntityAnchorArgument.Anchor.EYES, Vec3.atCenterOf(at(6, -1, 0)));
        });
        pause(10);
        run("~bind " + name, () -> command(bind));
        pause(4);
        run("~click " + name, () -> {
            clicked = aim();
            require(WorldEditClientOps.handleClick(left), "the bound click was not taken");
        });
        await(name, verify);
    }

    private static BlockPos gizmoStart;

    private static net.minecraft.world.phys.Vec3 gizmoCentre() {
        var s = WorldEditClipboard.content().schematic();
        BlockPos a = WorldEditGizmo.anchor();
        return new net.minecraft.world.phys.Vec3(a.getX() + 0.5 * (s.sizeX() & 1), a.getY() + 0.5 * (s.sizeY() & 1),
                a.getZ() + 0.5 * (s.sizeZ() & 1));
    }

    private static String sizeOf() {
        var s = WorldEditClipboard.content().schematic();
        return s.sizeX() + "x" + s.sizeY() + "x" + s.sizeZ();
    }

    private static void planGizmo() {
        me.m0dii.utils.ModConfig.worldEditAlwaysShowGizmo = true;
        reset();
        run("~gizmo source: a bar of three gold blocks", () -> {
            fill(10, 3, 10, 12, 3, 10, "minecraft:gold_block");
            select(10, 3, 10, 12, 3, 10);
        });
        pause(8);
        run("~gizmo copy", () -> command("/copy"));
        await("~gizmo clipboard filled", () -> WorldEditClipboard.content() != null);
        pause(5);
        run("gizmo shows by itself after a copy", () -> require(WorldEditGizmo.active(), "no gizmo without a command"));
        run("~gizmo hidden setting: clear and copy again", () -> {
            me.m0dii.utils.ModConfig.worldEditAlwaysShowGizmo = false;
            command("/clearclipboard");
        });
        pause(3);
        run("~gizmo hidden setting: copy", () -> {
            select(10, 3, 10, 12, 3, 10);
            command("/copy");
        });
        await("~gizmo hidden setting: clipboard filled", () -> WorldEditClipboard.content() != null);
        run("gizmo is off with the setting off, and /gizmo raises it", () -> {
            require(!WorldEditGizmo.active(), "the gizmo showed although it is turned off");
            command("gizmo");
            require(WorldEditGizmo.active(), "/gizmo did not raise it");
            command("gizmo cancel");
            require(!WorldEditGizmo.active(), "cancel did not hide it");
            me.m0dii.utils.ModConfig.worldEditAlwaysShowGizmo = true;
            command("gizmo");
            require(WorldEditGizmo.active(), "/gizmo did not bring it back");
            gizmoStart = WorldEditGizmo.anchor();
        });
        run("gizmo move nudges along an axis", () -> {
            command("gizmo move east 3");
            require(WorldEditGizmo.anchor().equals(gizmoStart.east(3)), "anchor is " + WorldEditGizmo.anchor());
        });
        run("gizmo here snaps to the player", () -> {
            command("gizmo here");
            require(WorldEditGizmo.anchor().getX() == mc().player.blockPosition().getX()
                    && WorldEditGizmo.anchor().getZ() == mc().player.blockPosition().getZ(), "anchor is " + WorldEditGizmo.anchor());
            command("gizmo move down 8");
            gizmoStart = WorldEditGizmo.anchor();
        });
        run("~gizmo look at the x arrow", () -> mc().player.lookAt(EntityAnchorArgument.Anchor.EYES,
                gizmoCentre().add(2.7, 0, 0)));
        pause(3);
        run("~gizmo grab the x arrow", () -> {
            require(WorldEditGizmo.handleClick(true), "the click on the arrow was not taken");
            require("MOVE_X".equals(WorldEditGizmo.dragging()), "dragging " + WorldEditGizmo.dragging());
            mc().options.keyAttack.setDown(true);
            mc().player.lookAt(EntityAnchorArgument.Anchor.EYES, gizmoCentre().add(4.7, 0, 0));
        });
        await("dragging the x arrow slides the gizmo", () -> WorldEditGizmo.anchor().getX() >= gizmoStart.getX() + 1
                && WorldEditGizmo.anchor().getY() == gizmoStart.getY() && WorldEditGizmo.anchor().getZ() == gizmoStart.getZ());
        run("~gizmo release the arrow", () -> mc().options.keyAttack.setDown(false));
        await("releasing the key ends the drag", () -> WorldEditGizmo.dragging() == null);

        // Rotation: free angles, on every axis, with the ghost following.
        run("gizmo rotate y 90 turns the bar", () -> {
            require(sizeOf().equals("3x1x1"), "the bar is " + sizeOf());
            command("gizmo rotate y 90");
            require(sizeOf().equals("1x1x3"), "size is " + sizeOf());
        });
        run("gizmo rotate x 90 stands it up", () -> {
            command("gizmo rotate x 90");
            require(sizeOf().equals("1x3x1") || sizeOf().equals("1x1x3") || sizeOf().equals("3x1x1"), "size is " + sizeOf());
            require(WorldEditClipboard.content().schematic().countNonAir() == 3, "blocks were lost");
        });
        run("gizmo rotate z 90 turns about the third axis", () -> {
            command("gizmo reset");
            command("gizmo rotate z 90");
            require(sizeOf().equals("1x3x1"), "size is " + sizeOf());
        });
        run("gizmo rotate 45 degrees fills out a diagonal", () -> {
            command("gizmo reset");
            command("gizmo rotate y 45");
            var s = WorldEditClipboard.content().schematic();
            require(s.sizeX() > 1 && s.sizeZ() > 1, "size is " + sizeOf());
            require(s.countNonAir() >= 3, "blocks were lost: " + s.countNonAir());
        });
        run("gizmo rotate 17 degrees works too", () -> {
            command("gizmo reset");
            command("gizmo rotate y 17");
            require(WorldEditClipboard.content().schematic().countNonAir() >= 2, "blocks were lost");
        });
        run("gizmo reset restores the original", () -> {
            command("gizmo reset");
            require(sizeOf().equals("3x1x1"), "size is " + sizeOf());
        });
        run("~gizmo look at the y ring", () -> {
            var c = gizmoCentre();
            double r = 3 * 0.62;
            mc().player.lookAt(EntityAnchorArgument.Anchor.EYES, c.add(r * Math.sin(Math.PI / 4), 0, r * Math.cos(Math.PI / 4)));
        });
        pause(3);
        run("~gizmo grab the y ring", () -> {
            require(WorldEditGizmo.handleClick(true), "the click on the ring was not taken");
            require("ROT_Y".equals(WorldEditGizmo.dragging()), "dragging " + WorldEditGizmo.dragging());
            mc().options.keyAttack.setDown(true);
            var c = gizmoCentre();
            mc().player.lookAt(EntityAnchorArgument.Anchor.EYES, c.add(3 * 0.62, 0, 0));
        });
        await("dragging the ring turns the ghost by a free angle", () -> WorldEditClipboard.content().schematic().sizeZ() > 1);
        run("~gizmo release the ring", () -> mc().options.keyAttack.setDown(false));
        await("releasing the key ends the ring drag", () -> WorldEditGizmo.dragging() == null);
        run("~gizmo reset again", () -> command("gizmo reset"));
        run("gizmo apply pastes at the gizmo and stays up", () -> {
            gizmoStart = WorldEditGizmo.minCorner();
            command("gizmo apply");
            require(WorldEditGizmo.active(), "the gizmo went away after a paste");
        });
        await("the clipboard lands where the gizmo was", () -> mc().level.getBlockState(gizmoStart).is(Blocks.GOLD_BLOCK)
                && mc().level.getBlockState(gizmoStart.east(2)).is(Blocks.GOLD_BLOCK));
        run("~//paste follows the gizmo: move it and paste", () -> {
            command("gizmo reset");
            command("gizmo move east 6");
            gizmoStart = WorldEditGizmo.minCorner();
            command("/paste");
        });
        await("//paste lands where the gizmo is, not at the player", () -> mc().level.getBlockState(gizmoStart).is(Blocks.GOLD_BLOCK)
                && mc().level.getBlockState(gizmoStart.east(2)).is(Blocks.GOLD_BLOCK));
        run("gizmo cut takes the selection", () -> {
            select(10, 3, 10, 12, 3, 10);
            command("gizmo cut");
        });
        await("the cut gizmo clears the original", () -> WorldEditGizmo.active() && air(10, 3, 10));
        run("~gizmo done", () -> {
            command("gizmo cancel");
            command("/clearclipboard");
        });

        // Dragging a face of the selection with the middle button.
        reset();
        run("~face drag: select a box and stand beside it", () -> {
            select(8, 0, 8, 12, 2, 12);
            server("tp @a %d.5 %d %d.5".formatted(O.getX() + 16, O.getY(), O.getZ() + 16));
        });
        pause(10);
        run("~face drag: look at the east face", () -> mc().player.lookAt(EntityAnchorArgument.Anchor.EYES,
                new net.minecraft.world.phys.Vec3(O.getX() + 13, O.getY() + 1.5, O.getZ() + 10.5)));
        await("hovering a face names it", () -> WorldEditFaceDrag.hovered() == net.minecraft.core.Direction.EAST);
        run("~face drag: grab it", () -> {
            require(WorldEditFaceDrag.beginDrag(), "the face was not grabbed");
            mc().options.keyPickItem.setDown(true);
            mc().player.lookAt(EntityAnchorArgument.Anchor.EYES,
                    new net.minecraft.world.phys.Vec3(O.getX() + 16, O.getY() + 1.5, O.getZ() + 10.5));
        });
        pause(15);
        run("dragging a face outwards grows the selection", () -> require(maxX() == O.getX() + 15,
                "maxX=" + (maxX() - O.getX()) + " minX=" + (minX() - O.getX()) + " mode=" + DebugDrawManager.getSelectionMode()
                        + " shape=" + DebugDrawManager.getSelectionShape() + " dragging=" + WorldEditFaceDrag.dragging()
                        + " pickDown=" + mc().options.keyPickItem.isDown()));
        run("~face drag: drag inwards", () -> mc().player.lookAt(EntityAnchorArgument.Anchor.EYES,
                new net.minecraft.world.phys.Vec3(O.getX() + 11, O.getY() + 1.5, O.getZ() + 10.5)));
        pause(15);
        run("dragging a face inwards shrinks the selection", () -> require(maxX() == O.getX() + 10, "maxX=" + (maxX() - O.getX())));
        run("~face drag: release", () -> mc().options.keyPickItem.setDown(false));
        await("releasing ends the face drag", () -> WorldEditFaceDrag.dragging() == null);
        run("the far side of the selection stays put", () -> require(minX() == O.getX() + 8, "the far side moved: " + minX()));

        run("click hud lists every module once, in task-based categories", () -> {
            var seen = new java.util.HashSet<String>();
            for (var category : me.m0dii.modules.clickgui.ModuleRegistry.getCategories()) {
                require(!category.getModules().isEmpty(), "empty category " + category.getName());
                for (var module : category.getModules()) {
                    require(seen.add(module.getId()), "listed twice: " + module.getId());
                }
            }
            for (String id : new String[]{"dynamic_fps", "quick_teleport", "worldedit", "xray", "minimap"}) {
                require(seen.contains(id), "missing from the click hud: " + id);
            }
        });
    }

    private static int maxX() {
        return Math.max(DebugDrawManager.getSelectionPos1().getX(), DebugDrawManager.getSelectionPos2().getX());
    }

    private static int minX() {
        return Math.min(DebugDrawManager.getSelectionPos1().getX(), DebugDrawManager.getSelectionPos2().getX());
    }

    private static void planTools() {
        toolTest("repl tool replaces the clicked block", "tool repl gold_block", false, () -> {
        }, () -> mc().level.getBlockState(clicked).is(Blocks.GOLD_BLOCK));
        toolTest("lrbuild left click sets the primary block", "tool lrbuild glass dirt", true, () -> {
        }, () -> mc().level.getBlockState(clicked).is(Blocks.GLASS));
        toolTest("lrbuild right click builds on the face", "tool lrbuild glass dirt", false, () -> {
        }, () -> mc().level.getBlockState(clicked.above()).is(Blocks.DIRT));
        toolTest("flood tool replaces connected blocks", "tool flood gold_block 3", false, () -> {
        }, () -> mc().level.getBlockState(clicked).is(Blocks.GOLD_BLOCK) && mc().level.getBlockState(clicked.east(2)).is(Blocks.GOLD_BLOCK));
        toolTest("info tool reports the block", "tool info", false, () -> {
        }, () -> chat("minecraft:stone at "));
        toolTest("tree tool grows a tree", "tool tree oak", false, () -> fill(-16, -1, -16, 16, -1, 16, "minecraft:grass_block"), () ->
                count(s -> s.is(Blocks.OAK_LOG), -16, 0, -16, 16, 30, 16) > 2);
        toolTest("farwand sets selection corners", "tool farwand", true, () -> {
        }, () -> clicked.equals(DebugDrawManager.getSelectionPos1()));
        toolTest("navwand jumps to the clicked block", "tool navwand", true, () -> {
        }, () -> mc().player.position().distanceTo(Vec3.atCenterOf(clicked)) < 4);

        reset();
        run("~deltree setup", () -> {
            fill(6, 0, 0, 6, 3, 0, "minecraft:oak_log");
            fill(5, 3, -1, 7, 4, 1, "minecraft:oak_leaves");
            server("item replace entity @a weapon.mainhand with minecraft:stick");
            mc().player.lookAt(EntityAnchorArgument.Anchor.EYES, Vec3.atCenterOf(at(6, 1, 0)));
        });
        pause(10);
        run("~bind deltree", () -> command("tool deltree"));
        pause(4);
        run("~click deltree", () -> require(WorldEditClientOps.handleClick(false), "the bound click was not taken"));
        await("deltree removes the tree", () -> count(s -> s.is(Blocks.OAK_LOG) || s.is(Blocks.OAK_LEAVES), 0, 0, -3, 10, 6, 3) == 0);

        run("~unbind tools", () -> command("none"));
        pause(4);
        check("the world edit tests ran", () -> true);
    }
}
