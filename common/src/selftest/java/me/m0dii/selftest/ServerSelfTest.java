package me.m0dii.selftest;

import com.mojang.authlib.GameProfile;
import com.mojang.brigadier.tree.CommandNode;
import me.m0dii.modules.datapack.remote.DatapackRemoteServer;
import me.m0dii.modules.itemdata.ItemDataCodec;
import me.m0dii.modules.itemdata.ItemDataPayloads;
import me.m0dii.modules.itemdata.ItemDataSyncServer;
import me.m0dii.modules.optin.ServerAccess;
import me.m0dii.modules.loot.LootAnalysis;
import me.m0dii.modules.loot.LootFormat;
import me.m0dii.modules.loot.LootServer;
import me.m0dii.modules.loot.LootStats;
import me.m0dii.modules.profiler.ProfilerFormat;
import me.m0dii.modules.profiler.ProfilerHooks;
import me.m0dii.modules.profiler.TickProfiler;
import me.m0dii.platform.Platform;
import me.m0dii.platform.event.ServerLifecycleEvents;
import me.m0dii.platform.event.ServerTickEvents;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.Vec3;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.permissions.PermissionSet;

import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * The dedicated server half of the self test: the mod loads without any client classes, its server events fire, and
 * its server commands exist and every player may use them.
 * <p>
 * Run with {@code ./gradlew :fabric:runServerSelfTest} or {@code :neoforge:runServerSelfTest}. These use the game test
 * server, which closes itself.
 */
public final class ServerSelfTest {
    private static final List<String> COMMANDS = List.of("anvil", "cartography", "craft", "ec", "grindstone", "loom",
            "smithing", "stonecutter", "trash", "mobai", "mobdrops");

    private static final List<String> REPORT = new ArrayList<>();
    private static int failures;
    private static boolean ticked;

    private ServerSelfTest() {
    }

    public static void start() {
        ServerLifecycleEvents.SERVER_STARTED.register(ServerSelfTest::checkCommands);
        ServerLifecycleEvents.SERVER_STARTED.register(ServerSelfTest::checkRemoteEditing);
        ServerLifecycleEvents.SERVER_STARTED.register(ServerSelfTest::checkPermissions);
        ServerLifecycleEvents.SERVER_STARTED.register(ServerSelfTest::startProfilerAndLootChecks);
        ServerTickEvents.END_SERVER_TICK.register(ServerSelfTest::finishProfilerChecks);
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            if (!ticked) {
                ticked = true;
                record("server tick event fires", true);
                write();
            }
        });
    }

    private static void checkCommands(MinecraftServer server) {
        record("server started event fires", true);
        CommandSourceStack operator = server.createCommandSourceStack();
        CommandSourceStack player = operator.withPermission(PermissionSet.NO_PERMISSIONS);
        for (String name : COMMANDS) {
            CommandNode<CommandSourceStack> node = server.getCommands().getDispatcher().getRoot().getChild(name);
            record("/" + name + " is registered", node != null);
            if (node != null) {
                record("/" + name + " is open to operators", node.canUse(operator));
                record("/" + name + " is open to ordinary players", node.canUse(player));
            }
        }
    }

    /** Remote datapack editing: off by default, and its server logic runs with no client classes around. */
    private static void checkRemoteEditing(MinecraftServer server) {
        try {
            var config = me.m0dii.modules.datapack.remote.DatapackRemoteConfig.get(true);
            record("remote datapack editing is off by default", !config.enabled);
            record("remote datapack editing writes its config file",
                    Files.exists(Platform.configDir().resolve(me.m0dii.modules.datapack.remote.DatapackRemoteConfig.FILE_NAME)));
            var files = new me.m0dii.modules.datapack.remote.RemoteFiles(
                    server.getWorldPath(net.minecraft.world.level.storage.LevelResource.DATAPACK_DIR), 1_000_000, 10_000_000, 1000);
            files.manifest();
            record("remote datapack editing lists the world's datapacks", true);
            var errors = me.m0dii.modules.datapack.DatapackServer.check(server, List.of("say hi", "sya hi"));
            record("datapack editor checks commands on a dedicated server", errors.get(0) == null && errors.get(1) != null);
            record("datapack editor reads the game's data on a dedicated server",
                    !me.m0dii.modules.datapack.DatapackServer.dataIds(server, "recipe").isEmpty());
        } catch (IOException | RuntimeException e) {
            record("remote datapack editing works on a dedicated server: " + e, false);
        }
    }

    /** What an ordinary player on a server must not be able to do through the mod's packets. */
    private static void checkPermissions(MinecraftServer server) {
        try {
            // Never joined, so the game mode is set here: changing it for real would need a connection to tell.
            GameType[] mode = {GameType.SURVIVAL};
            ServerPlayer player = new ServerPlayer(server, server.overworld(),
                    new GameProfile(UUID.randomUUID(), "m0ordinary"), ClientInformation.createDefault()) {
                @Override
                public GameType gameMode() {
                    return mode[0];
                }
            };
            record("an ordinary player gets no server data (loot, metrics, profiler)",
                    !ServerAccess.allowed(server, player));
            record("an ordinary player cannot edit datapacks remotely",
                    !DatapackRemoteServer.decide(server, player).allowed());

            player.getInventory().setItem(0, new ItemStack(Items.DIRT));
            var expected = ItemDataCodec.encodeOrEmpty(player.getInventory().getItem(0), server.registryAccess());
            var wanted = ItemDataCodec.encodeOrEmpty(new ItemStack(Items.NETHERITE_BLOCK, 64), server.registryAccess());
            var payload = new ItemDataPayloads.ItemStackSavePayload(1, 0, expected, wanted);
            record("an ordinary player cannot rewrite an item",
                    !ItemDataSyncServer.applySave(player, payload).success()
                            && player.getInventory().getItem(0).is(Items.DIRT));
            mode[0] = GameType.CREATIVE;
            record("a creative player can rewrite an item",
                    ItemDataSyncServer.applySave(player, payload).success()
                            && player.getInventory().getItem(0).is(Items.NETHERITE_BLOCK));
        } catch (RuntimeException e) {
            record("permission checks ran: " + e, false);
        }
    }

    // ---- profiler and loot viewer ----

    private static final int PROFILE_TICKS = 50;
    private static int profileStartTick = -1;
    private static BlockPos hopperPos;

    private static void startProfilerAndLootChecks(MinecraftServer server) {
        CommandSourceStack operator = server.createCommandSourceStack();
        CommandSourceStack player = operator.withPermission(PermissionSet.NO_PERMISSIONS);
        CommandNode<CommandSourceStack> profiler = server.getCommands().getDispatcher().getRoot().getChild("profiler");
        record("/profiler is registered", profiler != null);
        if (profiler != null) {
            record("/profiler is open to operators", profiler.canUse(operator));
            record("/profiler is closed to ordinary players", !profiler.canUse(player));
        }
        checkLootTables(server);

        // Something to profile: a hopper (a ticking block entity) and an armor stand in a chunk that stays loaded.
        ServerLevel level = server.overworld();
        level.setChunkForced(0, 0, true);
        level.getChunk(0, 0);
        hopperPos = new BlockPos(1, 120, 1);
        level.setBlock(hopperPos, Blocks.HOPPER.defaultBlockState(), 3);
        ArmorStand stand = EntityTypes.ARMOR_STAND.create(level, EntitySpawnReason.COMMAND);
        if (stand != null) {
            stand.setPos(3.5, 120, 3.5);
            level.addFreshEntity(stand);
        }
        ProfilerHooks.setServerActive(true);
        profileStartTick = server.getTickCount();
    }

    private static void finishProfilerChecks(MinecraftServer server) {
        if (profileStartTick < 0 || server.getTickCount() - profileStartTick < PROFILE_TICKS) {
            return;
        }
        profileStartTick = -1;
        TickProfiler.Report report = ProfilerHooks.SERVER.report(10, 5);
        ProfilerHooks.setServerActive(false);
        record("the profiler timed server ticks (mixin on tickServer)", report.ticks() > 0 && report.avgTickMs() > 0);
        record("the profiler timed the overworld (mixin on ServerLevel.tick)",
                report.levels().stream().anyMatch(entry -> entry.key().equals("minecraft:overworld")));
        record("the profiler timed the armor stand (mixin on tickNonPassenger)",
                report.entityTypes().stream().anyMatch(entry -> entry.key().equals("minecraft:armor_stand")
                        && entry.count() > 0));
        record("the profiler timed the hopper (mixin on Level.tickBlockEntities)",
                report.blockEntityTypes().stream().anyMatch(entry -> entry.key().equals("minecraft:hopper")
                        && entry.count() > 0));
        record("the profiler attributes time to chunk 0, 0",
                report.chunks().stream().anyMatch(chunk -> chunk.chunkX() == 0 && chunk.chunkZ() == 0));
        record("the profiler names the single hopper", report.instances().stream().anyMatch(instance ->
                instance.kind() == TickProfiler.Kind.BLOCK_ENTITY && instance.x() == hopperPos.getX()
                        && instance.y() == hopperPos.getY() && instance.z() == hopperPos.getZ()));
        record("the profiler is idle again when nobody watches", !ProfilerHooks.serverActive());
        System.out.println("[ServerSelfTest] " + String.join(" | ", ProfilerFormat.lines("Server", report, 3)));
        write();
    }

    /** Real loot tables of the running game: written out, read back, and rolled against what the reader predicts. */
    private static void checkLootTables(MinecraftServer server) {
        ServerLevel level = server.overworld();
        for (String id : List.of("minecraft:chests/simple_dungeon", "minecraft:blocks/stone",
                "minecraft:entities/zombie")) {
            ResourceKey<LootTable> key = ResourceKey.create(Registries.LOOT_TABLE, Identifier.parse(id));
            LootTable table = server.reloadableRegistries().getLootTable(key);
            LootAnalysis.Table read;
            try {
                read = LootAnalysis.parse(LootServer.encode(server, table));
            } catch (RuntimeException e) {
                record(id + " can be written out and read back: " + e, false);
                continue;
            }
            record(id + " can be written out and read back", !read.pools().isEmpty());
            record(id + " shows its entries", read.pools().stream().anyMatch(pool -> !pool.entries().isEmpty()));
            List<String> rows = LootFormat.structure(read);
            record(id + " has readable rows", rows.size() > 1 && rows.stream().noneMatch(String::isBlank));
        }

        // The dungeon chest has no conditions, so what its structure predicts is what comes out.
        ResourceKey<LootTable> dungeon = ResourceKey.create(Registries.LOOT_TABLE,
                Identifier.parse("minecraft:chests/simple_dungeon"));
        LootTable table = server.reloadableRegistries().getLootTable(dungeon);
        LootAnalysis.Expected expected = LootAnalysis.expected(LootAnalysis.parse(LootServer.encode(server, table)));
        LootStats stats = new LootStats();
        LootParams params = new LootParams.Builder(level).withParameter(LootContextParams.ORIGIN, Vec3.ZERO)
                .create(LootContextParamSets.CHEST);
        String stopped = LootServer.roll(table, params, 4000, stats);
        record("the simulation rolls the real dungeon chest 4000 times", stopped == null && stats.rolls() == 4000);
        record("the simulation finds items in it", !stats.lines().isEmpty());
        int compared = 0;
        int off = 0;
        for (LootStats.Line line : stats.lines()) {
            Double predicted = expected.perRoll().get(LootAnalysis.shorten(line.item()));
            if (predicted != null && predicted >= 0.2) {
                compared++;
                double deviation = LootStats.deviation(line.averagePerRoll(stats.rolls()), predicted);
                if (Math.abs(deviation) > 0.15) {
                    off++;
                    System.out.println("[ServerSelfTest] loot deviation " + line.item() + " " + deviation);
                }
            }
        }
        record("the dungeon chest's simulated averages follow its structure (" + compared + " items compared)",
                compared >= 3 && off == 0);
    }

    private static void record(String name, boolean passed) {
        if (!passed) {
            failures++;
        }
        String line = (passed ? "PASS " : "FAIL ") + name;
        REPORT.add(line);
        System.out.println("[ServerSelfTest] " + line);
    }

    private static void write() {
        List<String> lines = new ArrayList<>(REPORT);
        // The started event must have run before the first tick; otherwise the command checks never happened.
        if (!lines.contains("PASS server started event fires")) {
            lines.add("FAIL server started event never fired");
            failures++;
        }
        lines.add("SUMMARY loader=" + Platform.loaderName() + " server failures=" + failures);
        try {
            Files.write(Platform.gameDir().resolve("selftest-report.txt"), lines);
        } catch (IOException e) {
            e.printStackTrace();
        }
    }
}
