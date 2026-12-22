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

    /** Every script under the scripts folder as a '/'-separated path ("builders/walls.groovy"), sorted. */
    public static List<String> listScripts() {
        if (!Files.exists(SCRIPTS_DIR)) {
            return Collections.emptyList();
        }
        try (var stream = Files.walk(SCRIPTS_DIR)) {
            return stream.filter(Files::isRegularFile)
                    .filter(p -> ScriptTypes.isScriptFile(p.getFileName().toString()))
                    .map(ScriptStorage::relative)
                    .sorted(String.CASE_INSENSITIVE_ORDER)
                    .toList();
        } catch (IOException e) {
            return Collections.emptyList();
        }
    }

    /** Every folder under the scripts folder ("builders", "builders/walls"), sorted, including empty ones. */
    public static List<String> listFolders() {
        if (!Files.exists(SCRIPTS_DIR)) {
            return Collections.emptyList();
        }
        try (var stream = Files.walk(SCRIPTS_DIR)) {
            return stream.filter(Files::isDirectory)
                    .filter(p -> !p.equals(SCRIPTS_DIR))
                    .map(ScriptStorage::relative)
                    .sorted(String.CASE_INSENSITIVE_ORDER)
                    .toList();
        } catch (IOException e) {
            return Collections.emptyList();
        }
    }

    private static String relative(Path path) {
        return SCRIPTS_DIR.relativize(path).toString().replace('\\', '/');
    }

    /** True for a plain relative path: no "..", no drive or leading slash, no empty parts. */
    public static boolean isValidPath(@Nullable String name) {
        if (name == null || name.isBlank() || name.indexOf(':') >= 0 || name.startsWith("/") || name.startsWith("\\")) {
            return false;
        }
        for (String part : name.replace('\\', '/').split("/", -1)) {
            if (part.isBlank() || part.equals(".") || part.equals("..") || part.endsWith(".") || part.endsWith(" ")) {
                return false;
            }
        }
        return true;
    }

    /** The file for {@code name}, which must stay inside the scripts folder. */
    private static Path resolve(@NotNull String name) throws IOException {
        if (!isValidPath(name)) {
            throw new IOException("Invalid script path: " + name);
        }
        Path file = SCRIPTS_DIR.resolve(name).normalize();
        if (!file.startsWith(SCRIPTS_DIR.normalize())) {
            throw new IOException("Invalid script path: " + name);
        }
        return file;
    }

    /**
     * The script a {@code require}/{@code load}/{@code run} request means: "./x" and "../x" are relative to the
     * folder of {@code from}, anything else is relative to the scripts folder. A request without a script extension
     * gets {@code defaultExt}.
     */
    public static @NotNull String resolveModule(@Nullable String from, @NotNull String request, @Nullable String defaultExt)
            throws IOException {
        String text = request.strip().replace('\\', '/');
        String path;
        if (text.startsWith("./") || text.startsWith("../")) {
            java.util.ArrayDeque<String> parts = new java.util.ArrayDeque<>();
            String base = from == null ? "" : from.replace('\\', '/');
            int slash = base.lastIndexOf('/');
            if (slash >= 0) {
                for (String part : base.substring(0, slash).split("/")) {
                    parts.addLast(part);
                }
            }
            for (String part : text.split("/")) {
                if (part.equals("..")) {
                    if (parts.isEmpty()) {
                        throw new IOException("Module path leaves the scripts folder: " + request);
                    }
                    parts.removeLast();
                } else if (!part.equals(".") && !part.isEmpty()) {
                    parts.addLast(part);
                }
            }
            path = String.join("/", parts);
        } else {
            path = text;
        }
        if (defaultExt != null && !ScriptTypes.isScriptFile(path)) {
            path += defaultExt;
        }
        if (!isValidPath(path)) {
            throw new IOException("Invalid module path: " + request);
        }
        return path;
    }

    public static String readScript(@NotNull String name) throws IOException {
        return Files.readString(resolve(name));
    }

    /** Last modification time in ms, or 0 when the file is missing. */
    public static long lastModified(@NotNull String name) {
        try {
            Path file = resolve(name);
            return Files.exists(file) ? Files.getLastModifiedTime(file).toMillis() : 0L;
        } catch (IOException e) {
            return 0L;
        }
    }

    public static boolean exists(@NotNull String name) {
        try {
            return Files.exists(resolve(name));
        } catch (IOException e) {
            return false;
        }
    }

    public static void writeScript(@NotNull String name, @Nullable String content) throws IOException {
        ensureDir();
        Path file = resolve(name);
        Files.createDirectories(file.getParent());
        ConfigFileSafety.writeAtomically(file, content);
    }

    public static boolean deleteScript(@NotNull String name) throws IOException {
        return Files.deleteIfExists(resolve(name));
    }

    /** Renames or moves a script (the new name may be in another folder); keybinds and automation follow it. */
    public static boolean renameScript(@NotNull String oldName, @NotNull String newName) throws IOException {
        ensureDir();
        Path oldFile = resolve(oldName);
        Path newFile = resolve(newName);
        if (Files.exists(newFile) || !Files.exists(oldFile)) {
            return false;
        }
        Files.createDirectories(newFile.getParent());
        Files.move(oldFile, newFile);
        ScriptReferences.renamed(oldName, newName);
        return true;
    }

    public static boolean createFolder(@NotNull String folder) throws IOException {
        Path dir = resolve(folder);
        if (Files.exists(dir)) {
            return false;
        }
        Files.createDirectories(dir);
        return true;
    }

    /** Renames or moves a folder with everything in it; references to the scripts inside follow. */
    public static boolean renameFolder(@NotNull String oldFolder, @NotNull String newFolder) throws IOException {
        Path from = resolve(oldFolder);
        Path to = resolve(newFolder);
        if (!Files.isDirectory(from) || Files.exists(to) || (newFolder + "/").startsWith(oldFolder + "/")) {
            return false;
        }
        List<String> inside = listScripts().stream().filter(n -> n.startsWith(oldFolder + "/")).toList();
        Files.createDirectories(to.getParent());
        Files.move(from, to);
        for (String name : inside) {
            ScriptReferences.renamed(name, newFolder + name.substring(oldFolder.length()));
        }
        return true;
    }

    /** Deletes a folder only when it is empty (no scripts, no subfolders). */
    public static boolean deleteFolder(@NotNull String folder) throws IOException {
        Path dir = resolve(folder);
        if (!Files.isDirectory(dir)) {
            return false;
        }
        try (var entries = Files.list(dir)) {
            if (entries.findAny().isPresent()) {
                return false;
            }
        }
        return Files.deleteIfExists(dir);
    }

    private static final String EXAMPLES_MARKER = ".examples-installed";

    /** Starter scripts that explain how scripts work; written once, so deleting them is permanent. */
    private record Example(String name, String source) {
    }

    private static final List<Example> EXAMPLES = List.of(
            new Example("modules/lib/math-utils.js", """
                    // A module (JavaScript). Everything marked `export` can be imported by other JavaScript scripts.
                    // Modules live anywhere under the scripts folder; this one is imported as "examples/modules/lib/math-utils".

                    export function clamp(value, min, max) {
                        return Math.max(min, Math.min(max, value))
                    }

                    export function average(list) {
                        let sum = 0
                        for (let i = 0; i < list.length; i++) {
                            sum += list[i]
                        }
                        return list.length === 0 ? 0 : sum / list.length
                    }

                    export const GOLDEN = 1.618
                    """),
            new Example("modules/lib/format.js", """
                    // A module that imports another module. "./" means: next to this file.
                    import { average } from "./math-utils"

                    export function describeNumbers(list) {
                        return list.length + " numbers, average " + average(list).toFixed(1)
                    }

                    // One default export per module: `import shout from "./lib/format"` gets this.
                    export default function shout(text) {
                        return text.toUpperCase() + "!"
                    }
                    """),
            new Example("modules/import-demo.js", """
                    // Run this one (JavaScript). It imports the modules in modules/lib.
                    // Same-language imports only: JavaScript imports JavaScript. To run a script in another
                    // language use m0.run (see run-chain.js).
                    import shout from "./lib/format"
                    import { describeNumbers } from "./lib/format"
                    import { clamp, GOLDEN } from "examples/modules/lib/math-utils"   // no "./": starts at the scripts folder
                    import * as math from "./lib/math-utils"                 // everything the module exports

                    m0.message(shout("imports work"))
                    m0.message(describeNumbers([1, 2, 3, 4]))
                    m0.message("clamp(15, 0, 10) = " + clamp(15, 0, 10) + ", golden = " + GOLDEN)
                    m0.message("average via namespace: " + math.average([10, 20]))
                    """),
            new Example("modules/lib/blocks.groovy", """
                    // A module (Groovy). Every method here can be called by the script that loads it with m0.load.
                    // A variable set WITHOUT `def` is visible too (see `greeting`).

                    greeting = "Hello"

                    def describePos(pos) {
                        "${pos.x}, ${pos.y}, ${pos.z}"
                    }

                    def line(String label, value) {
                        "${label}: ${value}"
                    }
                    """),
            new Example("modules/load-demo.groovy", """
                    // Run this one (Groovy). m0.load runs a Groovy script once and gives you its methods.
                    // "./" is relative to this file; without it the path starts at the scripts folder.
                    def blocks = m0.load("./lib/blocks")

                    m0.message(blocks.line("You are at", blocks.describePos(player.blockPosition())))
                    m0.message(blocks.greeting + ", " + player.getName().getString())
                    """),
            new Example("modules/lib/report.groovy", """
                    // A script meant to be started with m0.run(..., args). `args` is whatever the caller passed;
                    // the last expression is the result the caller gets back.
                    "${args.title}: ${args.count} thing(s), reported by ${m0.scriptName()}"
                    """),
            new Example("modules/run-chain.js", """
                    // m0.run starts another script (any language) and returns its result.
                    // Scripts that call each other in a loop stop with an error instead of hanging.
                    var answer = m0.run("examples/modules/lib/report.groovy", { title: "Nearby", count: 3 })
                    m0.message("The Groovy script answered: " + answer)
                    """),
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
    private static final String EXAMPLES_DIR = "examples";

    /** Where a starter script lives: everything starter-made sits under examples/. */
    private static Path exampleFile(String name) {
        return SCRIPTS_DIR.resolve(EXAMPLES_DIR).resolve(name);
    }

    /** Earlier versions wrote the starters straight into the scripts folder: move them (edits and all) under examples/. */
    private static void moveStartersIntoExamples() throws IOException {
        java.util.List<String> names = new java.util.ArrayList<>();
        EXAMPLES.forEach(e -> names.add(e.name()));
        names.addAll(RESOURCE_EXAMPLES.keySet());
        for (String name : names) {
            Path old = SCRIPTS_DIR.resolve(name);
            Path target = exampleFile(name);
            if (Files.isRegularFile(old) && !Files.exists(target)) {
                Files.createDirectories(target.getParent());
                Files.move(old, target);
                ScriptReferences.renamed(name, EXAMPLES_DIR + "/" + name);
            }
        }
        // The folders the old layout left behind (modules/lib, modules) go when empty.
        for (String dir : new String[]{"modules/lib", "modules"}) {
            Path path = SCRIPTS_DIR.resolve(dir);
            if (Files.isDirectory(path)) {
                try (var entries = Files.list(path)) {
                    if (entries.findAny().isEmpty()) {
                        Files.delete(path);
                    }
                }
            }
        }
    }

    public static void ensureExamples() throws IOException {
        ensureDir();
        moveStartersIntoExamples();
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
                Path file = exampleFile(example.name());
                if (!Files.exists(file)) {
                    Files.createDirectories(file.getParent());
                    ConfigFileSafety.writeAtomically(file, example.source());
                }
            }
        }
        for (java.util.Map.Entry<String, String> entry : RESOURCE_EXAMPLES.entrySet()) {
            if (installed.add(entry.getKey())) {
                changed = true;
                Path file = exampleFile(entry.getKey());
                String source = readResource(entry.getValue());
                if (source != null && !Files.exists(file)) {
                    ConfigFileSafety.writeAtomically(file, source);
                }
            }
        }
        if (changed) {
            StringBuilder out = new StringBuilder("Starter scripts were written here once. Delete a line to get that script again.\n");
            installed.forEach(name -> out.append("installed: ").append(name).append('\n'));
            ConfigFileSafety.writeAtomically(marker, out.toString());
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
