package me.m0dii.selftest;

import me.m0dii.modules.ranges.RangeOverlaysModule;
import me.m0dii.modules.debugdraw.RegionSelection;
import java.util.Set;
import net.minecraft.client.input.MouseButtonEvent;
import me.m0dii.modules.schematics.SchematicModule;
import me.m0dii.modules.tweaks.CreativeNoClip;
import me.m0dii.modules.tweaks.TweaksModule;
import me.m0dii.modules.macros.MacroPlaceholders;
import me.m0dii.modules.worldedit.WorldEditClipboard;
import net.minecraft.world.phys.Vec3;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.world.level.block.state.properties.Half;
import net.minecraft.world.level.block.StairBlock;
import me.m0dii.modules.schematics.PrinterModule;
import me.m0dii.modules.schematics.EasyPlaceModule;
import me.m0dii.modules.pickup.PickupFeedSettings;
import me.m0dii.modules.pickup.ItemPickupNotifierModule;
import me.m0dii.modules.map.WorldMapScreen;
import net.minecraft.core.Direction;
import me.m0dii.modules.schematics.SchematicSession;
import me.m0dii.modules.schematics.SchematicFiles;
import me.m0dii.modules.debugdraw.DebugDrawManager;
import bettercommandblockui.main.config.ConfigScreen;
import bettercommandblockui.main.ui.screen.BetterCommandBlockScreen;
import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.tree.CommandNode;
import me.m0dii.M0DevToolsClient;
import me.m0dii.modules.Module;
import me.m0dii.modules.chat.SecondaryChatConfigScreen;
import me.m0dii.modules.clickgui.ModuleBrowserScreen;
import me.m0dii.modules.clickgui.ModuleRegistry;
import me.m0dii.modules.debugdraw.DebugDrawScreen;
import me.m0dii.modules.entityradar.EntityRadarModule;
import me.m0dii.modules.freecam.FreecamModule;
import me.m0dii.modules.getdata.GetDataSyncClient;
import me.m0dii.modules.itemdata.ItemDataSyncClient;
import me.m0dii.modules.macros.gui.MacroConfigScreen;
import me.m0dii.modules.macros.gui.MacroHudEditorScreen;
import me.m0dii.modules.macros.gui.MacroPanelEditorScreen;
import me.m0dii.modules.macros.gui.MacroPanelScreen;
import me.m0dii.modules.macros.gui.MacroWorkbenchScreen;
import me.m0dii.modules.nbttooltip.ShulkerPreviewTooltipComponent;
import me.m0dii.modules.nbttooltip.ShulkerPreviewTooltipData;
import me.m0dii.modules.scripting.KotlinAddon;
import me.m0dii.modules.scripting.ScriptDirectives;
import me.m0dii.modules.scripting.ScriptExecutionException;
import me.m0dii.modules.scripting.ScriptRunner;
import me.m0dii.modules.scripting.ScriptSnippets;
import me.m0dii.modules.scripting.ScriptTypes;
import me.m0dii.modules.scripting.ide.ScriptNames;
import me.m0dii.modules.worldedit.WorldEditModule;
import me.m0dii.modules.worldedit.WorldEditSyncPayloads;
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
import me.m0dii.modules.scripting.ScriptEnvironment;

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
    /** Set M0DEV_UIAUDIT=1 to check every screen's layout at small sizes instead of the usual map and screen steps. */
    private static final boolean UI_AUDIT = System.getenv("M0DEV_UIAUDIT") != null;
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

    static void run(String name, Runnable action) {
        STEPS.add(new Step(name, DEFAULT_TIMEOUT, false, () -> {
            action.run();
            return true;
        }));
    }

    static void await(String name, BooleanSupplier condition) {
        STEPS.add(new Step(name, DEFAULT_TIMEOUT, false, condition));
    }

    static void pause(int ticks) {
        int[] left = {ticks};
        STEPS.add(new Step("~pause", ticks + 5, false, () -> --left[0] <= 0));
    }

    static void check(String name, BooleanSupplier condition) {
        run(name, () -> require(condition.getAsBoolean(), "condition is false"));
    }

    static void require(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }

    static Minecraft mc() {
        return Minecraft.getInstance();
    }

    static void server(String command) {
        MinecraftServer server = mc().getSingleplayerServer();
        server.execute(() -> server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), command));
    }

    private static void summonItem(String item, int count) {
        BlockPos at = mc().player.blockPosition();
        server("summon minecraft:item %d %d %d {Item:{id:\"minecraft:%s\",count:%d},PickupDelay:0}"
                .formatted(at.getX(), at.getY(), at.getZ(), item, count));
    }

    static void shot(String name) {
        screenshot(name);
    }

    static void screenshot(String name) {
        Screenshot.grab(mc().gameDirectory, "selftest-" + name + ".png",
                mc().gameRenderer.mainRenderTarget(), 1, message -> {
                });
    }

    static void setScreen(Screen screen) {
        mc().gui.setScreen(screen);
    }

    @SuppressWarnings("unchecked")
    static List<String> chatLines() {
        try {
            Object chat = mc().gui.hud.getChat();
            Field field = chat.getClass().getDeclaredField("allMessages");
            field.setAccessible(true);
            return ((List<GuiMessage>) field.get(chat)).stream().map(m -> m.content().getString()).toList();
        } catch (ReflectiveOperationException e) {
            throw new AssertionError(e);
        }
    }

    static Object invoke(Object target, String name, Object... args) {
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
        // Before joining: a window without focus would open the pause screen and the join would never count as done.
        run("~keep running without focus", () -> mc().options.pauseOnLostFocus = false);
        run("create a flat creative world", SelfTest::createWorld);
        STEPS.add(new Step("join the world", WORLD_TIMEOUT, true,
                () -> mc().player != null && mc().level != null && mc().gui.screen() == null));
        run("~setup", () -> {
            server("time set noon");
            server("gamemode creative @a");
            inWorld = true;
        });
        pause(80);
        run("~world shot", () -> screenshot("world"));

        // -Pm0only=datapack or -Pm0only=browser runs just those checks, which is much quicker.
        String only = System.getProperty("m0dev.selftest.only", "");
        boolean everything = only.isEmpty();
        if (everything) {
            planEventsAndHud();
            planCommands();
            planNetworking();
            planClipboard();
            WorldEditSelfTest.plan();
            ComfortSelfTest.plan();
            planTweaks();
            planClickGui();
            planSelectionTypes();
            planFreecam();
            planEntityRadar();
        }
        // Not part of a full run: it only takes the pictures for the in-game guide.
        if (only.equals("guide")) {
            GuideShots.plan();
        }
        if (everything || only.equals("datapack")) {
            DatapackSelfTest.plan();
        }
        if (everything || only.equals("browser")) {
            ModuleBrowserSelfTest.plan();
            FeatureSelfTest.plan();
        }
        if (everything) {
            planInput();
            planScreens();
            planModules();
            planWorldMap();
            planScripts();
            planSnippets();
        }

        run("leave the world", () -> {
            inWorld = false;
            mc().disconnectFromWorld(Component.literal("self test done"));
        });
        pause(40);
        check("client disconnect event fired", () -> disconnects > 0);
        await("fast quit let go of the world while it was still saving",
                () -> me.m0dii.modules.fastquit.FastQuitManager.totalLeft() > 0);
        await("fast quit: the world finishes saving in the background",
                () -> !me.m0dii.modules.fastquit.FastQuitManager.anySaving() && mc().getSingleplayerServer() == null);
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

    private static void planClipboard() {
        AtomicReference<BlockPos> base = new AtomicReference<>();
        run("~clipboard setup", () -> {
            BlockPos pos = mc().player.blockPosition().offset(3, 6, 0);
            base.set(pos);
            // A stone block with upright stairs to its east.
            server("setblock %d %d %d minecraft:stone".formatted(pos.getX(), pos.getY(), pos.getZ()));
            server("setblock %d %d %d minecraft:oak_stairs[facing=east]".formatted(pos.getX() + 1, pos.getY(), pos.getZ()));
        });
        pause(20);
        run("~copy", () -> {
            DebugDrawManager.setSelectionPos(false, base.get());
            DebugDrawManager.setSelectionPos(true, base.get().east());
            mc().player.connection.sendCommand("/copy");
        });
        await("//copy fills the clipboard", () -> WorldEditClipboard.content() != null);
        run("~rotate", () -> mc().player.connection.sendCommand("/rotate 90"));
        pause(5);
        run("//rotate turns the clipboard around the player", () -> {
            var content = WorldEditClipboard.content();
            require(content.schematic().sizeZ() == 2 && WorldEditClipboard.previewShown(), "not rotated");
            BlockPos at = mc().player.blockPosition().offset(content.offset()).south();
            mc().player.lookAt(EntityAnchorArgument.Anchor.EYES, Vec3.atCenterOf(at));
        });
        pause(20);
        run("~clipboard shot", () -> screenshot("clipboard-preview"));
        AtomicReference<BlockPos> pasted = new AtomicReference<>();
        run("~paste", () -> {
            // With the gizmo up //paste goes where the gizmo is; hidden, it goes to the player.
            mc().player.connection.sendCommand("gizmo cancel");
            pasted.set(mc().player.blockPosition().offset(WorldEditClipboard.content().offset()));
            mc().player.connection.sendCommand("/paste -a");
        });
        await("//paste builds the rotated clipboard", () -> {
            var stairs = mc().level.getBlockState(pasted.get().south());
            return mc().level.getBlockState(pasted.get()).is(Blocks.STONE) && stairs.is(Blocks.OAK_STAIRS)
                    && stairs.getValue(StairBlock.FACING) == Direction.SOUTH;
        });
        run("~clipboard undo", () -> mc().player.connection.sendCommand("/undo"));
        await("//undo removes the paste", () -> mc().level.getBlockState(pasted.get()).isAir());
        run("~clipboard clear", () -> mc().player.connection.sendCommand("/clearclipboard"));
        pause(5);
    }

    private static void planTweaks() {
        run("server placeholders are requested",
                () -> MacroPlaceholders.expand(mc(), "{server.tps}{server.mobcap}"));
        await("the server reports tick rate and mob caps", () -> {
            String text = MacroPlaceholders.expand(mc(), "{server.mspt}|{server.mobcap.monster}");
            return !text.contains("?") && text.contains("/");
        });
        check("placeholder functions take literal values",
                () -> "7".equals(MacroPlaceholders.expand(mc(), "{max(3,7)}")));
        check("commands keep NBT and JSON braces", () -> "/summon zombie ~ ~ ~ {NoAI:1b} 7".equals(
                MacroPlaceholders.expandForCommand(mc(), "/summon zombie ~ ~ ~ {NoAI:1b} {max(3,7)}")));
        check("saving the options with Fullbright on keeps your own brightness", () -> {
            var fullbright = me.m0dii.modules.fullbright.FullbrightModule.INSTANCE;
            boolean was = fullbright.isEnabled();
            fullbright.setEnabled(false);
            double own = mc().options.gamma().get();
            fullbright.setEnabled(true);
            try {
                mc().options.save();
                return java.nio.file.Files.readAllLines(mc().gameDirectory.toPath().resolve("options.txt")).contains("gamma:" + own);
            } catch (java.io.IOException e) {
                throw new java.io.UncheckedIOException(e);
            } finally {
                fullbright.setEnabled(was);
            }
        });
        check("packet rates are counted",
                () -> !"0".equals(MacroPlaceholders.expand(mc(), "{client.packets_in}")));

        List<Field> disables = java.util.Arrays.stream(ModConfig.class.getFields())
                .filter(field -> field.getName().startsWith("tweaksDisable")).toList();
        AtomicReference<List<Boolean>> before = new AtomicReference<>();
        run("~disables on", () -> {
            before.set(disables.stream().map(field -> (boolean) flag(field, null)).toList());
            TweaksModule.INSTANCE.setEnabled(true);
            disables.forEach(field -> flag(field, true));
            BlockPos at = mc().player.blockPosition().offset(3, 0, 3);
            server("setblock %d %d %d minecraft:beacon".formatted(at.getX(), at.getY(), at.getZ()));
            server("setblock %d %d %d minecraft:chest".formatted(at.getX() + 1, at.getY(), at.getZ()));
            server("summon minecraft:armor_stand %d %d %d".formatted(at.getX(), at.getY() + 1, at.getZ()));
            server("effect give @a minecraft:nausea 5");
        });
        pause(40);
        run("~disables off", () -> {
            for (int i = 0; i < disables.size(); i++) {
                flag(disables.get(i), before.get().get(i));
            }
            server("effect clear @a");
            server("kill @e[type=minecraft:armor_stand]");
        });
        pause(5);

        AtomicReference<BlockPos> wall = new AtomicReference<>();
        run("~noclip setup", () -> {
            server("gamemode creative @a");
            BlockPos at = mc().player.blockPosition().offset(0, 20, 0);
            wall.set(at);
            server("fill %d %d %d %d %d %d minecraft:stone".formatted(at.getX() + 2, at.getY() - 2, at.getZ() - 2,
                    at.getX() + 2, at.getY() + 3, at.getZ() + 2));
            server("tp @a %d %d %d".formatted(at.getX(), at.getY(), at.getZ()));
        });
        pause(10);
        run("~noclip on", () -> {
            mc().player.getAbilities().flying = true;
            mc().player.onUpdateAbilities();
            ModConfig.tweaksCreativeNoClip = true;
        });
        pause(10);
        run("~noclip fly through", () -> mc().player.setDeltaMovement(1.0, 0.0, 0.0));
        for (int i = 0; i < 6; i++) {
            run("~noclip push", () -> mc().player.setDeltaMovement(0.8, 0.0, 0.0));
            pause(1);
        }
        pause(20);
        check("creative no-clip passes through a wall and the server agrees",
                () -> mc().player.getX() > wall.get().getX() + 3.5 && CreativeNoClip.isActive(mc().player));
        run("~noclip off", () -> {
            ModConfig.tweaksCreativeNoClip = false;
            server("tp @a %d %d %d".formatted(wall.get().getX(), wall.get().getY() - 20, wall.get().getZ()));
            server("gamemode survival @a");
        });
        pause(20);
    }

    /** The ClickGUI lists, the movement entry and the flat selection grid. */
    private static void planClickGui() {
        check("every tweak setting has a ClickGUI row", () -> {
            List<Field> tweaks = java.util.Arrays.stream(ModConfig.class.getFields())
                    .filter(field -> field.getName().startsWith("tweaks") && field.getType() == boolean.class)
                    .filter(field -> !field.getName().equals("tweaksModuleEnabled")
                            && !field.getName().equals("tweaksFastBlockPlacement"))
                    .toList();
            Set<String> reached = new java.util.HashSet<>();
            for (int row = 1; row < TweaksModule.INSTANCE.getSettingsDisplay().size(); row++) {
                List<Object> before = tweaks.stream().map(field -> flag(field, null)).toList();
                TweaksModule.INSTANCE.onSettingSelected(row);
                for (int i = 0; i < tweaks.size(); i++) {
                    if (!before.get(i).equals(flag(tweaks.get(i), null))) {
                        reached.add(tweaks.get(i).getName());
                    }
                }
                TweaksModule.INSTANCE.onSettingSelected(row);
            }
            List<String> missing = tweaks.stream().map(Field::getName).filter(name -> !reached.contains(name)).toList();
            require(missing.isEmpty(), "no row for " + missing);
            return true;
        });
        check("creative no-clip is a movement module that follows its setting", () -> {
            Module module = ModuleRegistry.findModuleById("creative_noclip");
            boolean listed = java.util.Arrays.stream(ModuleRegistry.getCategories())
                    .anyMatch(c -> c.getName().equals("Movement") && c.getModules().contains(module));
            boolean was = ModConfig.tweaksCreativeNoClip;
            module.setEnabled(!was);
            boolean followed = ModConfig.tweaksCreativeNoClip != was && module.isEnabled() != was;
            module.setEnabled(was);
            return listed && followed;
        });
        check("a one block thick selection gets no runaway grid", () -> {
            try {
                Method method = DebugDrawManager.class.getDeclaredMethod("selectionGridStep", int.class);
                method.setAccessible(true);
                return (int) method.invoke(null, 1) == 1;
            } catch (ReflectiveOperationException e) {
                throw new AssertionError(e);
            }
        });
        run("~flat selection", () -> {
            BlockPos at = mc().player.blockPosition().offset(-1, 0, 3);
            DebugDrawManager.setSelectionPos(false, at);
            DebugDrawManager.setSelectionPos(true, at.offset(2, 0, 0));
            mc().player.lookAt(EntityAnchorArgument.Anchor.EYES, Vec3.atCenterOf(at.east()));
        });
        pause(10);
        run("~flat selection shot", () -> screenshot("selection-flat"));
        pause(2);
        run("~clear selection", DebugDrawManager::clearSelectionPositions);
    }

    /** Selection types in game and on the server, the editor, the chat layouts and the spawner overlay. */
    private static void planSelectionTypes() {
        AtomicReference<BlockPos> base = new AtomicReference<>();
        run("~selection area", () -> {
            server("gamemode creative @a");
            BlockPos at = mc().player.blockPosition().offset(-3, 12, 4);
            base.set(at);
            mc().player.getAbilities().flying = true;
            mc().player.onUpdateAbilities();
            server("tp @a %d %d %d".formatted(at.getX() + 3, at.getY() + 5, at.getZ() - 6));
            server("fill %d %d %d %d %d %d minecraft:air".formatted(at.getX(), at.getY(), at.getZ(),
                    at.getX() + 8, at.getY() + 4, at.getZ() + 8));
        });
        pause(20);
        run("//sel switches the selection type", () -> {
            mc().player.connection.sendCommand("/sel poly");
            require(DebugDrawManager.getSelectionMode() == RegionSelection.Mode.POLY, "still "
                    + DebugDrawManager.getSelectionMode());
            BlockPos at = base.get();
            DebugDrawManager.setSelectionPos(false, at);
            DebugDrawManager.setSelectionPos(true, at.offset(6, 0, 0));
            DebugDrawManager.setSelectionPos(true, at.offset(0, 1, 6));
            mc().player.lookAt(EntityAnchorArgument.Anchor.EYES, Vec3.atCenterOf(at.offset(3, 0, 3)));
        });
        pause(15);
        run("~poly shot", () -> screenshot("selection-poly"));
        pause(2);
        run("~poly set", () -> mc().player.connection.sendCommand("/set minecraft:glass"));
        await("the server edits only inside a polygon selection", () -> {
            BlockPos at = base.get();
            return mc().level.getBlockState(at.offset(1, 1, 1)).is(Blocks.GLASS)
                    && mc().level.getBlockState(at.offset(6, 0, 0)).is(Blocks.GLASS)
                    && mc().level.getBlockState(at.offset(5, 0, 5)).isAir();
        });
        run("~undo poly", () -> mc().player.connection.sendCommand("/undo"));
        await("the polygon edit is undone", () -> mc().level.getBlockState(base.get().offset(1, 1, 1)).isAir());
        run("~convex", () -> {
            mc().player.connection.sendCommand("/sel convex");
            BlockPos at = base.get();
            DebugDrawManager.setSelectionPos(false, at);
            DebugDrawManager.setSelectionPos(true, at.offset(6, 0, 0));
            DebugDrawManager.setSelectionPos(true, at.offset(0, 4, 0));
            DebugDrawManager.setSelectionPos(true, at.offset(0, 0, 6));
        });
        pause(10);
        run("~convex shot", () -> screenshot("selection-convex"));
        pause(2);
        run("~convex set", () -> mc().player.connection.sendCommand("/set minecraft:glass"));
        await("the server edits only inside a convex selection", () -> {
            BlockPos at = base.get();
            return mc().level.getBlockState(at.offset(1, 1, 1)).is(Blocks.GLASS)
                    && mc().level.getBlockState(at.offset(4, 3, 4)).isAir();
        });
        run("~undo convex", () -> mc().player.connection.sendCommand("/undo"));
        pause(10);
        run("~ellipsoid", () -> {
            mc().player.connection.sendCommand("/sel ellipsoid");
            BlockPos centre = base.get().offset(4, 2, 4);
            DebugDrawManager.setSelectionPos(false, centre);
            DebugDrawManager.setSelectionPos(true, centre.offset(4, 2, 3));
        });
        pause(10);
        run("~ellipsoid shot", () -> screenshot("selection-ellipsoid"));
        pause(2);
        run("selection editor opens on the selection tab", () -> setScreen(DebugDrawScreen.selection(null)));
        pause(5);
        run("~selection tab shot", () -> screenshot("debug-selection-tab"));
        pause(2);
        run("~shapes tab", () -> {
            setScreen(null);
            mc().player.connection.sendCommand("/sel cuboid");
            BlockPos at = base.get();
            DebugDrawManager.addBox(at.getX(), at.getY(), at.getZ(), at.getX() + 2, at.getY() + 2, at.getZ() + 2,
                    0x33FFAA, 120);
            DebugDrawManager.addSphere(at.getX(), at.getY(), at.getZ(), 3, 0xFF66CC, 120, 24);
            setScreen(DebugDrawScreen.create(null));
        });
        run("~shapes tab open", () -> {
            Screen screen = mc().gui.screen();
            screen.children().stream().filter(child -> child instanceof net.minecraft.client.gui.components.Button b
                            && b.getMessage().getString().equals("Shapes")).findFirst()
                    .ifPresent(child -> ((net.minecraft.client.gui.components.Button) child)
                            .onPress(new MouseButtonInfo(InputConstants.MOUSE_BUTTON_LEFT, 0)));
        });
        pause(3);
        run("a drawn shape is picked from the editor list", () -> {
            Screen screen = mc().gui.screen();
            MouseButtonEvent click = new MouseButtonEvent(30, 36,
                    new MouseButtonInfo(InputConstants.MOUSE_BUTTON_LEFT, 0));
            require(screen.mouseClicked(click, false), "the list did not take the click");
        });
        pause(5);
        run("~shapes tab shot", () -> screenshot("debug-shapes-tab"));
        pause(2);
        run("~clear shapes", () -> {
            setScreen(null);
            DebugDrawManager.clear();
            DebugDrawManager.clearSelectionPositions();
            mc().gui.hud.getChat().clearMessages(false);
            mc().player.connection.sendCommand("draw help shapes");
            mc().player.connection.sendCommand("waypoint add");
            mc().player.connection.sendCommand("waypoint list");
        });
        pause(5);
        check("help and waypoint lists are single styled messages", () -> chatLines().stream()
                .anyMatch(line -> line.contains("Debug Draw") && line.contains("/draw sphere"))
                && chatLines().stream().anyMatch(line -> line.contains("Waypoints") && line.contains("[track]")));
        run("~open chat", () -> setScreen(new net.minecraft.client.gui.screens.ChatScreen("", false)));
        pause(5);
        run("~chat shot", () -> screenshot("chat-layout"));
        pause(2);
        run("~forget waypoint", () -> me.m0dii.modules.waypoints.WaypointHandler.removeWaypoints(waypoint -> true));
        run("~spawner", () -> {
            setScreen(null);
            BlockPos at = base.get().offset(3, 0, 3);
            server("setblock %d %d %d minecraft:spawner".formatted(at.getX(), at.getY(), at.getZ()));
            RangeOverlaysModule.INSTANCE.setEnabled(true);
            mc().player.lookAt(EntityAnchorArgument.Anchor.EYES, Vec3.atCenterOf(at));
        });
        pause(60);
        run("spawner activation range reaches the client", () -> {
            var entity = mc().level.getBlockEntity(base.get().offset(3, 0, 3));
            require(entity instanceof net.minecraft.world.level.block.entity.SpawnerBlockEntity, "no spawner");
            var ranges = (me.m0dii.mixin.BaseSpawnerAccessor)
                    ((net.minecraft.world.level.block.entity.SpawnerBlockEntity) entity).getSpawner();
            require(ranges.m0dev$requiredPlayerRange() == 16, "range " + ranges.m0dev$requiredPlayerRange());
        });
        run("~spawner shot", () -> screenshot("spawner-range"));
        pause(2);
        run("~spawner off", () -> {
            RangeOverlaysModule.INSTANCE.setEnabled(false);
            mc().player.getAbilities().flying = false;
            mc().player.onUpdateAbilities();
            BlockPos at = base.get();
            server("tp @a %d %d %d".formatted(at.getX() + 3, at.getY() - 12, at.getZ() - 4));
            server("gamemode survival @a");
        });
        pause(30);
    }

    /** The in-world adjust screen, driven through its keys and the mouse. */
    private static void planSchematicAdjust() {
        AtomicReference<BlockPos> start = new AtomicReference<>();
        AtomicReference<Float> yaw = new AtomicReference<>();
        run("adjust screen opens on a loaded schematic", () -> {
            String message = SchematicSession.load("m0dev-selftest.schem");
            require(SchematicSession.placement() != null, message);
            mc().player.setXRot(20);
            require(SchematicModule.INSTANCE.openAdjustScreen().isEmpty(), "the screen did not open");
        });
        pause(8);
        run("~adjust shot", () -> screenshot("schematic-adjust"));
        pause(2);
        run("arrow and page keys nudge the placement", () -> {
            start.set(SchematicSession.placement().origin());
            Direction facing = SchematicSession.facing();
            Screen screen = mc().gui.screen();
            screen.keyPressed(new KeyEvent(InputConstants.KEY_UP, 0, 0));
            screen.keyPressed(new KeyEvent(InputConstants.KEY_PAGEUP, 0, 0));
            BlockPos expected = start.get().relative(facing).above();
            require(SchematicSession.placement().origin().equals(expected),
                    SchematicSession.placement().origin() + " instead of " + expected);
        });
        run("four turns bring the placement back", () -> {
            BlockPos before = SchematicSession.placement().origin();
            for (int i = 0; i < 4; i++) {
                mc().gui.screen().keyPressed(new KeyEvent(InputConstants.KEY_R, 0, 0));
            }
            require(SchematicSession.placement().origin().equals(before), "moved while turning");
        });
        run("dragging turns the view", () -> {
            yaw.set(mc().player.getYRot());
            Screen screen = mc().gui.screen();
            MouseButtonEvent click = new MouseButtonEvent(screen.width - 20, screen.height - 40,
                    new MouseButtonInfo(InputConstants.MOUSE_BUTTON_LEFT, 0));
            screen.mouseClicked(click, false);
            screen.mouseDragged(click, 20, 0);
            screen.mouseReleased(click);
            require(mc().player.getYRot() != yaw.get(), "the view did not turn");
        });
        run("movement keys reach the player", () -> {
            Screen screen = mc().gui.screen();
            screen.keyPressed(new KeyEvent(InputConstants.KEY_W, 0, 0));
            require(mc().options.keyUp.isDown(), "forward is not held");
            screen.keyReleased(new KeyEvent(InputConstants.KEY_W, 0, 0));
            require(!mc().options.keyUp.isDown(), "forward is stuck");
        });
        run("the ClickGUI rows nudge too", () -> {
            BlockPos before = SchematicSession.placement().origin();
            int row = SchematicModule.INSTANCE.getSettingsDisplay().indexOf("Nudge Up");
            require(row >= 0, "no nudge row");
            SchematicModule.INSTANCE.onSettingSelected(row);
            require(SchematicSession.placement().origin().equals(before.above()), "did not move up");
        });
        run("~close adjust", () -> {
            mc().gui.screen().keyPressed(new KeyEvent(InputConstants.KEY_RETURN, 0, 0));
            SchematicSession.unload();
        });
        check("enter closes the adjust screen", () -> mc().gui.screen() == null);
    }

    private static Object flag(Field field, Boolean value) {
        try {
            if (value != null) {
                field.setBoolean(null, value);
            }
            return field.getBoolean(null);
        } catch (IllegalAccessException e) {
            throw new AssertionError(e);
        }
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

        AtomicReference<String> saved = new AtomicReference<>("");
        AtomicReference<BlockPos> copy = new AtomicReference<>();
        run("~schematic source", () -> {
            BlockPos stone = chest.get().south();
            server("setblock %d %d %d minecraft:oak_stairs".formatted(stone.getX(), stone.getY(), stone.getZ()));
        });
        pause(20);
        run("~schematic save", () -> {
            DebugDrawManager.setSelectionPos(false, chest.get());
            DebugDrawManager.setSelectionPos(true, chest.get().south());
            SchematicSession.saveSelection("m0dev-selftest", true, saved::set);
        });
        await("selection is saved as a schematic", () -> saved.get().startsWith("Saved"));
        run("schematic is loaded and placed", () -> {
            String message = SchematicSession.load("m0dev-selftest");
            require(SchematicSession.placement() != null, message);
            BlockPos target = chest.get().above(4);
            copy.set(target);
            BlockPos origin = SchematicSession.placement().origin();
            SchematicSession.move(Direction.EAST, target.getX() - origin.getX());
            SchematicSession.move(Direction.UP, target.getY() - origin.getY());
            SchematicSession.move(Direction.SOUTH, target.getZ() - origin.getZ());
            // Blocks plus what the chest holds (the emerald), so three items.
            require(SchematicSession.materials().size() == 3, "materials " + SchematicSession.materials());
        });
        run("~look at schematic", () -> {
            BlockPos at = copy.get();
            server("tp @a %d %d %d facing %d %d %d".formatted(at.getX() - 3, at.getY() - 1, at.getZ() - 2,
                    at.getX(), at.getY(), at.getZ()));
            mc().gui.hud.getChat().clearMessages(false);
        });
        pause(40);
        run("~schematic shot", () -> screenshot("schematic-ghost"));
        run("~schematic tab shot setup", () -> setScreen(new MacroWorkbenchScreen(null, MacroWorkbenchScreen.Tab.SCHEMATICS)));
        pause(5);
        run("~schematic tab shot", () -> screenshot("schematic-tab"));
        run("~schematic tools shot setup", () -> setScreen(new me.m0dii.modules.schematics.SchematicToolsScreen(null)));
        pause(30);
        run("~schematic tools shot", () -> screenshot("schematic-tools-loaded"));
        run("~schematic tools raw view", () -> {
            try {
                var field = me.m0dii.modules.schematics.SchematicToolsScreen.class.getDeclaredField("materialView");
                field.setAccessible(true);
                Object[] views = field.getType().getEnumConstants();
                field.set(null, views[1]);
            } catch (ReflectiveOperationException e) {
                throw new IllegalStateException(e);
            }
            setScreen(new me.m0dii.modules.schematics.SchematicToolsScreen(null));
        });
        pause(30);
        run("~schematic tools raw shot", () -> screenshot("schematic-tools-raw"));
        run("~schematic tools back", () -> {
            try {
                var field = me.m0dii.modules.schematics.SchematicToolsScreen.class.getDeclaredField("materialView");
                field.setAccessible(true);
                field.set(null, field.getType().getEnumConstants()[0]);
            } catch (ReflectiveOperationException e) {
                throw new IllegalStateException(e);
            }
        });
        run("~close schematic tab", () -> setScreen(null));
        run("~schematic paste", () -> SchematicSession.paste(false));
        await("server pastes the schematic", () -> mc().level.getBlockState(copy.get()).is(Blocks.CHEST)
                && mc().level.getBlockState(copy.get().south()).is(Blocks.OAK_STAIRS));
        AtomicReference<String> pasted = new AtomicReference<>();
        pause(10);
        run("~pasted chest data", () -> GetDataSyncClient.requestBlockNbt(copy.get(), tag -> pasted.set(tag.toString())));
        await("pasted chest keeps its contents", () -> pasted.get() != null && pasted.get().contains("emerald"));
        run("~schematic undo", () -> mc().player.connection.sendCommand("/undo"));
        await("undo removes the pasted schematic", () -> mc().level.getBlockState(copy.get()).isAir());
        // The checker, the material list, the edits and their history, on the same build.
        run("~check the empty spot", () -> SchematicSession.startVerify());
        await("the checker finishes on the empty spot", () -> SchematicSession.verification() != null
                && SchematicSession.verification().complete() && SchematicSession.verifyProgress() < 0);
        run("an unbuilt schematic is all missing", () -> {
            var report = SchematicSession.verification();
            require(report.total() == 2 && report.correct() == 0 && report.missing() == 2 && report.progress() == 0.0,
                    "unbuilt: " + report);
            require(report.firstUnfinishedLayer() == 0, "first unfinished layer " + report.firstUnfinishedLayer());
        });
        run("~schematic paste again", () -> SchematicSession.paste(false));
        await("server pastes the schematic again", () -> mc().level.getBlockState(copy.get()).is(Blocks.CHEST)
                && mc().level.getBlockState(copy.get().south()).is(Blocks.OAK_STAIRS));
        pause(5);
        run("~check the finished build", () -> SchematicSession.startVerify());
        await("the checker finishes on the build", () -> SchematicSession.verification() != null
                && SchematicSession.verification().complete() && SchematicSession.verifyProgress() < 0);
        run("a pasted build verifies as complete", () -> {
            var report = SchematicSession.verification();
            require(report.correct() == 2 && report.progress() == 1.0 && report.errors().isEmpty(), "built: " + report);
            require(report.placedItems().getOrDefault("minecraft:oak_stairs", 0L) == 1L, "placed " + report.placedItems());
        });
        run("the material list counts the chest's contents", () -> {
            var lines = SchematicSession.requiredLines();
            require(lines.stream().anyMatch(line -> line.item().equals("minecraft:emerald") && line.containers() > 0),
                    "lines " + lines);
            require(lines.stream().anyMatch(line -> line.item().equals("minecraft:oak_stairs") && line.blocks() == 1),
                    "lines " + lines);
        });
        run("raw materials come from the real recipes", () -> {
            require(SchematicSession.canBreakDown(), "no recipes in singleplayer?");
            var raw = SchematicSession.rawMaterials(false);
            require(raw.stream().anyMatch(material -> material.item() == Items.OAK_LOG), "raw " + raw.stream()
                    .map(material -> material.item() + "x" + material.required()).toList());
            require(raw.stream().noneMatch(material -> material.item() == Items.OAK_STAIRS
                    || material.item() == Items.OAK_PLANKS), "not broken down: " + raw.stream()
                    .map(material -> material.item() + "x" + material.required()).toList());
        });
        run("a material can be edited and the edit is undone with a reset", () -> {
            SchematicSession.setMaterialAmount("minecraft:oak_stairs", 7);
            require(SchematicSession.requiredLines().stream().anyMatch(line -> line.item().equals("minecraft:oak_stairs")
                    && line.total() == 7), "edit not applied");
            SchematicSession.ignoreMaterial("minecraft:emerald", true);
            require(SchematicSession.requiredLines().stream().noneMatch(line -> line.item().equals("minecraft:emerald")),
                    "ignored item still listed");
            SchematicSession.resetMaterials(null);
            require(SchematicSession.requiredLines().stream().anyMatch(line -> line.item().equals("minecraft:emerald")),
                    "reset did not restore");
        });
        run("swapping a block is an undoable edit", () -> {
            String message = SchematicSession.swapBlock(Blocks.OAK_STAIRS, Blocks.SPRUCE_STAIRS);
            require(SchematicSession.placement().schematic().get(0, 0, 1).is(Blocks.SPRUCE_STAIRS), message);
            require(SchematicSession.history().canUndo(), "no history");
            SchematicSession.undo();
            require(SchematicSession.placement().schematic().get(0, 0, 1).is(Blocks.OAK_STAIRS), "undo did not restore");
            SchematicSession.redo();
            require(SchematicSession.placement().schematic().get(0, 0, 1).is(Blocks.SPRUCE_STAIRS), "redo did not replay");
        });
        run("~paste only the first layer of the edited build", () -> {
            SchematicSession.setLayer(0);
            SchematicSession.paste(false);
        });
        await("the edited layer is pasted", () -> mc().level.getBlockState(copy.get().south()).is(Blocks.SPRUCE_STAIRS));
        run("~undo the paste", () -> require(SchematicSession.undo().startsWith("Undid paste"), "undo the paste"));
        await("undoing the paste restores the world", () -> mc().level.getBlockState(copy.get().south()).is(Blocks.OAK_STAIRS));
        run("tilting turns the build on its side and four turns bring it back", () -> {
            SchematicSession.undo();
            SchematicSession.setLayer(-1);
            var before = SchematicSession.placement().schematic();
            SchematicSession.tilt(Direction.Axis.X, 1);
            var turned = SchematicSession.placement().schematic();
            require(turned.sizeY() == before.sizeZ() && turned.sizeZ() == before.sizeY(), "sizes after a tilt");
            SchematicSession.tilt(Direction.Axis.X, 3);
            var back = SchematicSession.placement().schematic();
            require(back.sizeX() == before.sizeX() && back.sizeY() == before.sizeY() && back.sizeZ() == before.sizeZ(),
                    "sizes after four turns");
            require(back.get(0, 0, 0).is(Blocks.CHEST) && back.get(0, 0, 1).is(Blocks.OAK_STAIRS), "blocks after four turns");
        });
        run("~rules for blocks that count as the same", () -> {
            String error = SchematicSession.changeEquivalence(rules ->
                    rules.addGroup(java.util.List.of(Blocks.OAK_STAIRS, Blocks.SPRUCE_STAIRS)));
            require(error.isEmpty(), error);
            require(SchematicSession.equivalence().sameBlock(Blocks.OAK_STAIRS, Blocks.SPRUCE_STAIRS), "rule not applied");
            SchematicSession.changeEquivalence(me.m0dii.modules.schematics.verify.BlockEquivalence::clear);
            require(!SchematicSession.equivalence().sameBlock(Blocks.OAK_STAIRS, Blocks.SPRUCE_STAIRS), "rule not removed");
        });
        run("~printer setup", () -> {
            // Upside down stairs facing west on a stone block: needs a support, a half and a turned head.
            BlockPos base = mc().player.blockPosition().offset(2, 0, 2);
            copy.set(base);
            server("fill %d %d %d %d %d %d minecraft:air".formatted(base.getX() - 1, base.getY(), base.getZ() - 1,
                    base.getX() + 1, base.getY() + 2, base.getZ() + 1));
            server("setblock %d %d %d minecraft:stone".formatted(base.getX() + 4, base.getY(), base.getZ()));
            server("setblock %d %d %d minecraft:oak_stairs[facing=west,half=top]".formatted(base.getX() + 4,
                    base.getY() + 1, base.getZ()));
            server("give @a minecraft:stone 4");
            server("give @a minecraft:oak_stairs 4");
        });
        pause(30);
        run("~printer source", () -> {
            saved.set("");
            BlockPos source = copy.get().offset(4, 0, 0);
            DebugDrawManager.setSelectionPos(false, source);
            DebugDrawManager.setSelectionPos(true, source.above());
            SchematicSession.saveSelection("m0dev-selftest.schem", true, saved::set);
        });
        await("selection is saved as a .schem file", () -> saved.get().startsWith("Saved"));
        run(".schem file is loaded and placed", () -> {
            String message = SchematicSession.load("m0dev-selftest.schem");
            require(SchematicSession.placement() != null, message);
            BlockPos origin = SchematicSession.placement().origin();
            SchematicSession.move(Direction.EAST, copy.get().getX() - origin.getX());
            SchematicSession.move(Direction.UP, copy.get().getY() - origin.getY());
            SchematicSession.move(Direction.SOUTH, copy.get().getZ() - origin.getZ());
            // An upper half can only be clicked onto the side of a neighbour.
            BlockPos support = copy.get().above().south();
            server("setblock %d %d %d minecraft:stone".formatted(support.getX(), support.getY(), support.getZ()));
            PrinterModule.INSTANCE.setEnabled(true);
        });
        await("printer builds the schematic with the right directions", () -> {
            var stairs = mc().level.getBlockState(copy.get().above());
            return mc().level.getBlockState(copy.get()).is(Blocks.STONE) && stairs.is(Blocks.OAK_STAIRS)
                    && stairs.getValue(StairBlock.FACING) == Direction.WEST
                    && stairs.getValue(StairBlock.HALF) == Half.TOP;
        });
        run("~easy place setup", () -> {
            PrinterModule.INSTANCE.setEnabled(false);
            BlockPos at = copy.get().above();
            server("setblock %d %d %d minecraft:air".formatted(at.getX(), at.getY(), at.getZ()));
        });
        // The removal comes from the server: wait until this client has seen it, or there is no ghost block to click.
        await("the client sees the removed block", () -> mc().level.getBlockState(copy.get().above()).isAir());
        pause(5);
        run("easy place takes a click on a ghost block", () -> {
            mc().player.lookAt(EntityAnchorArgument.Anchor.EYES, Vec3.atCenterOf(copy.get().above()));
            EasyPlaceModule.INSTANCE.setEnabled(true);
            require(EasyPlaceModule.INSTANCE.handleUse(), "the click was not taken");
        });
        await("easy placed block arrives", () -> mc().level.getBlockState(copy.get().above()).is(Blocks.OAK_STAIRS));
        run("~easy place off", () -> EasyPlaceModule.INSTANCE.setEnabled(false));
        run("~pickup setup", () -> {
            ItemPickupNotifierModule.INSTANCE.setEnabled(true);
            summonItem("gold_ingot", 3);
        });
        await("picking up an item shows it in the pickup feed",
                () -> ItemPickupNotifierModule.INSTANCE.shownAmounts().contains(3));
        for (PickupFeedSettings.Style style : PickupFeedSettings.Style.values()) {
            run("~pickup style " + style, () -> {
                PickupFeedSettings.get().style = style;
                summonItem("diamond", 2);
            });
            pause(15);
            run("~pickup shot " + style, () -> screenshot("pickup-" + style.name().toLowerCase(java.util.Locale.ROOT)));
            pause(2);
        }
        run("~pickup restore", () -> PickupFeedSettings.get().style = PickupFeedSettings.Style.CLASSIC);

        planSchematicAdjust();

        run("~schematic cleanup", () -> {
            SchematicSession.unload();
            try {
                Files.deleteIfExists(SchematicFiles.folder().resolve("m0dev-selftest.litematic"));
                Files.deleteIfExists(SchematicFiles.folder().resolve("m0dev-selftest.schem"));
            } catch (IOException e) {
                throw new AssertionError(e);
            }
        });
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
        screens.put("command-history", () -> me.m0dii.modules.macros.gui.MacroWorkbenchScreen.create(null, me.m0dii.modules.macros.gui.MacroWorkbenchScreen.Tab.COMMAND_HISTORY));
        screens.put("debug-draw", () -> DebugDrawScreen.create(null));
        screens.put("entity-radar", () -> me.m0dii.modules.macros.gui.MacroWorkbenchScreen.create(null, me.m0dii.modules.macros.gui.MacroWorkbenchScreen.Tab.ENTITY_RADAR));
        screens.put("macro-config", () -> MacroConfigScreen.create(null));
        screens.put("macro-hud-editor", () -> new MacroHudEditorScreen(null));
        screens.put("macro-panel-editor", () -> MacroPanelEditorScreen.create(null));
        screens.put("macro-panel", () -> new MacroPanelScreen(null));
        for (MacroWorkbenchScreen.Tab tab : MacroWorkbenchScreen.Tab.values()) {
            screens.put("workbench-" + tab.name().toLowerCase(java.util.Locale.ROOT),
                    () -> new MacroWorkbenchScreen(null, tab));
        }
        screens.put("message-history", () -> me.m0dii.modules.macros.gui.MacroWorkbenchScreen.create(null, me.m0dii.modules.macros.gui.MacroWorkbenchScreen.Tab.MESSAGE_HISTORY));
        screens.put("autopilot", () -> me.m0dii.modules.macros.gui.MacroWorkbenchScreen.create(null, me.m0dii.modules.macros.gui.MacroWorkbenchScreen.Tab.AUTOPILOT));
        screens.put("script-editor", () -> me.m0dii.modules.macros.gui.MacroWorkbenchScreen.scriptEditorScreen(null, null));
        screens.put("waypoints", () -> me.m0dii.modules.macros.gui.MacroWorkbenchScreen.create(null, me.m0dii.modules.macros.gui.MacroWorkbenchScreen.Tab.WAYPOINTS));

        screens.put("module-browser", () -> new ModuleBrowserScreen(null));
        screens.put("chest-finder", () -> new me.m0dii.modules.chestfinder.ChestFinderScreen(null, ""));
        screens.put("redstone-timeline", () -> new me.m0dii.modules.redstonetimeline.RedstoneTimelineScreen(null));
        screens.put("packet-inspector", () -> new me.m0dii.modules.macros.gui.MacroWorkbenchScreen(null, me.m0dii.modules.macros.gui.MacroWorkbenchScreen.Tab.PACKETS));
        screens.put("debug-draw-selection", () -> DebugDrawScreen.selection(null));
        screens.put("schematic-adjust", () -> new me.m0dii.modules.schematics.SchematicPlacementScreen());
        screens.put("schematic-tools", () -> new me.m0dii.modules.schematics.SchematicToolsScreen(null));
        screens.put("profiler", () -> me.m0dii.modules.macros.gui.MacroWorkbenchScreen.create(null,
                me.m0dii.modules.macros.gui.MacroWorkbenchScreen.Tab.PROFILER));
        screens.put("loot-viewer", () -> new me.m0dii.modules.loot.LootScreen(null));
        if (UI_AUDIT) {
            planUiAudit(screens);
            return;
        }

        run("~world map", () -> setScreen(new WorldMapScreen(null)));
        pause(40);
        run("world map zooms far out", () -> mc().gui.screen().mouseScrolled(400, 200, 0, -40));
        pause(60);
        run("~far map shot", () -> screenshot("map-far"));
        pause(2);

        // The minimap, and the cave finder scanning without errors (a flat world has no caves to find).
        run("~minimap on", () -> {
            setScreen(null);
            me.m0dii.modules.map.MinimapModule.INSTANCE.setEnabled(true);
            me.m0dii.modules.hudcanvas.HudCanvasDataHandler.place(me.m0dii.modules.hudcanvas.HudCanvasDataHandler.ELEMENT_MINIMAP,
                    me.m0dii.modules.macros.gui.MacroWorkbenchExternalProxies::defaultMinimapCanvas);
            me.m0dii.modules.cavefinder.CaveFinderModule.INSTANCE.setEnabled(true);
        });
        pause(80);
        run("~minimap shot", () -> screenshot("minimap"));
        run("cave finder reports", () -> {
            if (!me.m0dii.modules.cavefinder.CaveFinderModule.INSTANCE.isEnabled()) {
                throw new IllegalStateException("cave finder did not switch on");
            }
        });
        // Carve a cave inside a client-side block of stone and make sure the finder sees it.
        run("carve a cave", () -> {
            var level = mc().level;
            var base = mc().player.blockPosition();
            int minY = level.getMinY() + 4;
            for (int x = base.getX() + 16; x < base.getX() + 64; x++) {
                for (int z = base.getZ() + 16; z < base.getZ() + 64; z++) {
                    for (int y = minY; y < minY + 36; y++) {
                        boolean cave = x >= base.getX() + 30 && x < base.getX() + 46
                                && z >= base.getZ() + 30 && z < base.getZ() + 46 && y >= minY + 10 && y < minY + 20;
                        level.setBlock(new net.minecraft.core.BlockPos(x, y, z), cave
                                ? net.minecraft.world.level.block.Blocks.AIR.defaultBlockState()
                                : net.minecraft.world.level.block.Blocks.STONE.defaultBlockState(), 0);
                    }
                }
            }
        });
        run("cave finder rescans", () -> {
            me.m0dii.modules.cavefinder.CaveFinderModule.INSTANCE.setEnabled(false);
            me.m0dii.modules.cavefinder.CaveFinderModule.INSTANCE.setEnabled(true);
        });
        pause(160);
        run("cave finder finds the cave", () -> {
            int found = me.m0dii.modules.cavefinder.CaveFinderModule.INSTANCE.caveCount();
            if (found < 1) {
                throw new IllegalStateException("cave finder found " + found + " caves");
            }
        });
        run("~cave shot", () -> screenshot("cave-finder"));
        run("baritone bridge answers", () -> {
            String status = me.m0dii.modules.baritone.BaritoneBridge.status();
            System.out.println("[SelfTest] baritone available=" + me.m0dii.modules.baritone.BaritoneBridge.available() + " status=" + status);
            if (me.m0dii.modules.baritone.BaritoneBridge.available() && !"Idle".equals(status)) {
                throw new IllegalStateException("unexpected baritone status: " + status);
            }
        });
        int[] pillar = new int[3];
        run("~baritone parkour: build pillars", () -> {
            if (!me.m0dii.modules.baritone.BaritoneBridge.available()) {
                return;
            }
            BlockPos here = mc().player.blockPosition();
            pillar[0] = here.getX();
            pillar[1] = here.getY();
            pillar[2] = here.getZ();
            for (int i = 1; i <= 5; i++) {
                server("fill %d %d %d %d %d %d minecraft:stone".formatted(here.getX() + 2 * i, here.getY(), here.getZ(),
                        here.getX() + 2 * i, here.getY() + i - 1, here.getZ()));
            }
            for (String name : new String[]{"allowParkour", "allowSprint"}) {
                if (!me.m0dii.modules.baritone.BaritoneBridge.setting(name)) {
                    me.m0dii.modules.baritone.BaritoneBridge.toggleSetting(name);
                }
            }
        });
        pause(20);
        run("~baritone parkour: go", () -> {
            if (me.m0dii.modules.baritone.BaritoneBridge.available()) {
                me.m0dii.modules.baritone.BaritoneBridge.run("goto %d %d %d".formatted(pillar[0] + 10, pillar[1] + 5, pillar[2]));
            }
        });
        pause(700);
        run("baritone parkours up the pillars", () -> {
            if (!me.m0dii.modules.baritone.BaritoneBridge.available()) {
                return;
            }
            double y = mc().player.getY();
            System.out.println("[SelfTest] parkour end " + mc().player.position() + " status=" + me.m0dii.modules.baritone.BaritoneBridge.status());
            me.m0dii.modules.baritone.BaritoneBridge.cancel();
            if (y < pillar[1] + 4.5) {
                throw new IllegalStateException("only reached y=" + y + " of " + (pillar[1] + 5));
            }
        });
        run("recorder starts", () -> me.m0dii.modules.recorder.RecorderModule.INSTANCE.startRecording());
        pause(50);
        run("recorder saves", () -> {
            var recorder = me.m0dii.modules.recorder.RecorderModule.INSTANCE;
            int frames = recorder.frameCount();
            recorder.stopRecording();
            if (frames < 30 || recorder.all().isEmpty()) {
                throw new IllegalStateException("recorded " + frames + " frames, saved " + recorder.all().size());
            }
            recorder.replay(recorder.all().getFirst());
            if (recorder.state() != me.m0dii.modules.recorder.RecorderModule.State.REPLAYING) {
                throw new IllegalStateException("replay did not start: " + recorder.state());
            }
        });
        pause(80);
        run("recorder replay finished", () -> {
            var recorder = me.m0dii.modules.recorder.RecorderModule.INSTANCE;
            if (recorder.state() != me.m0dii.modules.recorder.RecorderModule.State.IDLE) {
                throw new IllegalStateException("replay still " + recorder.state());
            }
            recorder.delete(recorder.all().getFirst().name);
        });
        double[] home = new double[2];
        run("recorder start spot recorded", () -> {
            home[0] = mc().player.getX();
            home[1] = mc().player.getZ();
            me.m0dii.modules.recorder.RecorderModule.INSTANCE.startRecording();
        });
        pause(30);
        run("recorder: moved off the start", () -> {
            me.m0dii.modules.recorder.RecorderModule.INSTANCE.stopRecording();
            mc().player.connection.sendCommand(String.format(java.util.Locale.ROOT, "tp @s %.3f %.3f %.3f",
                    home[0] + 1.4, mc().player.getY(), home[1] + 0.6));
        });
        pause(15);
        run("recorder: replay lines up first", () -> {
            var recorder = me.m0dii.modules.recorder.RecorderModule.INSTANCE;
            recorder.replay(recorder.all().getFirst());
        });
        pause(120);
        run("recorder: replay began on the exact start", () -> {
            var recorder = me.m0dii.modules.recorder.RecorderModule.INSTANCE;
            double off = Math.hypot(mc().player.getX() - home[0], mc().player.getZ() - home[1]);
            recorder.delete(recorder.all().getFirst().name);
            if (off > 0.25) {
                throw new IllegalStateException("ended " + off + " blocks from the recorded start, state " + recorder.state());
            }
        });
        run("~minimap off", () -> {
            me.m0dii.modules.map.MinimapModule.INSTANCE.setEnabled(false);
            me.m0dii.modules.cavefinder.CaveFinderModule.INSTANCE.setEnabled(false);
        });
        pause(2);

        screens.forEach((name, factory) -> {
            run("screen " + name, () -> setScreen(factory.get()));
            pause(4);
            run("~shot", () -> screenshot("screen-" + name));
            pause(1);
        });
        run("~close", () -> setScreen(null));
        pause(5);
    }

    /** Every screen at the smallest sizes players get: widget checks for all, screenshots for the two tightest. */
    private static void planUiAudit(Map<String, Supplier<Screen>> screens) {
        List<String> report = new ArrayList<>();
        screens.forEach((name, factory) -> {
            run("~audit open " + name, () -> setScreen(factory.get()));
            pause(3);
            for (int[] size : UiAudit.SIZES) {
                int width = size[0];
                int height = size[1];
                run("~audit resize " + name + " " + width + "x" + height, () -> {
                    Screen screen = mc().gui.screen();
                    if (screen == null) {
                        report.add(name + " @" + width + "x" + height + ": the screen closed itself");
                        return;
                    }
                    screen.resize(width, height);
                });
                // Several screens place their widgets while drawing, so let a few frames pass first.
                pause(4);
                run("~audit " + name + " " + width + "x" + height, () -> {
                    Screen screen = mc().gui.screen();
                    if (screen == null) {
                        return;
                    }
                    if (UiAudit.belowMinimum(screen, width, height)) {
                        return;
                    }
                    List<String> problems = UiAudit.check(screen);
                    for (String problem : problems) {
                        report.add(name + " @" + width + "x" + height + ": " + problem);
                    }
                    if (problems.isEmpty()) {
                        report.add(name + " @" + width + "x" + height + ": CLEAN");
                    }
                });
                // The screen as the game would really show it: at least as large as it asks for.
                if (width == 320 && height == 240 || width == 640 && height == 360) {
                    run("~audit shot", () -> screenshot("ui-" + name + "-" + width + "x" + height));
                    pause(2);
                }
            }
            run("~audit close", () -> setScreen(null));
            pause(2);
        });
        run("~audit report", () -> {
            report.add("SUMMARY problems=" + report.size());
            try {
                Files.write(Platform.gameDir().resolve("ui-audit.txt"), report);
            } catch (IOException e) {
                throw new AssertionError(e);
            }
        });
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
                            ScriptTypes.managerFor(name).runScript(source, ScriptEnvironment.defaultContext()));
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
                ScriptTypes.kotlin().runScript("1 + 1", ScriptEnvironment.defaultContext());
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
                            snippet.body(), ScriptEnvironment.defaultContext(), false, outcome::set);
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
