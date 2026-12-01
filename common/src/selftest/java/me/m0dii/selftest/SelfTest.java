package me.m0dii.selftest;

import bettercommandblockui.main.config.ConfigScreen;
import bettercommandblockui.main.ui.screen.BetterCommandBlockScreen;
import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.tree.CommandNode;
import eu.midnightdust.lib.config.MidnightConfig;
import me.m0dii.M0DevToolsClient;
import me.m0dii.modules.Module;
import me.m0dii.modules.chat.SecondaryChatConfigScreen;
import me.m0dii.modules.clickgui.ModuleBrowserScreen;
import me.m0dii.modules.clickgui.ModuleRegistry;
import me.m0dii.modules.commandhistory.CommandHistoryScreen;
import me.m0dii.modules.debugdraw.DebugDrawScreen;
import me.m0dii.modules.entityradar.EntityRadarModule;
import me.m0dii.modules.entityradar.EntityRadarScreen;
import me.m0dii.modules.freecam.FreecamModule;
import me.m0dii.modules.getdata.GetDataSyncClient;
import me.m0dii.modules.itemdata.ItemDataSyncClient;
import me.m0dii.modules.macros.gui.MacroConfigScreen;
import me.m0dii.modules.macros.gui.MacroHudEditorScreen;
import me.m0dii.modules.macros.gui.MacroPanelEditorScreen;
import me.m0dii.modules.macros.gui.MacroPanelScreen;
import me.m0dii.modules.macros.gui.MacroWorkbenchScreen;
import me.m0dii.modules.messagehistory.MessageHistoryScreen;
import me.m0dii.modules.nbttooltip.ShulkerPreviewTooltipComponent;
import me.m0dii.modules.nbttooltip.ShulkerPreviewTooltipData;
import me.m0dii.modules.scripting.KotlinAddon;
import me.m0dii.modules.scripting.ScriptDirectives;
import me.m0dii.modules.scripting.ScriptExecutionException;
import me.m0dii.modules.scripting.ScriptRunner;
import me.m0dii.modules.scripting.ScriptSnippets;
import me.m0dii.modules.scripting.ScriptTypes;
import me.m0dii.modules.scripting.gui.ScriptEditorScreen;
import me.m0dii.modules.scripting.ide.ScriptNames;
import me.m0dii.modules.waypoints.WaypointScreen;
import me.m0dii.modules.worldedit.WorldEditModule;
import me.m0dii.modules.worldedit.WorldEditSyncPayloads;
import me.m0dii.modules.xray.XrayConfigScreen;
import me.m0dii.platform.Platform;
import me.m0dii.platform.client.HudElementRegistry;
import me.m0dii.platform.client.VanillaHudElements;
import me.m0dii.platform.command.ClientCommandRegistrationCallback;
import me.m0dii.platform.command.ClientCommandSource;
import me.m0dii.platform.event.ClientPlayConnectionEvents;
import me.m0dii.platform.event.ClientSendMessageEvents;
import me.m0dii.platform.event.ClientTickEvents;
import me.m0dii.platform.event.ScreenInputEvents;
import me.m0dii.platform.network.ClientPlayNetworking;
import me.m0dii.render.OverlayRenderEvents;
import me.m0dii.utils.ModConfig;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipComponent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonInfo;
import net.minecraft.client.multiplayer.chat.GuiMessage;
import net.minecraft.commands.CommandBuildContext;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.CommandBlockEntity;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.phys.EntityHitResult;
import org.spongepowered.asm.mixin.MixinEnvironment;

import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

/**
 * An end-to-end check that runs the same way on every loader: it starts a world, drives screens, commands,
 * networking, input, rendering and scripting through the public mod code, writes a report and closes the game.
 * <p>
 * Development only; run with {@code ./gradlew :fabric:runSelfTest} or {@code :neoforge:runSelfTest}.
 * The result is in {@code selftest-report.txt} inside the run directory.
 */
public final class SelfTest {
    private static final List<String> EXAMPLE_SCRIPTS = List.of(
            "client-effects/particle-ring",
            "inventory/give-starter-kit",
            "utility/report-player-status",
            "world/place-diamond-block-below");
    private static final List<String> SCRIPT_EXTENSIONS = List.of(".groovy", ".js", ".kts");
    /** False when the run deliberately leaves the Kotlin add-on out. */
    private static final boolean EXPECT_KOTLIN =
            Boolean.parseBoolean(System.getProperty("m0dev.selftest.kotlin", "true"));
    private static final List<String> SCRIPT_SUCCESS_PREFIXES = List.of("Spawned", "Gave", "Player ", "Placed");
    private static final String BLOCKED_CHAT = "m0dev-selftest-blocked";
    private static final int WORLD_TIMEOUT = 20 * 180;
    private static final int DEFAULT_TIMEOUT = 20 * 30;

    private static final Deque<Step> STEPS = new ArrayDeque<>();
    private static final List<String> REPORT = new ArrayList<>();

    private static int stepTicks;
    private static int failures;
    private static boolean finished;
    private static boolean planned;
    private static boolean inWorld;

    private static int hudFrames;
    private static int crosshairFrames;
    private static int overlayFrames;
    private static int disconnects;
    private static final List<String> CHAT_SEEN = new ArrayList<>();
    private static final List<String> SCREEN_INPUT = new ArrayList<>();

    private SelfTest() {
    }

    private record Step(String name, int timeout, boolean essential, BooleanSupplier body) {
    }

    /** Called during client initialisation, so that HUD registrations are still possible on every loader. */
    public static void start() {
        System.setProperty("m0dev.debug.bypassServerSideOptIn", "true");

        HudElementRegistry.attachElementBefore(VanillaHudElements.CHAT,
                Identifier.fromNamespaceAndPath("m0-dev-tools", "selftest_hud"), (graphics, delta) -> hudFrames++);
        HudElementRegistry.replaceElement(VanillaHudElements.CROSSHAIR, original -> (graphics, delta) -> {
            crosshairFrames++;
            original.extractRenderState(graphics, delta);
        });
        OverlayRenderEvents.AFTER_ENTITIES.register(context -> overlayFrames++);
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> disconnects++);
        ClientSendMessageEvents.ALLOW_CHAT.register(message -> {
            CHAT_SEEN.add(message);
            return !BLOCKED_CHAT.equals(message);
        });
        ScreenInputEvents.ALLOW_MOUSE_CLICK.register((screen, event) -> SCREEN_INPUT.add("click") || true);
        ScreenInputEvents.BEFORE_MOUSE_RELEASE.register((screen, event) -> SCREEN_INPUT.add("release"));
        ScreenInputEvents.ALLOW_MOUSE_SCROLL.register((screen, x, y, h, v) -> SCREEN_INPUT.add("scroll") || true);
        ScreenInputEvents.ALLOW_KEY_PRESS.register((screen, event) -> SCREEN_INPUT.add("key") || true);

        ClientTickEvents.END_CLIENT_TICK.register(SelfTest::tick);
    }

    private static void tick(Minecraft client) {
        if (finished) {
            return;
        }
        if (!planned) {
            // Deferred to the first tick, when every module has been registered.
            planned = true;
            plan();
        }
        Step step = STEPS.peek();
        if (step == null) {
            finish(client);
            return;
        }
        if (inWorld && client.player == null) {
            inWorld = false;
            fail("player stays in the world", "disconnected before step: " + step.name());
            STEPS.clear();
            return;
        }
        try {
            if (step.body().getAsBoolean()) {
                pass(step.name());
            } else if (++stepTicks > step.timeout()) {
                fail(step.name(), "timed out");
                abortIfEssential(step);
            } else {
                return;
            }
        } catch (Throwable error) {
            error.printStackTrace();
            fail(step.name(), String.valueOf(error));
            abortIfEssential(step);
        }
        STEPS.poll();
        stepTicks = 0;
    }

    private static void abortIfEssential(Step step) {
        if (step.essential()) {
            STEPS.clear();
            STEPS.add(step); // removed by the caller
        }
    }

    private static void pass(String name) {
        if (!name.startsWith("~")) {
            REPORT.add("PASS " + name);
            System.out.println("[SelfTest] PASS " + name);
        }
    }

    private static void fail(String name, String detail) {
        failures++;
        REPORT.add("FAIL " + name + " :: " + detail);
        System.out.println("[SelfTest] FAIL " + name + " :: " + detail);
    }

    private static void finish(Minecraft client) {
        finished = true;
        String summary = "SUMMARY loader=" + Platform.loaderName() + " failures=" + failures;
        REPORT.add(summary);
        System.out.println("[SelfTest] " + summary);
        try {
            Files.write(Platform.gameDir().resolve("selftest-report.txt"), REPORT);
        } catch (IOException e) {
            e.printStackTrace();
        }
        client.stop();
    }

    // ------------------------------------------------------------------ plan helpers

    private static void run(String name, Runnable action) {
        STEPS.add(new Step(name, DEFAULT_TIMEOUT, false, () -> {
            action.run();
            return true;
        }));
    }

    private static void await(String name, BooleanSupplier condition) {
        STEPS.add(new Step(name, DEFAULT_TIMEOUT, false, condition));
    }

    private static void pause(int ticks) {
        int[] left = {ticks};
        STEPS.add(new Step("~pause", ticks + 5, false, () -> --left[0] <= 0));
    }

    private static void check(String name, BooleanSupplier condition) {
        run(name, () -> require(condition.getAsBoolean(), "condition is false"));
    }

    private static void require(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }

    private static Minecraft mc() {
        return Minecraft.getInstance();
    }

    private static void server(String command) {
        MinecraftServer server = mc().getSingleplayerServer();
        server.execute(() -> server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), command));
    }

    private static void screenshot(String name) {
        Screenshot.grab(mc().gameDirectory, "selftest-" + name + ".png",
                mc().gameRenderer.mainRenderTarget(), 1, message -> {
                });
    }

    private static void setScreen(Screen screen) {
        mc().gui.setScreen(screen);
    }

    @SuppressWarnings("unchecked")
    private static List<String> chatLines() {
        try {
            Object chat = mc().gui.hud.getChat();
            Field field = chat.getClass().getDeclaredField("allMessages");
            field.setAccessible(true);
            return ((List<GuiMessage>) field.get(chat)).stream().map(m -> m.content().getString()).toList();
        } catch (ReflectiveOperationException e) {
            throw new AssertionError(e);
        }
    }

    private static Object invoke(Object target, String name, Object... args) {
        try {
            for (Method method : target.getClass().getDeclaredMethods()) {
                if (method.getName().equals(name) && method.getParameterCount() == args.length) {
                    method.setAccessible(true);
                    return method.invoke(target, args);
                }
            }
            throw new AssertionError("No method " + name);
        } catch (ReflectiveOperationException e) {
            throw new AssertionError("Cannot invoke " + name, e);
        }
    }

    private static void pressKey(int key, int keycode) {
        long handle = mc().getWindow().handle();
        invoke(mc().keyboardHandler, "keyPress", handle, InputConstants.PRESS, new KeyEvent(key, keycode, 0));
        invoke(mc().keyboardHandler, "keyPress", handle, InputConstants.RELEASE, new KeyEvent(key, keycode, 0));
    }

    // ------------------------------------------------------------------ plan

    private static void plan() {
        STEPS.add(new Step("game finished loading", WORLD_TIMEOUT, true,
                () -> mc().isGameLoadFinished() && mc().gui.overlay() == null));
        run("every mixin applies", () -> MixinEnvironment.getCurrentEnvironment().audit());
        run("create a flat creative world", SelfTest::createWorld);
        STEPS.add(new Step("join the world", WORLD_TIMEOUT, true,
                () -> mc().player != null && mc().level != null && mc().gui.screen() == null));
        run("~setup", () -> {
            mc().options.pauseOnLostFocus = false;
            server("time set noon");
            server("gamemode creative @a");
            inWorld = true;
        });
        pause(80);
        run("~world shot", () -> screenshot("world"));

        planEventsAndHud();
        planCommands();
        planNetworking();
        planFreecam();
        planEntityRadar();
        planInput();
        planScreens();
        planModules();
        planWorldMap();
        planScripts();
        planSnippets();

        run("leave the world", () -> {
            inWorld = false;
            mc().disconnectFromWorld(Component.literal("self test done"));
        });
        pause(40);
        check("client disconnect event fired", () -> disconnects > 0);
    }

    private static void createWorld() {
        String name = "m0dev-selftest-" + System.currentTimeMillis();
        LevelSettings settings = new LevelSettings(name, GameType.CREATIVE,
                LevelSettings.DifficultySettings.DEFAULT, true, WorldDataConfiguration.DEFAULT);
        mc().createWorldOpenFlows().createFreshLevel(name, settings, new WorldOptions(1234L, false, false),
                WorldPresets::createTestWorldDimensions, mc().gui.screen());
    }

    private static void planEventsAndHud() {
        check("added HUD layer renders", () -> hudFrames > 0);
        check("wrapped vanilla HUD layer renders", () -> crosshairFrames > 0);
        check("level overlay extraction runs", () -> overlayFrames > 0);

        int[] before = new int[1];
        run("~hide hud", () -> mc().gui.hud.toggle());
        pause(5);
        run("~count", () -> before[0] = hudFrames);
        pause(10);
        run("added HUD layer hides with F1", () -> {
            int after = hudFrames;
            mc().gui.hud.toggle();
            require(after == before[0], "rendered " + (after - before[0]) + " frames while hidden");
        });

        run("shulker tooltip component is registered", () -> require(
                ClientTooltipComponent.create(new ShulkerPreviewTooltipData(List.of(new ItemStack(Items.DIAMOND))))
                        instanceof ShulkerPreviewTooltipComponent, "wrong tooltip component"));

        run("~send blocked chat", () -> mc().player.connection.sendChat(BLOCKED_CHAT));
        run("~send normal chat", () -> mc().player.connection.sendChat("m0dev-selftest-allowed"));
        pause(40);
        check("chat listener sees outgoing messages", () -> CHAT_SEEN.contains(BLOCKED_CHAT));
        check("refused chat is not sent", () -> chatLines().stream().noneMatch(l -> l.contains(BLOCKED_CHAT)));
        check("allowed chat is sent", () -> chatLines().stream().anyMatch(l -> l.contains("m0dev-selftest-allowed")));
    }

    private static void planCommands() {
        Map<String, CommandNode<ClientCommandSource>> commands = new LinkedHashMap<>();
        run("client commands are in the command tree", () -> {
            CommandDispatcher<ClientCommandSource> neutral = new CommandDispatcher<>();
            CommandBuildContext context = CommandBuildContext.simple(mc().player.connection.registryAccess(),
                    mc().level.enabledFeatures());
            ClientCommandRegistrationCallback.EVENT.listeners().forEach(c -> c.register(neutral, context));
            neutral.getRoot().getChildren().forEach(node -> commands.put(node.getName(), node));
            require(commands.size() > 20, "only " + commands.size() + " client commands");
            ClientCommandSource probe = new ProbeSource();
            var root = mc().player.connection.getCommands().getRoot();
            List<String> missing = commands.values().stream()
                    .filter(node -> node.getRequirement().test(probe))
                    .map(CommandNode::getName)
                    .filter(name -> root.getChild(name) == null)
                    .toList();
            require(missing.isEmpty(), "missing " + missing);
        });
        run("~math", () -> mc().player.connection.sendCommand("math 6*7"));
        await("client command with arguments answers", () -> chatLines().stream().anyMatch(l -> l.contains("42")));
        check("mod WorldEdit commands stay usable alongside themselves", () -> {
            require(WorldEditModule.INSTANCE.isEnabled(), "WorldEdit module is not on by default");
            var tree = mc().player.connection.getCommands().getRoot();
            return tree.getChild("/set") != null && tree.getChild("/set").canUse(
                    mc().player.connection.getSuggestionsProvider());
        });
        run("~info", () -> mc().player.connection.sendCommand("m0info"));
        await("diagnostics list every script engine and server feature", () -> chatLines().stream().anyMatch(
                l -> l.contains("Script engines: Groovy ok, JavaScript ok, Kotlin " + (EXPECT_KOTLIN ? "ok" : "missing")))
                && chatLines().stream().anyMatch(l -> l.startsWith("Server features:")
                && !l.contains("unavailable")));
        run("~server command", () -> mc().player.connection.sendCommand("mobai status"));
        pause(20);
        check("server commands are registered",
                () -> mc().player.connection.getCommands().getRoot().getChild("mobai") != null
                        && chatLines().stream().noneMatch(l -> l.contains("Unknown or incomplete command")));
        Map<Module, Boolean> enabled = new LinkedHashMap<>();
        run("~remember modules", () -> ModuleRegistry.allModules()
                .forEach(module -> enabled.put(module, module.isEnabled())));
        run("every client command runs bare without crashing", () -> {
            for (var node : commands.values()) {
                if (node.getCommand() != null) {
                    mc().player.connection.sendCommand(node.getName());
                }
            }
        });
        pause(20);
        check("no client command threw",
                () -> chatLines().stream().noneMatch(l -> l.contains("An unexpected error occurred")));
        run("~restore modules", () -> {
            enabled.forEach(Module::setEnabled);
            setScreen(null);
        });
        pause(5);
    }

    private static void planFreecam() {
        run("~freecam on", () -> FreecamModule.INSTANCE.setEnabled(true));
        pause(10);
        run("~attack and use self", () -> {
            mc().gameMode.attack(mc().player, mc().player);
            mc().gameMode.interact(mc().player, mc().player, new EntityHitResult(mc().player),
                    InteractionHand.MAIN_HAND);
        });
        pause(20);
        check("targeting your own player in freecam does not get you kicked", () -> mc().player != null);
        run("~freecam off", () -> FreecamModule.INSTANCE.setEnabled(false));
        pause(10);
    }

    private static void planEntityRadar() {
        run("~spawn mobs", () -> {
            BlockPos pos = mc().player.blockPosition().offset(6, 0, 6);
            for (String type : new String[]{"slime", "zombie", "cow"}) {
                server("summon minecraft:%s %d %d %d {NoAI:1b}".formatted(type, pos.getX(), pos.getY(), pos.getZ()));
            }
        });
        pause(30);
        check("entity radar counts do not overlap", () -> {
            EntityRadarModule radar = EntityRadarModule.INSTANCE;
            return radar.getHostileCount() >= 2 && radar.getPassiveCount() >= 1 && radar.getNeutralCount() >= 0;
        });
        run("entity radar radius setting changes the radius", () -> {
            var radius = EntityRadarModule.INSTANCE.numericSettings().getFirst();
            double before = radius.value();
            radius.set(32);
            require(ModConfig.entityRadarRadius == 32, "radius is " + ModConfig.entityRadarRadius);
            radius.set(before);
        });
        run("~remove mobs", () -> server("kill @e[type=!minecraft:player]"));
        pause(10);
    }

    private static void planNetworking() {
        AtomicReference<String> blockData = new AtomicReference<>();
        AtomicReference<String> itemData = new AtomicReference<>();
        AtomicReference<BlockPos> chest = new AtomicReference<>();

        run("~place chest", () -> {
            BlockPos pos = mc().player.blockPosition().offset(2, 0, 0);
            chest.set(pos);
            server("setblock %d %d %d minecraft:chest{Items:[{Slot:0b,id:\"minecraft:emerald\",count:7}]}"
                    .formatted(pos.getX(), pos.getY(), pos.getZ()));
            server("clear @a");
            server("give @a minecraft:diamond 5");
        });
        pause(30);
        run("block data request is sent", () -> require(
                GetDataSyncClient.requestBlockNbt(chest.get(), tag -> blockData.set(tag.toString())), "not sent"));
        await("server answers with block data", () -> blockData.get() != null && blockData.get().contains("emerald"));
        run("item data request is sent", () -> require(
                ItemDataSyncClient.requestItemData(0, response -> itemData.set(response.found()
                        ? response.itemData().toString() : "failure")), "not sent"));
        await("server answers with item data", () -> itemData.get() != null && itemData.get().contains("diamond"));

        AtomicReference<BlockPos> edit = new AtomicReference<>();
        run("~world edit request", () -> {
            BlockPos pos = mc().player.blockPosition().offset(0, 4, 3);
            edit.set(pos);
            ClientPlayNetworking.send(new WorldEditSyncPayloads.EditRequestPayload(
                    WorldEditSyncPayloads.Operation.SET, pos, pos.offset(1, 1, 1), "BOX", "minecraft:gold_block",
                    "", 0, "", false));
        });
        await("server-side world edit changes blocks",
                () -> mc().level.getBlockState(edit.get().offset(1, 1, 1)).is(Blocks.GOLD_BLOCK));
        run("~undo", () -> mc().player.connection.sendCommand("/undo"));
        await("world edit undo command restores blocks",
                () -> mc().level.getBlockState(edit.get().offset(1, 1, 1)).isAir());
    }

    private static void planInput() {
        run("mod key mappings are registered without conflicts", () -> {
            var debug = java.util.Set.of(mc().options.debugKeys);
            List<String> conflicts = new ArrayList<>();
            int ours = 0;
            for (KeyMapping mapping : mc().options.keyMappings) {
                boolean mine = mapping.getName().startsWith("key.m0-dev-tools")
                        || mapping.getName().startsWith("key.bcbui");
                if (!mine) {
                    continue;
                }
                ours++;
                if (mapping.isUnbound()) {
                    continue;
                }
                for (KeyMapping other : mc().options.keyMappings) {
                    if (other != mapping && !debug.contains(other) && !other.isUnbound() && mapping.same(other)) {
                        conflicts.add(mapping.getName() + " = " + other.getName());
                    }
                }
            }
            require(ours > 5, "only " + ours + " mod key mappings");
            require(conflicts.isEmpty(), "conflicts: " + conflicts);
        });
        run("~press module browser key", () -> {
            setScreen(null);
            pressKey(InputConstants.KEY_N, 'n');
        });
        await("module browser opens from its key", () -> mc().gui.screen() instanceof ModuleBrowserScreen);
        pause(5);
        run("~browser shot", () -> screenshot("module-browser"));
        run("screen input events fire", () -> {
            SCREEN_INPUT.clear();
            long handle = mc().getWindow().handle();
            MouseButtonInfo left = new MouseButtonInfo(InputConstants.MOUSE_BUTTON_LEFT, 0);
            invoke(mc().mouseHandler, "onButton", handle, left, InputConstants.PRESS);
            invoke(mc().mouseHandler, "onButton", handle, left, InputConstants.RELEASE);
            invoke(mc().mouseHandler, "onScroll", handle, 0.0, 1.0);
            pressKey(InputConstants.KEY_A, 'a');
            require(SCREEN_INPUT.containsAll(List.of("click", "release", "scroll", "key")), "saw " + SCREEN_INPUT);
        });
        run("~close", () -> setScreen(null));
        pause(5);
    }

    private static void planScreens() {
        AtomicReference<BlockPos> commandBlock = new AtomicReference<>();
        run("~command block", () -> {
            BlockPos pos = mc().player.blockPosition().above(3);
            commandBlock.set(pos);
            server("setblock %d %d %d minecraft:command_block".formatted(pos.getX(), pos.getY(), pos.getZ()));
        });
        pause(20);

        Map<String, Supplier<Screen>> screens = new LinkedHashMap<>();
        screens.put("bcbui-config", () -> new ConfigScreen(null, 0, 0));
        screens.put("bcbui-command-block", () -> {
            CommandBlockEntity entity = (CommandBlockEntity) mc().level.getBlockEntity(commandBlock.get());
            return new BetterCommandBlockScreen(entity, entity.getCommandBlock());
        });
        screens.put("secondary-chat-config", () -> new SecondaryChatConfigScreen(null));
        screens.put("command-history", () -> new CommandHistoryScreen(null));
        screens.put("debug-draw", () -> DebugDrawScreen.create(null));
        screens.put("entity-radar", () -> new EntityRadarScreen(null));
        screens.put("macro-config", () -> MacroConfigScreen.create(null));
        screens.put("macro-hud-editor", () -> new MacroHudEditorScreen(null));
        screens.put("macro-panel-editor", () -> MacroPanelEditorScreen.create(null));
        screens.put("macro-panel", () -> new MacroPanelScreen(null));
        for (MacroWorkbenchScreen.Tab tab : MacroWorkbenchScreen.Tab.values()) {
            screens.put("workbench-" + tab.name().toLowerCase(java.util.Locale.ROOT),
                    () -> new MacroWorkbenchScreen(null, tab));
        }
        screens.put("midnight-config", () -> MidnightConfig.getScreen(null, M0DevToolsClient.MOD_ID));
        screens.put("message-history", () -> new MessageHistoryScreen(null));
        screens.put("script-editor", ScriptEditorScreen::new);
        screens.put("waypoints", () -> new WaypointScreen(null));
        screens.put("xray-config", () -> XrayConfigScreen.create(null));

        screens.forEach((name, factory) -> {
            run("screen " + name, () -> setScreen(factory.get()));
            pause(4);
            run("~shot", () -> screenshot("screen-" + name));
            pause(1);
        });
        run("~close", () -> setScreen(null));
        pause(5);
    }

    /** The world map with every overlay, and world generation built from a seed as used on servers. */
    private static void planWorldMap() {
        var map = me.m0dii.modules.map.WorldMapModule.INSTANCE;
        run("world map opens with overlays", () -> {
            map.setTextured(true);
            map.setStructures(true);
            map.setSlimeChunks(true);
            map.setHostiles(true);
            map.setBiomes(me.m0dii.modules.map.WorldMapModule.Biomes.UNEXPLORED);
            map.open();
        });
        pause(100);
        run("~map shot", () -> screenshot("world-map-overlays"));
        pause(5);
        run("~map close", () -> {
            map.setTextured(false);
            map.setStructures(false);
            map.setSlimeChunks(false);
            map.setHostiles(false);
            map.setBiomes(me.m0dii.modules.map.WorldMapModule.Biomes.OFF);
            setScreen(null);
        });
        java.util.concurrent.CompletableFuture<?>[] seed = new java.util.concurrent.CompletableFuture<?>[1];
        run("~build seed world", () -> {
            try {
                Class<?> worlds = Class.forName("me.m0dii.modules.map.SeedWorlds");
                Class<?> type = Class.forName("me.m0dii.modules.map.SeedWorlds$WorldType");
                Method create = worlds.getDeclaredMethod("createVanilla", String.class, long.class, type);
                create.setAccessible(true);
                seed[0] = (java.util.concurrent.CompletableFuture<?>) create.invoke(null, "minecraft:overworld", 42L,
                        type.getEnumConstants()[0]);
            } catch (ReflectiveOperationException e) {
                throw new AssertionError(e);
            }
        });
        await("vanilla world generation builds from a seed", () -> seed[0].isDone() && seed[0].join() != null);
    }

    private static void planModules() {
        for (Module module : ModuleRegistry.allModules()) {
            boolean[] was = new boolean[1];
            run("module " + module.getId() + " enables", () -> {
                was[0] = module.isEnabled();
                module.setEnabled(true);
            });
            pause(8);
            run("~restore", () -> {
                module.setEnabled(was[0]);
                setScreen(null);
            });
            pause(2);
        }
        Map<Module, Boolean> states = new LinkedHashMap<>();
        run("all modules run together", () -> ModuleRegistry.allModules().forEach(module -> {
            states.put(module, module.isEnabled());
            if (!module.getId().equals("freecam")) {
                module.setEnabled(true);
                setScreen(null);
            }
        }));
        pause(100);
        run("~all shot", () -> screenshot("all-modules"));
        pause(5);
        run("~restore all", () -> {
            states.forEach(Module::setEnabled);
            setScreen(null);
        });
        pause(10);
    }

    private static void planScripts() {
        check("Kotlin add-on presence matches this run", () -> KotlinAddon.isInstalled() == EXPECT_KOTLIN);
        if (!EXPECT_KOTLIN) {
            planMissingKotlin();
        }
        for (String script : EXAMPLE_SCRIPTS) {
            for (String extension : SCRIPT_EXTENSIONS) {
                if (extension.equals(".kts") && !EXPECT_KOTLIN) {
                    continue;
                }
                String name = script + extension;
                run("example script " + name, () -> {
                    String source = readResource("example_scripts/" + name);
                    String result = String.valueOf(
                            ScriptTypes.managerFor(name).runScript(source, ScriptTypes.defaultContext()));
                    require(SCRIPT_SUCCESS_PREFIXES.stream().anyMatch(result::startsWith), result);
                });
                if (script.startsWith("world/")) {
                    AtomicReference<BlockPos> below = new AtomicReference<>();
                    run("~remember block", () -> below.set(BlockPos.containing(mc().player.getX(),
                            mc().player.getY() - 1.0, mc().player.getZ())));
                    await("example script " + name + " changes the world",
                            () -> mc().level.getBlockState(below.get()).is(Blocks.DIAMOND_BLOCK));
                    run("~reset block", () -> server("setblock %d %d %d minecraft:grass_block".formatted(
                            below.get().getX(), below.get().getY(), below.get().getZ())));
                    pause(20);
                }
                pause(2);
            }
        }
    }

    /** Without the add-on a Kotlin script must fail with an explanation and a link, not a crash. */
    private static void planMissingKotlin() {
        run("running Kotlin without the add-on explains what is missing", () -> {
            try {
                ScriptTypes.kotlin().runScript("1 + 1", ScriptTypes.defaultContext());
                throw new AssertionError("the script ran");
            } catch (ScriptExecutionException e) {
                require(e.getMessage().contains("add-on"), e.getMessage());
            }
        });
        await("chat offers the add-on download",
                () -> chatLines().stream().anyMatch(l -> l.contains("[Get the add-on]")));
        run("new scripts default to Groovy without the add-on", () -> require(
                ScriptNames.defaultExtension().equals(".groovy"), ScriptNames.defaultExtension()));
    }

    /** Every snippet the editor offers must work against the real game objects. */
    private static void planSnippets() {
        List<String> languages = EXPECT_KOTLIN ? List.of("groovy", "javascript", "kotlin")
                : List.of("groovy", "javascript");
        for (String language : languages) {
            String extension = language.equals("groovy") ? ".groovy" : language.equals("kotlin") ? ".kts" : ".js";
            for (ScriptSnippets.Snippet snippet : ScriptSnippets.forLanguage(language)) {
                // Async snippets sleep between steps and cannot run on the game thread.
                if (ScriptDirectives.isAsync(snippet.body())) {
                    continue;
                }
                run("snippet " + language + ": " + snippet.label(), () -> {
                    AtomicReference<ScriptRunner.Outcome> outcome = new AtomicReference<>();
                    ScriptRunner.run("snippet" + extension, ScriptTypes.managerFor("snippet" + extension),
                            snippet.body(), ScriptTypes.defaultContext(), false, outcome::set);
                    require(outcome.get().success(), outcome.get().error());
                });
                pause(2);
            }
        }
    }

    private static String readResource(String path) {
        try (InputStream in = Module.class.getClassLoader().getResourceAsStream(path)) {
            require(in != null, "missing resource " + path);
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new AssertionError("Failed to read " + path, e);
        }
    }

    /** Evaluates command requirements outside of a command execution. */
    private static final class ProbeSource implements ClientCommandSource {
        @Override
        public void sendFeedback(Component message) {
        }

        @Override
        public void sendError(Component message) {
        }

        @Override
        public Minecraft getClient() {
            return mc();
        }
    }
}
