package me.m0dii.modules.datapack;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;

/**
 * Writes the functions that "place" a custom model as a block without a mod: a vanilla block of about the same shape
 * gives the hitbox, outline and collision, and an item display with the custom model sits on top of it. Another
 * function takes it away again, and a self-repeating check removes the display (and gives the item back) once the
 * block under it is broken.
 */
public final class PlacementFunctions {
    /** {@code block} is the vanilla block state under the model; {@code interaction} adds a box entity of the given size. */
    public record Shape(String block, boolean interaction, double width, double height, double lift, String why) {
    }

    private static final String ITEM = "minecraft:paper";

    private PlacementFunctions() {
    }

    /** {@code ns:place/name}: where the place function lives. */
    public static String functionId(String namespace, String name) {
        return namespace + ":place/" + name;
    }

    public static String relativePath(String name, String suffix) {
        return "function/place/" + name + suffix + ".mcfunction";
    }

    /** Every file a placement needs, by path below {@code data/<namespace>/}. */
    public static java.util.List<String> allPaths(String name) {
        java.util.List<String> paths = new java.util.ArrayList<>();
        for (String suffix : new String[]{"", "_spawn", "_give", "_placed", "_ray", "_check", "_remove"}) {
            paths.add(relativePath(name, suffix));
        }
        paths.add("advancement/place/" + name + ".json");
        return paths;
    }

    /** True for the advancement an earlier version wrote, which the game rejects (it listed conditions the old way). */
    public static boolean isOldAdvancement(String text) {
        return text.contains("\"condition\": \"minecraft:match_tool\"");
    }

    /** Looks at the model and its parents and picks the vanilla block that is closest in shape. */
    public static Shape shapeOf(String modelId, Function<String, String> lookup) {
        StringBuilder chain = new StringBuilder();
        String current = modelId;
        for (int i = 0; current != null && i < 16; i++) {
            chain.append(current.toLowerCase(Locale.ROOT)).append(' ');
            String text = lookup.apply(ModelPreview.normal(current));
            if (text == null) {
                break;
            }
            try {
                JsonElement parent = JsonParser.parseString(text).getAsJsonObject().get("parent");
                current = parent == null ? null : parent.getAsString();
            } catch (RuntimeException e) {
                break;
            }
        }
        String names = chain.toString();
        if (names.contains("stairs")) {
            return new Shape("minecraft:stone_stairs[facing=north,half=bottom,shape=straight]", false, 0, 0, 0, "a stairs model");
        }
        if (names.contains("slab")) {
            return new Shape(names.contains("top") ? "minecraft:stone_slab[type=top]" : "minecraft:stone_slab[type=bottom]", false, 0, 0, 0, "a slab model");
        }
        if (names.contains("carpet")) {
            return new Shape("minecraft:white_carpet", false, 0, 0, 0, "a carpet model");
        }
        if (names.contains("cross")) {
            return new Shape("minecraft:poppy", false, 0, 0, 0, "a plant model");
        }
        ModelPreview.Model model = ModelPreview.load(modelId, lookup);
        if (model.elements().isEmpty()) {
            return new Shape("minecraft:stone", false, 0, 0, 0, "a model without boxes, treated as a full block");
        }
        double minX = 16;
        double minY = 16;
        double minZ = 16;
        double maxX = 0;
        double maxY = 0;
        double maxZ = 0;
        for (ModelPreview.Element e : model.elements()) {
            minX = Math.min(minX, Math.min(e.from()[0], e.to()[0]));
            minY = Math.min(minY, Math.min(e.from()[1], e.to()[1]));
            minZ = Math.min(minZ, Math.min(e.from()[2], e.to()[2]));
            maxX = Math.max(maxX, Math.max(e.from()[0], e.to()[0]));
            maxY = Math.max(maxY, Math.max(e.from()[1], e.to()[1]));
            maxZ = Math.max(maxZ, Math.max(e.from()[2], e.to()[2]));
        }
        if (minX <= 0 && minY <= 0 && minZ <= 0 && maxX >= 16 && maxY >= 16 && maxZ >= 16) {
            return new Shape("minecraft:stone", false, 0, 0, 0, "a full block");
        }
        double width = Math.max(maxX - minX, maxZ - minZ) / 16;
        return new Shape("minecraft:barrier", true, Math.max(0.05, width), Math.max(0.05, (maxY - minY) / 16), minY / 16,
                "a shape smaller than a block: a barrier gives collision and a box entity gives the outline");
    }

    /** The files to add to a datapack, by path below {@code data/<namespace>/}. */
    public static Map<String, String> files(String namespace, String name, Shape shape) {
        String id = namespace + ":" + name;
        String tag = (namespace + "_" + name).replace('/', '_').replace('.', '_');
        String blockId = shape.block().replaceAll("\\[.*", "");
        String components = "components:{\"minecraft:item_model\":\"" + id + "\"}";
        String itemNbt = "{id:\"" + ITEM + "\",count:1," + components + "}";
        String fn = namespace + ":place/" + name;
        // What the player holds and what drops when it breaks: the real block's item, named like a normal item.
        String dropNbt = "{id:\"" + blockId + "\",count:1,components:{\"minecraft:item_model\":\"" + id
                + "\",\"minecraft:item_name\":{text:\"" + titleOf(name) + "\"}}}";
        boolean stairs = shape.block().contains("_stairs");

        StringBuilder spawn = new StringBuilder();
        spawn.append("# Adds the model (and a hitbox entity for odd shapes) to the ").append(blockId).append(" block at this position.\n");
        if (stairs) {
            // The model faces east when unrotated; the display turns the way the placed stairs face.
            String[][] turns = {{"east", "0"}, {"south", "90"}, {"west", "180"}, {"north", "270"}};
            for (String[] t : turns) {
                spawn.append("execute align xyz if block ~ ~ ~ ").append(blockId).append("[facing=").append(t[0]).append("] run ")
                        .append(display(tag, itemNbt, t[1])).append("\n");
            }
        } else {
            spawn.append("execute align xyz run ").append(display(tag, itemNbt, null)).append("\n");
        }
        if (shape.interaction()) {
            spawn.append("execute align xyz run summon minecraft:interaction ~0.5 ~").append(number(shape.lift())).append(" ~0.5 {Tags:[\"")
                    .append(tag).append("\"],width:").append(number(shape.width())).append("f,height:").append(number(shape.height())).append("f,response:0b}\n");
        }
        spawn.append("schedule function ").append(fn).append("_check 5t\n");

        String title = titleOf(name);
        Map<String, String> out = new LinkedHashMap<>();
        out.put(relativePath(name, ""), "# Places " + id + " as a block where this function runs (the block that position is in).\n"
                + "# Made for " + shape.why() + ". Try: execute at @s positioned ^ ^ ^2 align xyz run function " + functionId(namespace, name) + "\n"
                + "# A vanilla block gives the hitbox and outline; the item display on top shows your model.\n"
                + "setblock ~ ~ ~ " + shape.block() + "\n"
                + "function " + fn + "_spawn\n");
        out.put(relativePath(name, "_spawn"), spawn.toString());
        out.put(relativePath(name, "_give"), "# Gives you " + id + " as an item you can place from your inventory (placing it runs " + fn + "_placed).\n"
                + "give @s " + blockId + "[minecraft:item_model=\"" + id + "\",minecraft:item_name={text:\"" + title + "\"}] 1\n");
        out.put(relativePath(name, "_placed"), "# Runs as the player right after placing the item (see advancement/place/" + name + ".json).\n"
                + "# The block they placed is the first one on the line of sight, so walk a ray from the eyes to find it.\n"
                + "advancement revoke @s only " + fn + "\n"
                + "execute anchored eyes positioned ^ ^ ^ run function " + fn + "_ray\n");
        out.put(relativePath(name, "_ray"), "# Steps along the line of sight until it reaches the placed " + blockId + ".\n"
                + "execute if block ~ ~ ~ " + blockId + " align xyz unless entity @e[tag=" + tag + ",dx=0,dy=0,dz=0] run function " + fn + "_spawn\n"
                + "execute unless block ~ ~ ~ " + blockId + " if entity @s[distance=..7] positioned ^ ^ ^0.1 run function " + fn + "_ray\n");
        out.put(relativePath(name, "_check"), "# Cleans up after " + id + " when the block under it is broken, and swaps the vanilla drop for the item. Repeats while any exist.\n"
                + "execute as @e[tag=" + tag + ",type=minecraft:item_display] at @s unless block ~ ~ ~ " + blockId
                + " run kill @e[type=minecraft:item,distance=..1.5,limit=1,sort=nearest,nbt={Item:{id:\"" + blockId + "\"}}]\n"
                + "execute as @e[tag=" + tag + ",type=minecraft:item_display] at @s unless block ~ ~ ~ " + blockId + " run summon minecraft:item ~ ~ ~ {Item:" + dropNbt + "}\n"
                + "execute as @e[tag=" + tag + "] at @s unless block ~ ~ ~ " + blockId + " run kill @s\n"
                + "execute if entity @e[tag=" + tag + "] run schedule function " + fn + "_check 5t\n");
        out.put(relativePath(name, "_remove"), "# Takes away the " + id + " block at this position, without dropping anything.\n"
                + "execute align xyz run kill @e[tag=" + tag + ",dx=0,dy=0,dz=0]\n"
                + "setblock ~ ~ ~ minecraft:air\n");
        out.put("advancement/place/" + name + ".json", "{\n"
                + "  \"criteria\": {\n"
                + "    \"placed\": {\n"
                + "      \"trigger\": \"minecraft:placed_block\",\n"
                + "      \"conditions\": {\n"
                + "        \"location\": {\n"
                + "          \"type\": \"minecraft:match_tool\",\n"
                + "          \"predicate\": {\"components\": {\"minecraft:item_model\": \"" + id + "\"}}\n"
                + "        }\n"
                + "      }\n"
                + "    }\n"
                + "  },\n"
                + "  \"rewards\": {\"function\": \"" + fn + "_placed\"}\n"
                + "}\n");
        return out;
    }

    private static String display(String tag, String itemNbt, String yaw) {
        return "summon minecraft:item_display ~0.5 ~0.5 ~0.5 {Tags:[\"" + tag + "\"]," + (yaw == null ? "" : "Rotation:[" + yaw + "f,0f],")
                + "item:" + itemNbt
                + ",item_display:\"none\",transformation:{left_rotation:[0f,0f,0f,1f],right_rotation:[0f,0f,0f,1f],translation:[0f,0f,0f],"
                + "scale:[1.002f,1.002f,1.002f]}}";
    }

    /** {@code ruby_ore} becomes {@code Ruby Ore}; only the last part of a path is used. */
    public static String titleOf(String name) {
        String last = name.substring(name.lastIndexOf('/') + 1);
        StringBuilder out = new StringBuilder();
        for (String word : last.split("[_.-]+")) {
            if (!word.isEmpty()) {
                out.append(out.isEmpty() ? "" : " ").append(Character.toUpperCase(word.charAt(0))).append(word.substring(1));
            }
        }
        return out.toString();
    }

    private static String number(double value) {
        String text = String.format(Locale.ROOT, "%.4f", value);
        return text.contains(".") ? text.replaceAll("0+$", "").replaceAll("\\.$", "") : text;
    }

    /** The model id an item definition points at, or null. */
    public static String modelOf(String itemDefinitionJson) {
        try {
            JsonObject root = JsonParser.parseString(itemDefinitionJson).getAsJsonObject();
            JsonObject model = root.getAsJsonObject("model");
            return model != null && model.has("model") ? model.get("model").getAsString() : null;
        } catch (RuntimeException e) {
            return null;
        }
    }
}
