package me.m0dii.selftest;

import me.m0dii.modules.datapack.DatapackGame;
import me.m0dii.modules.datapack.IntegratedDatapackGame;
import me.m0dii.modules.datapack.PackTemplates;
import me.m0dii.modules.datapack.PackWorkspace;
import me.m0dii.modules.datapack.ui.IdeWindow;
import me.m0dii.modules.selectorxray.SelectorXrayModule;

import javax.swing.SwingUtilities;
import java.awt.GraphicsEnvironment;
import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;

import static me.m0dii.selftest.SelfTest.await;
import static me.m0dii.selftest.SelfTest.mc;
import static me.m0dii.selftest.SelfTest.pause;
import static me.m0dii.selftest.SelfTest.require;
import static me.m0dii.selftest.SelfTest.run;
import static me.m0dii.selftest.SelfTest.server;

/** Checks of the datapack editor's game bridge and of Selector X-ray, against a real integrated server. */
final class DatapackSelfTest {
    private static DatapackGame game;
    private static CompletableFuture<?> pending;
    private static me.m0dii.modules.datapack.RemoteDatapackGame remote;
    private static volatile me.m0dii.modules.datapack.JigsawAssembler.Result assembled;
    private static volatile Throwable assembleError;
    private static volatile boolean assembleDone;

    private DatapackSelfTest() {
    }

    /** Starts a game call now and checks its result once it completes. */
    private static <T> void ask(String name, java.util.function.Supplier<CompletableFuture<T>> call,
                                java.util.function.Consumer<T> verify) {
        run("~" + name, () -> pending = call.get());
        await("~wait " + name, () -> pending.isDone());
        run(name, () -> {
            @SuppressWarnings("unchecked")
            T value = (T) pending.join();
            verify.accept(value);
        });
    }


    private static String showcaseCanvas() {
        // The dialogs of the pack are not loaded in this world, so its Back button points somewhere that exists.
        return me.m0dii.modules.datapack.ShowcaseGlyphs.dialogs().get("canvas/a1g0c0");
    }

    private static final String[][] DIALOG_SAMPLES = {
            {"canvas", showcaseCanvas()},
            {"confirm", "{\"type\":\"minecraft:confirmation\",\"title\":\"Are you sure?\",\"body\":[{\"type\":\"minecraft:plain_message\",\"contents\":\"This cannot be undone.\"},"
                    + "{\"type\":\"minecraft:item\",\"item\":{\"id\":\"minecraft:diamond\",\"count\":1}}],"
                    + "\"yes\":{\"label\":{\"text\":\"Yes\",\"color\":\"green\"}},\"no\":{\"label\":{\"text\":\"No\",\"color\":\"red\"}}}"},
            {"notice", "{\"type\":\"minecraft:notice\",\"title\":{\"text\":\"Server rules\",\"color\":\"gold\"},\"body\":[{\"type\":\"minecraft:plain_message\","
                    + "\"contents\":\"Be kind to everyone. No griefing, no cheating, and have fun building together on this server.\"}]}"},
            {"menu", "{\"type\":\"minecraft:multi_action\",\"title\":\"Main menu\",\"columns\":2,\"actions\":[{\"label\":\"Spawn\",\"width\":120},{\"label\":\"Shop\",\"width\":120},"
                    + "{\"label\":\"Kit\",\"width\":120},{\"label\":\"Rules\",\"width\":120},{\"label\":\"Discord\",\"width\":120}],\"exit_action\":{\"label\":\"Close\",\"width\":200}}"},
            {"form", "{\"type\":\"minecraft:multi_action\",\"title\":\"Create\",\"inputs\":[{\"type\":\"minecraft:text\",\"key\":\"name\",\"label\":\"Name\",\"initial\":\"Steve\"},"
                    + "{\"type\":\"minecraft:boolean\",\"key\":\"pub\",\"label\":\"Public\",\"initial\":true},"
                    + "{\"type\":\"minecraft:number_range\",\"key\":\"size\",\"label\":\"Size\",\"start\":1,\"end\":10,\"initial\":5,\"step\":1},"
                    + "{\"type\":\"minecraft:single_option\",\"key\":\"c\",\"label\":\"Colour\",\"options\":[{\"id\":\"r\",\"display\":\"Red\",\"initial\":true},{\"id\":\"b\",\"display\":\"Blue\"}]}],"
                    + "\"actions\":[{\"label\":\"Create\"}],\"exit_action\":{\"label\":\"Cancel\"}}"}
    };

    /** The game's own pictures and fonts, read straight from its resources, for the preview comparison. */
    private static final class RealAssets implements me.m0dii.modules.datapack.DialogRenderer.Assets {
        private final java.util.Map<String, me.m0dii.modules.datapack.glyph.McFont> fonts = new java.util.HashMap<>();

        private byte[] bytes(String folder, String id, String extension) {
            try {
                return game.assetBytes(folder, id, extension).join();
            } catch (RuntimeException e) {
                return null;
            }
        }

        @Override
        public java.awt.image.BufferedImage texture(String id) {
            byte[] data = bytes("textures", id, ".png");
            try {
                return data == null ? null : javax.imageio.ImageIO.read(new java.io.ByteArrayInputStream(data));
            } catch (IOException e) {
                return null;
            }
        }

        @Override
        public String meta(String textureId) {
            byte[] data = bytes("textures", textureId, ".png.mcmeta");
            return data == null ? null : new String(data, java.nio.charset.StandardCharsets.UTF_8);
        }

        @Override
        public me.m0dii.modules.datapack.glyph.McFont font(String id) {
            String key = id == null ? "minecraft:default" : id;
            return fonts.computeIfAbsent(key, k -> {
                byte[] data = bytes("font", k, ".json");
                if (data == null) {
                    return null;
                }
                var resolved = me.m0dii.modules.datapack.glyph.GlyphFont.resolve(
                        me.m0dii.modules.datapack.glyph.GlyphFont.parse(new String(data, java.nio.charset.StandardCharsets.UTF_8)), ref -> {
                            byte[] included = bytes("font", ref, ".json");
                            return included == null ? null : new String(included, java.nio.charset.StandardCharsets.UTF_8);
                        });
                return new me.m0dii.modules.datapack.glyph.McFont(resolved, ref -> texture(ref.endsWith(".png") ? ref.substring(0, ref.length() - 4) : ref));
            });
        }

        @Override
        public java.awt.image.BufferedImage item(String id) {
            try {
                byte[] png = game.icon(id);
                return png == null ? null : javax.imageio.ImageIO.read(new java.io.ByteArrayInputStream(png));
            } catch (IOException e) {
                return null;
            }
        }
    }

    static void plan() {
        run("datapack editor: create a pack from templates", () -> {
            game = new IntegratedDatapackGame(mc().getSingleplayerServer());
            try {
                PackWorkspace workspace = new PackWorkspace(game.datapacksDir());
                int[] format = game.packFormat();
                Path pack = workspace.createPack("m0demo", "m0demo", "self test", format[0], format[1]);
                for (PackTemplates.Template template : PackTemplates.all()) {
                    // Its tag names a dialog, and dialogs only load when a world opens, so /reload would complain.
                    if (!template.id().equals("dialog_pause_menu")) {
                        workspace.apply(pack, template.files("m0demo", template.id()));
                    }
                }
            } catch (IOException e) {
                throw new AssertionError(e);
            }
        });
        ask("datapack editor: every template loads without errors", () -> game.reload(), messages -> {
            List<String> ours = messages.stream().filter(m -> m.contains("m0demo")).toList();
            require(ours.isEmpty(), "reload complained: " + ours);
        });
        ask("datapack editor: a template function runs", () -> game.run(List.of("function m0demo:function")),
                lines -> require(lines.size() >= 1, "no feedback"));
        ask("function profiler: starts recording", () -> game.profiling(true, true), p -> require(p.running(), "not running"));
        ask("function profiler: runs a function", () -> game.run(List.of("function m0demo:function", "function m0demo:function")),
                lines -> require(lines.size() >= 1, "no feedback"));
        ask("function profiler: counts each command of the function", () -> game.profile(), p -> {
            var stats = p.functions().stream().filter(f -> f.id().equals("m0demo:function")).findFirst().orElse(null);
            require(stats != null, "m0demo:function not recorded: " + p.functions());
            require(stats.calls() == 2, "calls: " + stats.calls());
            require(stats.hits().length == 1 && stats.hits()[0] == 2, "hits: " + java.util.Arrays.toString(stats.hits()));
            require(stats.selfNanos() > 0, "no time recorded");
        });
        ask("function profiler: stops", () -> game.profiling(false, false), p -> require(!p.running(), "still running"));
        ask("codec validation: a good recipe passes", () -> game.validate("recipe/x.json",
                        "{\"type\":\"minecraft:crafting_shapeless\",\"ingredients\":[\"minecraft:stick\"],\"result\":{\"id\":\"minecraft:stick\"}}"),
                messages -> require(messages.isEmpty(), "good recipe rejected: " + messages));
        ask("codec validation: a recipe without a result is rejected", () -> game.validate("recipe/x.json",
                        "{\"type\":\"minecraft:crafting_shapeless\",\"ingredients\":[\"minecraft:stick\"]}"),
                messages -> require(messages.stream().anyMatch(m -> m.contains("result")), "no complaint about result: " + messages));
        ask("codec validation: a biome with a wrong field is rejected", () -> game.validate("worldgen/biome/x.json", "{\"temperature\":\"hot\"}"),
                messages -> require(!messages.isEmpty(), "bad biome accepted"));
        ask("field hints: shaped recipes use pattern, key and result", () -> game.fieldHints("recipe/x.json", "", "minecraft:crafting_shaped"),
                names -> require(names.containsAll(List.of("pattern", "key", "result")), "hints: " + names));
        ask("structures: a village piece reads and has jigsaw blocks", () -> game.dataBytes("structure",
                        "minecraft:village/plains/town_centers/plains_fountain_01", ".nbt"), bytes -> {
            try {
                var structure = me.m0dii.modules.datapack.Structure.of(me.m0dii.modules.datapack.nbt.NbtIo.read(bytes).root());
                require(structure.size()[0] > 0 && !structure.blocks().isEmpty(), "empty structure");
                require(!structure.jigsaws().isEmpty(), "no jigsaw blocks");
            } catch (IOException e) {
                throw new AssertionError(e);
            }
        });
        ask("score tracker: starts", () -> game.scoreTracking(true, true), v -> {
        });
        ask("score tracker: runs a function that changes a score",
                () -> game.run(List.of("execute as @p run function m0demo:block_counter/reward")), lines -> {
                });
        ask("score tracker: names the function command that changed it", () -> game.scoreEvents(0), events -> {
            var event = events.stream().filter(e -> e.objective().equals("block_counter")).findFirst().orElse(null);
            require(event != null, "no event: " + events);
            require("m0demo:block_counter/reward#2".equals(event.source()), "source: " + event.source());
            require(event.after() != null && event.after() == -50, "after: " + event.after());
        });
        ask("score tracker: shows the objective and its scores", () -> game.scoreboard(),
                views -> require(views.stream().anyMatch(v -> v.name().equals("block_counter") && !v.scores().isEmpty()),
                        "views: " + views));
        ask("score tracker: stops", () -> game.scoreTracking(false, false), v -> {
        });
        ask("game data: lists the game's recipes", () -> game.dataIds("recipe"),
                ids -> require(ids.contains("minecraft:stick"), "no stick recipe in " + ids.size() + " ids"));
        ask("game data: reads one file", () -> game.dataText("recipe", "minecraft:stick"),
                text -> require(text.contains("result"), "no result in: " + text));
        run("game data: registry entries live in their data folder", () -> require(
                game.elementsDir("minecraft:worldgen/biome").equals("worldgen/biome")
                        && game.elementsDir("minecraft:damage_type").equals("damage_type"), "wrong folder"));
        ask("datapack editor: commands are checked by the game's parser",
                () -> game.check(List.of("say hi", "sya hi", "give @s", "execute as @a run function m0demo:function")),
                errors -> {
                    require(errors.get(0) == null, "valid command rejected: " + errors.get(0));
                    require(errors.get(1) != null, "unknown command accepted");
                    require(errors.get(2) != null, "incomplete command accepted");
                    require(errors.get(3) == null, "valid execute rejected: " + errors.get(3));
                });
        ask("datapack editor: completion comes from the game", () -> game.complete("gamem", 5),
                found -> require(found.stream().anyMatch(c -> c.text().equals("gamemode")), "no gamemode: " + found));
        run("~broken function", () -> {
            try {
                new PackWorkspace(game.datapacksDir()).write(
                        game.datapacksDir().resolve("m0demo/data/m0demo/function/broken.mcfunction"), "say ok\nsya no\n");
            } catch (IOException e) {
                throw new AssertionError(e);
            }
        });
        ask("datapack editor: reload reports the broken function and its line", () -> game.reload(),
                messages -> require(messages.stream().anyMatch(m -> m.contains("m0demo:broken") && m.contains("line 2")),
                        "no such message: " + messages));
        run("~score", () -> {
            server("scoreboard objectives add m0watch dummy");
            server("scoreboard players set Steve m0watch 7");
            server("data merge storage m0demo:s {a:1}");
        });
        pause(10);
        ask("datapack editor: watch reads scores and storage",
                () -> game.watch(Set.of("m0watch"), Set.of("m0demo:s")),
                rows -> require(rows.stream().anyMatch(r -> r.value().equals("7"))
                        && rows.stream().anyMatch(r -> r.value().contains("a:1")), "rows: " + rows));
        run("datapack editor: registry ids for the form", () -> require(
                game.registryIds("minecraft:item").contains("minecraft:stick")
                        && !game.registryIds("minecraft:recipe_serializer").isEmpty()
                        && !game.registryIds("minecraft:loot_condition_type").isEmpty()
                        && !game.registryIds("minecraft:loot_function_type").isEmpty()
                        && !game.registryIds("minecraft:loot_pool_entry_type").isEmpty()
                        && !game.registryIds("minecraft:trigger_type").isEmpty(), "no ids"));
        run("datapack editor: the window opens beside the game", () -> {
            require(!GraphicsEnvironment.isHeadless(), "AWT is headless");
            try {
                SwingUtilities.invokeAndWait(() -> {
                    IdeWindow window = IdeWindow.show(game);
                    window.openFile(game.datapacksDir().resolve("m0demo/data/m0demo/recipe/shaped_recipe.json"));
                    require(window.frame().isShowing(), "not showing");
                    window.close();
                });
            } catch (Exception e) {
                throw new AssertionError(e);
            }
        });

        run("~ide look", () -> {
            try {
                SwingUtilities.invokeAndWait(() -> {
                    IdeWindow window = IdeWindow.show(game);
                    window.frame().setSize(1280, 800);
                    window.openFile(game.datapacksDir().resolve("m0demo/data/m0demo/recipe/shaped_recipe.json"));
                    window.showBottomTab("Registries");
                });
            } catch (Exception e) {
                throw new AssertionError(e);
            }
        });
        pause(60);
        run("~resource pack", () -> {
            try {
                Path[] files = new Path[2];
                Path old = game.resourcePacksDir().resolve("m0res");
                if (java.nio.file.Files.exists(old)) {
                    new PackWorkspace(game.resourcePacksDir()).delete(old);
                }
                SwingUtilities.invokeAndWait(() -> {
                    IdeWindow window = IdeWindow.show(game);
                    window.frame().setSize(1280, 800);
                    Path pack = window.createPack("m0res", "m0res", "self test", true);
                    require(pack != null, "resource pack not created");
                    try {
                        PackWorkspace res = new PackWorkspace(game.resourcePacksDir());
                        res.apply(pack, PackTemplates.resourceTemplates().getFirst().files("m0res", "ruby"));
                        files[0] = pack.resolve("assets/m0res/models/block/ruby.json");
                        res.write(files[0], "{\"parent\":\"minecraft:block/cube_all\",\"textures\":{\"all\":\"minecraft:block/grass_block_side\"}}\n");
                        java.awt.image.BufferedImage image = new java.awt.image.BufferedImage(16, 16, java.awt.image.BufferedImage.TYPE_INT_ARGB);
                        for (int y = 0; y < 16; y++) {
                            for (int x = 0; x < 16; x++) {
                                image.setRGB(x, y, ((x + y) % 4 == 0) ? 0xFFE0115F : 0xFF9B1B4A);
                            }
                        }
                        java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
                        javax.imageio.ImageIO.write(image, "png", out);
                        files[1] = pack.resolve("assets/m0res/textures/block/ruby.png");
                        res.writeBytes(files[1], out.toByteArray());
                    } catch (IOException e) {
                        throw new AssertionError(e);
                    }
                    window.openFile(files[1]);
                    window.openFile(files[0]);
                });
            } catch (Exception e) {
                throw new AssertionError(e);
            }
        });
        pause(80);
        run("resource packs: the model preview and image editor open", () -> {
            try {
                java.awt.image.BufferedImage[] image = new java.awt.image.BufferedImage[1];
                SwingUtilities.invokeAndWait(() -> image[0] = IdeWindow.show(game).snapshot());
                javax.imageio.ImageIO.write(image[0], "png", mc().gameDirectory.toPath().resolve("selftest-ide-model.png").toFile());
                SwingUtilities.invokeAndWait(() -> IdeWindow.show(game).openFile(
                        game.resourcePacksDir().resolve("m0res/assets/m0res/textures/block/ruby.png")));
            } catch (Exception e) {
                throw new AssertionError(e);
            }
        });
        pause(10);
        run("resource packs: image editor snapshot", () -> {
            try {
                java.awt.image.BufferedImage[] image = new java.awt.image.BufferedImage[1];
                SwingUtilities.invokeAndWait(() -> image[0] = IdeWindow.show(game).snapshot());
                javax.imageio.ImageIO.write(image[0], "png", mc().gameDirectory.toPath().resolve("selftest-ide-image.png").toFile());
                SwingUtilities.invokeAndWait(() -> IdeWindow.show(game).showBottomTab("Game Data"));
            } catch (Exception e) {
                throw new AssertionError(e);
            }
        });
        ask("~structure to open", () -> game.dataBytes("structure",
                "minecraft:village/plains/town_centers/plains_fountain_01", ".nbt"), bytes -> {
            try {
                Path target = game.datapacksDir().resolve("m0demo/data/m0demo/structure/fountain.nbt");
                new PackWorkspace(game.datapacksDir()).writeBytes(target, bytes);
                SwingUtilities.invokeAndWait(() -> IdeWindow.show(game).openFile(target));
            } catch (Exception e) {
                throw new AssertionError(e);
            }
        });
        pause(60);
        run("nbt editor: structure and jigsaw view snapshot", () -> {
            try {
                java.awt.image.BufferedImage[] image = new java.awt.image.BufferedImage[1];
                SwingUtilities.invokeAndWait(() -> image[0] = IdeWindow.show(game).snapshot());
                javax.imageio.ImageIO.write(image[0], "png", mc().gameDirectory.toPath().resolve("selftest-ide-structure.png").toFile());
            } catch (Exception e) {
                throw new AssertionError(e);
            }
        });
        run("~jigsaw: assemble a village from the game's own pools", () -> {
            assembled = null;
            assembleError = null;
            Thread worker = new Thread(() -> {
                try {
                    java.util.Map<String, me.m0dii.modules.datapack.TemplatePool> pools = new java.util.concurrent.ConcurrentHashMap<>();
                    java.util.Map<String, me.m0dii.modules.datapack.Structure> structures = new java.util.concurrent.ConcurrentHashMap<>();
                    me.m0dii.modules.datapack.JigsawAssembler assembler = new me.m0dii.modules.datapack.JigsawAssembler(
                            id -> pools.computeIfAbsent(id, k -> {
                                try {
                                    return me.m0dii.modules.datapack.TemplatePool.parse(game.dataText("worldgen/template_pool", k).join());
                                } catch (RuntimeException e) {
                                    return null;
                                }
                            }),
                            id -> structures.computeIfAbsent(id, k -> {
                                try {
                                    return me.m0dii.modules.datapack.Structure.of(
                                            me.m0dii.modules.datapack.nbt.NbtIo.read(game.dataBytes("structure", k, ".nbt").join()).root());
                                } catch (Exception e) {
                                    return null;
                                }
                            }));
                    assembled = assembler.assemble("minecraft:village/plains/town_centers", 6, 80, 7);
                } catch (Throwable t) {
                    assembleError = t;
                } finally {
                    assembleDone = true;
                }
            }, "selftest-jigsaw");
            assembleDone = false;
            worker.setDaemon(true);
            worker.start();
        });
        await("~jigsaw wait", () -> assembleDone);
        run("jigsaw: a village assembles into several pieces and draws in 3D", () -> {
            require(assembleError == null, "assembly failed: " + assembleError);
            require(assembled != null && assembled.pieces().size() >= 4, "pieces: " + (assembled == null ? 0 : assembled.pieces().size())
                    + " notes " + (assembled == null ? "" : assembled.notes()));
            var voxels = me.m0dii.modules.datapack.SceneBuilder.assembled(assembled, state -> 0x808080 + state.hashCode() % 0x7F7F7F & 0xFFFFFF, true);
            require(voxels.size() > 200, "voxels: " + voxels.size());
            var picture = me.m0dii.modules.datapack.IsoScene.render(voxels, 1, 4);
            require(picture.image().getWidth() > 50 && picture.voxels() > 100, "picture " + picture.image().getWidth());
            try {
                javax.imageio.ImageIO.write(picture.image(), "png", mc().gameDirectory.toPath().resolve("selftest-jigsaw-village.png").toFile());
            } catch (IOException e) {
                throw new AssertionError(e);
            }
        });
        run("datapack editor: Delete key, undo and drag-move work in the file tree", () -> {
            try {
                Path dir = game.datapacksDir().resolve("m0demo/data/m0demo/function");
                Path other = game.datapacksDir().resolve("m0demo/data/m0demo/keytest");
                java.nio.file.Files.createDirectories(other);
                Path file = dir.resolve("keytest.mcfunction");
                java.nio.file.Files.writeString(file, "say key");
                String[] problem = new String[1];
                SwingUtilities.invokeAndWait(() -> problem[0] = IdeWindow.show(game).checkTreeKeys(file, other));
                require(problem[0] == null, problem[0]);
                java.nio.file.Files.deleteIfExists(file);
            } catch (Exception e) {
                throw new AssertionError(e);
            }
        });
        run("datapack editor: split view folds back, and templates bring textures", () -> {
            try {
                Path dir = game.datapacksDir().resolve("m0demo/data/m0demo/function");
                java.nio.file.Files.writeString(dir.resolve("split_a.mcfunction"), "say a");
                java.nio.file.Files.writeString(dir.resolve("split_b.mcfunction"), "say b");
                String[] problem = new String[1];
                SwingUtilities.invokeAndWait(() -> problem[0] = IdeWindow.show(game).checkSplit(dir.resolve("split_a.mcfunction"),
                        dir.resolve("split_b.mcfunction"), image -> {
                            try {
                                javax.imageio.ImageIO.write(image, "png", mc().gameDirectory.toPath().resolve("selftest-ide-split.png").toFile());
                            } catch (IOException e) {
                                throw new AssertionError(e);
                            }
                        }));
                require(problem[0] == null, problem[0]);
                PackWorkspace resources = new PackWorkspace(game.resourcePacksDir());
                Path old = game.resourcePacksDir().resolve("m0res2");
                if (java.nio.file.Files.exists(old)) {
                    resources.delete(old);
                }
                int[] format = game.resourcePackFormat();
                Path pack = resources.createResourcePack("m0res2", "m0res2", "self test", format[0], format[1]);
                SwingUtilities.invokeAndWait(() -> IdeWindow.show(game).createContent(pack, PackTemplates.resourceTemplates().get(0), "m0res2", "ruby"));
                require(java.nio.file.Files.size(pack.resolve("assets/m0res2/textures/block/ruby.png")) > 50, "no placeholder texture");
                require(java.nio.file.Files.exists(pack.resolve("assets/m0res2/items/ruby.json")), "no item definition");
                resources.delete(pack);
            } catch (Exception e) {
                throw new AssertionError(e);
            }
        });
        ask("~resource pack: turn it on", () -> {
            try {
                PackWorkspace resources = new PackWorkspace(game.resourcePacksDir());
                Path old = game.resourcePacksDir().resolve("m0res3");
                if (java.nio.file.Files.exists(old)) {
                    resources.delete(old);
                }
                int[] format = game.resourcePackFormat();
                Path pack = resources.createResourcePack("m0res3", "m0res3", "self test", format[0], format[1]);
                resources.apply(pack, PackTemplates.resourceTemplates().get(0).files("m0res3", "ruby"));
            } catch (IOException e) {
                throw new AssertionError(e);
            }
            return game.enableResourcePack("m0res3");
        }, message -> require(message.contains("Turned on") || message.contains("already on"), message));
        ask("resource pack: the game reports it on", () -> game.resourcePackState("m0res3"),
                state -> require(state.equals("on"), "state " + state));
        ask("resource pack: the game can read the item definition and texture", () -> game.assetBytes("items", "m0res3:ruby", ".json"),
                bytes -> require(bytes.length > 10, "item definition empty"));
        ask("resource pack: the placeholder texture is loaded", () -> game.assetBytes("textures", "m0res3:block/ruby", ".png"),
                bytes -> require(bytes.length > 50, "texture empty"));
        ask("~remote editing: connect and copy the server's packs", me.m0dii.modules.datapack.RemoteDatapackGame::connect, g -> {
            remote = g;
            require(java.nio.file.Files.exists(g.datapacksDir().resolve("m0demo/pack.mcmeta")), "the pack was not copied down");
            require(g.remote(), "not remote");
        });
        ask("remote editing: an edited file goes up to the server", () -> {
            try {
                Path file = remote.datapacksDir().resolve("m0demo/data/m0demo/function/remote_edit.mcfunction");
                java.nio.file.Files.createDirectories(file.getParent());
                java.nio.file.Files.writeString(file, "say sent from the mirror\n");
            } catch (IOException e) {
                throw new AssertionError(e);
            }
            return remote.flush();
        }, note -> {
            try {
                require(java.nio.file.Files.readString(game.datapacksDir().resolve("m0demo/data/m0demo/function/remote_edit.mcfunction"))
                        .contains("sent from the mirror"), "the server did not get the file: " + note);
            } catch (IOException e) {
                throw new AssertionError(e);
            }
        });
        ask("remote editing: a change made on the server comes down", () -> {
            try {
                java.nio.file.Files.writeString(game.datapacksDir().resolve("m0demo/data/m0demo/function/remote_down.mcfunction"), "say from server\n");
            } catch (IOException e) {
                throw new AssertionError(e);
            }
            return remote.pull();
        }, summary -> require(java.nio.file.Files.exists(remote.datapacksDir().resolve("m0demo/data/m0demo/function/remote_down.mcfunction")),
                "not pulled: " + summary));
        ask("remote editing: commands are checked on the server", () -> remote.check(List.of("say hi", "sya hi")),
                errors -> require(errors.get(0) == null && errors.get(1) != null, "errors " + errors));
        ask("remote editing: commands run as you on the server", () -> remote.run(List.of("say remote works")),
                lines -> require(lines.stream().anyMatch(l -> l.contains("remote works")), "lines " + lines));
        ask("remote editing: the server's data files can be read", () -> remote.dataText("recipe", "minecraft:stick"),
                text -> require(text.contains("planks") || text.contains("bamboo"), "recipe text " + text));
        ask("remote editing: the game's codecs check JSON on the server", () -> remote.validate("recipe/x.json",
                "{\"type\":\"minecraft:crafting_shaped\",\"pattern\":[\"#\"],\"key\":{\"#\":\"minecraft:stick\"}}"),
                problems -> require(!problems.isEmpty(), "a recipe without a result was accepted"));
        ask("remote editing: scores and profiling come from the server", () -> {
            return remote.run(List.of("scoreboard objectives add remotetest dummy", "scoreboard players set @s remotetest 7"))
                    .thenCompose(feedback -> remote.scoreboard());
        }, views -> require(views.stream().anyMatch(v -> v.name().equals("remotetest") && v.scores().containsValue(7)), "views " + views));
        ask("remote editing: the selector explanation is evaluated on the server", () -> remote.xray("@e[type=minecraft:pig,distance=..10]"),
                lines -> require(!lines.isEmpty() && lines.getFirst().contains("matches"), "lines " + lines));
        run("remote editing: clean up", () -> {
            try {
                remote.xrayOff();
                server("scoreboard objectives remove remotetest");
                java.nio.file.Files.deleteIfExists(game.datapacksDir().resolve("m0demo/data/m0demo/function/remote_edit.mcfunction"));
                java.nio.file.Files.deleteIfExists(game.datapacksDir().resolve("m0demo/data/m0demo/function/remote_down.mcfunction"));
            } catch (IOException e) {
                throw new AssertionError(e);
            }
        });
        ask("dialog designer: every dialog template passes the game's own codec", () -> {
            CompletableFuture<List<String>> all = CompletableFuture.completedFuture(new java.util.ArrayList<>());
            for (PackTemplates.Template template : PackTemplates.all()) {
                if (!template.id().startsWith("dialog_")) {
                    continue;
                }
                for (var file : template.files("m0demo", "menu").entrySet()) {
                    if (file.getKey().matches("data/[^/]+/dialog/.*")) {
                        String relative = file.getKey().substring(file.getKey().indexOf("/dialog/") + 1);
                        all = all.thenCompose(list -> game.validate(relative, file.getValue()).thenApply(problems -> {
                            problems.forEach(p -> list.add(template.id() + ": " + p));
                            return list;
                        }));
                    }
                }
            }
            return all;
        }, problems -> require(problems.isEmpty(), "dialogs rejected: " + problems));
        ask("dialog designer: every kind of dialog, input, body and action is accepted", () -> game.validate("dialog/all.json", """
                {"type":"minecraft:multi_action","title":{"text":"All","color":"gold"},"external_title":"Menu","can_close_with_escape":true,
                 "pause":false,"after_action":"none","columns":2,
                 "body":[{"type":"minecraft:plain_message","contents":"Hi","width":150},
                         {"type":"minecraft:item","item":{"id":"minecraft:diamond","count":2},"description":"Shiny","show_decorations":true,"width":16,"height":16}],
                 "inputs":[{"type":"minecraft:text","key":"a","label":"A","initial":"x","max_length":20,"width":180,"multiline":{"max_lines":3}},
                           {"type":"minecraft:boolean","key":"b","label":"B","initial":true,"on_true":"yes","on_false":"no"},
                           {"type":"minecraft:number_range","key":"c","label":"C","start":0,"end":10,"initial":5,"step":1},
                           {"type":"minecraft:single_option","key":"d","label":"D","options":[{"id":"x","display":"X","initial":true},{"id":"y","display":"Y"}]}],
                 "actions":[{"label":"Run","action":{"type":"minecraft:run_command","command":"say hi"}},
                            {"label":"Suggest","tooltip":"t","width":100,"action":{"type":"minecraft:suggest_command","command":"say "}},
                            {"label":"Url","action":{"type":"minecraft:open_url","url":"https://example.com"}},
                            {"label":"Copy","action":{"type":"minecraft:copy_to_clipboard","value":"text"}},
                            {"label":"Dyn","action":{"type":"minecraft:dynamic/run_command","template":"say $(a)"}},
                            {"label":"Custom","action":{"type":"minecraft:custom","id":"m0demo:thing"}}],
                 "exit_action":{"label":"Close"}}
                """), problems -> require(problems.isEmpty(), "rejected: " + problems));
        ask("dialog designer: the other dialog kinds are accepted", () -> game.validate("dialog/list.json",
                "{\"type\":\"minecraft:dialog_list\",\"title\":\"L\",\"dialogs\":[\"minecraft:custom_options\"],\"columns\":2,\"button_width\":120,\"exit_action\":{\"label\":\"Back\"}}"),
                problems -> require(problems.isEmpty(), "dialog_list rejected: " + problems));
        ask("dialog designer: Show in game sends a command the game parses", () -> {
            String json = PackTemplates.all().stream().filter(t -> t.id().equals("dialog_form")).findFirst().orElseThrow()
                    .files("m0demo", "form").get("data/m0demo/dialog/form.json");
            String snbt = me.m0dii.modules.datapack.DialogSnbt.of(com.google.gson.JsonParser.parseString(json));
            return game.check(List.of("dialog show @s " + snbt));
        }, errors -> require(errors.getFirst() == null, "the game rejected the command: " + errors.getFirst()));
        ask("showcase pack: every file passes the game's own codec", () -> {
            var packs = me.m0dii.modules.datapack.ShowcasePacks.build(game.packFormat()[0], game.packFormat()[1], 1, 0,
                    net.minecraft.SharedConstants.getCurrentVersion().dataVersion().version());
            CompletableFuture<List<String>> all = CompletableFuture.completedFuture(new java.util.ArrayList<>());
            for (var file : packs.datapack().entrySet()) {
                String path = file.getKey();
                if (!path.endsWith(".json") || !path.matches("data/[^/]+/[^/]+/.*") || path.startsWith("data/minecraft/tags/")
                        || path.matches("data/[^/]+/tags/.*")) {
                    continue;
                }
                String relative = path.substring(path.indexOf('/', 5) + 1);
                String text = new String(file.getValue(), java.nio.charset.StandardCharsets.UTF_8);
                all = all.thenCompose(list -> game.validate(relative, text).thenApply(problems -> {
                    // Tags and dialogs of the pack are not loaded in this world, so references to them are not known yet.
                    problems.stream().filter(p -> !p.contains("Missing tag") && !p.contains("from registry minecraft:dialog")
                            && !p.contains("Failed to parse either") && !p.contains("from registry minecraft:worldgen/template_pool")
                            && !p.contains("#showcase:")).forEach(p -> list.add(path + ": " + p));
                    return list;
                }));
            }
            return all;
        }, problems -> require(problems.isEmpty(), "rejected: " + String.join(" | ", problems)));
        ask("dialog designer: the game's codec does reject a broken dialog", () -> game.validate("dialog/bad.json",
                "{\"type\":\"minecraft:notice\"}"), problems -> require(!problems.isEmpty(), "a dialog with no title was accepted"));
        run("~glyph editor and dialog designer: open them", () -> {
            try {
                PackWorkspace resources = new PackWorkspace(game.resourcePacksDir());
                Path old = game.resourcePacksDir().resolve("m0res4");
                if (java.nio.file.Files.exists(old)) {
                    resources.delete(old);
                }
                int[] format = game.resourcePackFormat();
                Path pack = resources.createResourcePack("m0res4", "m0res4", "self test", format[0], format[1]);
                resources.apply(pack, PackTemplates.resourceTemplates().stream().filter(t -> t.id().equals("icon_font")).findFirst()
                        .orElseThrow().files("m0res4", "icons"));
                Path dialog = game.datapacksDir().resolve("m0demo/data/m0demo/dialog/dialog_form.json");
                SwingUtilities.invokeAndWait(() -> {
                    IdeWindow window = IdeWindow.show(game);
                    window.openFile(pack.resolve("assets/m0res4/font/icons.json"));
                    window.openFile(dialog);
                });
            } catch (Exception e) {
                throw new AssertionError(e);
            }
        });
        pause(60);
        run("dialog designer: snapshot", () -> {
            try {
                java.awt.image.BufferedImage[] image = new java.awt.image.BufferedImage[1];
                SwingUtilities.invokeAndWait(() -> image[0] = IdeWindow.show(game).snapshot());
                javax.imageio.ImageIO.write(image[0], "png", mc().gameDirectory.toPath().resolve("selftest-ide-dialog.png").toFile());
            } catch (Exception e) {
                throw new AssertionError(e);
            }
        });
        run("dialog designer: a dialog dressed with glyphs from a pack font", () -> {
            try {
                Path pretty = game.datapacksDir().resolve("m0demo/data/m0demo/dialog/pretty.json");
                java.nio.file.Files.createDirectories(pretty.getParent());
                java.nio.file.Files.writeString(pretty, """
                        {"type":"minecraft:multi_action",
                         "title":["",{"text":"\uE000","font":"m0res4:icons"},{"text":" Shop","color":"gold"}],
                         "columns":2,
                         "body":[{"type":"minecraft:plain_message","contents":["",{"text":"\uE001 ","font":"m0res4:icons"},"Pick something to buy"]}],
                         "actions":[{"label":["",{"text":"\uE002 ","font":"m0res4:icons"},"Swords"],"width":120},
                                    {"label":["",{"text":"\uE003 ","font":"m0res4:icons"},"Armor"],"width":120},
                                    {"label":["",{"text":"\uE004 ","font":"m0res4:icons"},"Food"],"width":120},
                                    {"label":["",{"text":"\uE005 ","font":"m0res4:icons"},"Tools"],"width":120}],
                         "exit_action":{"label":"Close","width":200}}
                        """);
                SwingUtilities.invokeAndWait(() -> IdeWindow.show(game).openFile(pretty));
            } catch (Exception e) {
                throw new AssertionError(e);
            }
        });
        // The preview asks the game for its fonts, so the game's thread has to be free to answer while it draws.
        pause(80);
        run("dialog designer: the glyph dialog snapshot", () -> {
            try {
                java.awt.image.BufferedImage[] image = new java.awt.image.BufferedImage[1];
                SwingUtilities.invokeAndWait(() -> image[0] = IdeWindow.show(game).snapshot());
                javax.imageio.ImageIO.write(image[0], "png", mc().gameDirectory.toPath().resolve("selftest-ide-dialog-pretty.png").toFile());
            } catch (Exception e) {
                throw new AssertionError(e);
            }
        });
        run("~dialog map: the showcase dialogs in a pack", () -> {
            try {
                var packs = me.m0dii.modules.datapack.ShowcasePacks.build(game.packFormat()[0], game.packFormat()[1], 1, 0,
                        net.minecraft.SharedConstants.getCurrentVersion().dataVersion().version());
                Path pack = game.datapacksDir().resolve("m0graph");
                for (var file : packs.datapack().entrySet()) {
                    if (file.getKey().equals("pack.mcmeta") || file.getKey().matches("data/showcase/dialog/.*")
                            || file.getKey().equals("data/minecraft/tags/dialog/pause_screen_additions.json")
                            || file.getKey().equals("data/minecraft/tags/dialog/quick_actions.json")) {
                        Path target = pack.resolve(file.getKey());
                        java.nio.file.Files.createDirectories(target.getParent());
                        java.nio.file.Files.write(target, file.getValue());
                    }
                }
                SwingUtilities.invokeAndWait(() -> IdeWindow.show(game).showBottomTab("Dialogs"));
            } catch (Exception e) {
                throw new AssertionError(e);
            }
        });
        pause(60);
        run("dialog map: snapshot", () -> {
            try {
                java.awt.image.BufferedImage[] image = new java.awt.image.BufferedImage[1];
                SwingUtilities.invokeAndWait(() -> image[0] = IdeWindow.show(game).snapshot());
                javax.imageio.ImageIO.write(image[0], "png", mc().gameDirectory.toPath().resolve("selftest-ide-dialog-map.png").toFile());
                new PackWorkspace(game.datapacksDir()).delete(game.datapacksDir().resolve("m0graph"));
            } catch (Exception e) {
                throw new AssertionError(e);
            }
        });
        run("glyph editor: snapshot", () -> {
            try {
                java.awt.image.BufferedImage[] image = new java.awt.image.BufferedImage[1];
                SwingUtilities.invokeAndWait(() -> {
                    IdeWindow window = IdeWindow.show(game);
                    window.openFile(game.resourcePacksDir().resolve("m0res4/assets/m0res4/font/icons.json"));
                });
                Thread.sleep(1500);
                SwingUtilities.invokeAndWait(() -> image[0] = IdeWindow.show(game).snapshot());
                javax.imageio.ImageIO.write(image[0], "png", mc().gameDirectory.toPath().resolve("selftest-ide-font.png").toFile());
            } catch (Exception e) {
                throw new AssertionError(e);
            }
        });
        // The designer's preview against the real thing: each dialog is drawn by us and then opened in the game.
        for (String[] sample : DIALOG_SAMPLES) {
            run("~dialog preview vs game: " + sample[0] + " (ours)", () -> {
                try {
                    var result = me.m0dii.modules.datapack.DialogRenderer.render(
                            com.google.gson.JsonParser.parseString(sample[1]).getAsJsonObject(), new RealAssets(), 427, 240, 2, null);
                    javax.imageio.ImageIO.write(result.image(), "png", mc().gameDirectory.toPath().resolve("selftest-dialog-" + sample[0] + "-ours.png").toFile());
                } catch (Exception e) {
                    throw new AssertionError(e);
                }
            });
            run("~dialog preview vs game: " + sample[0] + " (open)", () ->
                    server("dialog show @a " + me.m0dii.modules.datapack.DialogSnbt.of(com.google.gson.JsonParser.parseString(sample[1]))));
            pause(40);
            run("~dialog preview vs game: " + sample[0] + " (shot)", () -> SelfTest.shot("dialog-" + sample[0] + "-game"));
            run("~dialog preview vs game: " + sample[0] + " (close)", () -> {
                server("dialog clear @a");
                mc().gui.setScreen(null);
            });
            pause(10);
        }
        run("datapack editor: window snapshots", () -> {
            try {
                for (String tab : new String[]{"Registries", "Game Data"}) {
                    SwingUtilities.invokeAndWait(() -> IdeWindow.show(game).showBottomTab(tab));
                    Thread.sleep(1500);
                    java.awt.image.BufferedImage[] image = new java.awt.image.BufferedImage[1];
                    SwingUtilities.invokeAndWait(() -> image[0] = IdeWindow.show(game).snapshot());
                    javax.imageio.ImageIO.write(image[0], "png",
                            mc().gameDirectory.toPath().resolve("selftest-ide-" + tab.replace(' ', '-') + ".png").toFile());
                }
                SwingUtilities.invokeAndWait(() -> IdeWindow.show(game).close());
            } catch (Exception e) {
                throw new AssertionError(e);
            }
        });

        run("~spawn pigs", () -> {
            server("execute at @p run summon minecraft:pig ~3 ~ ~ {NoAI:1b,Tags:[\"m0near\"]}");
            server("execute at @p run summon minecraft:pig ~20 ~ ~ {NoAI:1b}");
        });
        pause(20);
        ask("selector xray: matches and explains", () -> game.xray("@e[type=minecraft:pig,tag=m0near,distance=..10]"),
                lines -> {
                    require(lines.getFirst().contains("matches 1 entity"), "first line: " + lines);
                    require(lines.stream().anyMatch(l -> l.contains("fails") && l.contains("tag=m0near")
                            && l.contains("distance=..10")), "far pig not explained: " + lines);
                });
        ask("selector xray: limit and volume", () -> game.xray("@e[type=minecraft:pig,dx=30,dy=3,dz=3,limit=1,sort=nearest]"),
                lines -> require(lines.stream().anyMatch(l -> l.contains("cut by limit/sort")), "lines: " + lines));
        ask("selector xray: reports a bad selector", () -> game.xray("@e[nonsense=1]"),
                lines -> require(lines.size() == 1 && !lines.getFirst().contains("matches"), "lines: " + lines));
        run("~xray camera", () -> mc().player.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES,
                mc().player.position().add(8, 1, 0)));
        pause(30);
        run("~xray shot", () -> SelfTest.shot("selector-xray"));
        run("selector xray: switches off", () -> {
            SelectorXrayModule.INSTANCE.setEnabled(false);
            server("kill @e[type=minecraft:pig]");
        });
    }
}
