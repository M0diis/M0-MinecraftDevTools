package me.m0dii;

import com.mojang.blaze3d.platform.InputConstants;
import me.m0dii.modules.Module;
import me.m0dii.modules.automation.AutomationTemplates;
import me.m0dii.modules.chestfinder.ChestFinderScreen;
import me.m0dii.modules.clickgui.ClickHudModule;
import me.m0dii.modules.clickgui.ModuleBrowserScreen;
import me.m0dii.modules.freecam.CameraEntity;
import me.m0dii.modules.freecam.FreecamModule;
import me.m0dii.modules.macros.MacroDataHandler;
import me.m0dii.modules.macros.gui.MacroWorkbenchScreen;
import me.m0dii.modules.macros.hud.MacroHudDataHandler;
import me.m0dii.modules.macros.hud.MacroHudDataHandler.Anchor;
import me.m0dii.modules.macros.hud.MacroHudDataHandler.ElementType;
import me.m0dii.modules.macros.hud.MacroHudDataHandler.HudElement;
import me.m0dii.modules.redstonetimeline.RedstoneTimelineModule;
import me.m0dii.modules.redstonetimeline.RedstoneTimelineScreen;
import me.m0dii.modules.scripting.ScriptStorage;
import me.m0dii.modules.waypoints.WaypointHandler;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.StructureTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * Stages scenes and takes 2560x1440 / GUI scale 3 promo screenshots. Only runs when asked for:
 * {@code M0DEV_GAMETESTS=showcase}; {@code M0DEV_SHOTS=redstone,hud} limits it to some scenes.
 */
public final class ShowcaseTest implements FabricClientGameTest {
    private ClientGameTestContext context;
    private TestSingleplayerContext world;
    private TestServerContext server;
    private BlockPos village;
    /** Floor of the stone platform used for the redstone / interface scenes. */
    private BlockPos stage;
    private final List<String> failures = new ArrayList<>();

    private interface Scene {
        void run() throws Exception;
    }

    @Override
    public void runTest(ClientGameTestContext context) {
        if (System.getenv("M0DEV_GAMETESTS") == null || !GameTestFilter.enabled("showcase")) {
            return;
        }
        this.context = context;
        System.setProperty("m0dev.debug.bypassServerSideOptIn", "true");
        context.getInput().resizeWindow(2560, 1440);
        context.runOnClient(client -> {
            client.options.guiScale().set(3);
            client.options.renderDistance().set(14);
            client.options.fov().set(75);
            client.resizeGui();
        });
        try (TestSingleplayerContext singleplayer = context.worldBuilder()
                .setUseConsistentSettings(false)
                .adjustSettings(settings -> {
                    settings.setSeed("m0dev-structures");
                    settings.setGenerateStructures(true);
                    settings.setAllowCommands(true);
                })
                .create()) {
            world = singleplayer;
            server = singleplayer.getServer();
            server.runOnServer(s -> s.getPlayerList().setViewDistance(14));
            render();
            for (String command : new String[]{"gamerule advance_time false", "gamerule advance_weather false",
                    "gamerule spawn_mobs false", "gamerule show_advancement_messages false",
                    "gamerule send_command_feedback false", "time set 5000", "weather clear", "gamemode creative @a", "op @a"}) {
                server.runCommand(command);
            }
            village = server.computeOnServer(s -> {
                var level = s.overworld();
                return level.findNearestMapStructure(StructureTags.VILLAGE, level.getRespawnData().pos(), 64, false);
            });
            System.out.println("[Showcase] village " + village);
            tp(village.getX(), 140, village.getZ(), 0, 30);
            settle(100);
            stage = new BlockPos(village.getX() + 90, 130, village.getZ());
            context.runOnClient(client -> hudElements(List.of()));
            enable(me.m0dii.modules.pickup.ItemPickupNotifierModule.INSTANCE, false);
            enable(me.m0dii.modules.macros.gui.MacroKeybindHudModule.INSTANCE, false);
            enable(me.m0dii.modules.uiutilities.UiUtilitiesModule.INSTANCE, false);

            scene("structures", this::structures);
            scene("hud", this::customHud);
            scene("clickhud", this::clickHud);
            scene("waypoints", this::waypoints);
            scene("maps", this::maps);
            scene("inspector", this::inspector);
            scene("overlays", this::overlays);
            scene("ranges", this::ranges);
            scene("borders", this::borders);
            scene("freecam", this::freecam);
            scene("entities", this::entities);
            scene("draw", this::debugDraw);
            scene("stage", this::buildStage);
            scene("redstone", this::redstone);
            scene("light", this::lightOverlay);
            scene("debugviews", this::debugViews);
            scene("chest", this::chestFinder);
            scene("data", this::dataTools);
            scene("commandblock", this::commandBlock);
            scene("chat", this::chat);
            scene("workbench", this::workbench);
            scene("scripts", this::scripts);
            scene("packets", this::packets);
            scene("xray", this::xray);
            scene("tools", this::tools);
            scene("pickup", this::pickupNotifier);
            scene("macrohud", this::macroHuds);
            scene("hunger", this::hungerTweaks);
            scene("tooltips", this::tooltips);
            scene("uiutils", this::uiUtilities);
            scene("compare", this::compare);
            scene("freelook", this::freelook);
            scene("biome", this::biomeBorders);
            scene("bud", this::updateOrder);
            scene("worldedit", this::worldEdit);
            scene("history", this::histories);
            scene("farm", this::farmAndDrops);
            scene("tick", this::tickControl);
            scene("bridging", this::bridging);
            scene("portal", this::portalLinker);
            scene("newtabs", this::newTabs);
            scene("cavefinder", this::caveFinder);
            scene("lootviewer", this::lootViewer);
            scene("layout", this::clientLayout);
        }
        System.out.println("[Showcase] failures: " + failures);
    }

    // ---------------------------------------------------------------- helpers

    private void scene(String name, Scene scene) {
        String only = System.getenv("M0DEV_SHOTS");
        if (only != null && !only.isBlank() && !List.of(only.split(",")).contains(name)) {
            return;
        }
        try {
            scene.run();
        } catch (Throwable e) {
            failures.add(name + ": " + e);
            System.out.println("[Showcase] scene " + name + " failed");
            e.printStackTrace();
        } finally {
            context.setScreen(() -> null);
            context.runOnClient(client -> hudElements(List.of()));
        }
    }

    private void settle(int ticks) {
        context.waitTicks(ticks);
        render();
    }

    /** Terrain is best-effort: a chunk that never arrives must not abort the whole run. */
    private void render() {
        try {
            world.getConnection().waitForChunksRender(false, 900);
        } catch (AssertionError e) {
            System.out.println("[Showcase] chunks still rendering, continuing");
        }
    }

    private void tp(double x, double y, double z, float yaw, float pitch) {
        server.runCommand("tp @a %.2f %.2f %.2f %.1f %.1f".formatted(x, y, z, yaw, pitch));
        context.waitTicks(5);
    }

    private void fly(boolean flying) {
        context.runOnClient(client -> {
            client.player.getAbilities().flying = flying;
            client.player.onUpdateAbilities();
            client.player.setDeltaMovement(Vec3.ZERO);
        });
    }

    /** Flying camera position, held still long enough for terrain to render. */
    private void view(double x, double y, double z, float yaw, float pitch) {
        fly(true);
        tp(x, y, z, yaw, pitch);
        fly(true);
        settle(30);
    }

    private void run(String command) {
        context.runOnClient(client -> client.player.connection.sendCommand(command));
        context.waitTicks(3);
    }

    private void clean() {
        context.runOnClient(client -> {
            client.gui.hud.getChat().clearMessages(false);
            client.gui.toastManager().clear();
            client.player.sendOverlayMessage(net.minecraft.network.chat.Component.empty());
        });
    }

    private void shot(String name) {
        context.runOnClient(client -> client.gui.toastManager().clear());
        context.waitTicks(2);
        context.takeScreenshot(name);
        System.out.println("[Showcase] shot " + name);
    }

    private void cleanShot(String name) {
        clean();
        shot(name);
    }

    /** World-only shot: no hotbar, hand or HUD text. */
    private void worldShot(String name) {
        context.runOnClient(client -> client.gui.hud.toggle());
        cleanShot(name);
        context.runOnClient(client -> client.gui.hud.toggle());
    }

    private void emptyHand() {
        context.runOnClient(client -> client.player.getInventory().setSelectedSlot(8));
    }

    private void click(double x, double y) {
        context.getInput().setCursorPos(x, y);
        context.waitTick();
        context.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
        context.waitTicks(5);
    }

    private void button(String label) {
        context.clickScreenButton(label);
        context.waitTicks(5);
    }

    private void enable(Module module, boolean on) {
        context.runOnClient(client -> module.setEnabled(on));
    }

    private static void hudElements(List<HudElement> elements) {
        var config = MacroHudDataHandler.getConfigCopy();
        config.elements = new ArrayList<>(elements);
        config.presetElements.put(config.activePresetId, new ArrayList<>(elements));
        MacroHudDataHandler.setConfig(config);
    }

    private static HudElement element(ElementType type, Anchor anchor, int x, int y, int w, int h, Consumer<HudElement> setup) {
        HudElement e = MacroHudDataHandler.createElement(type);
        e.anchor = anchor;
        e.x = x;
        e.y = y;
        e.width = w;
        e.height = h;
        e.backgroundColor = 0xB0101318;
        e.backgroundAlpha = 0xB0;
        e.borderColor = 0xFF3A465A;
        setup.accept(e);
        return e;
    }

    private static List<HudElement> demoHud() {
        List<HudElement> list = new ArrayList<>();
        list.add(element(ElementType.TEXT, Anchor.TOP_LEFT, 8, 8, 170, 46, e -> {
            e.text = "XYZ {pos.xyz}\nBiome {pos.biome.pretty}\nFacing {pos.facing}  Day {world.day}";
            e.drawBackground = true;
            e.horizontalAlign = MacroHudDataHandler.HorizontalAlign.LEFT;
            e.lineHeight = 12;
        }));
        list.add(element(ElementType.BAR, Anchor.TOP_LEFT, 8, 58, 170, 14, e -> e.label = "Health"));
        int row = 78;
        for (String[] button : new String[][]{{"Day", "/time set day"}, {"Night", "/time set night"},
                {"Creative", "/gamemode creative"}, {"Spectator", "/gamemode spectator"}}) {
            int y = row;
            list.add(element(ElementType.BUTTON, Anchor.TOP_LEFT, 8, y, 82, 18, e -> {
                e.label = button[0];
                e.buttonAction = button[1];
            }));
            row += 21;
        }
        list.add(element(ElementType.STATUS, Anchor.MIDDLE_RIGHT, 8, 0, 80, 82, e -> {
        }));
        list.add(element(ElementType.ICON, Anchor.BOTTOM_LEFT, 8, 8, 70, 100, e -> {
            e.iconKind = "entity_model";
            e.iconId = "minecraft:player";
            e.label = "";
        }));
        list.add(element(ElementType.INVENTORY, Anchor.BOTTOM_RIGHT, 8, 8, 182, 62, e ->
                e.inventoryDisplayMode = MacroHudDataHandler.InventoryDisplayMode.valueOf("INVENTORY")));
        list.forEach(e -> e.zIndex = 20);
        return list;
    }

    private void kit() {
        for (String command : new String[]{
                "item replace entity @a armor.head with diamond_helmet[damage=40]",
                "item replace entity @a armor.chest with diamond_chestplate[damage=210]",
                "item replace entity @a armor.legs with netherite_leggings[damage=60]",
                "item replace entity @a armor.feet with golden_boots[damage=70]",
                "item replace entity @a hotbar.0 with diamond_pickaxe",
                "item replace entity @a hotbar.1 with diamond_sword",
                "item replace entity @a hotbar.2 with torch 64",
                "item replace entity @a hotbar.3 with redstone 64",
                "item replace entity @a hotbar.4 with oak_planks 64",
                "item replace entity @a inventory.0 with cooked_beef 32",
                "item replace entity @a inventory.1 with ender_pearl 16",
                "item replace entity @a inventory.4 with golden_apple 5",
                "item replace entity @a inventory.10 with diamond 23",
                "effect give @a speed 600 1 true",
                "effect give @a night_vision 0"}) {
            server.runCommand(command);
        }
        context.waitTicks(10);
    }

    private int ground(int x, int z) {
        return server.computeOnServer(s -> {
            s.overworld().getChunk(x >> 4, z >> 4);
            return s.overworld().getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
        });
    }

    // ---------------------------------------------------------------- terrain scenes

    private void structures() {
        view(village.getX() - 55, ground(village.getX(), village.getZ()) + 55, village.getZ() - 55, -45, 35);
        enable(me.m0dii.modules.overlays.StructureBoundingBoxOverlay.INSTANCE, true);
        context.waitTicks(50);
        worldShot("structure-boxes");
        enable(me.m0dii.modules.overlays.StructureBoundingBoxOverlay.INSTANCE, false);
    }

    private void customHud() {
        kit();
        view(village.getX() - 28, ground(village.getX(), village.getZ()) + 16, village.getZ() - 28, -45, 20);
        context.runOnClient(client -> hudElements(demoHud()));
        context.waitTicks(10);
        cleanShot("custom-hud");
        context.setScreen(() -> new MacroWorkbenchScreen(null, MacroWorkbenchScreen.Tab.CANVAS));
        context.waitTicks(4);
        click(144, 385);
        cleanShot("hud-canvas-editor");
        button("Edit");
        context.waitTicks(4);
        cleanShot("hud-element-settings");
    }

    private void clickHud() {
        emptyHand();
        view(village.getX() + 30, ground(village.getX(), village.getZ()) + 18, village.getZ() - 30, 45, 22);
        for (Module module : new Module[]{me.m0dii.modules.fullbright.FullbrightModule.INSTANCE,
                me.m0dii.modules.overlays.StructureBoundingBoxOverlay.INSTANCE}) {
            enable(module, true);
        }
        context.runOnClient(client -> ClickHudModule.INSTANCE.getRenderer().setEnabled(true));
        context.waitTicks(3);
        context.getInput().holdKeyFor(InputConstants.KEY_RIGHT, 2);
        context.waitTicks(2);
        for (int i = 0; i < 12; i++) {
            context.getInput().holdKeyFor(InputConstants.KEY_DOWN, 2);
            context.waitTicks(2);
        }
        context.getInput().holdKeyFor(InputConstants.KEY_RIGHT, 2);
        context.waitTicks(30);
        cleanShot("clickhud");
        context.setScreen(() -> new ModuleBrowserScreen(null, me.m0dii.modules.ranges.RangeOverlaysModule.INSTANCE));
        context.waitTicks(4);
        cleanShot("module-browser");
        context.setScreen(() -> null);
        context.getInput().holdKeyFor(InputConstants.KEY_LEFT, 2);
        context.waitTicks(2);
        context.getInput().holdKeyFor(InputConstants.KEY_LEFT, 2);
        context.waitTicks(2);
        context.runOnClient(client -> ClickHudModule.INSTANCE.getRenderer().setEnabled(false));
        enable(me.m0dii.modules.fullbright.FullbrightModule.INSTANCE, false);
        enable(me.m0dii.modules.overlays.StructureBoundingBoxOverlay.INSTANCE, false);
    }

    private void waypoints() {
        int x = village.getX();
        int z = village.getZ();
        String[] names = {"Home Base", "Iron Farm", "Nether Portal", "Village"};
        int[][] at = {{-6, 14}, {22, 34}, {-30, 40}, {4, 55}};
        fly(true);
        for (int i = 0; i < names.length; i++) {
            tp(x + at[i][0], ground(x + at[i][0], z + at[i][1]), z + at[i][1], 0, 0);
            String name = names[i];
            context.runOnClient(client -> {
                WaypointHandler.addWaypoint();
                var all = WaypointHandler.getWaypoints();
                all.getLast().name = name;
                WaypointHandler.saveWaypoints();
            });
        }
        enable(me.m0dii.modules.waypoints.WaypointModule.INSTANCE, true);
        emptyHand();
        view(x, ground(x, z - 20) + 14, z - 22, 0, 8);
        run("waypoint track nearest");
        context.waitTicks(10);
        cleanShot("waypoints");
        run("waypoint track off");
        for (String id : context.computeOnClient(client -> WaypointHandler.getWaypoints().stream().map(w -> w.id).toList())) {
            run("waypoint delete " + id);
        }
        enable(me.m0dii.modules.waypoints.WaypointModule.INSTANCE, false);
    }

    /** Minimap and world map: records an area, then checks death points, the map menu, export and cave mode. */
    private void maps() {
        int x = village.getX();
        int z = village.getZ();
        var minimap = me.m0dii.modules.map.MinimapModule.INSTANCE;
        enable(me.m0dii.modules.map.WorldMapModule.INSTANCE, true);
        enable(minimap, true);
        emptyHand();
        // Explore a block of land so that the world map has something to show.
        for (int dx = -2; dx <= 2; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                view(x + dx * 300, 170, z + dz * 300, 0, 60);
                context.waitTicks(130);
            }
        }
        // A real death: the marker must appear.
        int deathX = x + 46;
        int deathZ = z + 70;
        fly(false);
        run("gamemode survival");
        tp(deathX, ground(deathX, deathZ), deathZ, 0, 0);
        context.waitTicks(20);
        server.runCommand("kill @a");
        context.waitTicks(30);
        context.runOnClient(client -> client.player.respawn());
        context.waitTicks(40);
        context.setScreen(() -> null);
        creative();
        context.runOnClient(client -> {
            if (WaypointHandler.getWaypoints().stream().noneMatch(w -> w.death)) {
                throw new AssertionError("No death waypoint after dying");
            }
        });

        String[] names = {"Home Base", "Iron Farm", "Nether Portal", "Outpost"};
        int[][] at = {{-20, 18}, {38, 12}, {-190, 120}, {330, -160}};
        context.runOnClient(client -> {
            for (int i = 0; i < names.length; i++) {
                WaypointHandler.addWaypointAt(names[i], new Vec3(x + at[i][0], 80, z + at[i][1]), "minecraft:overworld");
            }
        });
        String[] mobs = {"cow", "pig", "sheep", "chicken", "villager", "creeper", "zombie", "skeleton", "spider",
                "enderman", "slime", "wolf", "horse"};
        for (int i = 0; i < mobs.length; i++) {
            int mx = x - 24 + (i % 7) * 8;
            int mz = i < 7 ? z + 10 : z - 14;
            server.runCommand("summon %s %d %d %d {NoAI:1b,PersistenceRequired:1b}".formatted(mobs[i], mx,
                    ground(mx, mz), mz));
        }
        context.runOnClient(client -> {
            // The server sends vanilla's /waypoint too; ours must still be completed.
            var commands = client.getConnection().getCommands();
            var suggestions = commands.getCompletionSuggestions(
                    commands.parse("waypoint ", client.getConnection().getSuggestionsProvider())).join();
            var texts = suggestions.getList().stream().map(s -> s.getText()).toList();
            if (!texts.contains("delete") || !texts.contains("modify")) {
                throw new AssertionError("/waypoint suggestions: " + texts);
            }
            var ids = commands.getCompletionSuggestions(
                    commands.parse("waypoint delete ", client.getConnection().getSuggestionsProvider())).join();
            if (ids.getList().size() < 4) {
                throw new AssertionError("No waypoint ids suggested: " + ids.getList());
            }
        });
        view(x, ground(x, z - 16) + 12, z - 18, 0, 18);
        context.waitTicks(150);
        cleanShot("minimap");

        minimapStyle("{\"mobHeads\":true,\"iconSize\":10,\"zoom\":3}");
        context.waitTicks(60);
        cleanShot("minimap-heads");
        minimapStyle("{\"shape\":\"HEXAGON\",\"compass\":\"NORTH\",\"zoom\":2}");
        context.waitTicks(10);
        cleanShot("minimap-hexagon");
        minimapStyle("{\"shape\":\"ROUNDED\",\"compass\":\"OFF\"}");
        context.waitTicks(10);
        cleanShot("minimap-rounded");
        minimapStyle("{\"shape\":\"CIRCLE\",\"compass\":\"ALL\"}");

        context.setScreen(() -> new MacroWorkbenchScreen(null, MacroWorkbenchScreen.Tab.CANVAS));
        context.waitTicks(10);
        // Toolbar away, minimap selected.
        context.getInput().pressKey(InputConstants.KEY_F1);
        context.waitTicks(3);
        click(2378, 183);
        cleanShot("minimap-canvas");
        context.setScreen(() -> null);

        context.runOnClient(client -> me.m0dii.modules.map.WorldMapModule.INSTANCE.open());
        context.waitTicks(10);
        context.getInput().setCursorPos(1280, 720);
        for (int i = 0; i < 3; i++) {
            context.getInput().scroll(-1);
            context.waitTicks(2);
        }
        button("Waypoints");
        context.getInput().setCursorPos(900, 900);
        context.waitTicks(60);
        cleanShot("world-map");

        button("Waypoints");
        context.getInput().setCursorPos(1560, 860);
        context.waitTick();
        context.getInput().pressMouse(InputConstants.MOUSE_BUTTON_RIGHT);
        context.waitTicks(5);
        context.getInput().setCursorPos(1620, 880);
        cleanShot("world-map-menu");
        // The first entry creates a waypoint, named in a box that is confirmed with Enter.
        int before = context.computeOnClient(client -> WaypointHandler.getWaypoints().size());
        click(1620, 887);
        context.getInput().pressKey(InputConstants.KEY_RETURN);
        context.waitTicks(3);
        context.runOnClient(client -> {
            if (WaypointHandler.getWaypoints().size() != before + 1) {
                throw new AssertionError("Map menu did not create a waypoint");
            }
            var added = WaypointHandler.getWaypoints().getLast();
            WaypointHandler.removeWaypoints(w -> w == added);
        });
        // Dragging pans the map.
        double startX = context.computeOnClient(client -> mapCenterX(client.gui.screen()));
        context.getInput().setCursorPos(1280, 720);
        context.waitTick();
        context.getInput().holdMouse(InputConstants.MOUSE_BUTTON_LEFT);
        context.waitTick();
        context.getInput().setCursorPos(1580, 720);
        context.waitTicks(3);
        context.getInput().releaseMouse(InputConstants.MOUSE_BUTTON_LEFT);
        context.waitTicks(3);
        context.runOnClient(client -> {
            if (mapCenterX(client.gui.screen()) >= startX) {
                throw new AssertionError("Dragging did not pan the map");
            }
        });
        button("Center");
        context.runOnClient(client -> me.m0dii.modules.map.WorldMapModule.INSTANCE.setGrid(true));
        context.getInput().setCursorPos(1280, 720);
        for (int i = 0; i < 4; i++) {
            context.getInput().scroll(1);
            context.waitTicks(2);
        }
        context.waitTicks(30);
        cleanShot("world-map-grid");
        context.runOnClient(client -> me.m0dii.modules.map.WorldMapModule.INSTANCE.setGrid(false));
        button("View: Map");
        context.waitTicks(60);
        cleanShot("world-map-textured");
        context.getInput().setCursorPos(1280, 720);
        for (int i = 0; i < 4; i++) {
            context.getInput().scroll(1);
            context.waitTicks(2);
        }
        context.waitTicks(60);
        cleanShot("world-map-textured-close");
        for (int i = 0; i < 9; i++) {
            context.getInput().scroll(-1);
            context.waitTicks(2);
        }
        context.waitTicks(60);
        cleanShot("world-map-textured-far");
        button("View: Textured");
        button("Export PNG");
        context.waitTicks(100);
        context.runOnClient(client -> {
            String[] files = client.gameDirectory.toPath().resolve("screenshots").toFile()
                    .list((dir, name) -> name.startsWith("m0-map-"));
            if (files == null || files.length == 0) {
                throw new AssertionError("Map export wrote no file");
            }
        });
        context.setScreen(() -> null);

        // Cave mode, in a carved-out cavern with ores, water and lava.
        int cx = x + 120;
        int cz = z + 20;
        view(cx, 120, cz, 0, 45);
        String[] rooms = {"-26 -4 18 4", "-4 -28 4 28", "10 -20 26 -8", "-24 10 -8 26", "12 12 24 24", "-30 -24 -12 -12"};
        for (String room : rooms) {
            String[] r = room.split(" ");
            server.runCommand("fill %d 20 %d %d 25 %d air".formatted(cx + Integer.parseInt(r[0]),
                    cz + Integer.parseInt(r[1]), cx + Integer.parseInt(r[2]), cz + Integer.parseInt(r[3])));
        }
        server.runCommand("fill %d 19 %d %d 19 %d water".formatted(cx + 14, cz - 18, cx + 22, cz - 11));
        server.runCommand("fill %d 19 %d %d 19 %d lava".formatted(cx - 22, cz + 13, cx - 12, cz + 22));
        server.runCommand("fill %d 19 %d %d 19 %d diamond_ore".formatted(cx + 16, cz + 16, cx + 19, cz + 18));
        server.runCommand("fill %d 19 %d %d 19 %d moss_block".formatted(cx - 28, cz - 22, cx - 16, cz - 15));
        for (int i = -24; i <= 16; i += 8) {
            server.runCommand("setblock %d 20 %d torch".formatted(cx + i, cz + 2));
        }
        view(cx, 21, cz, -90, 10);
        context.waitTicks(200);
        context.runOnClient(client -> {
            var key = me.m0dii.modules.map.MapTracker.currentKey();
            if (key == null || !key.cave()) {
                throw new AssertionError("Cave mode did not switch on underground: " + key);
            }
        });
        cleanShot("minimap-cave");
        context.runOnClient(client -> me.m0dii.modules.map.WorldMapModule.INSTANCE.open());
        context.waitTicks(10);
        context.getInput().setCursorPos(1280, 720);
        for (int i = 0; i < 5; i++) {
            context.getInput().scroll(1);
            context.waitTicks(2);
        }
        context.waitTicks(30);
        cleanShot("world-map-cave");
        context.setScreen(() -> null);

        server.runCommand("kill @e[type=!player]");
        for (String id : context.computeOnClient(client -> WaypointHandler.getWaypoints().stream().map(w -> w.id).toList())) {
            run("waypoint delete " + id);
        }
        enable(minimap, false);
    }

    /** The canvas element settings panel, driven with real clicks (window 2560x1440 at GUI scale 3). */
    private void inspector() {
        var minimap = me.m0dii.modules.map.MinimapModule.INSTANCE;
        enable(me.m0dii.modules.map.WorldMapModule.INSTANCE, true);
        enable(minimap, true);
        view(village.getX(), ground(village.getX(), village.getZ() - 16) + 12, village.getZ() - 18, 0, 18);
        context.waitTicks(60);
        context.setScreen(() -> new MacroWorkbenchScreen(null, MacroWorkbenchScreen.Tab.CANVAS));
        context.waitTicks(5);
        button("+ Add");
        shot("inspector-add");
        // The first card is the button.
        click(3 * 340, 3 * 150);
        context.waitTicks(5);
        shot("inspector-button");
        // Label field: type at its end.
        click(3 * 700, 3 * 74);
        context.getInput().pressKey(InputConstants.KEY_END);
        context.getInput().typeChars(" heal");
        context.waitTicks(3);
        expectSelected(e -> e.label.endsWith(" heal"), "typing did not change the label");
        context.getInput().pressKey(InputConstants.KEY_ESCAPE);
        // Layout tab, bottom right anchor.
        click(3 * 805, 3 * 40);
        int[] before = context.computeOnClient(client -> screenPosition(client.gui.screen()));
        click(3 * 828, 3 * 114);
        expectSelected(e -> e.anchor == MacroHudDataHandler.Anchor.BOTTOM_RIGHT, "anchor did not change");
        context.runOnClient(client -> {
            int[] after = screenPosition(client.gui.screen());
            if (after[0] != before[0] || after[1] != before[1]) {
                throw new AssertionError("Changing the anchor moved the element");
            }
        });
        shot("inspector-layout");
        // Style tab with the colour picker open.
        click(3 * 733, 3 * 40);
        click(3 * 790, 3 * 84);
        shot("inspector-color");
        // Revert, then Done.
        click(3 * 650, 3 * 462);
        expectSelected(e -> !e.label.endsWith(" heal") && e.anchor != MacroHudDataHandler.Anchor.BOTTOM_RIGHT,
                "revert did not restore the element");
        click(3 * 808, 3 * 462);
        context.runOnClient(client -> {
            if (screenField(client.gui.screen(), "inspector") != null) {
                throw new AssertionError("Done did not close the panel");
            }
        });

        context.setScreen(() -> new MacroWorkbenchScreen(null, MacroWorkbenchScreen.Tab.CANVAS));
        context.waitTicks(5);
        // Select the minimap by clicking it (the toolbar is hidden with F1 first), then open it.
        context.getInput().pressKey(InputConstants.KEY_F1);
        context.waitTicks(2);
        click(3 * (853 - 61), 3 * 50);
        context.runOnClient(client -> invoke(client.gui.screen(), "openAdvancedModal"));
        context.waitTicks(10);
        shot("inspector-minimap");
        // The panel is on the left for an element on the right: the shape cycler's ">".
        click(3 * (4 + 8 + 200), 3 * 84);
        context.runOnClient(client -> {
            if (minimap.getShape() != me.m0dii.modules.map.MapShape.ROUNDED) {
                throw new AssertionError("Shape not changed: " + minimap.getShape());
            }
        });
        click(3 * 37, 3 * 462);
        context.runOnClient(client -> {
            if (minimap.getShape() != me.m0dii.modules.map.MapShape.CIRCLE) {
                throw new AssertionError("Revert did not restore the minimap shape: " + minimap.getShape());
            }
        });
        context.setScreen(() -> null);
        enable(minimap, false);
    }

    /** World map overlays: predictions compared with the real world, then screenshots. */
    private void overlays() {
        var map = me.m0dii.modules.map.WorldMapModule.INSTANCE;
        enable(map, true);
        int x = village.getX();
        int z = village.getZ();
        view(x, 170, z, 0, 60);
        context.waitTicks(150);

        // What the game's own search finds nearby.
        List<me.m0dii.modules.map.OverlayProbe.Spot> located = server.computeOnServer(s -> {
            var level = s.overworld();
            var structures = level.registryAccess().lookupOrThrow(net.minecraft.core.registries.Registries.STRUCTURE);
            List<me.m0dii.modules.map.OverlayProbe.Spot> spots = new ArrayList<>();
            for (String id : new String[]{"village_plains", "mineshaft", "ruined_portal", "stronghold",
                    "pillager_outpost", "trial_chambers", "shipwreck", "ocean_ruin_cold", "ancient_city"}) {
                var holder = structures.get(net.minecraft.resources.Identifier.withDefaultNamespace(id)).orElseThrow();
                var found = level.getChunkSource().getGenerator().findNearestMapStructure(level,
                        net.minecraft.core.HolderSet.direct(holder), new BlockPos(x, 64, z), 40, false);
                if (found != null) {
                    spots.add(new me.m0dii.modules.map.OverlayProbe.Spot("minecraft:" + id,
                            (found.getFirst().getX() & ~15) + 8, (found.getFirst().getZ() & ~15) + 8));
                }
            }
            return spots;
        });
        // A large area, then a small one in which even the densest kinds are searched.
        for (int radius : new int[]{100, 20}) {
            context.runOnClient(client -> me.m0dii.modules.map.OverlayProbe.start());
            boolean done = false;
            for (int i = 0; i < 2400 && !done; i++) {
                context.waitTick();
                done = context.computeOnClient(client ->
                        me.m0dii.modules.map.OverlayProbe.step(x >> 4, z >> 4, radius));
            }
            if (!done) {
                throw new AssertionError("The structure search did not finish");
            }
            context.runOnClient(client -> me.m0dii.modules.map.OverlayProbe.verify(located, x >> 4, z >> 4, radius));
        }

        context.runOnClient(client -> {
            map.setStructures(true);
            map.setSlimeChunks(true);
            map.setWorldSpawn(true);
            map.setBiomes(me.m0dii.modules.map.WorldMapModule.Biomes.UNEXPLORED);
            map.open();
        });
        context.waitTicks(10);
        context.getInput().setCursorPos(1280, 720);
        for (int i = 0; i < 4; i++) {
            context.getInput().scroll(-1);
            context.waitTicks(2);
        }
        context.waitTicks(200);
        cleanShot("overlay-structures");
        // Right click the village marker and make it a waypoint.
        double[] marker = context.computeOnClient(client -> {
            double zoom = mapNumber(client.gui.screen(), "zoom") * client.getWindow().getGuiScale();
            var found = ((me.m0dii.modules.map.OverlayProbe.Spot) located.getFirst());
            return new double[]{1280 + (found.x() - mapNumber(client.gui.screen(), "centerX")) * zoom,
                    720 + (found.z() - mapNumber(client.gui.screen(), "centerZ")) * zoom};
        });
        int waypoints = context.computeOnClient(client -> WaypointHandler.getWaypoints().size());
        context.getInput().setCursorPos(marker[0], marker[1]);
        context.waitTicks(3);
        shot("overlay-tooltip");
        context.getInput().pressMouse(InputConstants.MOUSE_BUTTON_RIGHT);
        context.waitTicks(3);
        shot("overlay-menu");
        click(marker[0] + 60, marker[1] + 27);
        context.runOnClient(client -> {
            var all = WaypointHandler.getWaypoints();
            if (all.size() != waypoints + 1 || !all.getLast().name.startsWith("Village")) {
                throw new AssertionError("The structure menu did not add a waypoint: "
                        + all.stream().map(w -> w.name).toList());
            }
            var added = all.getLast();
            WaypointHandler.removeWaypoints(w -> w == added);
        });
        button("Overlays");
        context.waitTicks(5);
        click(441, 204);
        context.waitTicks(40);
        cleanShot("overlay-panel");
        context.runOnClient(client -> {
            map.setSlimeChunks(false);
            map.setBiomes(me.m0dii.modules.map.WorldMapModule.Biomes.EVERYWHERE);
        });
        click(3 * 40, 204);
        context.getInput().setCursorPos(1600, 720);
        for (int i = 0; i < 3; i++) {
            context.getInput().scroll(-1);
            context.waitTicks(2);
        }
        context.waitTicks(200);
        cleanShot("overlay-biomes");
        context.runOnClient(client -> {
            var spawn = client.level.getRespawnData().globalPos().pos();
            setMapNumber(client.gui.screen(), "centerX", spawn.getX());
            setMapNumber(client.gui.screen(), "centerZ", spawn.getZ());
            setMapFlag(client.gui.screen(), "follow", false);
        });
        button("Overlays");
        context.waitTicks(60);
        cleanShot("overlay-spawn");
        context.setScreen(() -> null);

        // Mobs and spawn ranges, close up.
        context.runOnClient(client -> {
            map.setStructures(false);
            map.setBiomes(me.m0dii.modules.map.WorldMapModule.Biomes.OFF);
            map.setHostiles(true);
            map.setPassives(true);
            map.setSpawnRanges(true);
            map.setSlimeChunks(true);
        });
        String[] mobs = {"cow", "pig", "sheep", "villager", "creeper", "zombie", "skeleton", "spider", "enderman"};
        for (int i = 0; i < mobs.length; i++) {
            int mx = x - 28 + (i % 5) * 14;
            int mz = i < 5 ? z + 12 : z - 12;
            server.runCommand("summon %s %d %d %d {NoAI:1b,PersistenceRequired:1b}".formatted(mobs[i], mx,
                    ground(mx, mz), mz));
        }
        view(x, ground(x, z) + 20, z, 0, 60);
        context.runOnClient(client -> map.open());
        context.waitTicks(10);
        context.getInput().setCursorPos(1280, 720);
        for (int i = 0; i < 3; i++) {
            context.getInput().scroll(1);
            context.waitTicks(2);
        }
        context.waitTicks(60);
        button("Overlays");
        context.waitTicks(5);
        cleanShot("overlay-mobs");
        context.setScreen(() -> null);
        server.runCommand("kill @e[type=!player]");
        context.runOnClient(client -> {
            map.setHostiles(false);
            map.setPassives(false);
            map.setSpawnRanges(false);
            map.setSlimeChunks(false);
            map.setWorldSpawn(false);
        });
    }

    private static double mapNumber(Object screen, String name) {
        try {
            var field = screen.getClass().getDeclaredField(name);
            field.setAccessible(true);
            // "zoom" is shared between map openings, the centre belongs to the screen.
            return ((java.lang.Number) field.get(screen)).doubleValue();
        } catch (ReflectiveOperationException e) {
            throw new AssertionError(e);
        }
    }

    private static void setMapNumber(Object screen, String name, double value) {
        try {
            var field = screen.getClass().getDeclaredField(name);
            field.setAccessible(true);
            field.setDouble(screen, value);
        } catch (ReflectiveOperationException e) {
            throw new AssertionError(e);
        }
    }

    private static void setMapFlag(Object screen, String name, boolean value) {
        try {
            var field = screen.getClass().getDeclaredField(name);
            field.setAccessible(true);
            field.setBoolean(screen, value);
        } catch (ReflectiveOperationException e) {
            throw new AssertionError(e);
        }
    }

    private static Object screenField(Object screen, String name) {
        try {
            var field = screen.getClass().getDeclaredField(name);
            field.setAccessible(true);
            return field.get(screen);
        } catch (ReflectiveOperationException e) {
            throw new AssertionError(e);
        }
    }

    private static int[] screenPosition(Object screen) {
        var element = (MacroHudDataHandler.HudElement) screenField(screen, "selected");
        try {
            var x = screen.getClass().getDeclaredMethod("resolveElementX", MacroHudDataHandler.HudElement.class);
            var y = screen.getClass().getDeclaredMethod("resolveElementY", MacroHudDataHandler.HudElement.class);
            x.setAccessible(true);
            y.setAccessible(true);
            return new int[]{(int) x.invoke(screen, element), (int) y.invoke(screen, element)};
        } catch (ReflectiveOperationException e) {
            throw new AssertionError(e);
        }
    }

    private void expectSelected(java.util.function.Predicate<MacroHudDataHandler.HudElement> check, String message) {
        context.runOnClient(client -> {
            var element = (MacroHudDataHandler.HudElement) screenField(client.gui.screen(), "selected");
            if (element == null || !check.test(element)) {
                throw new AssertionError(message);
            }
        });
    }

    private void minimapStyle(String json) {
        context.runOnClient(client -> me.m0dii.modules.map.MinimapModule.INSTANCE.loadSettings(
                com.google.gson.JsonParser.parseString(json).getAsJsonObject()));
    }

    private static double mapCenterX(Object screen) {
        try {
            var field = screen.getClass().getDeclaredField("centerX");
            field.setAccessible(true);
            return field.getDouble(screen);
        } catch (ReflectiveOperationException e) {
            throw new AssertionError(e);
        }
    }

    private void ranges() {
        int x = village.getX() - 70;
        int z = village.getZ() + 40;
        int y = ground(x, z);
        server.runCommand("fill %d %d %d %d %d %d iron_block".formatted(x - 4, y, z - 4, x + 4, y, z + 4));
        server.runCommand("fill %d %d %d %d %d %d iron_block".formatted(x - 3, y + 1, z - 3, x + 3, y + 1, z + 3));
        server.runCommand("fill %d %d %d %d %d %d iron_block".formatted(x - 2, y + 2, z - 2, x + 2, y + 2, z + 2));
        server.runCommand("fill %d %d %d %d %d %d iron_block".formatted(x - 1, y + 3, z - 1, x + 1, y + 3, z + 1));
        server.runCommand("setblock %d %d %d beacon".formatted(x, y + 4, z));
        server.runCommand("fill %d %d %d %d %d %d air".formatted(x, y + 5, z, x, y + 60, z));
        // Beacons only report their level after the next 80-tick check.
        context.waitTicks(100);
        server.runCommand("time set 13000");
        view(x - 72, y + 62, z - 72, -45, 32);
        run("ranges beacons on");
        enable(me.m0dii.modules.ranges.RangeOverlaysModule.INSTANCE, true);
        context.waitTicks(60);
        worldShot("beacon-range");
        run("ranges beacons off");
        view(x, y + 4, z - 6, 0, 0);
        run("ranges spawnspheres on");
        run("ranges pin");
        view(x - 36, y + 30, z - 36, -45, 24);
        context.waitTicks(20);
        worldShot("mob-spawn-spheres");
        run("ranges spawnspheres off");
        run("ranges unpin");
        server.runCommand("setblock %d %d %d air".formatted(x, y + 4, z));
        enable(me.m0dii.modules.ranges.RangeOverlaysModule.INSTANCE, false);
        server.runCommand("time set 5000");
    }

    private void borders() {
        int x = village.getX();
        int z = village.getZ() - 40;
        view(x - 9, ground(x, z) + 13, z - 9, -35, 28);
        enable(me.m0dii.modules.overlays.ChunkBorderOverlayModule.INSTANCE, true);
        context.waitTicks(20);
        worldShot("chunk-borders");
        enable(me.m0dii.modules.overlays.ChunkBorderOverlayModule.INSTANCE, false);
        long seed = server.computeOnServer(s -> s.getWorldGenSettings().options().seed());
        int cx = (village.getX() >> 4) - 9;
        int cz = village.getZ() >> 4;
        while (new java.util.Random(seed + (cx * cx * 0x4c1906L) + (cx * 0x5ac0dbL) + (cz * cz * 0x4307a7L)
                + (cz * 0x5f24fL) ^ 0x3ad8025fL).nextInt(10) != 0) {
            cx--;
        }
        int sx = cx * 16 + 8;
        int sz = cz * 16 + 8;
        view(sx, 150, sz, 0, 30);
        server.runCommand("fill %d 135 %d %d 135 %d gray_concrete".formatted(sx - 24, sz - 24, sx + 23, sz + 23));
        server.runCommand("time set 12600");
        view(sx - 11, 141, sz - 13, -40, 18);
        enable(me.m0dii.modules.overlays.SlimeChunkOverlayModule.INSTANCE, true);
        for (int i = 0; i < 5; i++) {
            server.runCommand("summon slime %d 136 %d {Size:%d,NoAI:1b}".formatted(sx - 5 + i * 3, sz - 3 + (i % 3) * 4, i % 3));
        }
        context.waitTicks(40);
        worldShot("slime-chunks");
        enable(me.m0dii.modules.overlays.SlimeChunkOverlayModule.INSTANCE, false);
        server.runCommand("kill @e[type=slime]");
        server.runCommand("time set 5000");
    }

    private void freecam() {
        int x = village.getX() + 34;
        int z = village.getZ() - 6;
        int y = 133;
        view(x, y + 8, z, 0, 30);
        server.runCommand("fill %d %d %d %d %d %d grass_block".formatted(x - 12, y - 1, z - 10, x + 6, y - 1, z + 6));
        for (int[] flower : new int[][]{{-2, 2}, {1, 3}, {3, 1}, {-4, 4}, {2, -2}, {-1, 5}, {4, 4}}) {
            server.runCommand("setblock %d %d %d %s".formatted(x + flower[0], y, z + flower[1],
                    flower[0] % 2 == 0 ? "poppy" : "dandelion"));
        }
        kit();
        context.runOnClient(client -> client.player.getInventory().setSelectedSlot(1));
        fly(false);
        tp(x + 0.5, y, z + 0.5, -45, 0);
        settle(30);
        enable(FreecamModule.INSTANCE, true);
        context.waitTicks(5);
        context.runOnClient(client -> {
            CameraEntity camera = CameraEntity.getCamera();
            if (camera != null) {
                camera.setPos(camera.getX() - 3.2, camera.getY() + 1.2, camera.getZ() - 1.6);
                camera.setYRot(-58f);
                camera.setXRot(17f);
            }
        });
        context.waitTicks(20);
        worldShot("freecam");
        enable(FreecamModule.INSTANCE, false);
        context.waitTicks(5);
    }

    private void entities() {
        int x = village.getX() + 60;
        int z = village.getZ() + 60;
        int y = 136;
        view(x, y + 8, z, 0, 30);
        server.runCommand("fill %d %d %d %d %d %d grass_block".formatted(x - 10, y - 1, z - 6, x + 10, y - 1, z + 14));
        server.runCommand("fill %d %d %d %d %d %d air".formatted(x - 10, y, z - 6, x + 10, y + 12, z + 14));
        String[] mobs = {"zombie", "skeleton", "creeper", "cow", "sheep", "villager", "pig", "enderman"};
        int[][] at = {{-6, 5}, {-3, 7}, {0, 5}, {3, 6}, {6, 5}, {-4, 11}, {2, 11}, {6, 10}};
        for (int i = 0; i < mobs.length; i++) {
            server.runCommand("summon %s %d %d %d {NoAI:1b,PersistenceRequired:1b,Rotation:[180f,0f]%s}".formatted(
                    mobs[i], x + at[i][0], y, z + at[i][1],
                    i < 2 ? ",equipment:{head:{id:'minecraft:leather_helmet'}}" : ""));
        }
        server.runCommand("damage @e[type=zombie,limit=1] 9");
        server.runCommand("damage @e[type=cow,limit=1] 6");
        server.runCommand("damage @e[type=creeper,limit=1] 14");
        emptyHand();
        view(x + 0.5, y + 1.6, z + 1.0, 0, 13);
        enable(me.m0dii.modules.healthbars.EntityHealthBarsModule.INSTANCE, true);
        run("glow hostile red");
        run("glow passive green");
        context.waitTicks(40);
        worldShot("entity-glow-health");
        run("glow clear");
        enable(me.m0dii.modules.healthbars.EntityHealthBarsModule.INSTANCE, false);
        enable(me.m0dii.modules.entityradar.EntityRadarModule.INSTANCE, true);
        context.setScreen(() -> me.m0dii.modules.macros.gui.MacroWorkbenchScreen.create(null, me.m0dii.modules.macros.gui.MacroWorkbenchScreen.Tab.ENTITY_RADAR));
        context.waitTicks(10);
        cleanShot("entity-radar");
        context.setScreen(() -> null);
        enable(me.m0dii.modules.entityradar.EntityRadarModule.INSTANCE, false);
        server.runCommand("kill @e[type=!player]");
        server.runCommand("summon zombie %d %d %d {PersistenceRequired:1b,equipment:{head:{id:'minecraft:iron_helmet'}}}".formatted(x - 6, y, z + 12));
        server.runCommand("summon villager %d %d %d {PersistenceRequired:1b}".formatted(x + 5, y, z + 4));
        server.runCommand("summon cow %d %d %d".formatted(x - 3, y, z + 4));
        view(x + 0.5, y + 2.8, z + 0.5, 0, 27);
        enable(me.m0dii.modules.mobai.MobAiVisualizerModule.INSTANCE, true);
        context.waitTicks(50);
        worldShot("mob-ai");
        enable(me.m0dii.modules.mobai.MobAiVisualizerModule.INSTANCE, false);
        server.runCommand("kill @e[type=!player]");
    }

    private void debugDraw() {
        int x = village.getX() - 40;
        int z = village.getZ() - 90;
        int y = ground(x, z) + 30;
        server.runCommand("time set 14000");
        view(x, y + 3, z - 17, 0, 4);
        run("draw sphere %d %d %d 6 cyan 600".formatted(x - 12, y + 2, z));
        run("draw box %d %d %d %d %d %d yellow 600".formatted(x - 3, y - 3, z - 3, x + 3, y + 5, z + 3));
        run("draw pyramid %d %d %d 6 9 magenta 600".formatted(x + 13, y - 3, z));
        run("draw circle %d %d %d 22 green 600 96".formatted(x, y - 3, z));
        run("draw line %d %d %d %d %d %d red 600".formatted(x - 12, y + 2, z, x + 13, y + 6, z));
        context.waitTicks(10);
        worldShot("debug-draw");
        context.setScreen(() -> me.m0dii.modules.debugdraw.DebugDrawScreen.create(null));
        context.waitTicks(4);
        cleanShot("debug-draw-ui");
        context.setScreen(() -> null);
        run("draw clear");
        server.runCommand("time set 5000");
    }

    // ---------------------------------------------------------------- platform scenes

    private void buildStage() {
        int x = stage.getX();
        int y = stage.getY();
        int z = stage.getZ();
        view(x, y + 8, z, 0, 30);
        server.runCommand("fill %d %d %d %d %d %d smooth_stone".formatted(x - 14, y, z - 14, x + 14, y, z + 14));
        server.runCommand("fill %d %d %d %d %d %d air".formatted(x - 14, y + 1, z - 14, x + 14, y + 8, z + 14));
        settle(20);
    }

    private void redstone() {
        int x = stage.getX();
        int r = stage.getY() + 1;
        int z = stage.getZ();
        for (int row : new int[]{0, 2, 4}) {
            server.runCommand("setblock %d %d %d lever[face=floor,powered=true]".formatted(x - 5, r, z + row));
            server.runCommand("fill %d %d %d %d %d %d redstone_wire".formatted(x - 4, r, z + row, x - 3, r, z + row));
            server.runCommand("setblock %d %d %d repeater[facing=west,delay=%d]".formatted(x - 2, r, z + row, 1 + row / 2));
            server.runCommand("setblock %d %d %d redstone_wire".formatted(x - 1, r, z + row));
            server.runCommand("setblock %d %d %d comparator[facing=west,mode=%s]".formatted(x, r, z + row, row == 2 ? "compare" : "subtract"));
            server.runCommand("fill %d %d %d %d %d %d redstone_wire".formatted(x + 1, r, z + row, x + 4, r, z + row));
            server.runCommand("setblock %d %d %d redstone_lamp".formatted(x + 5, r, z + row));
        }
        server.runCommand("setblock %d %d %d redstone_torch".formatted(x - 2, r, z - 2));
        server.runCommand("setblock %d %d %d observer[facing=up]".formatted(x + 2, r, z - 2));
        server.runCommand("setblock %d %d %d daylight_detector".formatted(x, r, z - 2));
        // Re-place the levers so the lines update.
        for (int row : new int[]{0, 2, 4}) {
            server.runCommand("setblock %d %d %d lever[face=floor,powered=false]".formatted(x - 5, r, z + row));
            context.waitTicks(10);
            server.runCommand("setblock %d %d %d lever[face=floor,powered=true]".formatted(x - 5, r, z + row));
        }
        emptyHand();
        view(x + 0.5, r + 2.4, z + 6.6, 180, 38);
        enable(me.m0dii.modules.overlays.RedstonePowerOverlayModule.INSTANCE, true);
        context.waitTicks(40);
        worldShot("redstone-overlay");
        enable(me.m0dii.modules.overlays.RedstonePowerOverlayModule.INSTANCE, false);

        context.runOnClient(client -> RedstoneTimelineModule.INSTANCE.start(8));
        for (int i = 0; i < 18; i++) {
            context.waitTicks(new int[]{7, 4, 11, 5}[i % 4]);
            server.runCommand("setblock %d %d %d lever[face=floor,powered=%s]".formatted(x - 5, r, z + new int[]{0, 2, 4}[(i * 2 / 3) % 3], i % 2 == 1));
        }
        context.waitTicks(15);
        context.setScreen(() -> new RedstoneTimelineScreen(null));
        context.waitTicks(2);
        double[] at = context.computeOnClient(client -> {
            double scale = client.getWindow().getGuiScale();
            return new double[]{(client.gui.screen().width * 0.55) * scale, 66 * scale, scale};
        });
        context.getInput().setCursorPos(at[0], at[1]);
        context.waitTick();
        context.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
        context.waitTicks(2);
        context.getInput().setCursorPos(at[0] + 90 * at[2], at[1] + 13 * at[2]);
        context.waitTicks(2);
        cleanShot("redstone-timeline");
        context.setScreen(() -> null);
        enable(RedstoneTimelineModule.INSTANCE, false);
    }

    private void lightOverlay() {
        int x = stage.getX();
        int y = stage.getY();
        int z = stage.getZ();
        buildStage();
        for (int[] torch : new int[][]{{-11, 0}}) {
            server.runCommand("setblock %d %d %d torch".formatted(x + torch[0], y + 1, z + torch[1]));
        }
        server.runCommand("time set midnight");
        emptyHand();
        view(x - 4.5, y + 2.8, z - 5, 0, 36);
        enable(me.m0dii.modules.fullbright.FullbrightModule.INSTANCE, true);
        context.runOnClient(client -> me.m0dii.modules.overlays.LightLevelOverlayModule.INSTANCE.onSettingSelected(7));
        enable(me.m0dii.modules.overlays.LightLevelOverlayModule.INSTANCE, true);
        context.waitTicks(60);
        worldShot("light-overlay");
        enable(me.m0dii.modules.fullbright.FullbrightModule.INSTANCE, false);
        enable(me.m0dii.modules.overlays.LightLevelOverlayModule.INSTANCE, false);
        // Held light: a dark room lit only by the torch in hand.
        int ry = y - 20;
        server.runCommand("fill %d %d %d %d %d %d stone_bricks hollow".formatted(x - 5, ry, z - 5, x + 5, ry + 6, z + 5));
        server.runCommand("fill %d %d %d %d %d %d bookshelf".formatted(x - 4, ry + 1, z - 4, x + 4, ry + 2, z - 4));
        server.runCommand("fill %d %d %d %d %d %d barrel".formatted(x - 4, ry + 1, z - 3, x - 4, ry + 2, z));
        server.runCommand("setblock %d %d %d crafting_table".formatted(x + 4, ry + 1, z - 2));
        server.runCommand("setblock %d %d %d chest[facing=west]".formatted(x + 4, ry + 1, z - 1));
        server.runCommand("item replace entity @a hotbar.0 with torch 64");
        context.runOnClient(client -> client.player.getInventory().setSelectedSlot(0));
        fly(false);
        tp(x + 0.5, ry + 1, z + 3.5, 180, 14);
        enable(me.m0dii.modules.heldlight.HeldLightModule.INSTANCE, true);
        context.waitTicks(10);
        tp(x + 1.5, ry + 1, z + 1.5, 180, 14);
        context.waitTicks(10);
        tp(x + 0.5, ry + 1, z + 0.5, 180, 14);
        settle(80);
        cleanShot("held-light");
        enable(me.m0dii.modules.heldlight.HeldLightModule.INSTANCE, false);
        server.runCommand("time set 5000");
    }

    private void debugViews() {
        int x = stage.getX();
        int r = stage.getY() + 1;
        int z = stage.getZ();
        buildStage();
        String[] blocks = {"oak_fence", "cobblestone_wall", "oak_stairs", "smooth_stone_slab", "chest", "furnace", "hopper",
                "brewing_stand", "cauldron", "lantern", "anvil"};
        for (int i = 0; i < blocks.length; i++) {
            server.runCommand("setblock %d %d %d %s".formatted(x - 6 + i, r, z + (i % 2) * 2, blocks[i]));
        }
        server.runCommand("fill %d %d %d %d %d %d stone_bricks".formatted(x - 7, r, z + 5, x + 7, r, z + 10));
        server.runCommand("fill %d %d %d %d %d %d air".formatted(x - 6, r, z + 6, x + 6, r, z + 9));
        server.runCommand("setblock %d %d %d water".formatted(x - 5, r, z + 7));
        server.runCommand("setblock %d %d %d lava".formatted(x + 5, r, z + 7));
        emptyHand();
        view(x + 0.5, r + 3.2, z - 2.2, 0, 38);
        context.waitTicks(60);
        for (String debugView : new String[]{"collision", "fluids", "blockentities"}) {
            run("debugview " + debugView + " on");
        }
        enable(me.m0dii.modules.debugviews.DebugViewsModule.INSTANCE, true);
        context.waitTicks(30);
        cleanShot("debug-views");
        for (String debugView : new String[]{"collision", "fluids", "blockentities"}) {
            run("debugview " + debugView + " off");
        }
        enable(me.m0dii.modules.debugviews.DebugViewsModule.INSTANCE, false);
    }

    private void chestFinder() {
        int r = stage.getY() + 1;
        int x = stage.getX();
        int z = stage.getZ();
        buildStage();
        server.runCommand("gamemode creative @a");
        server.runCommand("item replace entity @a weapon.mainhand with air");
        String[][] contents = {
                {"diamond 23", "iron_ingot 64", "gold_ingot 31", "emerald 12", "netherite_ingot 3", "lapis_lazuli 40"},
                {"oak_log 64", "spruce_log 48", "birch_log 22", "oak_planks 64", "stick 30", "bamboo 18"},
                {"bread 16", "cooked_beef 40", "golden_apple 6", "carrot 55", "potato 27", "pumpkin_pie 9"},
                {"redstone 64", "repeater 24", "comparator 12", "observer 8", "piston 20", "hopper 6", "diamond 5"}};
        for (int i = 0; i < contents.length; i++) {
            BlockPos chest = new BlockPos(x - 6 + i * 4, r, z + 3);
            server.runCommand("setblock %d %d %d chest[facing=north]".formatted(chest.getX(), r, chest.getZ()));
            for (int slot = 0; slot < contents[i].length; slot++) {
                server.runCommand("item replace block %d %d %d container.%d with %s".formatted(
                        chest.getX(), r, chest.getZ(), slot * 2 + i, contents[i][slot]));
            }
        }
        enable(me.m0dii.modules.chestfinder.ChestFinderModule.INSTANCE, true);
        for (int i = 0; i < contents.length; i++) {
            BlockPos chest = new BlockPos(x - 6 + i * 4, r, z + 3);
            fly(false);
            tp(chest.getX() + 0.5, r, chest.getZ() - 1.5, 0, 35);
            context.waitTicks(5);
            context.runOnClient(client -> client.gameMode.useItemOn(client.player, InteractionHand.MAIN_HAND,
                    new BlockHitResult(Vec3.atCenterOf(chest), net.minecraft.core.Direction.NORTH, chest, false)));
            context.waitTicks(15);
            context.runOnClient(client -> client.player.closeContainer());
            context.waitTicks(5);
        }
        view(x + 0.5, r + 4, z - 7, 0, 24);
        context.setScreen(() -> new ChestFinderScreen(null, ""));
        context.waitTicks(5);
        cleanShot("chest-finder-gui");
        click(1385, 176);
        click(46, 250);
        context.getInput().setCursorPos(1800, 1100);
        context.waitTicks(3);
        cleanShot("chest-finder-detail");
        context.setScreen(() -> null);
        server.runCommand("fill %d %d %d %d %d %d stone_bricks".formatted(x - 9, r, z + 1, x + 9, r + 2, z + 1));
        view(x + 0.5, r + 2.6, z - 4, 0, 18);
        run("finditem diamond");
        context.waitTicks(10);
        shot("chest-finder-world");
        run("finditem clear");
    }

    private void dataTools() {
        int r = stage.getY() + 1;
        int x = stage.getX();
        int z = stage.getZ();
        buildStage();
        server.runCommand(("summon villager %d %d %d {NoAI:1b,PersistenceRequired:1b,Rotation:[180f,0f],"
                + "CustomName:'Librarian Bob',VillagerData:{profession:'minecraft:librarian',level:3,type:'minecraft:plains'}}").formatted(x, r, z));
        fly(false);
        tp(x + 0.5, r, z - 2.5, 0, 5);
        context.waitTicks(20);
        run("getdata quick");
        context.waitTicks(20);
        click(242, 303);
        cleanShot("quick-edit");
        context.setScreen(() -> null);
        run("getdata @e[type=villager,limit=1,sort=nearest]");
        context.waitTicks(20);
        cleanShot("data-browser");
        context.setScreen(() -> null);
        server.runCommand("setblock %d %d %d chest[facing=north]{Items:[{Slot:0b,id:'minecraft:diamond',count:12},{Slot:4b,id:'minecraft:written_book',count:1}]}".formatted(x + 2, r, z));
        context.waitTicks(10);
        run("getdata block %d %d %d".formatted(x + 2, r, z));
        context.waitTicks(20);
        button("Raw Mode");
        cleanShot("snbt-editor");
        context.setScreen(() -> null);
        context.runOnClient(client -> client.player.getInventory().setSelectedSlot(0));
        context.waitTicks(10);
        server.runCommand("item replace entity @a weapon.mainhand with diamond_sword[custom_name='Dawnbreaker',"
                + "lore=['Forged for testing'],enchantments={sharpness:5,looting:3,unbreaking:3},damage=120]");
        context.waitTicks(10);
        run("itemdata mainhand");
        context.waitTicks(30);
        cleanShot("item-data-editor");
        context.setScreen(() -> null);
        // Shulker preview in the survival inventory.
        server.runCommand("clear @a");
        server.runCommand("gamemode survival @a");
        server.runCommand("item replace entity @a hotbar.0 with purple_shulker_box[container=["
                + "{slot:0,item:{id:'minecraft:diamond',count:32}},{slot:1,item:{id:'minecraft:emerald',count:17}},"
                + "{slot:2,item:{id:'minecraft:netherite_ingot',count:4}},{slot:9,item:{id:'minecraft:ender_pearl',count:16}},"
                + "{slot:10,item:{id:'minecraft:golden_apple',count:8}},{slot:13,item:{id:'minecraft:elytra',count:1}},"
                + "{slot:20,item:{id:'minecraft:redstone',count:64}},{slot:22,item:{id:'minecraft:totem_of_undying',count:1}}]]");
        context.waitTicks(10);
        enable(me.m0dii.modules.nbttooltip.ShulkerTooltipModule.INSTANCE, true);
        server.runCommand("effect clear @a");
        server.runCommand("kill @e[type=!player]");
        context.waitTicks(80);
        context.setScreen(() -> new InventoryScreen(Minecraft.getInstance().player));
        context.waitTicks(5);
        double[] slot = context.computeOnClient(client -> {
            double scale = client.getWindow().getGuiScale();
            int left = (client.gui.screen().width - 176) / 2;
            int top = (client.gui.screen().height - 166) / 2;
            return new double[]{(left + 16) * scale, (top + 150) * scale};
        });
        context.getInput().setCursorPos(slot[0], slot[1]);
        context.waitTicks(5);
        cleanShot("shulker-preview");
        context.setScreen(() -> null);
        server.runCommand("gamemode creative @a");
        server.runCommand("kill @e[type=!player]");
    }

    private void commandBlock() {
        buildStage();
        BlockPos pos = stage.above();
        server.runCommand(("setblock %d %d %d command_block{Command:\"execute as @a[scores={deaths=1..}] at @s run "
                + "summon firework_rocket ~ ~1 ~ {LifeTime:20,FireworksItem:{id:'minecraft:firework_rocket',count:1}}\"}")
                .formatted(pos.getX(), pos.getY(), pos.getZ()));
        server.runCommand("clear @a");
        view(pos.getX() + 0.5, pos.getY() + 0.4, pos.getZ() - 2.4, 0, 26);
        context.setScreen(() -> {
            var entity = (net.minecraft.world.level.block.entity.CommandBlockEntity)
                    Minecraft.getInstance().level.getBlockEntity(pos);
            entity.getCommandBlock().setCommand("execute as @a[scores={deaths=1..}] at @s run summon firework_rocket ~ ~1 ~ "
                    + "{LifeTime:20,FireworksItem:{id:'minecraft:firework_rocket',count:1}}");
            return new bettercommandblockui.main.ui.screen.BetterCommandBlockScreen(entity, entity.getCommandBlock());
        });
        context.waitTicks(5);
        context.runOnClient(client -> ((bettercommandblockui.main.ui.screen.BetterCommandBlockScreen) client.gui.screen())
                .updateCommandBlock());
        context.waitTicks(10);
        cleanShot("command-block");
        context.setScreen(() -> null);
        context.runOnClient(client -> ((net.minecraft.world.level.block.entity.CommandBlockEntity) client.level.getBlockEntity(pos))
                .getCommandBlock().setCommand("give @p cookie 3"));
        enable(me.m0dii.modules.overlays.CommandBlockOverlayModule.INSTANCE, true);
        context.waitTicks(20);
        cleanShot("command-block-overlay");
        enable(me.m0dii.modules.overlays.CommandBlockOverlayModule.INSTANCE, false);
    }

    private void chat() {
        int x = village.getX();
        int z = village.getZ();
        view(x - 24, ground(x, z) + 14, z + 24, -135, 20);
        enable(me.m0dii.modules.chat.SecondaryChatModule.INSTANCE, true);
        enable(me.m0dii.modules.chathighlight.ChatHighlightModule.INSTANCE, true);
        run("highlight add gold diamond");
        run("highlight add aqua {me}");
        run("highlight addregex red (?i)creeper");
        enable(me.m0dii.modules.chat.SecondaryChatModule.INSTANCE, false);
        context.waitTicks(5);
        clean();
        chatLines();
        context.setScreen(() -> new ChatScreen("", false));
        context.waitTicks(10);
        shot("chat-highlights");
        context.setScreen(() -> null);
        enable(me.m0dii.modules.chat.SecondaryChatModule.INSTANCE, true);
        run("secondarychat tab add main trade Trade");
        run("secondarychat tab add main team Team");
        run("secondarychat tab addregex main trade (?i)selling|buying");
        run("secondarychat tab addregex main team (?i)\\[team\\]");
        context.waitTicks(10);
        run("secondarychat clear");
        context.waitTicks(5);
        clean();
        chatLines();
        context.setScreen(() -> new ChatScreen("", false));
        context.waitTicks(10);
        shot("secondary-chat");
        context.setScreen(() -> new me.m0dii.modules.chat.SecondaryChatConfigScreen(null));
        context.waitTicks(4);
        cleanShot("secondary-chat-settings");
        context.setScreen(() -> null);
        enable(me.m0dii.modules.chat.SecondaryChatModule.INSTANCE, false);
        enable(me.m0dii.modules.chathighlight.ChatHighlightModule.INSTANCE, false);
        for (String command : new String[]{"time set day", "gamemode creative", "give @s diamond 64", "tp @s ~ ~10 ~",
                "effect give @s speed 60 2", "summon cow ~ ~ ~", "weather clear", "fill ~-2 ~-1 ~-2 ~2 ~-1 ~2 stone",
                "gamerule advance_time false", "locate structure village_plains"}) {
            run(command);
        }
        view(x - 24, ground(x, z) + 14, z + 24, -135, 20);
        context.setScreen(() -> me.m0dii.modules.macros.gui.MacroWorkbenchScreen.create(null, me.m0dii.modules.macros.gui.MacroWorkbenchScreen.Tab.COMMAND_HISTORY));
        context.waitTicks(4);
        cleanShot("command-history");
        server.runCommand("kill @e[type=cow,distance=..200]");
    }

    private void chatLines() {
        String player = context.computeOnClient(client -> client.player.getGameProfile().name());
        for (String line : new String[]{"<Alex> morning! anyone up for the end fight?", "<Steve> selling 12 diamond for emeralds",
                "[Team] <Ari> found diamond at -214 12 880", "<Noor> " + player + " your iron farm is amazing",
                "<Kai> careful, creeper behind the barn", "<Efe> buying elytra, paying well",
                "[Team] <Zuri> base lights are done", "<Alex> " + player + " bring rockets please"}) {
            server.runCommand("tellraw @a {text:\"" + line + "\"}");
            context.waitTicks(3);
        }
    }

    private void workbench() {
        view(village.getX() + 24, ground(village.getX(), village.getZ()) + 14, village.getZ() + 24, 135, 20);
        context.runOnClient(client -> {
            MacroDataHandler.setAllMacros(null);
            add("home", "Go Home", "/home", InputConstants.KEY_H);
            add("day", "Set Day", "/time set day", InputConstants.KEY_G);
            add("fly", "Toggle Spectator", "/gamemode spectator", InputConstants.KEY_V);
            add("farm", "Iron Farm", "/warp iron", InputConstants.KEY_I);
            add("heal", "Heal Up", "/effect give @s instant_health", InputConstants.KEY_O);
            add("kit", "Builder Kit", "/give @s scaffolding 64", InputConstants.KEY_B);
            add("gg", "Say GG", "gg {player.name}!", InputConstants.KEY_P);
            var config = me.m0dii.modules.automation.DataHandler.getConfigCopy();
            config.rules.clear();
            for (var template : AutomationTemplates.ALL) {
                config.rules.add(AutomationTemplates.create(template,
                        new AutomationTemplates.Context(client.player.getGameProfile().name()), config.rules));
            }
            me.m0dii.modules.automation.DataHandler.setConfig(config);
            me.m0dii.modules.automation.AutomationModule.INSTANCE.engine().reload();
        });
        for (MacroWorkbenchScreen.Tab tab : new MacroWorkbenchScreen.Tab[]{MacroWorkbenchScreen.Tab.KEYBOARD,
                MacroWorkbenchScreen.Tab.MACROS, MacroWorkbenchScreen.Tab.AUTOMATION, MacroWorkbenchScreen.Tab.PLACEHOLDERS}) {
            context.setScreen(() -> new MacroWorkbenchScreen(null, tab));
            context.waitTicks(4);
            if (tab == MacroWorkbenchScreen.Tab.AUTOMATION) {
                click(727, 460);
            }
            cleanShot("workbench-" + tab.name().toLowerCase());
        }
    }

    private static void add(String id, String name, String command, int key) {
        MacroDataHandler.addMacro(id, name, List.of(command), key, null, 0, true);
    }

    private void scripts() throws Exception {
        ScriptStorage.writeScript("builder-kit.groovy", """
                import net.minecraft.world.item.ItemStack
                import net.minecraft.world.item.Items

                // Hands out a starter kit and reports where you are.
                def kit = [
                    new ItemStack(Items.DIAMOND_SWORD),
                    new ItemStack(Items.BREAD, 16),
                    new ItemStack(Items.TORCH, 64)
                ]

                kit.each { stack ->
                    m0.print("Adding ${stack.getHoverName().getString()}")
                    player.addItem(stack)
                }

                m0.message(m0.placeholders("Ready at {pos.xyz}"))
                m0.actionbar("Good luck, " + m0.placeholders("{player.name}"))

                // Count what is in the inventory now.
                def totals = [:].withDefault { 0 }
                player.getInventory().getNonEquipmentItems()
                      .findAll { !it.isEmpty() }
                      .each { totals[it.getHoverName().getString()] += it.getCount() }

                totals.each { name, count ->
                    m0.print("${count} x ${name}")
                }

                "Gave you a starter kit!"
                """);
        ScriptStorage.writeScript("particle-ring.kts", "// Particle ring\n");
        ScriptStorage.writeScript("report-position.js", "m0.message(\"hi\");\n");
        view(village.getX(), ground(village.getX(), village.getZ()) + 20, village.getZ() - 30, 0, 25);
        context.setScreen(() -> MacroWorkbenchScreen.scriptEditorScreen(null, "builder-kit.groovy"));
        context.waitTicks(10);
        context.getInput().pressKey(InputConstants.KEY_F5);
        context.waitTicks(40);
        cleanShot("script-editor");
        context.setScreen(() -> new MacroWorkbenchScreen(null, MacroWorkbenchScreen.Tab.SCRIPTS));
        context.waitTicks(4);
        click(567, 218);
        cleanShot("workbench-scripts");
    }

    private void packets() {
        int x = village.getX();
        int z = village.getZ();
        view(x, ground(x, z) + 10, z, 0, 20);
        enable(me.m0dii.modules.packets.PacketInspectorModule.INSTANCE, true);
        for (int i = 0; i < 12; i++) {
            server.runCommand("summon cow %d %d %d".formatted(x + i % 4, ground(x, z) + 1, z + 6 + i % 3));
        }
        for (int i = 0; i < 20; i++) {
            tp(x + (i % 2), ground(x, z) + 10, z, i * 9, 20);
            context.waitTicks(10);
        }
        context.setScreen(() -> new MacroWorkbenchScreen(null, MacroWorkbenchScreen.Tab.PACKETS));
        context.waitTicks(40);
        button("Noisy: hidden");
        context.waitTicks(20);
        button("Pause");
        click(455, 373);
        cleanShot("packet-inspector");
        context.setScreen(() -> null);
        enable(me.m0dii.modules.packets.PacketInspectorModule.INSTANCE, false);
        server.runCommand("kill @e[type=cow]");
    }

    private void xray() {
        int x = village.getX() + 8;
        int z = village.getZ() - 8;
        int y = 20;
        view(x, y + 90, z, 0, 40);
        server.runCommand("fill %d %d %d %d %d %d stone".formatted(x - 14, y - 6, z - 4, x + 14, y + 10, z + 28));
        server.runCommand("fill %d %d %d %d %d %d air".formatted(x - 3, y, z, x + 3, y + 4, z + 20));
        String[] ores = {"diamond", "iron", "gold", "redstone", "lapis", "emerald"};
        var random = new java.util.Random(7);
        for (int vein = 0; vein < 26; vein++) {
            int side = vein % 2 == 0 ? -1 : 1;
            int vx = x + side * (5 + random.nextInt(6));
            int vy = y - 2 + random.nextInt(7);
            int vz = z + 5 + random.nextInt(20);
            server.runCommand("fill %d %d %d %d %d %d %s_ore".formatted(vx, vy, vz, vx + random.nextInt(2),
                    vy + random.nextInt(2), vz + random.nextInt(2), ores[vein % ores.length]));
        }
        emptyHand();
        context.runOnClient(client -> {
            int[] colors = {0x55FFFF, 0xE0A080, 0xFFD700, 0xFF3030, 0x3060FF, 0x30FF60};
            for (int i = 0; i < ores.length; i++) {
                for (String prefix : new String[]{"minecraft:", "minecraft:deepslate_"}) {
                    me.m0dii.modules.xray.XrayManager.getOrCreate(prefix + ores[i] + "_ore").color = colors[i];
                }
            }
            me.m0dii.modules.xray.XrayManager.setDisplayRange(32);
        });
        enable(me.m0dii.modules.fullbright.FullbrightModule.INSTANCE, true);
        view(x + 0.5, y + 1, z + 1.5, 0, 6);
        enable(me.m0dii.modules.xray.XrayModule.INSTANCE, true);
        context.waitTicks(60);
        settle(60);
        worldShot("xray");
        context.setScreen(() -> me.m0dii.modules.macros.gui.MacroWorkbenchScreen.create(null, me.m0dii.modules.macros.gui.MacroWorkbenchScreen.Tab.XRAY));
        context.waitTicks(4);
        cleanShot("xray-settings");
        context.setScreen(() -> null);
        enable(me.m0dii.modules.xray.XrayModule.INSTANCE, false);
        run("scanblocks 24 diamond_ore");
        context.waitTicks(40);
        shot("block-scanner");
        run("scanblocks clear");
        enable(me.m0dii.modules.fullbright.FullbrightModule.INSTANCE, false);
    }

    private void tools() {
        int x = stage.getX();
        int r = stage.getY() + 1;
        int z = stage.getZ();
        buildStage();
        server.runCommand("clear @a");
        server.runCommand("fill %d %d %d %d %d %d oak_planks".formatted(x - 4, r, z + 3, x + 4, r + 3, z + 3));
        server.runCommand("setblock %d %d %d chest[facing=north]{Items:[{Slot:0b,id:'minecraft:diamond',count:12}]}".formatted(x, r, z + 1));
        emptyHand();
        fly(false);
        tp(x + 0.5, r, z - 1.5, 0, 28);
        context.waitTicks(20);
        enable(me.m0dii.modules.nbthud.NBTInfoHudModule.INSTANCE, true);
        context.waitTicks(30);
        cleanShot("block-inspector");
        enable(me.m0dii.modules.nbthud.NBTInfoHudModule.INSTANCE, false);
        enable(me.m0dii.modules.ruler.RulerModule.INSTANCE, true);
        view(x - 3.5, r + 0.2, z + 1.5, 0, -85);
        run("ruler a");
        view(x + 4.5, r + 3.2, z + 2.5, 0, -85);
        run("ruler b");
        view(x + 6.5, r + 4.5, z - 3, 48, 30);
        context.waitTicks(20);
        cleanShot("ruler");
        run("ruler clear");
        enable(me.m0dii.modules.ruler.RulerModule.INSTANCE, false);
        view(x + 0.5, r + 5, z - 7, 0, 27);
        for (int[] at : new int[][]{{-5, 0, 1}, {-3, 2, 0}, {-1, 1, -1}, {2, 3, 1}, {4, 1, -1}, {6, 2, 1}}) {
            run("watson test %d %d %d overworld".formatted(x + at[0], r + at[1], z + at[2]));
        }
        context.waitTicks(30);
        cleanShot("watson");
        run("watson clear");
        enable(me.m0dii.modules.watson.WatsonCoreProtectModule.INSTANCE, false);
    }

    private static void invoke(Object screen, String method, Object... args) {
        try {
            for (var m : MacroWorkbenchScreen.class.getDeclaredMethods()) {
                if (m.getName().equals(method) && m.getParameterCount() == args.length) {
                    m.setAccessible(true);
                    m.invoke(screen, args);
                    return;
                }
            }
            throw new AssertionError("No method " + method);
        } catch (ReflectiveOperationException e) {
            throw new AssertionError("Cannot invoke " + method, e);
        }
    }

    // ---------------------------------------------------------------- remaining features

    private void survivalAt(double x, double y, double z, float yaw, float pitch) {
        server.runCommand("effect clear @a");
        server.runCommand("gamemode survival @a");
        fly(false);
        tp(x, y, z, yaw, pitch);
        settle(30);
    }

    private void creative() {
        server.runCommand("gamemode creative @a");
        context.waitTicks(5);
    }

    private double[] villageSpot(int dx, int dz) {
        int x = village.getX() + dx;
        int z = village.getZ() + dz;
        return new double[]{x + 0.5, ground(x, z), z + 0.5};
    }

    private void pickupNotifier() {
        server.runCommand("clear @a");
        double[] at = villageSpot(2, -14);
        survivalAt(at[0], at[1], at[2], 0, 12);
        context.waitTicks(100);
        enable(me.m0dii.modules.pickup.ItemPickupNotifierModule.INSTANCE, true);
        for (String item : new String[]{"diamond\",count:7", "emerald\",count:23", "iron_ingot\",count:48",
                "golden_apple\",count:3", "ender_pearl\",count:12", "oak_log\",count:64"}) {
            server.runCommand("execute at @p run summon item ~ ~0.3 ~ {PickupDelay:0s,Item:{id:\"minecraft:" + item + "}}");
            context.waitTicks(4);
        }
        context.waitTicks(10);
        cleanShot("pickup-notifier");
        enable(me.m0dii.modules.pickup.ItemPickupNotifierModule.INSTANCE, false);
        creative();
    }

    private void macroHuds() {
        double[] at = villageSpot(-12, -6);
        view(at[0], at[1] + 8, at[2], -60, 18);
        context.runOnClient(client -> {
            MacroDataHandler.setAllMacros(null);
            add("home", "Go Home", "/home", InputConstants.KEY_H);
            add("day", "Set Day", "/time set day", InputConstants.KEY_G);
            add("farm", "Iron Farm", "/warp iron", InputConstants.KEY_I);
            add("kit", "Builder Kit", "/give @s scaffolding 64", InputConstants.KEY_B);
            MacroDataHandler.addMacro("harvest", "Harvest Round", List.of("/time query daytime", "/seed"), InputConstants.KEY_V, null, 400, true);
            MacroDataHandler.addMacro("restock", "Restock Shop", List.of("/seed"), InputConstants.KEY_O, null, 900, true);
        });
        enable(me.m0dii.modules.macros.gui.MacroKeybindHudModule.INSTANCE, true);
        context.runOnClient(client -> {
            me.m0dii.modules.macros.CommandMacros.runMacroById("harvest");
            me.m0dii.modules.macros.CommandMacros.runMacroById("restock");
        });
        context.waitTicks(40);
        cleanShot("macro-huds");
        enable(me.m0dii.modules.macros.gui.MacroKeybindHudModule.INSTANCE, false);
    }

    private double[] hotbarSlot(int column) {
        return context.computeOnClient(client -> {
            double scale = client.getWindow().getGuiScale();
            int left = (client.gui.screen().width - 176) / 2;
            int top = (client.gui.screen().height - 166) / 2;
            return new double[]{(left + 16 + column * 18) * scale, (top + 150) * scale};
        });
    }

    private void hungerTweaks() {
        server.runCommand("clear @a");
        server.runCommand("effect clear @a");
        server.runCommand("item replace entity @a hotbar.0 with golden_carrot 32");
        server.runCommand("item replace entity @a hotbar.1 with cooked_beef 16");
        double[] at = villageSpot(10, -10);
        survivalAt(at[0], at[1], at[2], -50, 8);
        server.runOnServer(s -> {
            var food = s.getPlayerList().getPlayers().getFirst().getFoodData();
            food.setFoodLevel(11);
            food.setSaturation(5.0f);
        });
        context.runOnClient(client -> client.player.getInventory().setSelectedSlot(0));
        enable(me.m0dii.modules.hungertweaks.HungerTweaksModule.INSTANCE, true);
        context.waitTicks(50);
        cleanShot("hunger-overlay");
        context.setScreen(() -> new InventoryScreen(Minecraft.getInstance().player));
        context.waitTicks(5);
        double[] slot = hotbarSlot(1);
        context.getInput().setCursorPos(slot[0], slot[1]);
        context.waitTicks(10);
        cleanShot("food-tooltip");
        context.setScreen(() -> null);
        creative();
    }

    private void tooltips() {
        server.runCommand("clear @a");
        server.runCommand("item replace entity @a hotbar.0 with paper[custom_name='Shop Ticket',"
                + "custom_data={shop:'spawn',price:128,tags:['vip','weekly']}]");
        double[] at = villageSpot(10, -10);
        survivalAt(at[0], at[1], at[2], -50, 8);
        enable(me.m0dii.modules.nbttooltip.NBTTooltipModule.INSTANCE, true);
        context.setScreen(() -> new InventoryScreen(Minecraft.getInstance().player));
        context.waitTicks(5);
        double[] slot = hotbarSlot(0);
        context.getInput().setCursorPos(slot[0], slot[1]);
        context.waitTicks(10);
        cleanShot("nbt-tooltip");
        context.setScreen(() -> null);
        enable(me.m0dii.modules.nbttooltip.NBTTooltipModule.INSTANCE, false);
        creative();
    }

    private void uiUtilities() {
        double[] at = villageSpot(4, -18);
        BlockPos chest = BlockPos.containing(at[0], at[1], at[2] + 2);
        server.runCommand("setblock %d %d %d chest[facing=north]".formatted(chest.getX(), chest.getY(), chest.getZ()));
        server.runCommand("item replace block %d %d %d container.13 with diamond 5".formatted(chest.getX(), chest.getY(), chest.getZ()));
        server.runCommand("clear @a");
        fly(false);
        tp(at[0], at[1], at[2], 0, 30);
        settle(20);
        enable(me.m0dii.modules.uiutilities.UiUtilitiesModule.INSTANCE, true);
        context.runOnClient(client -> client.gameMode.useItemOn(client.player, InteractionHand.MAIN_HAND,
                new BlockHitResult(Vec3.atCenterOf(chest), net.minecraft.core.Direction.NORTH, chest, false)));
        context.waitTicks(20);
        context.tryClickScreenButton("Expand ▼");
        context.waitTicks(10);
        cleanShot("ui-utilities");
        context.runOnClient(client -> client.player.closeContainer());
        context.waitTicks(5);
        enable(me.m0dii.modules.uiutilities.UiUtilitiesModule.INSTANCE, false);
    }

    /** Pairs of identical views with a module off and on; stitched side by side afterwards. */
    private void compare() {
        double[] at = villageSpot(-30, -30);
        emptyHand();
        view(at[0], at[1] + 20, at[2], -45, 17);
        worldShot("zoom-off");
        context.getInput().holdKey(InputConstants.KEY_Z);
        context.waitTicks(20);
        worldShot("zoom-on");
        context.getInput().releaseKey(InputConstants.KEY_Z);
        context.waitTicks(10);
        server.runCommand("time set midnight");
        view(at[0] + 14, at[1] + 12, at[2] + 14, -45, 24);
        worldShot("fullbright-off");
        enable(me.m0dii.modules.fullbright.FullbrightModule.INSTANCE, true);
        context.waitTicks(30);
        worldShot("fullbright-on");
        enable(me.m0dii.modules.fullbright.FullbrightModule.INSTANCE, false);
        server.runCommand("time set 5000");
    }

    private void freelook() {
        kit();
        server.runCommand("effect clear @a");
        double[] at = villageSpot(2, -14);
        context.runOnClient(client -> client.player.getInventory().setSelectedSlot(1));
        fly(false);
        tp(at[0], at[1], at[2], 0, 10);
        settle(20);
        enable(me.m0dii.modules.freelook.FreelookModule.INSTANCE, true);
        context.getInput().holdKey(InputConstants.KEY_LALT);
        context.waitTicks(5);
        for (int i = 0; i < 10; i++) {
            context.getInput().moveCursor(48, 8);
            context.waitTicks(2);
        }
        context.waitTicks(10);
        worldShot("freelook");
        context.getInput().releaseKey(InputConstants.KEY_LALT);
        context.waitTicks(5);
    }

    private void biomeBorders() {
        double[] at = villageSpot(14, 10);
        emptyHand();
        view(at[0], at[1] + 14, at[2], -70, 28);
        enable(me.m0dii.modules.overlays.BiomeBorderOverlayModule.INSTANCE, true);
        context.waitTicks(60);
        for (int i = 0; i < 4; i++) {
            tp(at[0], at[1] + 14, at[2], -180 + i * 90, 22);
            settle(20);
            worldShot("biome-borders-" + i);
        }
        enable(me.m0dii.modules.overlays.BiomeBorderOverlayModule.INSTANCE, false);
    }

    private void updateOrder() {
        int x = stage.getX();
        int r = stage.getY() + 1;
        int z = stage.getZ();
        buildStage();
        server.runCommand("fill %d %d %d %d %d %d redstone_wire".formatted(x - 4, r, z, x + 4, r, z));
        server.runCommand("fill %d %d %d %d %d %d redstone_wire".formatted(x - 2, r, z + 1, x - 2, r, z + 4));
        server.runCommand("fill %d %d %d %d %d %d redstone_wire".formatted(x + 2, r, z + 1, x + 2, r, z + 4));
        server.runCommand("setblock %d %d %d redstone_block".formatted(x - 5, r, z));
        emptyHand();
        view(x + 0.5, r + 1, z - 2.5, 0, 40);
        enable(me.m0dii.modules.overlays.RedstoneBlockUpdateViewModule.INSTANCE, true);
        context.waitTicks(40);
        worldShot("update-order");
        enable(me.m0dii.modules.overlays.RedstoneBlockUpdateViewModule.INSTANCE, false);
    }

    private void worldEdit() {
        int x = stage.getX();
        int r = stage.getY() + 1;
        int z = stage.getZ();
        buildStage();
        server.runCommand("fill %d %d %d %d %d %d oak_planks hollow".formatted(x - 3, r, z + 1, x + 3, r + 4, z + 7));
        server.runCommand("fill %d %d %d %d %d %d cobblestone".formatted(x - 3, r, z + 1, x + 3, r, z + 7));
        server.runCommand("fill %d %d %d %d %d %d air".formatted(x - 1, r + 1, z + 1, x + 1, r + 3, z + 1));
        server.runCommand("fill %d %d %d %d %d %d glass".formatted(x - 3, r + 2, z + 3, x - 3, r + 3, z + 5));
        server.runCommand("fill %d %d %d %d %d %d bookshelf".formatted(x - 2, r + 1, z + 6, x + 2, r + 2, z + 6));
        server.runCommand("clear @a");
        enable(me.m0dii.modules.worldedit.WorldEditModule.INSTANCE, true);
        view(x - 3, r, z + 1, 0, -89);
        System.out.println("[Showcase] command tree has /pos1: " + context.computeOnClient(client ->
                client.getConnection().getCommands().getRoot().getChild("/pos1") != null));
        run("/pos1");
        view(x + 3, r + 4, z + 7, 0, -89);
        run("/pos2");
        view(x + 8.5, r + 7, z - 6, 40, 28);
        clean();
        run("/materials");
        context.waitTicks(40);
        shot("worldedit");
        run("/desel");
    }

    private void histories() {
        double[] at = villageSpot(-24, 24);
        view(at[0], at[1] + 12, at[2], -135, 20);
        for (String command : new String[]{"time set day", "give @s diamond 64", "gamemode creative",
                "weather clear", "give @s diamond_pickaxe", "locate structure village_plains"}) {
            run(command);
        }
        for (String message : new String[]{"anyone selling elytra?", "iron farm is finished", "meet at the nether hub"}) {
            context.runOnClient(client -> client.player.connection.sendChat(message));
            context.waitTicks(5);
        }
        clean();
        context.setScreen(() -> new ChatScreen("", false));
        context.waitTicks(5);
        context.getInput().typeChars("giv");
        context.waitTicks(3);
        context.getInput().holdControl();
        context.getInput().pressKey(InputConstants.KEY_R);
        context.waitTicks(3);
        context.getInput().releaseControl();
        context.waitTicks(3);
        context.waitTicks(10);
        shot("history-search");
        context.setScreen(() -> null);
        context.setScreen(() -> me.m0dii.modules.macros.gui.MacroWorkbenchScreen.create(null, me.m0dii.modules.macros.gui.MacroWorkbenchScreen.Tab.MESSAGE_HISTORY));
        context.waitTicks(5);
        cleanShot("message-history");
        context.setScreen(() -> null);
        clean();
        context.setScreen(() -> new ChatScreen("", false));
        context.waitTicks(5);
        context.getInput().typeChars("/summon zombie ~ ~ ~ {");
        context.waitTicks(20);
        shot("nbt-completion");
        context.setScreen(() -> null);
        clean();
        for (String math : new String[]{"math 3000 in stacks", "math x = 27*64", "math x/9 + 5", "math 1200 ticks in s",
                "math px in nether", "math sqrt(2) * 128"}) {
            run(math);
        }
        context.setScreen(() -> new ChatScreen("", false));
        context.waitTicks(10);
        shot("math");
    }

    private void farmAndDrops() {
        int x = stage.getX();
        int r = stage.getY() + 1;
        int z = stage.getZ();
        buildStage();
        server.runCommand("clear @a");
        emptyHand();
        view(x + 0.5, r + 5, z - 8, 0, 28);
        server.runCommand("fill %d %d %d %d %d %d farmland[moisture=7]".formatted(x - 4, r - 1, z - 2, x + 4, r - 1, z + 4));
        server.runCommand("fill %d %d %d %d %d %d wheat[age=7]".formatted(x - 4, r, z - 2, x + 4, r, z + 4));
        run("farmrate start 8");
        for (int i = 0; i < 30; i++) {
            String item = new String[]{"wheat", "wheat_seeds", "wheat", "carrot"}[i % 4];
            server.runCommand("summon item %d %d %d {Item:{id:'minecraft:%s',count:%d}}".formatted(
                    x - 3 + i % 7, r + 1, z - 1 + i % 5, item, 1 + i % 5));
            context.waitTicks(10);
        }
        clean();
        run("farmrate");
        context.waitTicks(10);
        shot("farm-rate");
        run("farmrate stop");
        server.runCommand("kill @e[type=item]");
        buildStage();
        view(x + 0.5, r + 4.5, z - 6, 0, 27);
        clean();
        server.runCommand("gamerule send_command_feedback true");
        run("mobdrops add block spawner 10 %d %d %d".formatted(x, r, z + 2));
        for (int i = 0; i < 12; i++) {
            server.runCommand("summon %s %d %d %d {NoAI:1b}".formatted(i % 2 == 0 ? "cow" : "spider", x - 4 + i % 9, r, z + 1 + i % 3));
            context.waitTicks(10);
            server.runCommand("execute as @p run damage @e[type=!player,type=!item,limit=1,sort=nearest] 100 player_attack by @s");
            context.waitTicks(15);
        }
        clean();
        run("mobdrops report all");
        context.waitTicks(10);
        shot("mob-drops");
        run("mobdrops remove spawner");
        server.runCommand("gamerule send_command_feedback false");
        server.runCommand("kill @e[type=!player]");
    }

    private void tickControl() {
        int x = stage.getX();
        int r = stage.getY() + 1;
        int z = stage.getZ();
        buildStage();
        for (int i = 0; i < 7; i++) {
            server.runCommand("summon tnt %d %d %d {fuse:200}".formatted(x - 6 + i * 2, r + 2 + i % 3, z + 3));
        }
        emptyHand();
        enable(me.m0dii.modules.tickcontrol.TickControlModule.INSTANCE, true);
        view(x + 0.5, r + 3, z - 5, 0, 15);
        server.runCommand("kill @e[type=tnt]");
        for (int i = 0; i < 7; i++) {
            server.runCommand("summon tnt %d %d %d {fuse:300}".formatted(x - 6 + i * 2, r + 2 + i % 3, z + 3));
        }
        context.waitTicks(6);
        server.runCommand("tick freeze");
        context.waitTicks(20);
        cleanShot("tick-freeze");
        server.runCommand("kill @e[type=tnt]");
        server.runCommand("tick unfreeze");
        context.waitTicks(10);
    }

    private void bridging() {
        int x = stage.getX();
        int y = stage.getY() + 20;
        int z = stage.getZ();
        view(x, y + 5, z, 0, 40);
        server.runCommand("fill %d %d %d %d %d %d oak_planks".formatted(x, y, z - 8, x, y, z));
        server.runCommand("clear @a");
        server.runCommand("effect clear @a");
        server.runCommand("item replace entity @a hotbar.0 with oak_planks 64");
        context.runOnClient(client -> client.player.getInventory().setSelectedSlot(0));
        enable(me.m0dii.modules.bridging.BridgingTweaksModule.INSTANCE, true);
        fly(false);
        // Backed over the end of the bridge, sneaking, looking down past the edge.
        tp(x + 0.5, y + 1, z + 1.2, 180, 72);
        context.runOnClient(client -> client.options.keyShift.setDown(true));
        context.getInput().holdKey(InputConstants.KEY_LSHIFT);
        context.waitTicks(30);
        cleanShot("bridging");
        context.getInput().releaseKey(InputConstants.KEY_LSHIFT);
        context.runOnClient(client -> client.options.keyShift.setDown(false));
        fly(true);
    }

    private void portalLinker() {
        int x = stage.getX();
        int r = stage.getY() + 1;
        int z = stage.getZ();
        buildStage();
        server.runCommand("fill %d %d %d %d %d %d obsidian".formatted(x - 2, r - 1, z + 3, x + 1, r + 3, z + 3));
        server.runCommand("fill %d %d %d %d %d %d nether_portal[axis=x]".formatted(x - 1, r, z + 3, x, r + 2, z + 3));
        emptyHand();
        enable(me.m0dii.modules.portals.PortalLinkerModule.INSTANCE, true);
        server.runCommand("gamerule players_nether_portal_creative_delay 1");
        view(x, r + 1, z, 0, 5);
        fly(false);
        tp(x, r, z + 3.5, 0, 0);
        context.waitTicks(100);
        settle(60);
        // Step out of the arrival portal, then back in to return.
        double[] arrival = context.computeOnClient(client -> new double[]{
                client.player.getX(), client.player.getY(), client.player.getZ()});
        server.runCommand("execute as @a at @s run tp @s ~ ~ ~3");
        context.waitTicks(40);
        server.runCommand("execute in the_nether run tp @a %.2f %.2f %.2f 0 0".formatted(arrival[0], arrival[1], arrival[2]));
        context.waitTicks(100);
        settle(60);
        server.runCommand("gamerule players_nether_portal_creative_delay 6000");
        server.runCommand("execute in overworld run tp @a %d %d %.1f 0 5".formatted(x, r, z - 0.5));
        settle(60);
        fly(false);
        tp(x, r, z + 3.5, 180, 0);
        context.waitTicks(40);
        cleanShot("portal-linker");
        server.runCommand("gamerule players_nether_portal_creative_delay 0");
        tp(x, r, z - 2, 0, 0);
        enable(me.m0dii.modules.portals.PortalLinkerModule.INSTANCE, false);
    }

    /** 2.4.0 features: workbench tabs (Autopilot, Profiler, Waypoints, X-Ray, Schematics), the caves outline, the loot viewer. */
    private void newTabs() {
        int x = village.getX();
        int z = village.getZ();
        view(x + 24, ground(x, z) + 14, z + 24, 135, 20);
        emptyHand();
        // Autopilot: two short recordings so the list is not empty.
        context.runOnClient(client -> me.m0dii.modules.recorder.RecorderModule.INSTANCE.startRecording());
        context.waitTicks(70);
        context.runOnClient(client -> me.m0dii.modules.recorder.RecorderModule.INSTANCE.stopRecording());
        context.waitTicks(5);
        context.setScreen(() -> MacroWorkbenchScreen.create(null, MacroWorkbenchScreen.Tab.AUTOPILOT));
        context.waitTicks(6);
        cleanShot("workbench-autopilot");
        context.runOnClient(client -> new java.util.ArrayList<>(me.m0dii.modules.recorder.RecorderModule.INSTANCE.all())
                .forEach(r -> me.m0dii.modules.recorder.RecorderModule.INSTANCE.delete(r.name)));

        // Profiler: something to measure, then the tab with live rows.
        context.setScreen(() -> null);
        for (int i = 0; i < 24; i++) {
            server.runCommand("summon minecraft:%s %d %d %d {NoAI:0b}".formatted(i % 3 == 0 ? "zombie" : i % 3 == 1 ? "villager" : "cow",
                    x + 10 + (i % 6) * 2, ground(x, z) + 2, z + 10 + (i / 6) * 2));
        }
        context.runOnClient(client -> {
            me.m0dii.modules.profiler.ProfilerModule.INSTANCE.setSource(me.m0dii.modules.profiler.ProfilerModule.Source.SERVER);
            me.m0dii.modules.profiler.ProfilerModule.INSTANCE.setEnabled(true);
        });
        context.setScreen(() -> MacroWorkbenchScreen.create(null, MacroWorkbenchScreen.Tab.PROFILER));
        context.waitTicks(120);
        cleanShot("workbench-profiler");
        context.runOnClient(client -> me.m0dii.modules.profiler.ProfilerModule.INSTANCE.setEnabled(false));
        server.runCommand("kill @e[type=!player]");

        // Waypoints tab with a few waypoints.
        String[] names = {"Home Base", "Iron Farm", "Nether Portal", "Village", "Mine Entrance"};
        int[][] at = {{-6, 14}, {22, 34}, {-30, 40}, {4, 55}, {40, -20}};
        String[] categories = {"Home", "Farm", "Portal", "General", "Mine"};
        fly(true);
        for (int i = 0; i < names.length; i++) {
            tp(x + at[i][0], ground(x + at[i][0], z + at[i][1]), z + at[i][1], 0, 0);
            String name = names[i];
            String category = categories[i];
            context.runOnClient(client -> {
                WaypointHandler.addWaypoint();
                var all = WaypointHandler.getWaypoints();
                all.getLast().name = name;
                all.getLast().category = category;
                WaypointHandler.saveWaypoints();
            });
        }
        context.setScreen(() -> MacroWorkbenchScreen.create(null, MacroWorkbenchScreen.Tab.WAYPOINTS));
        context.waitTicks(6);
        cleanShot("workbench-waypoints");
        context.setScreen(() -> null);
        for (String id : context.computeOnClient(client -> WaypointHandler.getWaypoints().stream().map(w -> w.id).toList())) {
            run("waypoint delete " + id);
        }

        context.setScreen(() -> MacroWorkbenchScreen.create(null, MacroWorkbenchScreen.Tab.XRAY));
        context.waitTicks(6);
        cleanShot("workbench-xray");
    }

    /** Cave Finder: a carved cave under the surface, outlined through the ground. */
    private void caveFinder() {
        int x = village.getX() + 120;
        int z = village.getZ() + 120;
        int top = ground(x, z);
        int y = top - 14;
        for (String tag : new String[]{"#minecraft:leaves", "#minecraft:logs", "minecraft:red_mushroom_block", "minecraft:brown_mushroom_block"}) {
            server.runCommand("fill %d %d %d %d %d %d air replace %s".formatted(x - 40, top, z - 40, x + 40, top + 40, z + 40, tag));
        }
        server.runCommand("fill %d %d %d %d %d %d stone".formatted(x - 24, y - 8, z - 24, x + 24, top - 2, z + 24));
        // A winding tunnel with two chambers.
        server.runCommand("fill %d %d %d %d %d %d air".formatted(x - 18, y, z - 3, x - 6, y + 4, z + 3));
        server.runCommand("fill %d %d %d %d %d %d air".formatted(x - 8, y - 3, z - 8, x + 2, y + 5, z + 8));
        server.runCommand("fill %d %d %d %d %d %d air".formatted(x, y, z + 2, x + 16, y + 4, z + 7));
        server.runCommand("fill %d %d %d %d %d %d air".formatted(x + 12, y + 1, z + 6, x + 20, y + 7, z + 14));
        emptyHand();
        view(x - 26, top + 12, z - 26, -45, 38);
        enable(me.m0dii.modules.fullbright.FullbrightModule.INSTANCE, true);
        enable(me.m0dii.modules.cavefinder.CaveFinderModule.INSTANCE, true);
        context.waitTicks(120);
        settle(60);
        worldShot("cave-finder");
        enable(me.m0dii.modules.cavefinder.CaveFinderModule.INSTANCE, false);
        enable(me.m0dii.modules.fullbright.FullbrightModule.INSTANCE, false);
    }

    private void lootViewer() {
        run("m0loot table minecraft:chests/village/village_weaponsmith");
        context.waitTicks(60);
        if (!(context.computeOnClient(client -> client.gui.screen() instanceof me.m0dii.modules.loot.LootScreen))) {
            context.setScreen(() -> new me.m0dii.modules.loot.LootScreen(null));
        }
        context.waitTicks(6);
        cleanShot("loot-viewer");
    }

    /** Client layout: game view shrunk by a left and a right dock, pages shown from chat. */
    private void clientLayout() {
        int x = village.getX();
        int z = village.getZ();
        String[] names = {"Home Base", "Iron Farm", "Nether Portal", "Village"};
        int[][] at = {{-6, 14}, {22, 34}, {-30, 40}, {4, 55}};
        fly(true);
        for (int i = 0; i < names.length; i++) {
            tp(x + at[i][0], ground(x + at[i][0], z + at[i][1]), z + at[i][1], 0, 0);
            String name = names[i];
            context.runOnClient(client -> {
                WaypointHandler.addWaypoint();
                WaypointHandler.getWaypoints().getLast().name = name;
                WaypointHandler.saveWaypoints();
            });
        }
        String[] mobs = {"cow", "pig", "sheep", "villager", "chicken", "wolf"};
        for (int i = 0; i < mobs.length; i++) {
            int mx = x - 8 + i * 3;
            server.runCommand("summon %s %d %d %d {NoAI:1b}".formatted(mobs[i], mx, ground(mx, z - 12), z - 12));
        }
        server.runCommand("summon zombie %d %d %d {NoAI:1b,Silent:1b,CustomName:'\"Zed\"',equipment:{head:{id:\"minecraft:iron_helmet\",count:1}}}"
                .formatted(x + 10, ground(x + 10, z - 12), z - 12));
        view(x + 2, ground(x, z - 26) + 11, z - 30, 0, 22);
        context.runOnClient(client -> me.m0dii.utils.ModConfig.updateAndSave(() -> {
            me.m0dii.utils.ModConfig.viewportEnabled = true;
            me.m0dii.utils.ModConfig.viewportMarginLeft = 150;
            me.m0dii.utils.ModConfig.dockSideNearby = 2;
            me.m0dii.utils.ModConfig.dockSideWaypoints = 2;
            me.m0dii.utils.ModConfig.dockSideModules = 1;
        }));
        context.waitTicks(10);
        context.runOnClient(client -> {
            me.m0dii.layout.ClientDock.reload();
            me.m0dii.layout.ClientDock.select("nearby", false);
            me.m0dii.layout.ClientDock.select("modules", false);
        });
        clean();
        context.setScreen(() -> new ChatScreen("", false));
        context.waitTicks(10);
        shot("client-layout");
        context.runOnClient(client -> me.m0dii.layout.ClientDock.select("waypoints", false));
        context.waitTicks(5);
        shot("client-layout-waypoints");
        context.setScreen(() -> null);
        context.runOnClient(client -> me.m0dii.utils.ModConfig.updateAndSave(
                () -> me.m0dii.utils.ModConfig.viewportMarginBottom = 80));
        server.runCommand("tellraw @a [{text:\"Bottom chat dock: \",color:\"gold\"},{text:\"coloured text\",color:\"aqua\"}]");
        for (int i = 1; i <= 8; i++) {
            server.runCommand("say line " + i + " of the chat in the bottom margin");
        }
        context.waitTicks(10);
        context.setScreen(() -> new ChatScreen("", false));
        context.waitTicks(10);
        shot("client-layout-chat");
        context.setScreen(() -> null);
        context.runOnClient(client -> me.m0dii.utils.ModConfig.updateAndSave(() -> {
            me.m0dii.utils.ModConfig.viewportEnabled = false;
            me.m0dii.utils.ModConfig.viewportMarginLeft = 0;
            me.m0dii.utils.ModConfig.viewportMarginBottom = 0;
            me.m0dii.utils.ModConfig.dockSideNearby = 1;
            me.m0dii.utils.ModConfig.dockSideWaypoints = 1;
        }));
    }
}
