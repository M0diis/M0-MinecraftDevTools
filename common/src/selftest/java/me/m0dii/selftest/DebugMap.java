package me.m0dii.selftest;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import me.m0dii.modules.debugdraw.DebugDrawManager;
import me.m0dii.modules.map.MinimapModule;
import me.m0dii.modules.schematics.SchematicSession;
import me.m0dii.modules.waypoints.WaypointHandler;
import me.m0dii.platform.Platform;
import me.m0dii.platform.command.ClientCommandRegistrationCallback;
import me.m0dii.platform.command.ClientCommands;
import me.m0dii.platform.event.ClientTickEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.tutorial.TutorialSteps;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.StructureTags;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.WorldgenRandom;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.phys.Vec3;

import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/**
 * A playground for trying the modules by hand: every run creates a new flat world and builds one station per group of
 * modules. Start it with {@code ./gradlew :fabric:runDebugMap} or {@code :neoforge:runDebugMap}.
 * <p>
 * In game, {@code /debugmap} lists the stations and {@code /debugmap <station>} teleports there; each station also has
 * a waypoint. With {@code -Pm0dev.debugmap.exit} the game screenshots every station and closes again.
 * Development only.
 */
public final class DebugMap {
    private static final long SEED = 1234L;
    private static final int SPACING = 24;
    private static final int HALF = 8;
    /** The grass layer of the default superflat world. */
    private static final int FLAT_GROUND_Y = -61;
    private static final String HOUSE_FILE = "debugmap-house.litematic";
    private static final boolean EXIT = Boolean.getBoolean("m0dev.debugmap.exit");

    private static final Deque<BooleanSupplier> STEPS = new ArrayDeque<>();
    private static final List<Station> STATIONS = new ArrayList<>();
    private static final List<String> PROBLEMS = new ArrayList<>();
    private static boolean planned;
    /** The middle of the map at ground height; fixed, so that every run lays the stations out the same way. */
    private static BlockPos hub;
    private static String worldId;
    private static volatile boolean showcaseDone;

    private DebugMap() {
    }

    /**
     * One test area.
     *
     * @param column grid position east of the hub
     * @param row    grid position south of the hub
     * @param colour concrete colour of the border
     */
    private record Station(String id, String title, int column, int row, String colour, String help,
                           Consumer<Builder> build) {
        BlockPos centre() {
            return hub.offset(column * SPACING, 1, row * SPACING);
        }

        /** Where a visitor arrives: the southern edge, looking north into the station. */
        BlockPos entrance() {
            return centre().offset(0, 0, HALF - 1);
        }
    }

    public static void start() {
        System.setProperty("m0dev.debug.bypassServerSideOptIn", "true");
        addStations();
        ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) -> {
            var root = ClientCommands.literal("debugmap").executes(context -> {
                listStations();
                return 1;
            });
            for (Station station : STATIONS) {
                root.then(ClientCommands.literal(station.id()).executes(context -> {
                    teleport(station);
                    return 1;
                }));
            }
            dispatcher.register(root);
        });
        ClientTickEvents.END_CLIENT_TICK.register(DebugMap::tick);
    }

    private static void tick(Minecraft client) {
        if (!planned) {
            planned = true;
            plan();
        }
        BooleanSupplier step = STEPS.peek();
        if (step == null) {
            return;
        }
        try {
            if (step.getAsBoolean()) {
                STEPS.poll();
            }
        } catch (RuntimeException e) {
            e.printStackTrace();
            problem(String.valueOf(e));
            STEPS.poll();
        }
    }

    // ------------------------------------------------------------------ steps

    private static void run(Runnable action) {
        STEPS.add(() -> {
            action.run();
            return true;
        });
    }

    private static void await(BooleanSupplier condition) {
        STEPS.add(condition);
    }

    private static void pause(int ticks) {
        int[] left = {ticks};
        STEPS.add(() -> --left[0] <= 0);
    }

    /** Runs on the integrated server and waits until it is done. */
    private static void onServer(Consumer<MinecraftServer> action) {
        AtomicBoolean queued = new AtomicBoolean();
        AtomicBoolean done = new AtomicBoolean();
        await(() -> {
            MinecraftServer server = mc().getSingleplayerServer();
            if (queued.compareAndSet(false, true)) {
                server.execute(() -> {
                    try {
                        action.accept(server);
                    } catch (RuntimeException e) {
                        e.printStackTrace();
                        problem(String.valueOf(e));
                    } finally {
                        done.set(true);
                    }
                });
            }
            return done.get();
        });
    }

    private static void plan() {
        await(() -> mc().isGameLoadFinished() && mc().gui.overlay() == null);
        run(DebugMap::createWorld);
        await(() -> mc().player != null && mc().level != null && mc().gui.screen() == null);
        pause(60);
        run(() -> {
            hub = new BlockPos(0, FLAT_GROUND_Y, 0);
            mc().options.pauseOnLostFocus = false;
            mc().getTutorial().setStep(TutorialSteps.NONE);
        });
        // The editor showcase: a datapack and a resource pack that use every part of the editor. Dialogs only load when a
        // world opens, so the world is left and opened once more after the packs are in.
        run(DebugMap::installShowcase);
        await(() -> showcaseDone);
        run(() -> mc().disconnectFromWorld(Component.literal("installing the editor showcase")));
        pause(20);
        // The server must be gone before the world can be opened again. Fast quit's "still saving" flag is only waited
        // for a while: the world is already closed once the server has stopped.
        int[] waited = {0};
        await(() -> mc().getSingleplayerServer() == null
                && (!me.m0dii.modules.fastquit.FastQuitManager.anySaving() || ++waited[0] > 300));
        run(() -> mc().createWorldOpenFlows().openWorld(worldId, () -> {
        }));
        pause(60);
        run(() -> {
            // Vanilla asks before opening a world whose data packs changed; this is a throwaway world, so load it.
            var screen = mc().gui.screen();
            if (screen instanceof net.minecraft.client.gui.screens.BackupConfirmScreen) {
                var buttons = screen.children().stream().filter(c -> c instanceof net.minecraft.client.gui.components.Button)
                        .map(c -> (net.minecraft.client.gui.components.Button) c).toList();
                System.out.println("[DebugMap] backup prompt buttons: " + buttons.stream().map(b -> b.getMessage().getString()).toList());
                if (buttons.size() >= 2) {
                    // Back up and load, load without a backup, cancel: take the second.
                    buttons.get(1).onPress(new net.minecraft.client.input.KeyEvent(257, 0, 0));
                } else {
                    problem("the world asked for a backup confirmation when it was reopened");
                }
            }
        });
        await(() -> mc().player != null && mc().level != null && mc().gui.screen() == null);
        pause(60);
        run(() -> {
            mc().options.pauseOnLostFocus = false;
            mc().getTutorial().setStep(TutorialSteps.NONE);
        });
        // The editor showcase's glyph dialog must open without dropping the connection.
        for (String id : new String[]{"showcase:canvas/a1g1c2", "showcase:canvas/a1g0c0"}) {
            onServer(server -> server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), "dialog show @a " + id));
            pause(40);
            run(() -> {
                boolean alive = mc().level != null && mc().getConnection() != null;
                System.out.println("[DebugMap] DIALOG " + id + " alive=" + alive + " screen="
                        + (mc().gui.screen() == null ? "none" : mc().gui.screen().getClass().getSimpleName()));
                if (!alive) {
                    problem("opening dialog " + id + " dropped the connection");
                }
                mc().gui.setScreen(null);
            });
            pause(10);
        }
        onServer(server -> {
            Builder world = new Builder(server, hub.above());
            for (String rule : new String[]{"advance_time false", "advance_weather false", "spawn_mobs false",
                    "mob_griefing false", "keep_inventory true", "spawn_phantoms false",
                    "command_block_output false"}) {
                world.command("gamerule " + rule);
            }
            world.command("time set noon");
            world.command("weather clear");
            world.command("gamemode creative @a");
            world.optional("forceload add %d %d %d %d".formatted(hub.getX() - 84, hub.getZ() - 36,
                    hub.getX() + 84, hub.getZ() + 36));
        });
        // The forced chunks need to finish generating before anything is built in them.
        pause(100);
        onServer(server -> {
            // Superflat slimes may have spawned before natural spawning was switched off.
            new Builder(server, hub).optional("kill @e[type=minecraft:slime]");
            // Clear everything first, so that one station cannot erase a neighbour's overhang.
            STATIONS.forEach(station -> new Builder(server, station.centre()).prepare(station));
        });
        pause(5);
        onServer(server -> STATIONS.forEach(station -> station.build().accept(new Builder(server, station.centre()))));
        onServer(DebugMap::markWorldFeatures);
        pause(40);
        run(DebugMap::addWaypoints);
        planSchematic();
        run(() -> {
            DebugHudPresets.install(DebugHudPresets.BUILDER);
            MinimapModule.INSTANCE.setEnabled(true);
            teleport(STATIONS.getFirst());
        });
        pause(40);
        run(() -> {
            writeReport();
            listStations();
        });
        if (EXIT) {
            planTour();
        }
    }

    private static void createWorld() {
        String name = "m0dev-debugmap-" + System.currentTimeMillis();
        worldId = name;
        LevelSettings settings = new LevelSettings(name, GameType.CREATIVE,
                LevelSettings.DifficultySettings.DEFAULT, true, WorldDataConfiguration.DEFAULT);
        // Superflat with structures, so that villages exist for the structure overlay and map.
        mc().createWorldOpenFlows().createFreshLevel(name, settings, new WorldOptions(SEED, true, false),
                registries -> registries.lookupOrThrow(Registries.WORLD_PRESET).getOrThrow(WorldPresets.FLAT).value()
                        .createWorldDimensions(), mc().gui.screen());
    }

    /** Writes the showcase datapack and resource pack, switches both on and reloads, then lets the plan carry on. */
    private static void installShowcase() {
        showcaseDone = false;
        try {
            var server = mc().getSingleplayerServer();
            var game = new me.m0dii.modules.datapack.IntegratedDatapackGame(server);
            int[] data = game.packFormat();
            int[] resources = game.resourcePackFormat();
            var packs = me.m0dii.modules.datapack.ShowcasePacks.build(data[0], data[1], resources[0], resources[1],
                    net.minecraft.SharedConstants.getCurrentVersion().dataVersion().version());
            writePack(game.datapacksDir().resolve(me.m0dii.modules.datapack.ShowcasePacks.NAME), packs.datapack());
            writePack(game.resourcePacksDir().resolve(me.m0dii.modules.datapack.ShowcasePacks.NAME), packs.resourcePack());
            // No reload here: the game turns a new pack in the world's folder on by itself when the world opens, and a
            // reload now would fail, because the dialogs the pack's functions name do not exist yet.
            game.enableResourcePack(me.m0dii.modules.datapack.ShowcasePacks.NAME)
                    .whenComplete((message, failure) -> {
                        if (failure != null) {
                            problem("editor showcase: " + failure);
                        }
                        showcaseDone = true;
                    });
        } catch (java.io.IOException | RuntimeException e) {
            problem("editor showcase: " + e);
            showcaseDone = true;
        }
    }

    private static void writePack(java.nio.file.Path root, java.util.Map<String, byte[]> files) throws java.io.IOException {
        for (var file : files.entrySet()) {
            java.nio.file.Path target = root.resolve(file.getKey());
            java.nio.file.Files.createDirectories(target.getParent());
            java.nio.file.Files.write(target, file.getValue());
        }
    }

    private static void addWaypoints() {
        for (Station station : STATIONS) {
            WaypointHandler.addWaypointAt(station.title(), Vec3.atBottomCenterOf(station.entrance()),
                    "minecraft:overworld");
        }
    }

    /** Marks a slime chunk and the nearest village, which the seed decides. */
    private static void markWorldFeatures(MinecraftServer server) {
        ServerLevel level = server.overworld();
        Builder world = new Builder(server, hub.above());
        int hubX = hub.getX() >> 4;
        int hubZ = hub.getZ() >> 4;
        search:
        for (int ring = 3; ring < 9; ring++) {
            for (int dx = -ring; dx <= ring; dx++) {
                for (int dz : new int[]{-ring, ring}) {
                    if (WorldgenRandom.seedSlimeChunk(hubX + dx, hubZ + dz, SEED, 987234911L).nextInt(10) == 0) {
                        BlockPos at = new BlockPos((hubX + dx) * 16 + 8, hub.getY() + 1, (hubZ + dz) * 16 + 8);
                        world.optional("forceload add %d %d".formatted(at.getX(), at.getZ()));
                        level.getChunk(at);
                        world.command("fill %d %d %d %d %d %d minecraft:slime_block".formatted(at.getX(), at.getY(),
                                at.getZ(), at.getX(), at.getY() + 4, at.getZ()));
                        mc().execute(() -> WaypointHandler.addWaypointAt("Slime chunk", Vec3.atBottomCenterOf(at),
                                "minecraft:overworld"));
                        break search;
                    }
                }
            }
        }
        BlockPos village = level.findNearestMapStructure(StructureTags.VILLAGE, hub, 100, false);
        if (village != null) {
            BlockPos at = new BlockPos(village.getX(), hub.getY() + 1, village.getZ());
            mc().execute(() -> WaypointHandler.addWaypointAt("Village (structures)", Vec3.atBottomCenterOf(at),
                    "minecraft:overworld"));
        }
    }

    /** Saves the sample house and places it beside the half-built copy, for ghosts, easy place and the printer. */
    private static void planSchematic() {
        List<String> messages = new ArrayList<>();
        Station station = STATIONS.stream().filter(s -> s.id().equals("building")).findFirst().orElseThrow();
        run(() -> {
            BlockPos at = station.centre();
            DebugDrawManager.setSelectionPos(false, at.offset(-7, 0, -5));
            DebugDrawManager.setSelectionPos(true, at.offset(-1, 4, 1));
            SchematicSession.saveSelection(HOUSE_FILE, true, messages::add);
        });
        await(() -> !messages.isEmpty());
        run(() -> {
            if (!messages.getFirst().startsWith("Saved")) {
                problem(messages.getFirst());
                return;
            }
            String loaded = SchematicSession.load(HOUSE_FILE);
            SchematicSession.Placement placement = SchematicSession.placement();
            if (placement == null) {
                problem(loaded);
                return;
            }
            BlockPos target = station.centre().offset(1, 0, -5);
            BlockPos from = placement.origin();
            SchematicSession.move(net.minecraft.core.Direction.EAST, target.getX() - from.getX());
            SchematicSession.move(net.minecraft.core.Direction.UP, target.getY() - from.getY());
            SchematicSession.move(net.minecraft.core.Direction.SOUTH, target.getZ() - from.getZ());
        });
    }

    private static void planTour() {
        for (String preset : new String[]{DebugHudPresets.BUILDER, DebugHudPresets.TECHNICAL, DebugHudPresets.SHOWCASE}) {
            run(() -> {
                DebugHudPresets.install(preset);
                server("gamemode creative @a");
                server("tp @a 0 -60 10 180 20");
                mc().gui.hud.getChat().clearMessages(false);
                mc().gui.setScreen(new net.minecraft.client.gui.screens.ChatScreen("", false));
            });
            pause(40);
            run(() -> Screenshot.grab(mc().gameDirectory, "debugmap-hud-" + preset + ".png",
                    mc().gameRenderer.mainRenderTarget(), 1, message -> {
                    }));
            pause(3);
            run(() -> mc().gui.setScreen(null));
        }
        run(() -> mc().gui.hud.toggle());
        for (Station station : STATIONS) {
            run(() -> {
                BlockPos at = station.centre().offset(0, 9, HALF + 5);
                server("gamemode spectator @a");
                server("tp @a %d %d %d 180 35".formatted(at.getX(), at.getY(), at.getZ()));
            });
            pause(50);
            run(() -> Screenshot.grab(mc().gameDirectory, "debugmap-" + station.id() + ".png",
                    mc().gameRenderer.mainRenderTarget(), 1, message -> {
                    }));
            pause(3);
        }
        run(() -> {
            writeReport();
            mc().stop();
        });
    }

    private static void writeReport() {
        List<String> report = new ArrayList<>(PROBLEMS);
        report.add("SUMMARY stations=" + STATIONS.size() + " problems=" + PROBLEMS.size());
        report.forEach(line -> System.out.println("[DebugMap] " + line));
        try {
            Files.write(Platform.gameDir().resolve("debugmap-report.txt"), report);
        } catch (IOException e) {
            e.printStackTrace();
        }
    }

    private static synchronized void problem(String text) {
        PROBLEMS.add("PROBLEM " + text);
    }

    // ------------------------------------------------------------------ in game

    private static Minecraft mc() {
        return Minecraft.getInstance();
    }

    private static void server(String command) {
        MinecraftServer server = mc().getSingleplayerServer();
        if (server != null) {
            server.execute(() -> server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), command));
        }
    }

    private static void teleport(Station station) {
        if (hub == null) {
            return;
        }
        BlockPos at = station.entrance();
        server("tp @a %d %d %d 180 10".formatted(at.getX(), at.getY(), at.getZ()));
        if (mc().player != null) {
            mc().player.sendSystemMessage(Component.literal("[DebugMap] " + station.title() + ": " + station.help()));
        }
    }

    private static void listStations() {
        if (mc().player == null) {
            return;
        }
        MutableComponent line = Component.literal("[DebugMap] Click a station (or /debugmap <name>):\n");
        for (Station station : STATIONS) {
            line.append(Component.literal("[" + station.title() + "] ").withStyle(style -> style
                    .withColor(ChatFormatting.AQUA)
                    .withClickEvent(new ClickEvent.RunCommand("/debugmap " + station.id()))));
        }
        if (!PROBLEMS.isEmpty()) {
            line.append(Component.literal("\n" + PROBLEMS.size() + " build problem(s), see debugmap-report.txt")
                    .withStyle(ChatFormatting.RED));
        }
        mc().player.sendSystemMessage(line);
    }

    // ------------------------------------------------------------------ building

    /** Runs commands with coordinates relative to a station centre; y 0 is the first block above the floor. */
    private static final class Builder {
        private final MinecraftServer server;
        private final BlockPos centre;

        Builder(MinecraftServer server, BlockPos centre) {
            this.server = server;
            this.centre = centre;
        }

        /** Runs a command and records why it failed. */
        void command(String command) {
            try {
                server.getCommands().getDispatcher().execute(command, server.createCommandSourceStack());
            } catch (CommandSyntaxException | RuntimeException e) {
                problem(command + " :: " + e.getMessage());
            }
        }

        /** For commands that may legitimately change nothing. */
        void optional(String command) {
            try {
                server.getCommands().getDispatcher().execute(command, server.createCommandSourceStack());
            } catch (CommandSyntaxException ignored) {
                // nothing to change
            }
        }

        private String pos(int x, int y, int z) {
            return (centre.getX() + x) + " " + (centre.getY() + y) + " " + (centre.getZ() + z);
        }

        void set(int x, int y, int z, String block) {
            command("setblock " + pos(x, y, z) + " " + block);
        }

        void fill(int x1, int y1, int z1, int x2, int y2, int z2, String block) {
            command("fill " + pos(x1, y1, z1) + " " + pos(x2, y2, z2) + " " + block);
        }

        void summon(String entity, double x, int y, double z, String nbt) {
            command("summon minecraft:%s %s %d %s %s".formatted(entity, centre.getX() + x + 0.5, centre.getY() + y,
                    centre.getZ() + z + 0.5, nbt));
        }

        void label(int x, int y, int z, String text) {
            summon("text_display", x, y, z, "{billboard:\"center\",line_width:260,text:\"%s\"}".formatted(text));
        }

        /** A command block with a button on top; pressing it runs the command. */
        void button(int x, int z, String label, String run) {
            set(x, 0, z, "minecraft:command_block{Command:\"%s\"}".formatted(run));
            set(x, 1, z, "minecraft:stone_button[face=floor]");
            label(x, 2, z, label);
        }

        /** A command block that repeats while the lever next to it is on. */
        void switched(int x, int z, String label, String run) {
            set(x, 0, z, "minecraft:repeating_command_block{Command:\"%s\",auto:0b}".formatted(run));
            set(x, 0, z + 1, "minecraft:lever[face=wall,facing=south]");
            label(x, 2, z, label);
        }

        void container(int x, int y, int z, String block, String... items) {
            StringBuilder list = new StringBuilder();
            for (int slot = 0; slot < items.length; slot++) {
                list.append(slot == 0 ? "" : ",").append("{Slot:").append(slot).append("b,")
                        .append(items[slot]).append('}');
            }
            set(x, y, z, block + "{Items:[" + list + "]}");
        }

        void prepare(Station station) {
            optional("fill " + pos(-HALF, 0, -HALF) + " " + pos(HALF, 14, HALF) + " minecraft:air");
            optional("kill @e[type=!minecraft:player,x=%d,y=%d,z=%d,dx=%d,dy=16,dz=%d]".formatted(
                    centre.getX() - HALF, centre.getY() - 1, centre.getZ() - HALF, HALF * 2, HALF * 2));
            optional("fill " + pos(-HALF, -1, -HALF) + " " + pos(HALF, -1, HALF) + " minecraft:smooth_stone");
            String border = "minecraft:" + station.colour() + "_concrete";
            fill(-HALF, -1, -HALF, HALF, -1, -HALF, border);
            fill(-HALF, -1, HALF, HALF, -1, HALF, border);
            fill(-HALF, -1, -HALF + 1, -HALF, -1, HALF - 1, border);
            fill(HALF, -1, -HALF + 1, HALF, -1, HALF - 1, border);
            label(0, 6, -HALF, station.title() + "\\n" + station.help());
        }
    }

    private static String item(String id, int count) {
        return "id:\"minecraft:" + id + "\",count:" + count;
    }

    // ------------------------------------------------------------------ stations

    private static void addStations() {
        STATIONS.clear();
        STATIONS.add(new Station("hub", "Hub", 0, 0, "white",
                "/debugmap lists stations, each has a waypoint. H world map, N modules, ` ClickHUD",
                DebugMap::hubStation));
        STATIONS.add(new Station("redstone", "Redstone", 1, 0, "red",
                "Redstone/BUD overlays, tick controls, /rstimeline", DebugMap::redstone));
        STATIONS.add(new Station("commands", "Command blocks", 2, 0, "orange",
                "Command block overlay and the better command block screen", DebugMap::commandBlocks));
        STATIONS.add(new Station("storage", "Storage", -1, 0, "brown",
                "/finditem, shulker and NBT tooltips, NBT HUD, mouse tweaks, /scanblocks", DebugMap::storage));
        STATIONS.add(new Station("building", "Building", -2, 0, "yellow",
                "Selected house: //copy //paste //materials. Right: ghost schematic, printer, easy place",
                DebugMap::building));
        STATIONS.add(new Station("mobs", "Mobs", 0, 1, "green",
                "Entity radar, health bars, mob AI visualizer, ranges, /glow", DebugMap::mobs));
        STATIONS.add(new Station("farm", "Farm and pickups", 1, 1, "lime",
                "Flip the lever, then /farmrate. Walk over the items for the pickup feed", DebugMap::farm));
        STATIONS.add(new Station("light", "Dark room", -1, 1, "black",
                "Light overlay, fullbright, held light", DebugMap::darkRoom));
        STATIONS.add(new Station("xray", "X-Ray", 0, -1, "gray",
                "Ores hidden in stone: X-Ray, instant break, reach", DebugMap::xray));
        STATIONS.add(new Station("ranges", "Ranges", 1, -1, "light_blue",
                "/ranges: spawner (16), mob spheres (24/32/128), beacon, conduit", DebugMap::ranges));
        STATIONS.add(new Station("portals", "Portals", -1, -1, "purple",
                "/portal, portal sound and screen tweaks", DebugMap::portals));
        STATIONS.add(new Station("tweaks", "Tweaks", 2, 1, "magenta",
                "Fire, water, powder snow, particles, falling blocks, dead mobs, nausea", DebugMap::tweaks));
        STATIONS.add(new Station("movement", "Movement", 2, -1, "cyan",
                "Freecam, freelook, no-clip, zoom, /ruler, bridging, placement restriction", DebugMap::movement));
        STATIONS.add(new Station("biomes", "Biomes", -2, 1, "blue",
                "Biome and chunk borders, map biome overlay", DebugMap::biomes));
        STATIONS.add(new Station("editor", "Editor showcase", 3, 0, "yellow",
                "/packide: open the datapack and resource pack m0_editor_showcase. Esc has a Showcase button",
                DebugMap::editorStation));
        STATIONS.add(new Station("survival", "Hunger and chat", -2, -1, "pink",
                "Hunger tweaks, chat highlight, secondary chat, histories", DebugMap::survival));
    }

    /** The custom blocks and items of the showcase resource pack on display, and the commands to try. */
    private static void editorStation(Builder b) {
        String[] shown = {"ruby_gem", "ruby_sword", "ruby_rod", "ruby_potion", "ruby_cube", "ruby_crate", "ruby_ore",
                "ruby_furnace", "ruby_slab", "ruby_stairs", "ruby_flower", "ruby_carpet", "ruby_compass"};
        for (int i = 0; i < shown.length; i++) {
            b.summon("item_display", -6 + i, 1, 3, ("{item:{id:\"minecraft:stone\",count:1,components:{\"minecraft:item_model\":"
                    + "\"showcase:%s\"}},billboard:\"vertical\",transformation:{left_rotation:[0f,0f,0f,1f],"
                    + "right_rotation:[0f,0f,0f,1f],translation:[0f,0f,0f],scale:[0.8f,0.8f,0.8f]}}").formatted(shown[i]));
        }
        b.label(0, 3, 3, "Custom models from the resource pack: models, textures, glyph fonts");
        b.label(0, 2, -4, "Open /packide, then m0_editor_showcase (datapack and resource pack)");
        b.label(-5, 2, -2, "Dialogs: press Esc and pick Showcase");
        b.label(5, 2, -2, "Functions, recipes, loot, jigsaw pool");
        b.button(-4, -1, "Open the dialog", "dialog show @p showcase:main_menu");
        b.button(-2, -1, "Run welcome", "function showcase:welcome");
        b.button(0, -1, "Give the custom items", "function showcase:give_gems");
        b.button(2, -1, "Scores demo", "function showcase:scores");
        b.button(4, -1, "Show the dungeon pool", "say Open worldgen/template_pool/start and press Assemble");
        b.container(-3, 0, -3, "minecraft:chest[facing=south]",
                item("paper", 1), item("stick", 1), item("diamond", 16), item("redstone", 64), item("flint", 8));
        b.command("give @a minecraft:paper[minecraft:item_model=\"showcase:ruby_gem\"] 1");
        b.command("give @a minecraft:stick[minecraft:item_model=\"showcase:ruby_rod\"] 1");
    }

    private static void hubStation(Builder b) {
        b.container(-3, 0, -3, "minecraft:chest[facing=south]",
                item("elytra", 1), item("firework_rocket", 64), item("spyglass", 1), item("ender_pearl", 16),
                item("water_bucket", 1), item("totem_of_undying", 1));
        b.container(3, 0, -3, "minecraft:barrel[facing=up]",
                item("oak_planks", 64), item("oak_stairs", 64), item("oak_slab", 64), item("oak_log", 64),
                item("glass_pane", 64), item("oak_door", 4), item("lantern", 16), item("torch", 64),
                item("chest", 8), item("red_bed", 1), item("cobblestone", 64));
        b.label(-3, 2, -3, "Travel kit");
        b.label(3, 2, -3, "Building blocks");
        String[] hotbar = {"wooden_axe", "torch 64", "stone 64", "oak_stairs 64", "diamond_pickaxe",
                "diamond_sword", "bow", "cooked_beef 64", "shulker_box"};
        for (int slot = 0; slot < hotbar.length; slot++) {
            b.command("item replace entity @a hotbar." + slot + " with minecraft:" + hotbar[slot]);
        }
        b.command("give @a minecraft:arrow 64");
        b.command("give @a minecraft:redstone 64");
    }

    private static void redstone(Builder b) {
        // Signal strength falling along a line.
        b.fill(-6, 0, -5, 6, 0, -5, "minecraft:redstone_wire[east=side,west=side]");
        b.set(-7, 0, -5, "minecraft:redstone_block");
        b.set(7, 0, -5, "minecraft:redstone_lamp");
        // Two observers watching each other make a clock.
        b.set(-5, 0, -2, "minecraft:observer[facing=east]");
        b.set(-4, 0, -2, "minecraft:observer[facing=west]");
        b.set(-6, 0, -2, "minecraft:redstone_lamp");
        // A comparator reading a partly filled chest.
        b.container(-5, 0, 1, "minecraft:chest[facing=south]", item("stone", 64), item("stone", 64),
                item("stone", 64), item("stone", 64), item("stone", 64), item("stone", 64));
        b.set(-4, 0, 1, "minecraft:comparator[facing=west]");
        b.fill(-3, 0, 1, 1, 0, 1, "minecraft:redstone_wire[east=side,west=side]");
        b.set(2, 0, 1, "minecraft:redstone_lamp");
        // Repeaters with every delay, started by a lever.
        for (int delay = 1; delay <= 4; delay++) {
            b.set(-6 + delay * 2, 0, 4, "minecraft:repeater[facing=west,delay=" + delay + "]");
            b.set(-5 + delay * 2, 0, 4, "minecraft:redstone_wire[east=side,west=side]");
        }
        b.set(-5, 0, 4, "minecraft:lever[face=floor,facing=east]");
        b.set(4, 0, 4, "minecraft:redstone_lamp");
        // A quasi-powered piston: it has power but has not been updated.
        b.set(5, 0, 0, "minecraft:piston[facing=east]");
        b.set(5, 2, 0, "minecraft:redstone_block");
        b.label(5, 3, 0, "BUD piston");
        b.set(5, 0, -2, "minecraft:note_block");
        b.set(5, 0, 3, "minecraft:hopper[facing=down]");
    }

    private static void commandBlocks(Builder b) {
        b.set(-4, 0, -2, "minecraft:command_block[facing=east]{Command:\"say Impulse command block\"}");
        b.set(-3, 0, -2, "minecraft:chain_command_block[facing=east]{Command:\"say Chained after it\",auto:1b}");
        b.set(-2, 0, -2,
                "minecraft:chain_command_block[facing=east,conditional=true]{Command:\"say Conditional\",auto:1b}");
        b.set(-4, 1, -2, "minecraft:stone_button[face=floor]");
        b.set(2, 0, -2, "minecraft:repeating_command_block{Command:\"particle minecraft:happy_villager ~ ~1.5 ~ "
                + "0.3 0.3 0.3 0 2\",auto:1b}");
        b.label(2, 2, -2, "Repeating");
        b.set(0, 0, 2, "minecraft:command_block{Command:\"execute as @a at @s run tellraw @s "
                + "{text:'A long command to try the editor on'}\"}");
    }

    private static void storage(Builder b) {
        String sword = item("diamond_sword", 1) + ",components:{\"minecraft:custom_name\":\"Debug Blade\","
                + "\"minecraft:enchantments\":{\"minecraft:sharpness\":5},"
                + "\"minecraft:custom_data\":{owner:\"M0\",level:7,tags:[\"a\",\"b\"]}}";
        String shulker = item("shulker_box", 1) + ",components:{\"minecraft:container\":["
                + "{slot:0,item:{id:\"minecraft:emerald\",count:32}},"
                + "{slot:4,item:{id:\"minecraft:diamond\",count:5}},"
                + "{slot:13,item:{id:\"minecraft:golden_apple\",count:3}}]}";
        b.container(-5, 0, -4, "minecraft:chest[facing=south]", item("diamond", 64), sword, shulker,
                item("ender_pearl", 16));
        b.container(-3, 0, -4, "minecraft:chest[facing=south,type=left]", item("iron_ingot", 64),
                item("gold_ingot", 64), item("copper_ingot", 64));
        b.container(-2, 0, -4, "minecraft:chest[facing=south,type=right]", item("redstone", 64), item("lapis_lazuli", 64));
        b.container(0, 0, -4, "minecraft:barrel[facing=up]", item("oak_log", 64), item("spruce_log", 64),
                item("birch_log", 64));
        b.container(2, 0, -4, "minecraft:purple_shulker_box[facing=up]", item("netherite_ingot", 4), sword);
        b.container(4, 0, -4, "minecraft:hopper[facing=down]", item("wheat", 12));
        // An unsorted chest for dragging and scrolling stacks.
        String[] mixed = new String[18];
        String[] kinds = {"dirt", "sand", "gravel", "cobblestone", "andesite", "granite"};
        for (int i = 0; i < mixed.length; i++) {
            mixed[i] = item(kinds[i % kinds.length], 1 + i * 3);
        }
        b.container(-5, 0, 0, "minecraft:chest[facing=south]", mixed);
        b.set(0, 0, 1, "minecraft:oak_sign[rotation=0]{front_text:{messages:[\"Sign with\",\"block data\",\"for the\","
                + "\"NBT HUD\"]}}");
        b.set(3, 0, 1, "minecraft:smooth_stone");
        b.summon("item_frame", 3, 0, 2, "{Facing:3b,Item:{" + sword + "}}");
        b.summon("armor_stand", 5, 0, 1, "{ShowArms:1b,equipment:{head:{id:\"minecraft:diamond_helmet\",count:1}}}");
    }

    private static void building(Builder b) {
        // The sample house spans x -7..-1, y 0..4, z -5..1.
        b.fill(-7, 0, -5, -1, 0, 1, "minecraft:cobblestone");
        b.fill(-7, 1, -5, -1, 3, 1, "minecraft:oak_planks hollow");
        b.fill(-6, 1, -4, -2, 3, 0, "minecraft:air");
        for (int[] corner : new int[][]{{-7, -5}, {-1, -5}, {-7, 1}, {-1, 1}}) {
            b.fill(corner[0], 1, corner[1], corner[0], 3, corner[1], "minecraft:oak_log");
        }
        b.fill(-5, 2, -5, -3, 2, -5, "minecraft:glass_pane[east=true,west=true]");
        b.set(-4, 1, 1, "minecraft:oak_door[facing=north,half=lower]");
        b.set(-4, 2, 1, "minecraft:oak_door[facing=north,half=upper]");
        b.fill(-7, 4, -5, -1, 4, -5, "minecraft:oak_stairs[facing=south]");
        b.fill(-7, 4, 1, -1, 4, 1, "minecraft:oak_stairs[facing=north]");
        b.fill(-7, 4, -4, -1, 4, 0, "minecraft:oak_slab");
        b.set(-6, 1, -4, "minecraft:chest[facing=south]{Items:[{Slot:0b,id:\"minecraft:bread\",count:12}]}");
        b.set(-2, 1, -4, "minecraft:red_bed[facing=south,part=foot]");
        b.set(-2, 1, -3, "minecraft:red_bed[facing=south,part=head]");
        b.set(-6, 1, 0, "minecraft:lantern");
        // Half of a copy where the schematic is placed, with mistakes.
        b.fill(1, 0, -5, 7, 0, 1, "minecraft:cobblestone");
        b.fill(1, 1, -5, 7, 1, -5, "minecraft:oak_planks");
        b.set(3, 1, -5, "minecraft:stone");
        b.set(5, 1, -5, "minecraft:dirt");
        b.set(4, 1, -3, "minecraft:glass");
        b.label(4, 6, 2, "Placed schematic");
        // Flat space for placement patterns.
        b.fill(-4, -1, 3, 4, -1, 6, "minecraft:white_concrete");
    }

    private static void pen(Builder b, int x, int z, boolean roof, String label) {
        b.fill(x - 2, 0, z - 2, x + 2, 1, z + 2, "minecraft:glass hollow");
        b.fill(x - 1, 0, z - 1, x + 1, 1, z + 1, "minecraft:air");
        b.fill(x - 2, -1, z - 2, x + 2, -1, z + 2, "minecraft:grass_block");
        // Undead would burn in an open pen.
        if (roof) {
            b.fill(x - 2, 2, z - 2, x + 2, 2, z + 2, "minecraft:smooth_stone_slab");
        }
        b.label(x, 4, z, label);
    }

    private static void mobs(Builder b) {
        pen(b, -5, -4, false, "Passive");
        pen(b, 1, -4, true, "Hostile");
        pen(b, -5, 3, false, "Villagers");
        pen(b, 1, 3, false, "Neutral");
        String keep = "{PersistenceRequired:1b}";
        for (String type : new String[]{"cow", "sheep", "pig", "chicken"}) {
            b.summon(type, -5, 0, -4, keep);
        }
        b.summon("zombie", 0, 0, -4, keep);
        b.summon("skeleton", 1, 0, -5, keep);
        b.summon("creeper", 2, 0, -4, keep);
        b.summon("spider", 1, 0, -3, keep);
        b.set(-6, 0, 2, "minecraft:lectern");
        b.set(-4, 0, 4, "minecraft:composter");
        b.summon("villager", -5, 0, 3, keep);
        b.summon("villager", -4, 0, 2, keep);
        b.summon("wolf", 0, 0, 3, keep);
        b.summon("iron_golem", 2, 0, 3, keep);
        b.summon("horse", 5, 0, -1, "{PersistenceRequired:1b,NoAI:1b,Health:5.0f}");
        b.label(5, 3, -1, "Damaged");
        b.summon("armor_stand", 6, 0, 3, "{}");
        b.button(5, 6, "Remove loose items", "kill @e[type=minecraft:item,distance=..24]");
    }

    private static void farm(Builder b) {
        b.set(-4, 0, -3, "minecraft:chest[facing=south]");
        b.set(-4, 1, -3, "minecraft:hopper[facing=down]");
        // The command block stands apart from the hopper, which its power would lock.
        b.switched(-1, -3, "Item source",
                "summon minecraft:item ~-3 ~4 ~ {Item:{id:'minecraft:iron_ingot',count:1}}");
        // Selected for /farmrate start selection.
        b.fill(-5, -1, -4, -3, -1, -2, "minecraft:lime_concrete");
        String[] loot = {"diamond", "emerald", "gold_ingot", "apple", "oak_log", "arrow", "ender_pearl",
                "enchanted_golden_apple", "netherite_scrap", "bone"};
        for (int i = 0; i < loot.length; i++) {
            b.summon("item", -5 + i, 0, 3 + i % 2, "{Item:{id:\"minecraft:" + loot[i] + "\",count:" + (i + 1)
                    + "},Age:-32768s}");
        }
        b.button(4, -3, "More items", "summon minecraft:item ~-2 ~1 ~3 {Item:{id:'minecraft:diamond',count:7}}");
        b.button(6, -3, "Experience", "summon minecraft:experience_orb ~-2 ~1 ~3 {Value:20}");
        b.label(0, 2, 4, "Walk here in survival");
    }

    private static void darkRoom(Builder b) {
        b.fill(-6, 0, -6, 6, 4, 5, "minecraft:deepslate_bricks hollow");
        b.fill(-1, 0, 5, 1, 2, 5, "minecraft:air");
        // A bend behind the door keeps daylight out.
        b.fill(-3, 0, 2, 3, 3, 2, "minecraft:deepslate_bricks");
        b.set(-4, 0, -4, "minecraft:torch");
        b.set(4, 0, -4, "minecraft:soul_torch");
        b.fill(0, 0, -4, 0, 1, -2, "minecraft:deepslate_bricks");
    }

    private static void xray(Builder b) {
        b.fill(-6, 0, -6, 6, 7, 4, "minecraft:stone");
        String[] ores = {"coal_ore", "iron_ore", "copper_ore", "gold_ore", "redstone_ore", "lapis_ore", "diamond_ore",
                "emerald_ore", "ancient_debris"};
        for (int i = 0; i < ores.length; i++) {
            int x = -5 + (i % 5) * 2;
            int z = -4 + (i / 5) * 4;
            b.fill(x, 2 + i % 3, z, x + 1, 3 + i % 3, z + 1, "minecraft:" + ores[i]);
        }
        b.fill(-1, 0, 2, 1, 2, 4, "minecraft:air");
        b.set(0, 0, 2, "minecraft:spawner");
        b.set(6, 0, 6, "minecraft:obsidian");
        b.label(6, 2, 6, "Instant break");
    }

    private static void ranges(Builder b) {
        b.fill(-6, 0, -5, -2, 0, -1, "minecraft:iron_block");
        b.fill(-5, 1, -4, -3, 1, -2, "minecraft:iron_block");
        b.set(-4, 2, -3, "minecraft:beacon");
        b.set(3, 0, -4, "minecraft:spawner{SpawnData:{entity:{id:\"minecraft:pig\"}}}");
        b.label(3, 2, -4, "Spawner");
        b.fill(1, 0, 1, 5, 4, 5, "minecraft:glass hollow");
        b.fill(2, 1, 2, 4, 3, 4, "minecraft:water");
        b.set(3, 2, 3, "minecraft:conduit[waterlogged=true]");
        b.set(-4, 0, 3, "minecraft:sculk_sensor");
        b.set(-1, 0, 3, "minecraft:bee_nest");
        b.set(-6, 0, 3, "minecraft:lightning_rod");
    }

    private static void portals(Builder b) {
        b.fill(-6, 0, -3, -3, 4, -3, "minecraft:obsidian");
        b.fill(-5, 1, -3, -4, 3, -3, "minecraft:nether_portal[axis=x]");
        b.fill(4, 0, -1, 4, 4, 2, "minecraft:obsidian");
        b.fill(4, 1, 0, 4, 3, 1, "minecraft:nether_portal[axis=z]");
        b.button(0, 5, "Creative", "gamemode creative @p");
    }

    private static void tweaks(Builder b) {
        b.fill(-6, -1, -4, -4, -1, -2, "minecraft:netherrack");
        b.fill(-6, 0, -4, -4, 0, -2, "minecraft:fire");
        b.label(-5, 3, -3, "Fire");
        b.fill(-2, 0, -4, 1, 2, -1, "minecraft:glass");
        b.fill(-1, 0, -3, 0, 2, -2, "minecraft:water");
        b.fill(-1, 0, -1, 0, 1, -1, "minecraft:air");
        b.label(0, 4, -3, "Water");
        b.fill(3, 0, -4, 5, 1, -2, "minecraft:powder_snow");
        b.label(4, 3, -3, "Powder snow");
        b.set(-6, 0, 1, "minecraft:campfire");
        b.set(-4, 0, 1, "minecraft:soul_campfire");
        b.set(-2, 0, 1, "minecraft:enchanting_table");
        b.set(0, 0, 1, "minecraft:ender_chest");
        b.set(2, 0, 1, "minecraft:oak_sign{front_text:{messages:[\"Block\",\"entities\",\"\",\"\"]}}");
        b.summon("armor_stand", 4, 0, 1, "{}");
        b.set(6, 0, 1, "minecraft:smooth_stone_slab");
        b.switched(6, 4, "Falling sand",
                "summon minecraft:falling_block ~ ~8 ~-3 {BlockState:{Name:'minecraft:sand'}}");
        b.button(-5, 5, "Nausea", "effect give @p minecraft:nausea 15");
        b.button(-2, 5, "Dying mob", "summon minecraft:cow ~ ~ ~-2 {Health:0.0f,DeathTime:1s}");
        b.button(1, 5, "Survival", "gamemode survival @p");
        b.button(3, 5, "Creative", "gamemode creative @p");
    }

    private static void movement(Builder b) {
        // Thick walls with a sealed room, for freecam and no-clip.
        b.fill(-7, 0, -7, -1, 4, -2, "minecraft:stone_bricks");
        b.fill(-5, 0, -5, -3, 2, -4, "minecraft:air");
        b.set(-4, 0, -5, "minecraft:chest[facing=south]{Items:[{Slot:0b,id:\"minecraft:nether_star\",count:1}]}");
        // Ruler: a mark every five blocks.
        b.fill(6, -1, -7, 6, -1, 7, "minecraft:white_concrete");
        for (int z = -5; z <= 5; z += 5) {
            b.set(6, -1, z, "minecraft:black_concrete");
            b.label(6, 1, z, (5 - z) + " blocks");
        }
        // A pit with two ledges for bridging.
        b.fill(-6, -3, 2, 1, -1, 5, "minecraft:air");
        b.fill(-6, -1, 2, -5, -1, 5, "minecraft:cyan_concrete");
        b.fill(0, -1, 2, 1, -1, 5, "minecraft:cyan_concrete");
        b.fill(3, 0, -3, 3, 11, -3, "minecraft:scaffolding");
        b.label(3, 13, -3, "Lookout");
    }

    private static void biomes(Builder b) {
        String[] biomes = {"plains", "desert", "snowy_plains", "swamp", "cherry_grove"};
        int width = 3;
        for (int i = 0; i < biomes.length; i++) {
            int x = -HALF + 1 + i * width;
            // The flat world already is plains.
            b.optional("fillbiome " + b.pos(x, -1, -HALF + 1) + " " + b.pos(x + width - 1, 10, HALF - 1)
                    + " minecraft:" + biomes[i]);
            b.fill(x, -1, -5, x + width - 1, -1, 3, "minecraft:grass_block");
            b.set(x + 1, -1, -1, "minecraft:water");
            b.label(x + 1, 2 + i % 2, -3, biomes[i]);
        }
    }

    private static void survival(Builder b) {
        b.button(-6, -3, "Survival + hunger", "gamemode survival @p");
        b.set(-6, 0, -4,
                "minecraft:chain_command_block[facing=north]{Command:\"effect give @p minecraft:hunger 20 80\",auto:1b}");
        b.button(-3, -3, "Hurt yourself", "damage @p 6");
        b.button(0, -3, "Creative", "gamemode creative @p");
        b.button(3, -3, "Chat samples", "tellraw @a {text:'<Steve> hello @M0dii, the farm is done'}");
        b.button(6, -3, "Announce", "say Server restart in 5 minutes");
        b.container(0, 0, 2, "minecraft:chest[facing=south]", item("cooked_beef", 64), item("bread", 64),
                item("golden_carrot", 64), item("golden_apple", 16), item("rotten_flesh", 32), item("cake", 1),
                item("honey_bottle", 16), item("suspicious_stew", 1));
        b.label(0, 2, 2, "Food");
        b.set(3, 0, 2, "minecraft:cake");
    }
}
