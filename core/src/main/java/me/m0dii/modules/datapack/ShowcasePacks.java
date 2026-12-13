package me.m0dii.modules.datapack;

import me.m0dii.modules.datapack.nbt.NbtIo;
import me.m0dii.modules.datapack.nbt.Tag;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * A datapack and a resource pack that use every part of the editor, for the debug map and for trying things out:
 * functions with macros and schedules, recipes, loot, predicates, dialogs that open each other (with glyph icons),
 * a jigsaw set to assemble, custom blocks, items, fonts and a few deliberate mistakes for the Problems and
 * Check Assets panels. Everything lives under the namespace {@code showcase}.
 */
public final class ShowcasePacks {
    public static final String NAME = "m0_editor_showcase";

    /** File contents by path inside each pack. */
    public record Packs(Map<String, byte[]> datapack, Map<String, byte[]> resourcePack) {
    }

    private ShowcasePacks() {
    }

    public static Packs build(int dataFormat, int dataMinor, int resourceFormat, int resourceMinor, int dataVersion) {
        Map<String, byte[]> data = new LinkedHashMap<>();
        Map<String, byte[]> assets = new LinkedHashMap<>();
        datapack(data, dataFormat, dataMinor, dataVersion);
        resourcePack(assets, resourceFormat, resourceMinor);
        return new Packs(data, assets);
    }

    private static void text(Map<String, byte[]> files, String path, String text) {
        files.put(path, text.getBytes(StandardCharsets.UTF_8));
    }

    // ---- the datapack ----

    private static void datapack(Map<String, byte[]> files, int format, int minor, int dataVersion) {
        text(files, "pack.mcmeta", PackTemplates.packMeta("Editor showcase: every feature of the datapack editor", format, minor));
        text(files, "README.md", """
                # Editor showcase (datapack)

                Open the editor with /packide and look at these:

                * **function/welcome** and the other functions: highlighting, completion (Ctrl+Space), Ctrl+Enter runs a line,
                  the Snippets menu, macros, schedule loops. `examples/broken` is wrong on purpose (and kept out of the function folder, where it would stop the pack loading): see the Problems tab.
                * **function/selectors**: put the caret on a selector and press Ctrl+E to draw it in the world.
                * **function/scores** and **tick**: the Profile and Scores tabs, with Track changes on.
                * **recipe/**: the recipe form with a crafting grid; the result shows a custom model through item_model.
                * **tags/**, **loot_table/**, **advancement/**, **predicate/**, **item_modifier/**: forms checked by the game's own codecs.
                * **dialog/**: the dialog designer. main_menu opens settings, shop (a list), form, about and a confirmation.
                  Open the Dialogs tab at the bottom for the map of which opens which. The Esc menu has a Showcase button.
                * **worldgen/template_pool/start**: "Assemble from this pool" builds a little dungeon from the pieces in structure/.
                """);

        text(files, "data/showcase/function/welcome.mcfunction", """
                # Showcase: a function with comments, commands, selectors and a macro call.
                # Ctrl+Space completes, Ctrl+Enter runs the line you are on, F5 reloads.
                say Welcome to the editor showcase
                tellraw @a [{"text":"Try ","color":"gray"},{"text":"/function showcase:macro/greet","color":"gold"}]
                execute as @a at @s run particle minecraft:happy_villager ~ ~1 ~ 0.3 0.3 0.3 0 12
                function showcase:macro/greet {name:"Steve"}
                """);
        text(files, "data/showcase/function/macro/greet.mcfunction", """
                # Lines that start with $ are macros; $(name) is filled in by the caller.
                $say Hello $(name), this is a macro line
                $title @a actionbar {"text":"Hi $(name)","color":"aqua"}
                """);
        text(files, "data/showcase/function/scores.mcfunction", """
                # Open the Scores tab and turn on Track changes: every line below shows up with the function and line that made it.
                scoreboard objectives add showcase_points dummy {"text":"Points","color":"gold"}
                scoreboard objectives add showcase_deaths deathCount
                scoreboard players set @a showcase_points 10
                scoreboard players add @a showcase_points 5
                scoreboard players remove @a showcase_points 3
                scoreboard players operation @a showcase_points *= #double showcase_points
                """);
        text(files, "data/showcase/function/tick.mcfunction", """
                # Runs every tick (see tags/function/tick.json). The Profile tab shows what it costs.
                scoreboard players add #ticks showcase_points 1
                execute if score #ticks showcase_points matches 200.. run function showcase:every_10s
                execute as @a[tag=showcase_hot] at @s run particle minecraft:flame ~ ~0.2 ~ 0.2 0.1 0.2 0.01 2
                """);
        text(files, "data/showcase/function/every_10s.mcfunction", """
                # A schedule loop: this function runs again by itself.
                scoreboard players set #ticks showcase_points 0
                say Ten seconds passed
                schedule function showcase:every_10s 200t
                """);
        text(files, "data/showcase/function/selectors.mcfunction", """
                # Put the caret on a selector and press Ctrl+E: the game draws what it matches, and says why the others do not.
                execute as @e[type=minecraft:zombie,distance=..16,limit=3,sort=nearest] run say matched
                execute as @e[type=minecraft:item,nbt={Item:{id:"minecraft:diamond"}}] run say a diamond on the ground
                kill @e[type=minecraft:armor_stand,tag=showcase,dx=10,dy=4,dz=10]
                """);
        text(files, "data/showcase/function/give_gems.mcfunction", """
                # Custom models without a mod: the resource pack defines item_model, the item says which to use.
                # Use an item that cannot be placed (paper, stick): a block item such as stone would place plain stone.
                give @s minecraft:paper[minecraft:item_model="showcase:ruby_gem",minecraft:item_name={text:"Ruby Gem",color:"red"}] 3
                give @s minecraft:stick[minecraft:item_model="showcase:ruby_rod",minecraft:item_name={text:"Ruby Rod"}]
                give @s minecraft:paper[minecraft:item_model="showcase:ruby_crate",minecraft:item_name={text:"Ruby Crate"}]
                """);
        text(files, "data/showcase/function/dialogs/open_main.mcfunction", "dialog show @s showcase:main_menu\n");
        text(files, "data/showcase/examples/broken.mcfunction", """
                # Wrong on purpose, so the Problems tab has something to show. It lives outside the function folder
                # because a function with a mistake stops the game from loading the whole datapack.
                sya hello
                execute as @a run
                give @s minecraft:diamond_sword[unknown_component=1]
                tp @s ~ ~ ~ 1 2 3 4
                """);
        text(files, "data/minecraft/tags/function/load.json", "{\"values\":[\"showcase:scores\"]}\n");
        text(files, "data/minecraft/tags/function/tick.json", "{\"values\":[\"showcase:tick\"]}\n");
        text(files, "data/showcase/tags/item/gems.json", "{\"values\":[\"minecraft:diamond\",\"minecraft:emerald\",\"minecraft:amethyst_shard\",\"#showcase:rubies\"]}\n");
        text(files, "data/showcase/tags/item/rubies.json", "{\"values\":[\"minecraft:redstone\",{\"id\":\"minecraft:red_dye\",\"required\":false}]}\n");
        text(files, "data/showcase/tags/block/glowing.json", "{\"replace\":false,\"values\":[\"minecraft:glowstone\",\"minecraft:sea_lantern\",\"minecraft:shroomlight\"]}\n");

        text(files, "data/showcase/recipe/ruby_gem.json", """
                {
                  "type":"minecraft:crafting_shaped",
                  "category":"misc",
                  "pattern":["RRR","RDR","RRR"],
                  "key":{"R":"minecraft:redstone","D":"minecraft:diamond"},
                  "result":{"id":"minecraft:paper","count":1,"components":{"minecraft:item_model":"showcase:ruby_gem","minecraft:item_name":{"text":"Ruby Gem","color":"red"}}}
                }
                """);
        text(files, "data/showcase/recipe/gem_dust.json", """
                {
                  "type":"minecraft:crafting_shapeless",
                  "category":"misc",
                  "ingredients":["#showcase:gems","minecraft:flint"],
                  "result":{"id":"minecraft:glowstone_dust","count":2}
                }
                """);
        text(files, "data/showcase/recipe/baked_ruby.json", """
                {
                  "type":"minecraft:smelting",
                  "category":"misc",
                  "ingredient":"minecraft:redstone_block",
                  "result":{"id":"minecraft:redstone","count":9},
                  "experience":0.7,
                  "cookingtime":200
                }
                """);
        text(files, "data/showcase/loot_table/chests/treasure.json", """
                {
                  "type":"minecraft:chest",
                  "pools":[
                    {"rolls":{"type":"minecraft:uniform","min":2,"max":4},
                     "entries":[
                       {"type":"minecraft:item","name":"minecraft:diamond","weight":2,"functions":[{"function":"minecraft:set_count","count":{"type":"minecraft:uniform","min":1,"max":3}}]},
                       {"type":"minecraft:item","name":"minecraft:emerald","weight":5,"functions":[{"function":"minecraft:set_count","count":{"type":"minecraft:uniform","min":1,"max":6}}]},
                       {"type":"minecraft:item","name":"minecraft:redstone","weight":10,"functions":[{"function":"minecraft:set_count","count":{"type":"minecraft:uniform","min":4,"max":12}}]}
                     ]}
                  ]
                }
                """);
        text(files, "data/showcase/advancement/root.json", """
                {
                  "display":{"title":{"text":"Showcase","color":"gold"},"description":"Everything the editor can do","icon":{"id":"minecraft:diamond"},
                             "background":"minecraft:gui/advancements/backgrounds/stone","show_toast":true,"announce_to_chat":false},
                  "criteria":{"tick":{"trigger":"minecraft:tick"}}
                }
                """);
        text(files, "data/showcase/advancement/found_diamond.json", """
                {
                  "parent":"showcase:root",
                  "display":{"title":"Shiny","description":"Pick up a diamond","icon":{"id":"minecraft:diamond"},"frame":"goal"},
                  "criteria":{"diamond":{"trigger":"minecraft:inventory_changed","conditions":{"items":[{"items":"minecraft:diamond"}]}}},
                  "rewards":{"function":"showcase:give_gems"}
                }
                """);
        text(files, "data/showcase/predicate/is_night.json", """
                {"type":"minecraft:time_check","clock":"minecraft:overworld","value":{"min":13000,"max":23000},"period":24000}
                """);
        text(files, "data/showcase/item_modifier/ruby_name.json", """
                {"type":"minecraft:set_name","name":{"text":"Ruby","color":"red","italic":false},"target":"item_name"}
                """);

        dialogs(files);
        jigsaw(files, dataVersion);
    }

    private static final String GLYPH_ICONS = "\"font\":\"showcase:icons\"";

    /** A text array that shows one glyph, then plain words; the empty first entry keeps the glyph's font off the words. */
    private static String withIcon(String glyph, String words) {
        // The space goes with the words: the icon font has no space glyph, so a space inside it draws as a box.
        return "[\"\",{\"text\":\"" + glyph + "\"," + GLYPH_ICONS + "},\" " + words + "\"]";
    }

    private static void dialogs(Map<String, byte[]> files) {
        text(files, "data/showcase/dialog/main_menu.json", """
                {
                  "type":"minecraft:multi_action",
                  "title":["",{"text":"\\uE000","font":"showcase:icons"},{"text":" Showcase","color":"gold"}],
                  "can_close_with_escape":true,
                  "columns":2,
                  "body":[
                    {"type":"minecraft:plain_message","contents":"Pick where to go. Every button here opens another dialog, so the map in the Dialogs tab has something to draw.","width":260},
                    {"type":"minecraft:item","item":{"id":"minecraft:diamond","count":1},"description":{"text":"A diamond for good luck","color":"aqua"}}
                  ],
                  "actions":[
                    {"label":%s,"width":120,"action":{"type":"minecraft:show_dialog","dialog":"showcase:settings"}},
                    {"label":%s,"width":120,"action":{"type":"minecraft:show_dialog","dialog":"showcase:shop"}},
                    {"label":%s,"width":120,"action":{"type":"minecraft:show_dialog","dialog":"showcase:form"}},
                    {"label":%s,"width":120,"action":{"type":"minecraft:show_dialog","dialog":"showcase:about"}},
                    {"label":%s,"width":250,"action":{"type":"minecraft:show_dialog","dialog":"showcase:canvas_demo"}},
                    {"label":%s,"width":250,"tooltip":"Asks first","action":{"type":"minecraft:show_dialog","dialog":"showcase:confirm"}}
                  ],
                  "exit_action":{"label":"Close","width":200}
                }
                """.formatted(withIcon("\\uE001", "Settings"), withIcon("\\uE002", "Shop"), withIcon("\\uE003", "Form"),
                withIcon("\\uE004", "About"), "\"Glyph UI demo\"", withIcon("\\uE005", "Reset everything")));
        ShowcaseGlyphs.dialogs().forEach((file, json) -> text(files, "data/showcase/dialog/" + file + ".json", json));
        text(files, "data/showcase/dialog/settings.json", """
                {
                  "type":"minecraft:multi_action",
                  "title":"Settings",
                  "inputs":[
                    {"type":"minecraft:boolean","key":"music","label":"Music","initial":true,"on_true":"on","on_false":"off"},
                    {"type":"minecraft:number_range","key":"volume","label":"Volume","start":0,"end":100,"initial":70,"step":5},
                    {"type":"minecraft:single_option","key":"theme","label":"Theme","options":[
                      {"id":"dark","display":"Dark","initial":true},{"id":"light","display":"Light"},{"id":"ruby","display":{"text":"Ruby","color":"red"}}]}
                  ],
                  "actions":[
                    {"label":{"text":"Apply","color":"green"},"action":{"type":"minecraft:dynamic/run_command","template":"say music $(music), volume $(volume), theme $(theme)"}}
                  ],
                  "exit_action":{"label":"Back","action":{"type":"minecraft:show_dialog","dialog":"showcase:main_menu"}}
                }
                """);
        text(files, "data/showcase/dialog/shop.json", """
                {
                  "type":"minecraft:dialog_list",
                  "title":"Shop",
                  "dialogs":["showcase:shop/weapons","showcase:shop/armor","showcase:shop/tools"],
                  "columns":2,
                  "button_width":120,
                  "exit_action":{"label":"Back","action":{"type":"minecraft:show_dialog","dialog":"showcase:main_menu"}}
                }
                """);
        text(files, "data/showcase/dialog/shop/weapons.json", """
                {
                  "type":"minecraft:multi_action",
                  "title":["",{"text":"\\uE002","font":"showcase:icons"}," Weapons"],
                  "body":[{"type":"minecraft:plain_message","contents":"Free today."}],
                  "actions":[
                    {"label":"Sword","action":{"type":"minecraft:run_command","command":"give @s minecraft:iron_sword"}},
                    {"label":"Bow","action":{"type":"minecraft:run_command","command":"give @s minecraft:bow"}},
                    {"label":"Ruby rod","tooltip":"A custom model","action":{"type":"minecraft:run_command","command":"function showcase:give_gems"}}
                  ],
                  "exit_action":{"label":"Back","action":{"type":"minecraft:show_dialog","dialog":"showcase:shop"}}
                }
                """);
        text(files, "data/showcase/dialog/shop/armor.json", """
                {"type":"minecraft:notice","title":"Armor","body":[{"type":"minecraft:plain_message","contents":"Sold out. Come back tomorrow."}],
                 "action":{"label":"Back","action":{"type":"minecraft:show_dialog","dialog":"showcase:shop"}}}
                """);
        text(files, "data/showcase/dialog/shop/tools.json", """
                {"type":"minecraft:notice","title":"Tools","body":[{"type":"minecraft:item","item":{"id":"minecraft:diamond_pickaxe","count":1},"description":"Efficiency V, 3 emeralds"}],
                 "action":{"label":"Back","action":{"type":"minecraft:show_dialog","dialog":"showcase:shop"}}}
                """);
        text(files, "data/showcase/dialog/form.json", """
                {
                  "type":"minecraft:multi_action",
                  "title":"Say something",
                  "inputs":[
                    {"type":"minecraft:text","key":"words","label":"What to say","initial":"Hello","max_length":60,"width":240},
                    {"type":"minecraft:boolean","key":"loud","label":"Loud","initial":false,"on_true":"!","on_false":"."}
                  ],
                  "actions":[
                    {"label":"Say it","action":{"type":"minecraft:dynamic/run_command","template":"say $(words)$(loud)"}}
                  ],
                  "exit_action":{"label":"Back","action":{"type":"minecraft:show_dialog","dialog":"showcase:main_menu"}}
                }
                """);
        text(files, "data/showcase/dialog/about.json", """
                {
                  "type":"minecraft:notice",
                  "title":{"text":"About","color":"light_purple"},
                  "body":[
                    {"type":"minecraft:plain_message","contents":["",{"text":"This dialog is a ","color":"gray"},{"text":"notice","bold":true},{"text":": a message and one button.","color":"gray"}],"width":220},
                    {"type":"minecraft:item","item":{"id":"minecraft:book","count":1}}
                  ],
                  "action":{"label":"Back","action":{"type":"minecraft:show_dialog","dialog":"showcase:main_menu"}}
                }
                """);
        text(files, "data/showcase/dialog/confirm.json", """
                {
                  "type":"minecraft:confirmation",
                  "title":"Are you sure?",
                  "body":[{"type":"minecraft:plain_message","contents":"Your points will be set back to zero."}],
                  "yes":{"label":{"text":"Yes","color":"green"},"action":{"type":"minecraft:run_command","command":"scoreboard players set @s showcase_points 0"}},
                  "no":{"label":{"text":"No","color":"red"},"action":{"type":"minecraft:show_dialog","dialog":"showcase:main_menu"}}
                }
                """);
        text(files, "data/minecraft/tags/dialog/pause_screen_additions.json", "{\"values\":[\"showcase:main_menu\"]}\n");
        text(files, "data/minecraft/tags/dialog/quick_actions.json", "{\"values\":[\"showcase:shop\"]}\n");
    }

    // ---- a small jigsaw dungeon ----

    private static void jigsaw(Map<String, byte[]> files, int dataVersion) {
        text(files, "data/showcase/worldgen/template_pool/start.json", """
                {"fallback":"minecraft:empty","elements":[
                  {"weight":1,"element":{"element_type":"minecraft:single_pool_element","location":"showcase:hall","projection":"rigid","processors":"minecraft:empty"}}]}
                """);
        text(files, "data/showcase/worldgen/template_pool/corridors.json", """
                {"fallback":"showcase:caps","elements":[
                  {"weight":4,"element":{"element_type":"minecraft:single_pool_element","location":"showcase:corridor","projection":"rigid","processors":"minecraft:empty"}},
                  {"weight":1,"element":{"element_type":"minecraft:single_pool_element","location":"showcase:cap","projection":"rigid","processors":"minecraft:empty"}}]}
                """);
        text(files, "data/showcase/worldgen/template_pool/caps.json", """
                {"fallback":"minecraft:empty","elements":[
                  {"weight":1,"element":{"element_type":"minecraft:single_pool_element","location":"showcase:cap","projection":"rigid","processors":"minecraft:empty"}}]}
                """);
        text(files, "data/showcase/worldgen/template_pool/rooms.json", """
                {"fallback":"showcase:caps","elements":[
                  {"weight":1,"element":{"element_type":"minecraft:single_pool_element","location":"showcase:hall","projection":"rigid","processors":"minecraft:empty"}}]}
                """);
        try {
            files.put("data/showcase/structure/hall.nbt", hall(dataVersion));
            files.put("data/showcase/structure/corridor.nbt", corridor(dataVersion));
            files.put("data/showcase/structure/cap.nbt", cap(dataVersion));
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Collects blocks and writes them the way a structure block saves them. */
    private static final class Builder {
        private final Map<String, Integer> palette = new LinkedHashMap<>();
        private final List<Tag> blocks = new ArrayList<>();
        private final int sx;
        private final int sy;
        private final int sz;

        Builder(int sx, int sy, int sz) {
            this.sx = sx;
            this.sy = sy;
            this.sz = sz;
        }

        private int state(String id, String property, String value) {
            String key = property == null ? id : id + "[" + property + "=" + value + "]";
            return palette.computeIfAbsent(key, k -> palette.size());
        }

        void block(int x, int y, int z, String id) {
            add(x, y, z, state(id, null, null), null);
        }

        /** A jigsaw block facing {@code front}; the piece that connects here is asked for from {@code pool}. */
        void jigsaw(int x, int y, int z, String front, String name, String target, String pool) {
            Tag nbt = Tag.compound();
            nbt.map().put("id", Tag.ofString("minecraft:jigsaw"));
            nbt.map().put("name", Tag.ofString(name));
            nbt.map().put("target", Tag.ofString(target));
            nbt.map().put("pool", Tag.ofString(pool));
            nbt.map().put("joint", Tag.ofString("rollable"));
            nbt.map().put("final_state", Tag.ofString("minecraft:stone_bricks"));
            add(x, y, z, state("minecraft:jigsaw", "orientation", front + "_up"), nbt);
        }

        private void add(int x, int y, int z, int state, Tag nbt) {
            Tag block = Tag.compound();
            Tag pos = Tag.list(Tag.Type.INT);
            pos.items().add(Tag.ofInt(x));
            pos.items().add(Tag.ofInt(y));
            pos.items().add(Tag.ofInt(z));
            block.map().put("pos", pos);
            block.map().put("state", Tag.ofInt(state));
            if (nbt != null) {
                block.map().put("nbt", nbt);
            }
            blocks.add(block);
        }

        byte[] bytes(int dataVersion) throws IOException {
            Tag root = Tag.compound();
            root.map().put("DataVersion", Tag.ofInt(dataVersion));
            Tag size = Tag.list(Tag.Type.INT);
            size.items().add(Tag.ofInt(sx));
            size.items().add(Tag.ofInt(sy));
            size.items().add(Tag.ofInt(sz));
            root.map().put("size", size);
            Tag paletteTag = Tag.list(Tag.Type.COMPOUND);
            palette.keySet().forEach(key -> {
                Tag entry = Tag.compound();
                int bracket = key.indexOf('[');
                entry.map().put("id", Tag.ofString(bracket < 0 ? key : key.substring(0, bracket)));
                if (bracket >= 0) {
                    String[] pair = key.substring(bracket + 1, key.length() - 1).split("=");
                    Tag properties = Tag.compound();
                    properties.map().put(pair[0], Tag.ofString(pair[1]));
                    entry.map().put("properties", properties);
                }
                paletteTag.items().add(entry);
            });
            root.map().put("palette", paletteTag);
            Tag blockList = Tag.list(Tag.Type.COMPOUND);
            blocks.forEach(blockList.items()::add);
            root.map().put("blocks", blockList);
            root.map().put("entities", Tag.list(Tag.Type.COMPOUND));
            return NbtIo.write(new NbtIo.File("", root, true));
        }
    }

    /** A 7 by 5 by 7 room with a door in each wall. */
    private static byte[] hall(int dataVersion) throws IOException {
        Builder b = new Builder(7, 5, 7);
        for (int x = 0; x < 7; x++) {
            for (int z = 0; z < 7; z++) {
                b.block(x, 0, z, x == 3 && z == 3 ? "minecraft:sea_lantern" : "minecraft:stone_bricks");
                b.block(x, 4, z, "minecraft:stone_bricks");
                boolean wall = x == 0 || x == 6 || z == 0 || z == 6;
                for (int y = 1; y <= 3 && wall; y++) {
                    boolean door = y <= 2 && (x == 3 || z == 3) && (x == 0 || x == 6 || z == 0 || z == 6);
                    if (!door) {
                        b.block(x, y, z, y == 2 && (x + z) % 3 == 0 ? "minecraft:mossy_stone_bricks" : "minecraft:stone_bricks");
                    }
                }
            }
        }
        b.jigsaw(3, 1, 0, "north", "showcase:door", "showcase:door", "showcase:corridors");
        b.jigsaw(3, 1, 6, "south", "showcase:door", "showcase:door", "showcase:corridors");
        b.jigsaw(0, 1, 3, "west", "showcase:door", "showcase:door", "showcase:corridors");
        b.jigsaw(6, 1, 3, "east", "showcase:door", "showcase:door", "showcase:corridors");
        return b.bytes(dataVersion);
    }

    /** A 3 wide, 5 long tunnel with a way in at the south end and on at the north end. */
    private static byte[] corridor(int dataVersion) throws IOException {
        Builder b = new Builder(3, 4, 5);
        for (int x = 0; x < 3; x++) {
            for (int z = 0; z < 5; z++) {
                b.block(x, 0, z, "minecraft:cobblestone");
                b.block(x, 3, z, "minecraft:stone_bricks");
                if (x != 1) {
                    for (int y = 1; y <= 2; y++) {
                        b.block(x, y, z, "minecraft:stone_bricks");
                    }
                }
            }
        }
        b.jigsaw(1, 1, 0, "north", "showcase:door", "showcase:door", "showcase:rooms");
        b.jigsaw(1, 1, 4, "south", "showcase:door", "showcase:door", "showcase:corridors");
        return b.bytes(dataVersion);
    }

    /** A wall that closes a doorway. */
    private static byte[] cap(int dataVersion) throws IOException {
        Builder b = new Builder(3, 4, 1);
        for (int x = 0; x < 3; x++) {
            for (int y = 0; y < 4; y++) {
                if (!(x == 1 && y == 1)) {
                    b.block(x, y, 0, "minecraft:stone_bricks");
                }
            }
        }
        b.jigsaw(1, 1, 0, "south", "showcase:door", "showcase:door", "minecraft:empty");
        return b.bytes(dataVersion);
    }

    // ---- the resource pack ----

    private static void resourcePack(Map<String, byte[]> files, int format, int minor) {
        text(files, "pack.mcmeta", PackTemplates.packMeta("Editor showcase: custom blocks, items and glyph fonts", format, minor));
        text(files, "README.md", """
                # Editor showcase (resource pack)

                Turn this pack on (Options, Resource Packs, or the "Turn on this resource pack" button in Try in game).

                * **models/**: the 3D preview above the form. Drag a texture from the tree onto a model to set one of its variables.
                * **textures/**: the pixel editor. Shift+click draws a line from the last pixel. `ruby_ore.png` is a good one to paint.
                * **font/icons** and **font/banner**: the glyph editor. Click a glyph to get the commands for the sidebar, TAB list,
                  boss bar and more. The dialogs in the datapack use these glyphs.
                * **items/**: right-click an item definition, Try in game, to give yourself the custom item or put it on the ground.
                * **models/block/broken_example.json** points at things that do not exist: use Check Assets to see them listed.
                """);
        String[][] made = {
                {"simple_block", "ruby_ore"}, {"orientable_block", "ruby_furnace"}, {"slab_block", "ruby_slab"},
                {"stairs_block", "ruby_stairs"}, {"cross_plant", "ruby_flower"}, {"carpet_block", "ruby_carpet"},
                {"six_faces_block", "ruby_compass"}, {"simple_item", "ruby_gem"}, {"handheld_item", "ruby_sword"},
                {"rod_item", "ruby_rod"}, {"layered_item", "ruby_potion"}, {"cube_item", "ruby_cube"},
                {"custom_3d_item", "ruby_crate"}, {"icon_font", "icons"}, {"banner_font", "banner"}};
        Map<String, String> lang = new LinkedHashMap<>();
        for (String[] item : made) {
            PackTemplates.Template template = PackTemplates.resourceTemplates().stream().filter(t -> t.id().equals(item[0])).findFirst().orElseThrow();
            for (Map.Entry<String, String> file : template.files("showcase", item[1]).entrySet()) {
                if (file.getKey().endsWith("/lang/en_us.json")) {
                    com.google.gson.JsonParser.parseString(file.getValue()).getAsJsonObject().entrySet()
                            .forEach(e -> lang.put(e.getKey(), e.getValue().getAsString()));
                } else if (file.getValue().startsWith(PackTemplates.BINARY)) {
                    files.put(file.getKey(), Base64.getDecoder().decode(file.getValue().substring(PackTemplates.BINARY.length())));
                } else {
                    text(files, file.getKey(), file.getValue());
                }
            }
        }
        // A font of pixel-art UI pieces (panel, tabs, toggles, slider) that the "Glyph UI demo" dialog stacks into a screen.
        var canvasGlyphs = ShowcaseGlyphs.all();
        text(files, "assets/showcase/font/canvas.json", ShowcaseGlyphs.fontJson(canvasGlyphs));
        for (var glyph : canvasGlyphs) {
            files.put("assets/showcase/" + ShowcaseGlyphs.texturePath(glyph), ShowcaseGlyphs.png(glyph.image()));
        }
        com.google.gson.JsonObject langJson = new com.google.gson.JsonObject();
        lang.forEach(langJson::addProperty);
        text(files, "assets/showcase/lang/en_us.json", new com.google.gson.GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create().toJson(langJson) + "\n");
        // Points at things that are not there, for Check Assets.
        text(files, "assets/showcase/models/block/broken_example.json",
                "{\"parent\":\"showcase:block/not_here\",\"textures\":{\"all\":\"showcase:block/missing_texture\",\"side\":\"#nowhere\"}}\n");
    }
}
