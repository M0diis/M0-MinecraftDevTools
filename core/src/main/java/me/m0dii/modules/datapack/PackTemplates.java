package me.m0dii.modules.datapack;

import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Starting points for common datapack content. Paths are relative to the pack folder. */
public final class PackTemplates {

    public record Template(String id, String title, String description, Map<String, String> sources) {
        /** The files with the namespace and name filled in. */
        public Map<String, String> files(String namespace, String name) {
            Map<String, String> files = new LinkedHashMap<>();
            sources.forEach((path, text) -> files.put(fill(path, namespace, name), fill(text, namespace, name)));
            // Models name textures; give each one a stand-in picture so the new block or item shows something real.
            String modelText = String.join("\n", sources.entrySet().stream()
                    .filter(e -> e.getKey().contains("/models/")).map(Map.Entry::getValue).toList());
            boolean cross = modelText.contains("minecraft:block/cross");
            java.util.regex.Matcher m = TEXTURE_REF.matcher(modelText);
            while (m.find()) {
                String kind = m.group(1);
                String texture = fill(m.group(2), namespace, name);
                String path = "assets/" + namespace + "/textures/" + kind + "/" + texture + ".png";
                boolean face = texture.matches(".*_(north|south|east|west|front|back)$");
                String variant = cross && kind.equals("block") ? "plant"
                        : texture.endsWith("_overlay") ? "overlay"
                        : texture.endsWith("_top") ? "top" : texture.endsWith("_bottom") ? "bottom"
                        : face ? "face" : texture.endsWith("_side") ? "side" : kind.equals("block") ? "side" : "";
                files.putIfAbsent(path, BINARY + java.util.Base64.getEncoder().encodeToString(
                        PlaceholderTexture.png(variant.equals("face") ? texture : name, kind.equals("item"), variant)));
            }
            // Fonts name sheets and banners; give them stand-in pictures too.
            String fontText = String.join("\n", sources.entrySet().stream()
                    .filter(e -> e.getKey().contains("/font/")).map(Map.Entry::getValue).toList());
            java.util.regex.Matcher fonts = FONT_TEXTURE.matcher(fontText);
            while (fonts.find()) {
                String texture = fill(fonts.group(1), namespace, name);
                files.putIfAbsent("assets/" + namespace + "/textures/" + texture + ".png", BINARY + java.util.Base64.getEncoder()
                        .encodeToString(PlaceholderTexture.png(name, false, texture.endsWith("_banner") ? "banner" : "sheet")));
            }
            return files;
        }

        @Override
        public String toString() {
            return title;
        }
    }

    /** Marks a file value that is base64 picture data rather than text. */
    public static final String BINARY = "base64:";

    private static final java.util.regex.Pattern TEXTURE_REF =
            java.util.regex.Pattern.compile("\"\\{ns\\}:(block|item)/([^\"]+)\"");

    private static final java.util.regex.Pattern FONT_TEXTURE =
            java.util.regex.Pattern.compile("\"\\{ns\\}:(font/[^\"]+)\\.png\"");

    private PackTemplates() {
    }

    public static String packMeta(String description, int format, int minorFormat) {
        JsonObject pack = new JsonObject();
        pack.addProperty("description", description == null ? "" : description);
        JsonArray version = new JsonArray();
        version.add(format);
        version.add(minorFormat);
        pack.add("min_format", version);
        pack.add("max_format", version.deepCopy());
        JsonObject root = new JsonObject();
        root.add("pack", pack);
        return new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create().toJson(root) + "\n";
    }

    /** Appends the values of {@code addition} that {@code existing} does not already list. */
    public static String mergeTag(String existing, String addition) {
        try {
            JsonObject base = JsonParser.parseString(existing).getAsJsonObject();
            JsonArray values = base.has("values") ? base.getAsJsonArray("values") : new JsonArray();
            for (JsonElement value : JsonParser.parseString(addition).getAsJsonObject().getAsJsonArray("values")) {
                if (!values.contains(value)) {
                    values.add(value);
                }
            }
            base.add("values", values);
            return JsonTools.pretty(base);
        } catch (RuntimeException e) {
            // A broken tag file is the author's to fix; do not overwrite it.
            return existing;
        }
    }

    /** Adds the keys {@code addition} has and {@code existing} lacks; a broken language file is left alone. */
    public static String mergeLang(String existing, String addition) {
        try {
            JsonObject base = JsonParser.parseString(existing).getAsJsonObject();
            for (var entry : JsonParser.parseString(addition).getAsJsonObject().entrySet()) {
                if (!base.has(entry.getKey())) {
                    base.add(entry.getKey(), entry.getValue());
                }
            }
            return JsonTools.pretty(base);
        } catch (RuntimeException e) {
            return existing;
        }
    }

    /** Starting points for resource packs: models, block states, item definitions and names. */
    public static List<Template> resourceTemplates() {
        List<Template> templates = new ArrayList<>();
        templates.add(template("simple_block", "Block (one texture)", "A block that looks the same on every side.",
                "assets/{ns}/blockstates/{name}.json", """
                        {"variants":{"":{"model":"{ns}:block/{name}"}}}
                        """,
                "assets/{ns}/models/block/{name}.json", """
                        {"parent":"minecraft:block/cube_all","textures":{"all":"{ns}:block/{name}"}}
                        """,
                "assets/{ns}/items/{name}.json", """
                        {"model":{"type":"minecraft:model","model":"{ns}:block/{name}"}}
                        """,
                "assets/{ns}/lang/en_us.json", """
                        {"block.{ns}.{name}":"{title}"}
                        """));
        templates.add(template("sided_block", "Block (top, bottom and side)", "Three textures, like a grass block or a crafting table.",
                "assets/{ns}/blockstates/{name}.json", """
                        {"variants":{"":{"model":"{ns}:block/{name}"}}}
                        """,
                "assets/{ns}/models/block/{name}.json", """
                        {"parent":"minecraft:block/cube_bottom_top","textures":{"top":"{ns}:block/{name}_top","bottom":"{ns}:block/{name}_bottom","side":"{ns}:block/{name}_side"}}
                        """,
                "assets/{ns}/items/{name}.json", """
                        {"model":{"type":"minecraft:model","model":"{ns}:block/{name}"}}
                        """,
                "assets/{ns}/lang/en_us.json", """
                        {"block.{ns}.{name}":"{title}"}
                        """));
        templates.add(template("column_block", "Block (log-like column)", "Rotates with the way it is placed; an end texture and a side texture.",
                "assets/{ns}/blockstates/{name}.json", """
                        {"variants":{
                          "axis=y":{"model":"{ns}:block/{name}"},
                          "axis=z":{"model":"{ns}:block/{name}","x":90},
                          "axis=x":{"model":"{ns}:block/{name}","x":90,"y":90}
                        }}
                        """,
                "assets/{ns}/models/block/{name}.json", """
                        {"parent":"minecraft:block/cube_column","textures":{"end":"{ns}:block/{name}_top","side":"{ns}:block/{name}"}}
                        """,
                "assets/{ns}/items/{name}.json", """
                        {"model":{"type":"minecraft:model","model":"{ns}:block/{name}"}}
                        """,
                "assets/{ns}/lang/en_us.json", """
                        {"block.{ns}.{name}":"{title}"}
                        """));
        templates.add(template("simple_item", "Item (flat)", "A flat 2D item like an ingot.",
                "assets/{ns}/items/{name}.json", """
                        {"model":{"type":"minecraft:model","model":"{ns}:item/{name}"}}
                        """,
                "assets/{ns}/models/item/{name}.json", """
                        {"parent":"minecraft:item/generated","textures":{"layer0":"{ns}:item/{name}"}}
                        """,
                "assets/{ns}/lang/en_us.json", """
                        {"item.{ns}.{name}":"{title}"}
                        """));
        templates.add(template("handheld_item", "Item (held like a tool)", "Drawn at an angle in the hand, like a sword or pickaxe.",
                "assets/{ns}/items/{name}.json", """
                        {"model":{"type":"minecraft:model","model":"{ns}:item/{name}"}}
                        """,
                "assets/{ns}/models/item/{name}.json", """
                        {"parent":"minecraft:item/handheld","textures":{"layer0":"{ns}:item/{name}"}}
                        """,
                "assets/{ns}/lang/en_us.json", """
                        {"item.{ns}.{name}":"{title}"}
                        """));
        String blockItem = """
                {"model":{"type":"minecraft:model","model":"{ns}:block/{name}"}}
                """;
        String blockLang = """
                {"block.{ns}.{name}":"{title}"}
                """;
        String itemLang = """
                {"item.{ns}.{name}":"{title}"}
                """;
        templates.add(template("six_faces_block", "Block (six different faces)", "A texture for every side, so you can see which way is which.",
                "assets/{ns}/blockstates/{name}.json", """
                        {"variants":{"":{"model":"{ns}:block/{name}"}}}
                        """,
                "assets/{ns}/models/block/{name}.json", """
                        {"parent":"minecraft:block/cube","textures":{"particle":"{ns}:block/{name}_north","down":"{ns}:block/{name}_bottom","up":"{ns}:block/{name}_top",
                        "north":"{ns}:block/{name}_north","south":"{ns}:block/{name}_south","east":"{ns}:block/{name}_east","west":"{ns}:block/{name}_west"}}
                        """,
                "assets/{ns}/items/{name}.json", blockItem,
                "assets/{ns}/lang/en_us.json", blockLang));
        templates.add(template("orientable_block", "Block (front, side and top)", "Faces the way it was placed, like a furnace or a dispenser.",
                "assets/{ns}/blockstates/{name}.json", """
                        {"variants":{
                          "facing=north":{"model":"{ns}:block/{name}"},
                          "facing=east":{"model":"{ns}:block/{name}","y":90},
                          "facing=south":{"model":"{ns}:block/{name}","y":180},
                          "facing=west":{"model":"{ns}:block/{name}","y":270}
                        }}
                        """,
                "assets/{ns}/models/block/{name}.json", """
                        {"parent":"minecraft:block/orientable","textures":{"front":"{ns}:block/{name}_front","side":"{ns}:block/{name}_side","top":"{ns}:block/{name}_top"}}
                        """,
                "assets/{ns}/items/{name}.json", blockItem,
                "assets/{ns}/lang/en_us.json", blockLang));
        templates.add(template("slab_block", "Slab", "A half block that can sit on the bottom or top, or double up into a full block.",
                "assets/{ns}/blockstates/{name}.json", """
                        {"variants":{
                          "type=bottom":{"model":"{ns}:block/{name}"},
                          "type=top":{"model":"{ns}:block/{name}_top"},
                          "type=double":{"model":"{ns}:block/{name}_double"}
                        }}
                        """,
                "assets/{ns}/models/block/{name}.json", """
                        {"parent":"minecraft:block/slab","textures":{"bottom":"{ns}:block/{name}","top":"{ns}:block/{name}","side":"{ns}:block/{name}"}}
                        """,
                "assets/{ns}/models/block/{name}_top.json", """
                        {"parent":"minecraft:block/slab_top","textures":{"bottom":"{ns}:block/{name}","top":"{ns}:block/{name}","side":"{ns}:block/{name}"}}
                        """,
                "assets/{ns}/models/block/{name}_double.json", """
                        {"parent":"minecraft:block/cube_all","textures":{"all":"{ns}:block/{name}"}}
                        """,
                "assets/{ns}/items/{name}.json", blockItem,
                "assets/{ns}/lang/en_us.json", blockLang));
        templates.add(template("stairs_block", "Stairs", "Straight, inner and outer corner stairs in all four directions, upright or upside down. Check the corners in game.",
                "assets/{ns}/blockstates/{name}.json", stairsBlockstate(),
                "assets/{ns}/models/block/{name}.json", """
                        {"parent":"minecraft:block/stairs","textures":{"bottom":"{ns}:block/{name}","top":"{ns}:block/{name}","side":"{ns}:block/{name}"}}
                        """,
                "assets/{ns}/models/block/{name}_inner.json", """
                        {"parent":"minecraft:block/inner_stairs","textures":{"bottom":"{ns}:block/{name}","top":"{ns}:block/{name}","side":"{ns}:block/{name}"}}
                        """,
                "assets/{ns}/models/block/{name}_outer.json", """
                        {"parent":"minecraft:block/outer_stairs","textures":{"bottom":"{ns}:block/{name}","top":"{ns}:block/{name}","side":"{ns}:block/{name}"}}
                        """,
                "assets/{ns}/items/{name}.json", blockItem,
                "assets/{ns}/lang/en_us.json", blockLang));
        templates.add(template("cross_plant", "Plant (crossed sprites)", "A flower, sapling or grass tuft: two flat pictures crossing in the block.",
                "assets/{ns}/blockstates/{name}.json", """
                        {"variants":{"":{"model":"{ns}:block/{name}"}}}
                        """,
                "assets/{ns}/models/block/{name}.json", """
                        {"parent":"minecraft:block/cross","textures":{"cross":"{ns}:block/{name}"}}
                        """,
                "assets/{ns}/models/item/{name}.json", """
                        {"parent":"minecraft:item/generated","textures":{"layer0":"{ns}:block/{name}"}}
                        """,
                "assets/{ns}/items/{name}.json", """
                        {"model":{"type":"minecraft:model","model":"{ns}:item/{name}"}}
                        """,
                "assets/{ns}/lang/en_us.json", blockLang));
        templates.add(template("carpet_block", "Carpet (thin layer)", "A one-pixel-high layer on the floor.",
                "assets/{ns}/blockstates/{name}.json", """
                        {"variants":{"":{"model":"{ns}:block/{name}"}}}
                        """,
                "assets/{ns}/models/block/{name}.json", """
                        {"parent":"minecraft:block/carpet","textures":{"wool":"{ns}:block/{name}"}}
                        """,
                "assets/{ns}/items/{name}.json", blockItem,
                "assets/{ns}/lang/en_us.json", blockLang));
        templates.add(template("rod_item", "Item (held like a rod)", "Held out in front like a fishing rod or a carrot on a stick.",
                "assets/{ns}/items/{name}.json", """
                        {"model":{"type":"minecraft:model","model":"{ns}:item/{name}"}}
                        """,
                "assets/{ns}/models/item/{name}.json", """
                        {"parent":"minecraft:item/handheld_rod","textures":{"layer0":"{ns}:item/{name}"}}
                        """,
                "assets/{ns}/lang/en_us.json", itemLang));
        templates.add(template("layered_item", "Item (two layers)", "A base picture with a second one on top, for a tinted or decorated item like a potion or a spawn egg.",
                "assets/{ns}/items/{name}.json", """
                        {"model":{"type":"minecraft:model","model":"{ns}:item/{name}"}}
                        """,
                "assets/{ns}/models/item/{name}.json", """
                        {"parent":"minecraft:item/generated","textures":{"layer0":"{ns}:item/{name}","layer1":"{ns}:item/{name}_overlay"}}
                        """,
                "assets/{ns}/lang/en_us.json", itemLang));
        templates.add(template("cube_item", "Item (small cube)", "An item that is drawn as a 3D block with one texture.",
                "assets/{ns}/items/{name}.json", """
                        {"model":{"type":"minecraft:model","model":"{ns}:item/{name}"}}
                        """,
                "assets/{ns}/models/item/{name}.json", """
                        {"parent":"minecraft:block/cube_all","textures":{"all":"{ns}:item/{name}"}}
                        """,
                "assets/{ns}/lang/en_us.json", itemLang));
        templates.add(template("custom_3d_item", "Item (your own 3D shape)", "A model made of boxes you edit yourself, with hand and inventory poses already set.",
                "assets/{ns}/items/{name}.json", """
                        {"model":{"type":"minecraft:model","model":"{ns}:item/{name}"}}
                        """,
                "assets/{ns}/models/item/{name}.json", """
                        {
                          "textures":{"0":"{ns}:item/{name}","particle":"{ns}:item/{name}"},
                          "elements":[
                            {"from":[5,0,5],"to":[11,10,11],"faces":{
                              "north":{"uv":[0,0,6,10],"texture":"#0"},"east":{"uv":[0,0,6,10],"texture":"#0"},
                              "south":{"uv":[0,0,6,10],"texture":"#0"},"west":{"uv":[0,0,6,10],"texture":"#0"},
                              "up":{"uv":[0,0,6,6],"texture":"#0"},"down":{"uv":[0,0,6,6],"texture":"#0"}}},
                            {"from":[6,10,6],"to":[10,13,10],"faces":{
                              "north":{"uv":[6,0,10,3],"texture":"#0"},"east":{"uv":[6,0,10,3],"texture":"#0"},
                              "south":{"uv":[6,0,10,3],"texture":"#0"},"west":{"uv":[6,0,10,3],"texture":"#0"},
                              "up":{"uv":[6,0,10,4],"texture":"#0"},"down":{"uv":[6,0,10,4],"texture":"#0"}}}
                          ],
                          "display":{
                            "gui":{"rotation":[30,45,0],"translation":[0,0,0],"scale":[1.5,1.5,1.5]},
                            "ground":{"translation":[0,2,0],"scale":[0.5,0.5,0.5]},
                            "fixed":{"rotation":[0,180,0],"scale":[0.9,0.9,0.9]},
                            "thirdperson_righthand":{"rotation":[75,45,0],"translation":[0,2.5,1],"scale":[0.5,0.5,0.5]},
                            "firstperson_righthand":{"rotation":[0,45,0],"translation":[0,3,2],"scale":[0.6,0.6,0.6]}
                          }
                        }
                        """,
                "assets/{ns}/lang/en_us.json", itemLang));
        templates.add(template("icon_font", "Glyph font (icons)", "A font of eight pictures you can put in chat, the sidebar, the TAB list, boss bars and titles, plus negative space to move them.",
                "assets/{ns}/font/{name}.json", """
                        {
                          "providers":[
                            {"type":"bitmap","file":"{ns}:font/{name}_icons.png","height":16,"ascent":12,
                             "chars":["\\uE000\\uE001\\uE002\\uE003","\\uE004\\uE005\\uE006\\uE007"]},
                            {"type":"space","advances":{
                              "\\uF800":-1,"\\uF801":-2,"\\uF802":-4,"\\uF803":-8,"\\uF804":-16,"\\uF805":-32,"\\uF806":-64,"\\uF807":-128,"\\uF808":-256,"\\uF809":-512,"\\uF80A":-1024,
                              "\\uF810":1,"\\uF811":2,"\\uF812":4,"\\uF813":8,"\\uF814":16,"\\uF815":32,"\\uF816":64,"\\uF817":128,"\\uF818":256,"\\uF819":512,"\\uF81A":1024}}
                          ]
                        }
                        """));
        templates.add(template("banner_font", "Glyph font (title banner)", "One wide picture for framing a sidebar or boss bar title, with negative space.",
                "assets/{ns}/font/{name}.json", """
                        {
                          "providers":[
                            {"type":"bitmap","file":"{ns}:font/{name}_banner.png","height":16,"ascent":12,"chars":["\\uE000"]},
                            {"type":"space","advances":{
                              "\\uF800":-1,"\\uF801":-2,"\\uF802":-4,"\\uF803":-8,"\\uF804":-16,"\\uF805":-32,"\\uF806":-64,"\\uF807":-128,"\\uF808":-256,"\\uF809":-512,"\\uF80A":-1024,
                              "\\uF810":1,"\\uF811":2,"\\uF812":4,"\\uF813":8,"\\uF814":16,"\\uF815":32,"\\uF816":64,"\\uF817":128,"\\uF818":256,"\\uF819":512,"\\uF81A":1024}}
                          ]
                        }
                        """));
        return List.copyOf(templates);
    }

    public static List<Template> all() {
        List<Template> templates = new ArrayList<>();
        templates.add(template("function", "Function", "An empty function.",
                "data/{ns}/function/{name}.mcfunction", """
                        # {ns}:{name}
                        say Hello from {ns}:{name}
                        """));
        templates.add(template("tick_loop", "Load and tick loop", "Runs once on reload and then every tick.",
                "data/{ns}/function/{name}/load.mcfunction", """
                        # Runs on /reload.
                        scoreboard objectives add {name} dummy
                        tellraw @a {"text":"{ns} loaded","color":"green"}
                        """,
                "data/{ns}/function/{name}/tick.mcfunction", """
                        # Runs 20 times a second.
                        execute as @a at @s run function {ns}:{name}/player_tick
                        """,
                "data/{ns}/function/{name}/player_tick.mcfunction", """
                        # Once per player, as and at them.
                        """,
                "data/minecraft/tags/function/load.json", """
                        {"values":["{ns}:{name}/load"]}
                        """,
                "data/minecraft/tags/function/tick.json", """
                        {"values":["{ns}:{name}/tick"]}
                        """));
        templates.add(template("timer", "Repeating timer", "A function that reschedules itself every second.",
                "data/{ns}/function/{name}/start.mcfunction", """
                        function {ns}:{name}/run
                        """,
                "data/{ns}/function/{name}/run.mcfunction", """
                        say tick tock
                        schedule function {ns}:{name}/run 1s replace
                        """,
                "data/{ns}/function/{name}/stop.mcfunction", """
                        schedule clear {ns}:{name}/run
                        """));
        templates.add(template("raycast", "Raycast", "Steps forward from the eyes until it hits a block.",
                "data/{ns}/function/{name}/start.mcfunction", """
                        # Run as a player: execute as @s run function {ns}:{name}/start
                        scoreboard objectives add {name}.steps dummy
                        scoreboard players set @s {name}.steps 0
                        execute at @s anchored eyes positioned ^ ^ ^ run function {ns}:{name}/step
                        """,
                "data/{ns}/function/{name}/step.mcfunction", """
                        scoreboard players add @s {name}.steps 1
                        particle minecraft:end_rod ~ ~ ~ 0 0 0 0 1
                        execute unless block ~ ~ ~ #minecraft:air run return run function {ns}:{name}/hit
                        execute if score @s {name}.steps matches ..100 positioned ^ ^ ^0.5 run function {ns}:{name}/step
                        """,
                "data/{ns}/function/{name}/hit.mcfunction", """
                        particle minecraft:flame ~ ~ ~ 0.1 0.1 0.1 0.01 10
                        """));
        templates.add(template("use_item", "Item right-click", "An advancement that runs a function when a food item is eaten.",
                "data/{ns}/advancement/{name}.json", """
                        {
                          "criteria": {
                            "used": {
                              "trigger": "minecraft:consume_item",
                              "conditions": {
                                "item": {
                                  "items": "minecraft:golden_apple"
                                }
                              }
                            }
                          },
                          "rewards": {
                            "function": "{ns}:{name}"
                          }
                        }
                        """,
                "data/{ns}/function/{name}.mcfunction", """
                        # Revoke first so it can fire again.
                        advancement revoke @s only {ns}:{name}
                        say used!
                        """));
        templates.add(template("shaped_recipe", "Shaped recipe", "A 3x3 crafting recipe.",
                "data/{ns}/recipe/{name}.json", """
                        {
                          "type": "minecraft:crafting_shaped",
                          "pattern": [
                            "###",
                            "# #",
                            "###"
                          ],
                          "key": {
                            "#": "minecraft:stick"
                          },
                          "result": {
                            "id": "minecraft:ladder",
                            "count": 8
                          }
                        }
                        """));
        templates.add(template("shapeless_recipe", "Shapeless recipe", "Ingredients in any order.",
                "data/{ns}/recipe/{name}.json", """
                        {
                          "type": "minecraft:crafting_shapeless",
                          "ingredients": [
                            "minecraft:dirt",
                            "minecraft:wheat_seeds"
                          ],
                          "result": {
                            "id": "minecraft:grass_block"
                          }
                        }
                        """));
        templates.add(template("loot_table", "Loot table", "One pool with weighted entries.",
                "data/{ns}/loot_table/{name}.json", """
                        {
                          "pools": [
                            {
                              "rolls": 1,
                              "entries": [
                                {
                                  "type": "minecraft:item",
                                  "name": "minecraft:diamond",
                                  "weight": 1
                                },
                                {
                                  "type": "minecraft:item",
                                  "name": "minecraft:coal",
                                  "weight": 9
                                }
                              ]
                            }
                          ]
                        }
                        """));
        templates.add(template("predicate", "Predicate", "A condition usable with execute if predicate.",
                "data/{ns}/predicate/{name}.json", """
                        {
                          "type": "minecraft:random_chance",
                          "chance": 0.5
                        }
                        """));
        templates.add(template("item_tag", "Item tag", "A named group of items.",
                "data/{ns}/tags/item/{name}.json", """
                        {
                          "values": [
                            "minecraft:stick"
                          ]
                        }
                        """));
        templates.add(template("every_n_seconds", "Run every X seconds", "Repeats a function on a timer; change 5s to the interval you want.",
                "data/{ns}/function/{name}/start.mcfunction", """
                        # Runs on /reload (see the load tag). Safe to run again: replace restarts the timer.
                        schedule function {ns}:{name}/loop 5s replace
                        """,
                "data/{ns}/function/{name}/loop.mcfunction", """
                        # Everything here runs every 5 seconds.
                        say tick

                        schedule function {ns}:{name}/loop 5s replace
                        """,
                "data/{ns}/function/{name}/stop.mcfunction", """
                        schedule clear {ns}:{name}/loop
                        """,
                "data/minecraft/tags/function/load.json", """
                        {"values":["{ns}:{name}/start"]}
                        """));
        templates.add(template("trigger_menu", "Player menu (/trigger)", "Players without cheats run /trigger to open a menu.",
                "data/{ns}/function/{name}/load.mcfunction", """
                        scoreboard objectives add {name} trigger
                        """,
                "data/{ns}/function/{name}/tick.mcfunction", """
                        scoreboard players enable @a {name}
                        execute as @a[scores={{name}=1..}] at @s run function {ns}:{name}/menu
                        """,
                "data/{ns}/function/{name}/menu.mcfunction", """
                        tellraw @s [{"text":"Menu: ","bold":true},{"text":"[Heal]","color":"green","click_event":{"action":"run_command","command":"/trigger {name} set 2"}}]
                        execute if score @s {name} matches 2 run effect give @s minecraft:instant_health 1 1
                        scoreboard players set @s {name} 0
                        """,
                "data/minecraft/tags/function/load.json", """
                        {"values":["{ns}:{name}/load"]}
                        """,
                "data/minecraft/tags/function/tick.json", """
                        {"values":["{ns}:{name}/tick"]}
                        """));
        templates.add(template("kill_counter", "Kill counter sidebar", "Shows every player's kills in the sidebar.",
                "data/{ns}/function/{name}/load.mcfunction", """
                        scoreboard objectives add {name} totalKillCount {"text":"Kills"}
                        scoreboard objectives setdisplay sidebar {name}
                        """,
                "data/minecraft/tags/function/load.json", """
                        {"values":["{ns}:{name}/load"]}
                        """));
        templates.add(template("block_counter", "Blocks mined counter", "Counts stone mined and rewards every 50.",
                "data/{ns}/function/{name}/load.mcfunction", """
                        scoreboard objectives add {name} minecraft.mined:minecraft.stone {"text":"Stone mined"}
                        """,
                "data/{ns}/function/{name}/tick.mcfunction", """
                        execute as @a[scores={{name}=50..}] run function {ns}:{name}/reward
                        """,
                "data/{ns}/function/{name}/reward.mcfunction", """
                        give @s minecraft:diamond
                        title @s actionbar {"text":"50 stone mined!","color":"aqua"}
                        scoreboard players remove @s {name} 50
                        """,
                "data/minecraft/tags/function/load.json", """
                        {"values":["{ns}:{name}/load"]}
                        """,
                "data/minecraft/tags/function/tick.json", """
                        {"values":["{ns}:{name}/tick"]}
                        """));
        templates.add(template("welcome", "First-join welcome", "Greets each player once, the first time they join.",
                "data/{ns}/advancement/{name}.json", """
                        {
                          "criteria": {
                            "joined": {
                              "trigger": "minecraft:tick"
                            }
                          },
                          "rewards": {
                            "function": "{ns}:{name}"
                          }
                        }
                        """,
                "data/{ns}/function/{name}.mcfunction", """
                        tellraw @s [{"text":"Welcome, ","color":"gold"},{"selector":"@s"},{"text":"!"}]
                        give @s minecraft:bread 8
                        """));
        templates.add(template("bossbar_countdown", "Boss bar countdown", "A boss bar that counts down 10 seconds.",
                "data/{ns}/function/{name}/start.mcfunction", """
                        bossbar add {ns}:{name} {"text":"Countdown"}
                        bossbar set {ns}:{name} max 200
                        bossbar set {ns}:{name} value 200
                        bossbar set {ns}:{name} color red
                        bossbar set {ns}:{name} players @a
                        scoreboard objectives add {name} dummy
                        scoreboard players set #left {name} 200
                        schedule function {ns}:{name}/tick 1t
                        """,
                "data/{ns}/function/{name}/tick.mcfunction", """
                        scoreboard players remove #left {name} 1
                        execute store result bossbar {ns}:{name} value run scoreboard players get #left {name}
                        execute if score #left {name} matches 1.. run schedule function {ns}:{name}/tick 1t
                        execute if score #left {name} matches ..0 run function {ns}:{name}/done
                        """,
                "data/{ns}/function/{name}/done.mcfunction", """
                        bossbar remove {ns}:{name}
                        title @a title {"text":"Time's up!","color":"red"}
                        """));
        templates.add(template("custom_item", "Custom item with an ability", "A named, glowing item and a check for who holds it.",
                "data/{ns}/function/{name}/give.mcfunction", """
                        give @s minecraft:stick[custom_name={text:"Magic Wand",color:"light_purple",italic:false},custom_data={{name}:1b},enchantment_glint_override=true]
                        """,
                "data/{ns}/function/{name}/tick.mcfunction", """
                        execute as @a if items entity @s weapon.mainhand *[custom_data~{{name}:1b}] at @s run particle minecraft:end_rod ~ ~1 ~ 0.3 0.5 0.3 0.01 2
                        """,
                "data/minecraft/tags/function/tick.json", """
                        {"values":["{ns}:{name}/tick"]}
                        """));
        templates.add(template("random_teleport", "Random teleport", "Sends the player to a random safe spot within 1000 blocks.",
                "data/{ns}/function/{name}.mcfunction", """
                        # Run as the player to move: execute as @s run function {ns}:{name}
                        spreadplayers 0 0 100 1000 false @s
                        playsound minecraft:entity.enderman.teleport player @s
                        """));
        templates.add(template("smelting_recipe", "Smelting recipe", "Cooks one item into another in a furnace.",
                "data/{ns}/recipe/{name}.json", """
                        {
                          "type": "minecraft:smelting",
                          "category": "misc",
                          "ingredient": "minecraft:rotten_flesh",
                          "result": {
                            "id": "minecraft:leather"
                          },
                          "experience": 0.35,
                          "cookingtime": 200
                        }
                        """));
        templates.add(template("advancement", "Advancement with a toast", "Shown in the advancement screen when a diamond is picked up.",
                "data/{ns}/advancement/{name}.json", """
                        {
                          "display": {
                            "icon": {
                              "id": "minecraft:diamond"
                            },
                            "title": {
                              "text": "Shiny"
                            },
                            "description": {
                              "text": "Pick up a diamond."
                            },
                            "frame": "task",
                            "show_toast": true,
                            "announce_to_chat": true
                          },
                          "parent": "minecraft:story/root",
                          "criteria": {
                            "has_diamond": {
                              "trigger": "minecraft:inventory_changed",
                              "conditions": {
                                "items": [
                                  {
                                    "items": "minecraft:diamond"
                                  }
                                ]
                              }
                            }
                          }
                        }
                        """));
        templates.add(template("item_modifier", "Item modifier", "Renames an item and sets its count; use with /item modify.",
                "data/{ns}/item_modifier/{name}.json", """
                        {
                          "type": "minecraft:sequence",
                          "functions": [
                            {
                              "type": "minecraft:set_name",
                              "target": "custom_name",
                              "name": {
                                "text": "Treasure",
                                "color": "gold",
                                "italic": false
                              }
                            },
                            {
                              "type": "minecraft:set_count",
                              "count": 3
                            }
                          ]
                        }
                        """));
        templates.add(template("dialog_notice", "Dialog: notice", "A message with one button, opened with /dialog show.",
                "data/{ns}/dialog/{name}.json", """
                        {
                          "type":"minecraft:notice",
                          "title":{"text":"{title}","color":"gold"},
                          "body":[{"type":"minecraft:plain_message","contents":"Something you want players to read."}],
                          "action":{"label":"Got it"}
                        }
                        """));
        templates.add(template("dialog_confirmation", "Dialog: yes or no", "Asks a question; each button can run a command.",
                "data/{ns}/dialog/{name}.json", """
                        {
                          "type":"minecraft:confirmation",
                          "title":"Are you sure?",
                          "body":[{"type":"minecraft:plain_message","contents":"This cannot be undone."}],
                          "yes":{"label":{"text":"Yes","color":"green"},"action":{"type":"minecraft:run_command","command":"say confirmed"}},
                          "no":{"label":{"text":"No","color":"red"}}
                        }
                        """));
        templates.add(template("dialog_menu", "Dialog: menu in a grid", "Buttons laid out in two columns; each runs a command or opens another dialog.",
                "data/{ns}/dialog/{name}.json", """
                        {
                          "type":"minecraft:multi_action",
                          "title":"{title}",
                          "columns":2,
                          "actions":[
                            {"label":"Spawn","width":120,"action":{"type":"minecraft:run_command","command":"spawn"}},
                            {"label":"Shop","width":120,"action":{"type":"minecraft:run_command","command":"say shop"}},
                            {"label":"Kit","width":120,"action":{"type":"minecraft:run_command","command":"say kit"}},
                            {"label":"Rules","width":120,"action":{"type":"minecraft:open_url","url":"https://example.com/rules"}}
                          ],
                          "exit_action":{"label":"Close","width":200}
                        }
                        """));
        templates.add(template("dialog_form", "Dialog: form with inputs", "A text box, a toggle, a slider and a choice, sent to a command with $(key).",
                "data/{ns}/dialog/{name}.json", """
                        {
                          "type":"minecraft:multi_action",
                          "title":"{title}",
                          "inputs":[
                            {"type":"minecraft:text","key":"name","label":"Name","initial":"","max_length":32},
                            {"type":"minecraft:boolean","key":"public","label":"Public","initial":true},
                            {"type":"minecraft:number_range","key":"size","label":"Size","start":1,"end":10,"initial":5,"step":1},
                            {"type":"minecraft:single_option","key":"colour","label":"Colour","options":[
                              {"id":"red","display":"Red","initial":true},{"id":"blue","display":"Blue"}]}
                          ],
                          "actions":[
                            {"label":"Create","action":{"type":"minecraft:dynamic/run_command","template":"say $(name) $(public) $(size) $(colour)"}}
                          ],
                          "exit_action":{"label":"Cancel"}
                        }
                        """));
        templates.add(template("dialog_pause_menu", "Dialog on the pause menu", "A dialog plus the tag that puts its button on the Esc menu.",
                "data/{ns}/dialog/{name}.json", """
                        {
                          "type":"minecraft:multi_action",
                          "title":"{title}",
                          "actions":[
                            {"label":"Spawn","action":{"type":"minecraft:run_command","command":"say spawn"}},
                            {"label":"Discord","action":{"type":"minecraft:open_url","url":"https://example.com"}}
                          ],
                          "exit_action":{"label":"Back"}
                        }
                        """,
                "data/minecraft/tags/dialog/pause_screen_additions.json", """
                        {"values":["{ns}:{name}"]}
                        """));
        return List.copyOf(templates);
    }

    /** The 40 block state variants of stairs: four facings, upright or upside down, straight or a corner. */
    private static String stairsBlockstate() {
        String[] facings = {"east", "south", "west", "north"};
        String[][] shapes = {{"straight", "{ns}:block/{name}", "0", "0"}, {"outer_right", "{ns}:block/{name}_outer", "0", "90"},
                {"outer_left", "{ns}:block/{name}_outer", "270", "0"}, {"inner_right", "{ns}:block/{name}_inner", "0", "90"},
                {"inner_left", "{ns}:block/{name}_inner", "270", "0"}};
        StringBuilder out = new StringBuilder("{\"variants\":{\n");
        boolean first = true;
        for (String half : new String[]{"bottom", "top"}) {
            for (int f = 0; f < 4; f++) {
                for (String[] shape : shapes) {
                    int bottomTurn = Integer.parseInt(shape[2]);
                    int topTurn = Integer.parseInt(shape[3]);
                    int yaw = (f * 90 + (half.equals("bottom") ? bottomTurn : topTurn)) % 360;
                    if (!first) {
                        out.append(",\n");
                    }
                    first = false;
                    out.append("  \"facing=").append(facings[f]).append(",half=").append(half).append(",shape=").append(shape[0])
                            .append("\":{\"model\":\"").append(shape[1]).append('"');
                    if (half.equals("top")) {
                        out.append(",\"x\":180");
                    }
                    if (yaw != 0) {
                        out.append(",\"y\":").append(yaw);
                    }
                    if (yaw != 0 || half.equals("top")) {
                        out.append(",\"uvlock\":true");
                    }
                    out.append('}');
                }
            }
        }
        return out.append("\n}}\n").toString();
    }

    private static Template template(String id, String title, String description, String... pathsAndTexts) {
        Map<String, String> sources = new LinkedHashMap<>();
        for (int i = 0; i < pathsAndTexts.length; i += 2) {
            sources.put(pathsAndTexts[i], pathsAndTexts[i + 1]);
        }
        return new Template(id, title, description, sources);
    }

    private static String fill(String text, String namespace, String name) {
        String last = name.substring(name.lastIndexOf('/') + 1);
        StringBuilder title = new StringBuilder();
        for (String word : last.split("[_.-]+")) {
            if (!word.isEmpty()) {
                title.append(title.isEmpty() ? "" : " ").append(Character.toUpperCase(word.charAt(0))).append(word.substring(1));
            }
        }
        return text.replace("{ns}", namespace).replace("{name}", name).replace("{title}", title);
    }
}
