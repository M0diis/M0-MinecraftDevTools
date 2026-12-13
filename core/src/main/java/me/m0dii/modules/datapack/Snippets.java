package me.m0dii.modules.datapack;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Short, parameterised pieces of function code for the things datapacks keep needing: timers, cooldowns, loops. */
public final class Snippets {

    /** A value the user fills in. {@code fallback} {@code @function} means the id of the function being edited. */
    public record Param(String name, String label, String fallback) {
    }

    public record Snippet(String group, String title, String description, List<Param> params, String body) {
        /**
         * The body with the values filled in; {@code {ticks}} is {@code seconds} times 20 when there is a
         * {@code seconds} value.
         *
         * @throws IllegalArgumentException when seconds is not a positive number
         */
        public String expand(Map<String, String> values) {
            Map<String, String> all = new LinkedHashMap<>(values);
            if (values.containsKey("seconds")) {
                double seconds;
                try {
                    seconds = Double.parseDouble(values.get("seconds").strip());
                } catch (NumberFormatException e) {
                    throw new IllegalArgumentException("Seconds must be a number.");
                }
                if (seconds <= 0) {
                    throw new IllegalArgumentException("Seconds must be more than 0.");
                }
                all.put("ticks", String.valueOf(Math.max(1, Math.round(seconds * 20))));
                all.put("seconds", values.get("seconds").strip().replaceAll("\\.0+$", ""));
            }
            String text = body;
            for (Map.Entry<String, String> entry : all.entrySet()) {
                text = text.replace("{" + entry.getKey() + "}", entry.getValue().strip());
            }
            return text;
        }
    }

    private static final Param SECONDS = new Param("seconds", "Every how many seconds", "5");
    private static final Param FUNCTION = new Param("function", "Function to run (namespace:path)", "@function");
    private static final Param OBJECTIVE = new Param("objective", "Scoreboard objective", "timer");

    private Snippets() {
    }

    public static List<Snippet> all() {
        return List.of(
                new Snippet("Timing", "Run every X seconds (schedule loop)",
                        "Put this at the end of a function that should repeat; start it once with /function.",
                        List.of(SECONDS, FUNCTION), """
                                # Repeats itself every {seconds} s. Start it once (for example from #minecraft:load).
                                schedule function {function} {seconds}s replace
                                """),
                new Snippet("Timing", "Run every X seconds (from a tick function)",
                        "For #minecraft:tick: counts ticks on a score and runs a function when the time is up.",
                        List.of(SECONDS, FUNCTION, OBJECTIVE), """
                                # Needs once: scoreboard objectives add {objective} dummy
                                scoreboard players add #every {objective} 1
                                execute if score #every {objective} matches {ticks}.. run function {function}
                                execute if score #every {objective} matches {ticks}.. run scoreboard players set #every {objective} 0
                                """),
                new Snippet("Timing", "Run every X seconds (game clock, no counter)",
                        "Runs on every multiple of the interval of the world's game time; survives reloads.",
                        List.of(SECONDS, FUNCTION, OBJECTIVE), """
                                # Needs once: scoreboard objectives add {objective} dummy
                                scoreboard players set #interval {objective} {ticks}
                                execute store result score #now {objective} run time query gametime
                                scoreboard players operation #now {objective} %= #interval {objective}
                                execute if score #now {objective} matches 0 run function {function}
                                """),
                new Snippet("Timing", "Run once after X seconds",
                        "Delays a function; running this again with replace restarts the wait.",
                        List.of(SECONDS, FUNCTION), "schedule function {function} {seconds}s replace\n"),
                new Snippet("Timing", "Cancel a scheduled function", "Stops a pending schedule.",
                        List.of(FUNCTION), "schedule clear {function}\n"),
                new Snippet("Players", "Per-player cooldown",
                        "Run as the player; stops early while the cooldown lasts. Count it down in a tick function.",
                        List.of(SECONDS, OBJECTIVE), """
                                # Needs once: scoreboard objectives add {objective} dummy
                                execute if score @s {objective} matches 1.. run return fail
                                scoreboard players set @s {objective} {ticks}
                                # In a tick function, count down:
                                # scoreboard players remove @a[scores={{objective}=1..}] {objective} 1
                                """),
                new Snippet("Players", "Do something once per player",
                        "Runs for each player who does not have the tag yet, then tags them.",
                        List.of(new Param("tag", "Tag name", "seen"), FUNCTION), """
                                execute as @a[tag=!{tag}] run function {function}
                                # In that function: tag @s add {tag}
                                """),
                new Snippet("Players", "As every player, at their position",
                        "The usual start of a per-player command.", List.of(), "execute as @a at @s run \n"),
                new Snippet("Players", "Only players holding an item", "Runs for players with the item in the main hand.",
                        List.of(new Param("item", "Item", "minecraft:stick")),
                        "execute as @a if items entity @s weapon.mainhand {item} at @s run \n"),
                new Snippet("Scores", "Random number", "Stores a random whole number between 1 and the maximum.",
                        List.of(new Param("max", "Highest number", "6"), OBJECTIVE),
                        "execute store result score #random {objective} run random value 1..{max}\n"),
                new Snippet("Scores", "Store a command's result in a score",
                        "Keeps what a command returns, such as how many entities matched.",
                        List.of(new Param("holder", "Score holder", "#count"), OBJECTIVE),
                        "execute store result score {holder} {objective} if entity @e[type=minecraft:zombie]\n"),
                new Snippet("Flow", "Stop this function when nothing matches",
                        "Leaves early so the lines below only run when the condition holds.",
                        List.of(), "execute unless entity @a run return 0\n"));
    }
}
