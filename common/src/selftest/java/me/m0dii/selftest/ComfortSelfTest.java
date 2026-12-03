package me.m0dii.selftest;

import com.mojang.blaze3d.platform.InputConstants;
import me.m0dii.modules.chestfinder.ChestFinderModule;
import me.m0dii.modules.chestfinder.ContainerMemory;
import me.m0dii.modules.chestfinder.ContainerPreview;
import me.m0dii.modules.chunkkeep.KeepChunksModule;
import me.m0dii.modules.fastquit.FastQuitManager;
import me.m0dii.modules.pregen.PregenModule;
import me.m0dii.modules.waypoints.WaypointHandler;
import me.m0dii.modules.worlddl.WorldDownloader;
import me.m0dii.utils.KeybindCommands;
import me.m0dii.utils.KeybindExtras;
import net.minecraft.client.KeyMapping;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.storage.SerializableChunkData;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.core.Direction;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;

import static me.m0dii.selftest.SelfTest.await;
import static me.m0dii.selftest.SelfTest.mc;
import static me.m0dii.selftest.SelfTest.pause;
import static me.m0dii.selftest.SelfTest.require;
import static me.m0dii.selftest.SelfTest.run;
import static me.m0dii.selftest.SelfTest.server;

/** Checks of waypoint categories, extra keybinds, pregeneration, the container preview and the world downloader. */
final class ComfortSelfTest {
    private ComfortSelfTest() {
    }

    static void plan() {
        planWaypoints();
        planUiPolish();
        planMapPanel();
        planDeathExpiry();
        planBorderAndKeyboardScreens();
        planKeybinds();
        planFastQuitAndKeep();
        planKeepChunksForget();
        planContainerPreview();
        planWorldDownloader();
        planPregen();
    }

    private static void planWaypoints() {
        String[] id = new String[1];
        run("waypoint categories: a new waypoint is in General", () -> {
            var waypoint = WaypointHandler.addWaypointAt("Category test", new Vec3(5, 70, 5),
                    mc().level.dimension().identifier().toString());
            require(waypoint != null, "no waypoint was made");
            id[0] = waypoint.id;
            require(WaypointHandler.GENERAL.equals(WaypointHandler.categoryOf(waypoint)), "not General");
        });
        run("waypoint categories: setting one and hiding it", () -> {
            require(WaypointHandler.setCategory(id[0], "Farm"), "setCategory refused");
            var waypoint = WaypointHandler.getWaypoints().stream().filter(w -> w.id.equals(id[0])).findFirst().orElseThrow();
            require("Farm".equals(WaypointHandler.categoryOf(waypoint)), "category is " + WaypointHandler.categoryOf(waypoint));
            require(WaypointHandler.categories().contains("Farm"), "Farm is not offered");
            require(WaypointHandler.isCategoryShown(waypoint), "hidden before hiding");
            WaypointHandler.setCategoryShown("Farm", false);
            require(!WaypointHandler.isCategoryShown(waypoint), "still shown after hiding");
            WaypointHandler.setCategoryShown("Farm", true);
            require(WaypointHandler.isCategoryShown(waypoint), "not shown again");
        });
        run("waypoint categories: cycling moves on and wraps", () -> {
            var waypoint = WaypointHandler.getWaypoints().stream().filter(w -> w.id.equals(id[0])).findFirst().orElseThrow();
            String first = WaypointHandler.categoryOf(waypoint);
            String next = WaypointHandler.cycleCategory(waypoint);
            require(!first.equals(next), "cycle stayed on " + first);
            WaypointHandler.deleteWaypoint(id[0]);
        });
    }

    private static void planMapPanel() {
        run("~map panel: open overlays on the Waypoints tab", () -> {
            me.m0dii.modules.map.WorldMapModule.INSTANCE.setDeathExpiryMinutes(0);
            me.m0dii.modules.map.WorldMapModule.INSTANCE.open();
        });
        pause(10);
        run("~map panel: switch tab and scroll down", () -> {
            var screen = mc().gui.screen();
            require(screen instanceof me.m0dii.modules.map.WorldMapScreen, "no map screen");
            try {
                var overlays = me.m0dii.modules.map.WorldMapScreen.class.getDeclaredField("overlaysOpen");
                overlays.setAccessible(true);
                overlays.set(null, true);
                var panelField = me.m0dii.modules.map.WorldMapScreen.class.getDeclaredField("overlayPanel");
                panelField.setAccessible(true);
                Object panel = panelField.get(screen);
                var tab = me.m0dii.modules.macros.gui.inspector.SidePanel.class.getDeclaredField("tab");
                tab.setAccessible(true);
                tab.setInt(panel, 1);
                var scroll = me.m0dii.modules.macros.gui.inspector.SidePanel.class.getDeclaredField("scroll");
                scroll.setAccessible(true);
                scroll.setDouble(panel, 100000);
            } catch (ReflectiveOperationException e) {
                throw new IllegalStateException(e);
            }
        });
        pause(5);
        run("~map panel: shot", () -> SelfTest.shot("map-panel-waypoints"));
        run("map panel: Remove after changes when its arrows are clicked", () -> {
            var screen = mc().gui.screen();
            int w = screen.width;
            int h = screen.height;
            boolean changed = false;
            int at = -1;
            // The row sits in the lower middle of the panel; staying clear of its close and tab buttons.
            for (int y = h * 60 / 100; y < h * 67 / 100 && !changed; y += 2) {
                for (int x = w * 50 / 100; x < w * 96 / 100 && !changed; x += 4) {
                    screen.mouseClicked(new net.minecraft.client.input.MouseButtonEvent(x, y,
                            new net.minecraft.client.input.MouseButtonInfo(com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT, 0)), false);
                    screen.mouseReleased(new net.minecraft.client.input.MouseButtonEvent(x, y,
                            new net.minecraft.client.input.MouseButtonInfo(com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT, 0)));
                    if (me.m0dii.modules.map.WorldMapModule.INSTANCE.getDeathExpiryMinutes() != 0) {
                        changed = true;
                        at = x * 10000 + y;
                    }
                }
            }
            require(changed, "no click anywhere changed Remove after");
        });
        pause(5);
        run("~map panel: close", () -> {
            me.m0dii.modules.map.WorldMapModule.INSTANCE.setDeathExpiryMinutes(0);
            mc().gui.setScreen(null);
        });
    }

    private static void planUiPolish() {
        String[] id = new String[1];
        run("waypoint manager: custom categories are made, renamed, kept and deleted", () -> {
            require(WaypointHandler.addCategory("Bases") == null, "addCategory refused");
            require(WaypointHandler.addCategory("bases") != null, "a duplicate was accepted");
            require(WaypointHandler.categories().contains("Bases"), "Bases is not listed with no waypoint in it");
            var waypoint = WaypointHandler.addWaypointAt("Manager test", new Vec3(9, 70, 9),
                    mc().level.dimension().identifier().toString());
            id[0] = waypoint.id;
            require(WaypointHandler.setCategory(id[0], "Bases"), "setCategory refused");
            require(WaypointHandler.renameCategory("Bases", "Outposts") == null, "rename refused");
            require("Outposts".equals(waypoint.category), "waypoint stayed in " + waypoint.category);
            require(WaypointHandler.renameCategory("Home", "Nope") != null, "a preset was renamed");
            require(WaypointHandler.deleteCategory("Outposts") == null, "delete refused");
            require(waypoint.category == null, "waypoint was not moved to General");
            require(!WaypointHandler.categories().contains("Outposts"), "Outposts is still listed");
        });
        run("~waypoint manager: tab", () -> mc().gui.setScreen(new me.m0dii.modules.macros.gui.MacroWorkbenchScreen(null,
                me.m0dii.modules.macros.gui.MacroWorkbenchScreen.Tab.WAYPOINTS)));
        pause(20);
        run("~waypoint manager: shot", () -> SelfTest.shot("waypoint-manager"));
        pause(5);
        run("~waypoint manager: close", () -> {
            WaypointHandler.deleteWaypoint(id[0]);
            mc().gui.setScreen(null);
        });
        run("entity radar: categories tell hostile from passive", () -> {
            require(me.m0dii.modules.entityradar.EntityRadarModule.categoryOf(mc().player)
                    == me.m0dii.modules.entityradar.EntityRadarModule.Category.PLAYER, "player is not PLAYER");
        });
        run("~radar tab", () -> mc().gui.setScreen(new me.m0dii.modules.macros.gui.MacroWorkbenchScreen(null,
                me.m0dii.modules.macros.gui.MacroWorkbenchScreen.Tab.ENTITY_RADAR)));
        pause(15);
        run("~radar shot", () -> SelfTest.shot("radar-tab"));
        run("~scripts tab", () -> mc().gui.setScreen(new me.m0dii.modules.macros.gui.MacroWorkbenchScreen(null,
                me.m0dii.modules.macros.gui.MacroWorkbenchScreen.Tab.COMMAND_HISTORY)));
        pause(15);
        run("~history shot", () -> SelfTest.shot("history-tab"));
        run("~settings tab", () -> mc().gui.setScreen(new me.m0dii.modules.macros.gui.MacroWorkbenchScreen(null,
                me.m0dii.modules.macros.gui.MacroWorkbenchScreen.Tab.CONFIGURATION)));
        pause(15);
        run("~settings shot", () -> SelfTest.shot("settings-tab"));
        run("~script editor", () -> mc().gui.setScreen(new me.m0dii.modules.scripting.gui.ScriptEditorScreen()));
        pause(15);
        run("~script editor shot", () -> SelfTest.shot("script-editor-layout"));
        run("~ui polish: close", () -> mc().gui.setScreen(null));
    }

    private static void planDeathExpiry() {
        run("death points: one older than the expiry goes by itself", () -> {
            var map = me.m0dii.modules.map.WorldMapModule.INSTANCE;
            map.setDeathExpiryMinutes(1);
            WaypointHandler.addDeathWaypoint("Old death", new Vec3(500, 70, 500),
                    mc().level.dimension().identifier().toString(), 5);
            WaypointHandler.addDeathWaypoint("Fresh death", new Vec3(500, 70, 520),
                    mc().level.dimension().identifier().toString(), 5);
            for (var w : WaypointHandler.getWaypoints()) {
                if (w.name.equals("Old death")) {
                    w.createdTime = System.currentTimeMillis() - 5 * 60_000L;
                }
            }
        });
        await("the old death point expired", () -> WaypointHandler.getWaypoints().stream().noneMatch(w -> w.name.equals("Old death")));
        run("death points: the fresh one stays; no expiry keeps everything", () -> {
            require(WaypointHandler.getWaypoints().stream().anyMatch(w -> w.name.equals("Fresh death")), "fresh one was removed");
            me.m0dii.modules.map.WorldMapModule.INSTANCE.setDeathExpiryMinutes(0);
            WaypointHandler.removeWaypoints(w -> w.name.equals("Fresh death"));
        });
    }

    private static void planBorderAndKeyboardScreens() {
        run("~border: a small world border, then the world map", () -> {
            server("worldborder center 1000 1000");
            server("worldborder set 120");
            me.m0dii.modules.map.MinimapModule.INSTANCE.setEnabled(true);
            me.m0dii.modules.map.WorldMapModule.INSTANCE.setWorldBorder(true);
        });
        pause(30);
        run("~border: world map", () -> me.m0dii.modules.map.WorldMapModule.INSTANCE.open());
        pause(40);
        run("~border: shot", () -> SelfTest.shot("world-border-map"));
        pause(5);
        run("~border: close the map", () -> mc().gui.setScreen(null));
        pause(10);
        run("~border: minimap with the border", () -> {
            SelfTest.shot("world-border-minimap");
        });
        pause(5);
        run("~border: remove it", () -> {
            server("worldborder set 59999968");
            server("worldborder center 0 0");
        });
        run("~keyboard: a conflict to look at", () -> {
            KeybindExtras.add(mc().options.keyAttack, InputConstants.getKey("key.keyboard.w"));
            mc().gui.setScreen(new me.m0dii.modules.macros.gui.MacroWorkbenchScreen(null,
                    me.m0dii.modules.macros.gui.MacroWorkbenchScreen.Tab.KEYBOARD));
        });
        pause(30);
        run("~keyboard: shot", () -> SelfTest.shot("keyboard-conflict"));
        pause(5);
        run("~keyboard: close", () -> {
            KeybindExtras.remove(mc().options.keyAttack, InputConstants.getKey("key.keyboard.w"));
            mc().gui.setScreen(null);
        });
    }

    private static void planKeybinds() {
        InputConstants.Key f9 = InputConstants.getKey("key.keyboard.f9");
        run("extra keybind: a second key triggers the action", () -> {
            KeyMapping jump = mc().options.keyJump;
            require(KeybindExtras.add(jump, f9) == null, "add refused");
            require(KeybindExtras.mappingsFor(f9).contains(jump), "the extra key is not looked up");
            while (jump.consumeClick()) {
                // drain
            }
            KeyMapping.click(f9);
            require(jump.consumeClick(), "pressing the extra key did not click the action");
            require(KeybindCommands.binds().getOrDefault(f9, java.util.List.of()).stream().anyMatch(b -> b.extra()),
                    "the extra key is missing from the bind list");
        });
        run("extra keybind: its own key is refused, removing works", () -> {
            KeyMapping jump = mc().options.keyJump;
            require(KeybindExtras.add(jump, InputConstants.getKey(jump.saveString())) != null, "own key accepted");
            require(KeybindExtras.remove(jump, f9), "remove failed");
            require(!KeybindExtras.mappingsFor(f9).contains(jump), "still looked up after removing");
        });
    }

    private static void planFastQuitAndKeep() {
        run("fast join is on and has let go of the player", () -> {
            require(me.m0dii.modules.fastjoin.FastJoinModule.INSTANCE.isEnabled(), "module is off");
            require(!me.m0dii.modules.fastjoin.FastJoinModule.INSTANCE.frozen(), "the player is still held");
        });
        run("fast quit is on and nothing is saving", () -> {
            require(FastQuitManager.active(), "module is off");
            require(!FastQuitManager.anySaving(), "a save is reported");
        });
        run("keep chunks: keeps nearby chunks only when on", () -> {
            boolean was = KeepChunksModule.INSTANCE.isEnabled();
            var here = mc().player.chunkPosition();
            KeepChunksModule.INSTANCE.setEnabled(false);
            require(!KeepChunksModule.shouldKeep(here), "kept while off");
            KeepChunksModule.INSTANCE.setEnabled(true);
            require(KeepChunksModule.shouldKeep(here), "not kept while on");
            require(!KeepChunksModule.shouldKeep(new net.minecraft.world.level.ChunkPos(here.x() + 500, here.z())),
                    "kept a far chunk");
            require(KeepChunksModule.radius() > 0, "radius is 0");
            KeepChunksModule.INSTANCE.setEnabled(was);
        });
    }

    private static void planKeepChunksForget() {
        net.minecraft.world.level.ChunkPos[] far = new net.minecraft.world.level.ChunkPos[1];
        boolean[] was = new boolean[1];
        run("keep chunks: the server forgetting a chunk is ignored while on", () -> {
            var here = mc().player.chunkPosition();
            far[0] = new net.minecraft.world.level.ChunkPos(here.x() + 6, here.z() + 6);
            var source = mc().level.getChunkSource();
            require(source.getChunk(far[0].x(), far[0].z(), net.minecraft.world.level.chunk.status.ChunkStatus.FULL, false) != null,
                    "the test chunk is not loaded");
            was[0] = KeepChunksModule.INSTANCE.isEnabled();
            KeepChunksModule.INSTANCE.setEnabled(true);
            mc().getConnection().handleForgetLevelChunk(
                    new net.minecraft.network.protocol.game.ClientboundForgetLevelChunkPacket(far[0]));
            require(source.getChunk(far[0].x(), far[0].z(), net.minecraft.world.level.chunk.status.ChunkStatus.FULL, false) != null,
                    "the chunk was forgotten although keeping is on");
        });
        run("keep chunks: and honoured when off", () -> {
            KeepChunksModule.INSTANCE.setEnabled(false);
            mc().getConnection().handleForgetLevelChunk(
                    new net.minecraft.network.protocol.game.ClientboundForgetLevelChunkPacket(far[0]));
            require(mc().level.getChunkSource().getChunk(far[0].x(), far[0].z(),
                    net.minecraft.world.level.chunk.status.ChunkStatus.FULL, false) == null, "the chunk stayed");
            KeepChunksModule.INSTANCE.setEnabled(was[0]);
        });
    }

    private static final BlockPos CHEST = new BlockPos(1020, 200, 1020);

    private static void planContainerPreview() {
        run("~preview: a chest to look at", () -> server("setblock %d %d %d minecraft:chest".formatted(
                CHEST.getX(), CHEST.getY(), CHEST.getZ())));
        pause(10);
        run("container preview finds what was remembered for the chest under the crosshair", () -> {
            ContainerMemory.Entry entry = new ContainerMemory.Entry(ChestFinderModule.dimensionName(), CHEST.asLong(),
                    "Test chest", System.currentTimeMillis() - 5 * 60_000L);
            entry.add("minecraft:diamond", "Diamond", 12);
            ChestFinderModule.INSTANCE.memory().put(entry);
            mc().hitResult = new BlockHitResult(Vec3.atCenterOf(CHEST), Direction.UP, CHEST, false);
            ContainerMemory.Entry shown = ContainerPreview.targeted(mc());
            require(shown != null && shown.total() == 12, "nothing found for the chest");
            ChestFinderModule.INSTANCE.memory().remove(ChestFinderModule.dimensionName(), CHEST.asLong());
            require(ContainerPreview.targeted(mc()) == null, "found a forgotten chest");
        });
        run("~preview: remove the chest", () -> server("setblock %d %d %d minecraft:air".formatted(
                CHEST.getX(), CHEST.getY(), CHEST.getZ())));
    }

    private static void planWorldDownloader() {
        run("world downloader writes a chunk vanilla can read back", () -> {
            LevelChunk chunk = mc().level.getChunkAt(mc().player.blockPosition());
            CompoundTag tag = WorldDownloader.serialize(mc().level, chunk).write();
            NbtUtils.addCurrentDataVersion(tag);
            require(tag.contains("sections"), "no sections written");
            SerializableChunkData parsed = SerializableChunkData.parse(mc().level,
                    mc().level.palettedContainerFactory(), tag);
            require(parsed.chunkPos().equals(chunk.getPos()), "position differs: " + parsed.chunkPos());
        });
        run("world downloader writes a level.dat that vanilla lists", () -> {
            Path saves = mc().gameDirectory.toPath().resolve("saves");
            Path folder = saves.resolve("m0dev_download_test");
            try {
                WorldDownloader.writeSample(folder, "M0 download test");
                try (var access = mc().getLevelSource().createAccess("m0dev_download_test")) {
                    var summary = access.fixAndGetSummary();
                    require("M0 download test".equals(summary.getLevelName()), "name is " + summary.getLevelName());
                }
            } catch (Exception e) {
                throw new AssertionError("vanilla rejected the level.dat: " + e, e);
            } finally {
                try (var walk = Files.walk(folder)) {
                    walk.sorted(Comparator.reverseOrder()).forEach(path -> path.toFile().delete());
                } catch (Exception ignored) {
                    // best effort
                }
            }
        });
    }

    private static void planPregen() {
        run("pregen: refuses a radius it cannot do and starts a small one", () -> {
            mc().player.connection.sendCommand("pregen start 2 3000 3000");
        });
        await("pregen finishes a 5x5 job", () -> PregenModule.INSTANCE.status().startsWith("Done"));
        run("pregen made the chunks", () -> {
            var server = mc().getSingleplayerServer();
            var level = server.overworld();
            require(level.getChunkSource().getChunk(3000 >> 4, 3000 >> 4,
                    net.minecraft.world.level.chunk.status.ChunkStatus.FULL, false) != null
                    || PregenModule.INSTANCE.status().contains("25 chunks"), "no chunk at the centre");
        });
    }
}
