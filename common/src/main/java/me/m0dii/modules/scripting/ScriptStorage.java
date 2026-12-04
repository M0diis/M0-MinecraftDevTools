package me.m0dii.modules.scripting;

import me.m0dii.utils.ModText;
import me.m0dii.utils.ConfigFileSafety;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Collections;
import java.util.List;

@SuppressWarnings("unused")
public final class ScriptStorage {
    private static final Path SCRIPTS_DIR = Paths.get("config/m0-dev-tools/scripts");
    public static final String AUTOMATION_HEARTBEAT = "heartbeat.groovy";

    private ScriptStorage() {
    }

    public static void ensureDir() throws IOException {
        Files.createDirectories(SCRIPTS_DIR);
    }

    public static List<String> listScripts() {
        if (!Files.exists(SCRIPTS_DIR)) {
            return Collections.emptyList();
        }
        try (var stream = Files.list(SCRIPTS_DIR)) {
            return stream.filter(p -> ScriptTypes.isScriptFile(p.getFileName().toString()))
                    .map(p -> p.getFileName().toString())
                    .sorted()
                    .toList();
        } catch (IOException e) {
            return Collections.emptyList();
        }
    }

    public static String readScript(@NotNull String name) throws IOException {
        Path file = SCRIPTS_DIR.resolve(name);
        return Files.readString(file);
    }

    /** Last modification time in ms, or 0 when the file is missing. */
    public static long lastModified(@NotNull String name) {
        try {
            Path file = SCRIPTS_DIR.resolve(name);
            return Files.exists(file) ? Files.getLastModifiedTime(file).toMillis() : 0L;
        } catch (IOException e) {
            return 0L;
        }
    }

    public static boolean exists(@NotNull String name) {
        return Files.exists(SCRIPTS_DIR.resolve(name));
    }

    public static void writeScript(@NotNull String name, @Nullable String content) throws IOException {
        ensureDir();
        Path file = SCRIPTS_DIR.resolve(name);
        ConfigFileSafety.writeAtomically(file, content);
    }

    public static boolean deleteScript(@NotNull String name) throws IOException {
        Path file = SCRIPTS_DIR.resolve(name);
        return Files.deleteIfExists(file);
    }

    public static boolean renameScript(@NotNull String oldName, @NotNull String newName) throws IOException {
        ensureDir();

        Path oldFile = SCRIPTS_DIR.resolve(oldName);
        Path newFile = SCRIPTS_DIR.resolve(newName);

        if (Files.exists(newFile)) {
            return false;
        }

        Files.move(oldFile, newFile);
        return true;
    }

    private static final String EXAMPLES_MARKER = ".examples-installed";

    /** Starter scripts that explain how scripts work; written once, so deleting them is permanent. */
    private record Example(String name, String source) {
    }

    private static final List<Example> EXAMPLES = List.of(
            new Example("example-1-hello.groovy", """
                    // Your first script (Groovy). Run it from the Scripts tab or bind it to a key.
                    // Every script gets: client, player, world, options, and the `m0` helper.
                    // Press Ctrl+Space in the editor for suggestions and Ctrl+J for ready-made snippets.

                    m0.message("Hello, " + player.getName().getString() + "!")
                    m0.actionbar("You are at " + player.blockPosition().toShortString())

                    // {placeholders} work in scripts too: the same ones as in macros and the HUD canvas.
                    m0.message(m0.placeholders("Health {hp}/{max_hp}, food {food}"))

                    // The last expression is the script's result, shown in the Console tab.
                    "done"
                    """),
            new Example("example-2-ore-scanner.groovy", """
                    // Counts ores in the loaded blocks around you (Groovy).
                    // Change `radius` or the list of names to look for something else.

                    int radius = 12
                    def wanted = ["diamond_ore", "iron_ore", "gold_ore", "emerald_ore", "ancient_debris"]
                    def counts = [:]
                    def center = player.blockPosition()

                    for (int x = -radius; x <= radius; x++) {
                        for (int y = -radius; y <= radius; y++) {
                            for (int z = -radius; z <= radius; z++) {
                                def name = world.getBlockState(center.offset(x, y, z)).getBlock().toString()
                                def hit = wanted.find { name.contains(it) }
                                if (hit) {
                                    counts[hit] = (counts[hit] ?: 0) + 1
                                }
                            }
                        }
                    }

                    if (counts.isEmpty()) {
                        m0.message("No ore within ${radius} blocks.")
                    } else {
                        counts.each { name, amount -> m0.message("${name}: ${amount}") }
                    }
                    counts.toString()
                    """),
            new Example("example-3-countdown.groovy", """
                    // @async on
                    // The line above makes the script run in the background, so it may wait with m0.sleep
                    // without freezing the game. Anything that touches the game from an async script is
                    // done for you by the m0 helper (m0.message, m0.actionbar, m0.command, ...).

                    for (int i = 5; i >= 1; i--) {
                        m0.checkCancelled()          // lets the Stop button end the script
                        m0.actionbar("Starting in " + i + "...")
                        m0.sleep(1000)               // milliseconds
                    }
                    m0.actionbar("Go!")
                    // m0.command("/time set day")   // uncomment to send a command at the end
                    """),
            new Example("example-4-hotbar-report.js", """
                    // Lists what is in your hotbar (JavaScript).
                    // Scripts get: client, player, world, options, and the `m0` helper.

                    let inventory = player.getInventory();
                    let lines = [];
                    for (let slot = 0; slot < 9; slot++) {
                        let stack = inventory.getItem(slot);
                        if (!stack.isEmpty()) {
                            lines.push((slot + 1) + ": " + stack.getCount() + " x " + stack.getHoverName().getString());
                        }
                    }

                    if (lines.length === 0) {
                        m0.message("Your hotbar is empty.");
                    } else {
                        lines.forEach(function (line) { m0.message(line); });
                    }
                    lines.length + " stacks";
                    """),
            new Example("example-5-nearby-mobs.js", """
                    // Counts the entities around you by kind (JavaScript).

                    let radius = 24;
                    let box = player.getBoundingBox().inflate(radius);
                    let entities = world.getEntities(player, box);
                    let counts = {};
                    for (let i = 0; i < entities.size(); i++) {
                        let name = entities.get(i).getName().getString();
                        counts[name] = (counts[name] || 0) + 1;
                    }

                    let names = Object.keys(counts);
                    if (names.length === 0) {
                        m0.message("Nothing within " + radius + " blocks.");
                    }
                    names.forEach(function (name) {
                        m0.message(counts[name] + " x " + name);
                    });
                    names.length + " kinds";
                    """),
            new Example("example-6-health-watch.js", """
                    // @async on
                    // Watches your health for 30 seconds and warns you when it is low (JavaScript).
                    // @async scripts may sleep; press Stop in the Scripts tab to end it early.

                    let warned = false;
                    for (let second = 0; second < 30; second++) {
                        m0.checkCancelled();
                        let hp = m0.call(function () { return player.getHealth(); });
                        if (hp <= 6 && !warned) {
                            m0.message("Low health: " + Math.round(hp) + " HP!");
                            warned = true;
                        } else if (hp > 10) {
                            warned = false;
                        }
                        m0.sleep(1000);
                    }
                    m0.message("Health watch finished.");
                    """));

    /** Starter scripts read from the mod's resources (the same files as the repository's example_scripts folder). */
    private static final java.util.Map<String, String> RESOURCE_EXAMPLES = new java.util.LinkedHashMap<>();

    static {
        RESOURCE_EXAMPLES.put("example-7-chat-reactor.groovy", "example_scripts/utility/chat-reactor.groovy");
        RESOURCE_EXAMPLES.put("example-8-timers.js", "example_scripts/utility/timers.js");
        RESOURCE_EXAMPLES.put("example-9-hotbar-helper.groovy", "example_scripts/inventory/hotbar-helper.groovy");
        RESOURCE_EXAMPLES.put("example-10-look-and-scan.js", "example_scripts/world/look-and-scan.js");
        RESOURCE_EXAMPLES.put("example-11-data-and-web.groovy", "example_scripts/utility/data-and-web.groovy");
        RESOURCE_EXAMPLES.put("example-12-placeholder-tricks.js", "example_scripts/utility/placeholder-tricks.js");
        RESOURCE_EXAMPLES.put("example-13-module-switcher.groovy", "example_scripts/utility/module-switcher.groovy");
        RESOURCE_EXAMPLES.put("example-14-debugging-tour.groovy", "example_scripts/utility/debugging-tour.groovy");
        RESOURCE_EXAMPLES.put("example-15-diamond-counter.js", "example_scripts/utility/diamond-counter.js");
    }

    private static @Nullable String readResource(String path) {
        try (var in = ScriptStorage.class.getClassLoader().getResourceAsStream(path)) {
            return in == null ? null : new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
        } catch (IOException e) {
            return null;
        }
    }

    /**
     * Writes each starter script into the scripts folder once. The marker file lists what was written, so a script
     * you deleted stays deleted, and starters added in a later version still appear.
     */
    public static void ensureExamples() throws IOException {
        ensureDir();
        Path marker = SCRIPTS_DIR.resolve(EXAMPLES_MARKER);
        java.util.Set<String> installed = new java.util.LinkedHashSet<>();
        if (Files.exists(marker)) {
            for (String line : Files.readAllLines(marker)) {
                if (line.startsWith("installed: ")) {
                    installed.add(line.substring("installed: ".length()).trim());
                }
            }
            if (installed.isEmpty()) {
                // A marker from before the list existed: the first six starters were written back then.
                EXAMPLES.forEach(e -> installed.add(e.name()));
            }
        }
        boolean changed = !Files.exists(marker);
        for (Example example : EXAMPLES) {
            if (installed.add(example.name())) {
                changed = true;
                Path file = SCRIPTS_DIR.resolve(example.name());
                if (!Files.exists(file)) {
                    Files.writeString(file, example.source());
                }
            }
        }
        for (java.util.Map.Entry<String, String> entry : RESOURCE_EXAMPLES.entrySet()) {
            if (installed.add(entry.getKey())) {
                changed = true;
                Path file = SCRIPTS_DIR.resolve(entry.getKey());
                String source = readResource(entry.getValue());
                if (source != null && !Files.exists(file)) {
                    Files.writeString(file, source);
                }
            }
        }
        if (changed) {
            StringBuilder out = new StringBuilder("Starter scripts were written here once. Delete a line to get that script again.\n");
            installed.forEach(name -> out.append("installed: ").append(name).append('\n'));
            Files.writeString(marker, out.toString());
        }
    }

    public static void ensureAutomationExamples() throws IOException {
        ensureDir();
        Path heartbeat = SCRIPTS_DIR.resolve(AUTOMATION_HEARTBEAT);
        if (!Files.exists(heartbeat)) {
            Files.writeString(heartbeat, """
                    // Example automation script. Available bindings: event, client, player, world
                    def eventType = event.type().name()
                    player?.sendSystemMessage(net.minecraft.network.chat.ModText.line("automation", eventType))
                    "ok"
                    """);
        }
    }
}
