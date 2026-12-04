package me.m0dii.modules.scripting;

import java.util.List;
import java.util.Locale;

/** Ready-made code for the script editor's snippet palette (Ctrl+J). Bodies use 4-space indents. */
public final class ScriptSnippets {
    public record Snippet(String label, String detail, String body) {
    }

    private ScriptSnippets() {
    }

    /** {@code language} is "groovy", "kotlin" or "javascript". */
    public static List<Snippet> forLanguage(String language) {
        return switch (language == null ? "" : language.toLowerCase(Locale.ROOT)) {
            case "kotlin" -> KOTLIN;
            case "javascript" -> JAVASCRIPT;
            default -> GROOVY;
        };
    }

    private static final List<Snippet> GROOVY = List.of(
            new Snippet("Nearby entities", "loop over entities within 16 blocks", """
                    def box = player.getBoundingBox().inflate(16)
                    world.getEntities(player, box).each { entity ->
                        m0.print("${entity.getName().getString()} at ${entity.blockPosition()}")
                    }"""),
            new Snippet("Scan blocks around me", "count a block type in a cube", """
                    def center = player.blockPosition()
                    int found = 0
                    for (int x = -8; x <= 8; x++) {
                        for (int y = -4; y <= 4; y++) {
                            for (int z = -8; z <= 8; z++) {
                                def state = world.getBlockState(center.offset(x, y, z))
                                if (state.getBlock().toString().contains("diamond_ore")) {
                                    found++
                                }
                            }
                        }
                    }
                    m0.message("Found ${found} diamond ore")"""),
            new Snippet("Repeat with delay (async)", "needs // @async on at the top", """
                    // @async on
                    for (int i = 1; i <= 5; i++) {
                        m0.checkCancelled()
                        m0.actionbar("Step ${i}/5")
                        m0.sleep(1000)
                    }"""),
            new Snippet("Held item info", "id, count and components", """
                    def stack = player.getMainHandItem()
                    m0.print("${stack.getItem()} x${stack.getCount()}")
                    m0.print(stack.getComponents().toString())"""),
            new Snippet("Run commands", "send several commands", """
                    ["time set day", "weather clear"].each { cmd ->
                        m0.command(cmd)
                    }"""),
            new Snippet("Position and look", "where you are and where you face", """
                    m0.message(String.format("%.1f %.1f %.1f  yaw %.0f  pitch %.0f",
                            player.getX(), player.getY(), player.getZ(), player.getYRot(), player.getXRot()))"""),
            new Snippet("Hook: react to chat", "m0.on keeps running; stop with /runscript hooks clear", """
                    m0.on("chat") { e ->
                        if (e.message.toLowerCase().contains("hello")) {
                            m0.actionbar("Someone said hello")
                        }
                    }"""),
            new Snippet("Hook: item gained", "fires when the inventory grows", """
                    m0.on("item_gained") { e ->
                        m0.actionbar("+${e.delta} ${e.itemName} (now ${e.count})")
                    }"""),
            new Snippet("Hook: entity nearby", "fires once per entity within 32 blocks", """
                    m0.on("entity_nearby") { e ->
                        if (e.hostile) {
                            m0.message("${e.name} is ${e.distance} blocks away")
                        }
                    }"""),
            new Snippet("Timer: every N ticks", "20 ticks = 1 second; cancel with the id", """
                    def id = m0.every(20) {
                        m0.actionbar(m0.placeholders("{time(HH:mm:ss)}  HP {hp}"))
                    }
                    m0.after(200) { m0.cancel(id) }   // stop after 10 seconds"""),
            new Snippet("Saved counter", "m0.vars survives restarts; {var.name} shows it", """
                    def n = m0.vars.add("runs", 1)
                    m0.message("This script has run ${(int) n} time(s)")"""),
            new Snippet("Toggle a module", "ids: m0.modules.list()", """
                    boolean on = m0.modules.toggle("xray")
                    m0.actionbar("X-Ray is " + (on ? "ON" : "OFF"))"""),
            new Snippet("Select an item on the hotbar", "count and select", """
                    if (m0.inventory.selectItem("minecraft:diamond_pickaxe")) {
                        m0.actionbar("Pickaxe ready")
                    } else {
                        m0.message("No pickaxe on the hotbar; you carry ${m0.inventory.count("diamond")} diamonds")
                    }"""),
            new Snippet("What am I looking at", "block or entity under the crosshair", """
                    def hit = m0.lookingAt()
                    m0.message(hit == null ? "Nothing" : "${hit.type}: ${hit.name} (${hit.id})")
                    m0.message("Block below me: " + m0.blockAt((int) player.getX(), (int) player.getY() - 1, (int) player.getZ()))"""),
            new Snippet("Save and load a file", "config/m0-dev-tools/script-data", """
                    m0.fs.append("log.txt", "ran at " + m0.placeholders("{time(HH:mm:ss)}") + "\\n")
                    m0.print(m0.fs.read("log.txt"))"""),
            new Snippet("HTTP request (async)", "needs // @async on at the top", """
                    // @async on
                    def res = m0.http.get("https://api.modrinth.com/")
                    m0.print("HTTP ${res.status()}: ${res.body().take(80)}")"""),
            new Snippet("Catch and report errors", "see also /runscript errors", """
                    try {
                        // risky code here
                        m0.command("nonexistent")
                    } catch (Exception e) {
                        m0.message("Failed: " + e.message)
                    }""")
    );

    private static final List<Snippet> KOTLIN = List.of(
            new Snippet("Nearby entities", "loop over entities within 16 blocks", """
                    val box = player!!.boundingBox.inflate(16.0)
                    for (entity in world!!.getEntities(player, box)) {
                        m0.print("${entity.name.string} at ${entity.blockPosition()}")
                    }"""),
            new Snippet("Repeat with delay (async)", "needs // @async on at the top", """
                    // @async on
                    for (i in 1..5) {
                        m0.checkCancelled()
                        m0.actionbar("Step $i/5")
                        m0.sleep(1000)
                    }"""),
            new Snippet("Held item info", "id and count", """
                    val stack = player!!.mainHandItem
                    m0.print("${stack.item} x${stack.count}")"""),
            new Snippet("Run commands", "send several commands", """
                    listOf("time set day", "weather clear").forEach { m0.command(it) }"""),
            new Snippet("Hook: react to chat", "m0.on keeps running; stop with /runscript hooks clear", """
                    m0.on("chat") { e ->
                        if ((e["message"] as String).lowercase().contains("hello")) m0.actionbar("Someone said hello")
                    }"""),
            new Snippet("Hook: item gained", "fires when the inventory grows", """
                    m0.on("item_gained") { e -> m0.actionbar("+${e["delta"]} ${e["itemName"]} (now ${e["count"]})") }"""),
            new Snippet("Timer: every N ticks", "20 ticks = 1 second", """
                    val id = m0.every(20) { m0.actionbar(m0.placeholders("{time(HH:mm:ss)}  HP {hp}")) }
                    m0.after(200) { m0.cancel(id) }"""),
            new Snippet("Saved counter", "m0.vars survives restarts", """
                    val n = m0.vars.add("runs", 1.0)
                    m0.message("This script has run ${n.toInt()} time(s)")"""),
            new Snippet("Toggle a module", "ids: m0.modules.list()", """
                    val on = m0.modules.toggle("xray")
                    m0.actionbar("X-Ray is " + (if (on) "ON" else "OFF"))"""),
            new Snippet("Select an item on the hotbar", "count and select", """
                    if (m0.inventory.selectItem("minecraft:diamond_pickaxe")) m0.actionbar("Pickaxe ready")
                    else m0.message("No pickaxe; ${m0.inventory.count("diamond")} diamonds carried")"""),
            new Snippet("What am I looking at", "block or entity under the crosshair", """
                    val hit = m0.lookingAt()
                    m0.message(if (hit == null) "Nothing" else "${hit["type"]}: ${hit["name"]}")"""),
            new Snippet("Save and load a file", "config/m0-dev-tools/script-data", """
                    m0.fs.append("log.txt", "ran\\n")
                    m0.print(m0.fs.read("log.txt"))""")
    );

    private static final List<Snippet> JAVASCRIPT = List.of(
            new Snippet("Nearby entities", "loop over entities within 16 blocks", """
                    const box = player.getBoundingBox().inflate(16);
                    for (let entity of world.getEntities(player, box)) {
                        m0.print(entity.getName().getString() + " at " + entity.blockPosition());
                    }"""),
            new Snippet("Repeat with delay (async)", "needs // @async on at the top", """
                    // @async on
                    for (let i = 1; i <= 5; i++) {
                        m0.checkCancelled();
                        m0.actionbar("Step " + i + "/5");
                        m0.sleep(1000);
                    }"""),
            new Snippet("Run commands", "send several commands", """
                    ["time set day", "weather clear"].forEach(cmd => m0.command(cmd));"""),
            new Snippet("Hook: react to chat", "m0.on keeps running; stop with /runscript hooks clear", """
                    const onChat = e => {
                        if (String(e.get("message")).toLowerCase().includes("hello")) {
                            m0.actionbar("Someone said hello");
                        }
                    };
                    m0.on("chat", onChat);"""),
            new Snippet("Hook: item gained", "fires when the inventory grows", """
                    m0.on("item_gained", e => m0.actionbar("+" + e.get("delta") + " " + e.get("itemName")));"""),
            new Snippet("Timer: every N ticks", "20 ticks = 1 second", """
                    const id = m0.every(20, () => m0.actionbar(m0.placeholders("{time(HH:mm:ss)}  HP {hp}")));
                    m0.after(200, () => m0.cancel(id));"""),
            new Snippet("Saved counter", "m0.vars survives restarts", """
                    const n = m0.vars.add("runs", 1);
                    m0.message("This script has run " + n + " time(s)");"""),
            new Snippet("Toggle a module", "ids: m0.modules.list()", """
                    const on = m0.modules.toggle("xray");
                    m0.actionbar("X-Ray is " + (on ? "ON" : "OFF"));"""),
            new Snippet("Select an item on the hotbar", "count and select", """
                    if (m0.inventory.selectItem("minecraft:diamond_pickaxe")) {
                        m0.actionbar("Pickaxe ready");
                    } else {
                        m0.message("No pickaxe; " + m0.inventory.count("diamond") + " diamonds carried");
                    }"""),
            new Snippet("What am I looking at", "block or entity under the crosshair", """
                    const hit = m0.lookingAt();
                    m0.message(hit == null ? "Nothing" : hit.get("type") + ": " + hit.get("name"));"""),
            new Snippet("Save and load a file", "config/m0-dev-tools/script-data", """
                    m0.fs.append("log.txt", "ran\\n");
                    m0.print(m0.fs.read("log.txt"));""")
    );

    /** Indents every line after the first so a snippet lines up with the cursor's current indentation. */
    public static String indented(String body, String indent) {
        if (indent == null || indent.isEmpty()) {
            return body;
        }
        return body.replace("\n", "\n" + indent);
    }
}
