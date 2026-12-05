package me.m0dii.modules.scripting;

import me.m0dii.ModInfo;
import me.m0dii.modules.macros.CommandMacros;
import me.m0dii.modules.macros.MacroPlaceholders;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Supplier;

/**
 * The {@code m0} helper available to every script.
 * <pre>
 * m0.print("hello")                   // line in the script editor's Console tab
 * m0.message("hello")                 // local chat line (only you see it)
 * m0.actionbar("hello")               // action bar text
 * m0.chat("hello everyone")           // sends a chat message
 * m0.command("time set day")          // sends a command (leading '/' optional)
 * m0.placeholders("{player.x}")       // expands macro placeholders
 * m0.macro("my_macro")                // runs a saved macro
 * m0.sleep(500)                       // @async scripts only
 * m0.sync { player.jumpFromGround() } // run on the client thread (use from @async scripts)
 * def hp = m0.call { player.health }  // same, returning a value
 * m0.checkCancelled()                 // call in long loops so /runscript stop and timeouts work
 * </pre>
 * All chat/command/message helpers are safe to call from {@code @async} scripts; they hop to the client thread.
 */
public final class ScriptApi {
    private static final long MAIN_THREAD_WAIT_SLICE_MS = 50L;

    private static final int MAX_DEPTH = 16;

    private final ScriptJob job;
    /** The script this helper belongs to; differs from the job's name inside a script started with {@link #run}. */
    private final String name;
    /** Modules already loaded in this run, shared with the helpers of scripts it starts. */
    private final java.util.Map<String, Object> loadedModules;
    private final java.util.ArrayDeque<String> stack;

    ScriptApi(ScriptJob job) {
        this(job, job.name(), new java.util.HashMap<>(), new java.util.ArrayDeque<>(java.util.List.of(job.name())));
    }

    private ScriptApi(ScriptJob job, String name, java.util.Map<String, Object> loadedModules, java.util.ArrayDeque<String> stack) {
        this.job = job;
        this.name = name;
        this.loadedModules = loadedModules;
        this.stack = stack;
    }

    // ---- other scripts ----------------------------------------------------------------------------------------

    /** Runs another script (any language) and returns its result: {@code m0.run("lib/greet.js")}. */
    public Object run(String script) {
        return run(script, null);
    }

    /** Like {@link #run(String)}; the script sees {@code args} as a variable called {@code args}. */
    public Object run(String script, Object args) {
        String target = resolve(script, null);
        enter(target);
        try {
            java.util.Map<String, Object> context = ScriptEnvironment.defaultContext();
            context.put("m0", new ScriptApi(job, target, loadedModules, stack));
            context.put("args", args);
            return ScriptTypes.managerFor(target).runScript(read(target), context, job);
        } finally {
            stack.removeLast();
        }
    }

    /**
     * Groovy: runs a script once per run and returns it as an object, so its methods can be called:
     * {@code def utils = m0.load("lib/utils"); utils.greet("you")}. In JavaScript use {@code import}/{@code require}.
     */
    public Object load(String script) {
        String target = resolve(script, ScriptTypes.GROOVY_EXT);
        if (!ScriptTypes.isGroovy(target)) {
            throw new ScriptExecutionException("m0.load works for Groovy scripts; use import/require in JavaScript: " + script, null);
        }
        if (loadedModules.containsKey(target)) {
            return loadedModules.get(target);
        }
        enter(target);
        try {
            java.util.Map<String, Object> context = ScriptEnvironment.defaultContext();
            context.put("m0", new ScriptApi(job, target, loadedModules, stack));
            Object module = ((GroovyScriptManager) ScriptTypes.groovy()).loadModule(read(target), context, job);
            loadedModules.put(target, module);
            return module;
        } finally {
            stack.removeLast();
        }
    }

    private String resolve(String script, String defaultExt) {
        try {
            String ext = defaultExt;
            if (ext == null && !ScriptTypes.isScriptFile(script)) {
                // No extension: the caller's own language.
                ext = ScriptTypes.isJavaScript(name) ? ScriptTypes.JAVASCRIPT_EXT
                        : ScriptTypes.isKotlin(name) ? ScriptTypes.KOTLIN_EXT : ScriptTypes.GROOVY_EXT;
            }
            return ScriptStorage.resolveModule(name, script, ext);
        } catch (java.io.IOException e) {
            throw new ScriptExecutionException(e.getMessage(), e);
        }
    }

    private String read(String target) {
        try {
            return ScriptStorage.readScript(target);
        } catch (java.io.IOException e) {
            throw new ScriptExecutionException("Cannot find script '" + target + "'", e);
        }
    }

    private void enter(String target) {
        if (stack.contains(target)) {
            throw new ScriptExecutionException("Scripts call each other in a loop: " + String.join(" -> ", stack) + " -> " + target, null);
        }
        if (stack.size() >= MAX_DEPTH) {
            throw new ScriptExecutionException("Scripts call each other too deeply (" + MAX_DEPTH + " levels)", null);
        }
        stack.addLast(target);
    }

    // ---- info -------------------------------------------------------------------------------------------------

    public boolean isAsync() {
        return job.isAsync();
    }

    public String scriptName() {
        return name;
    }

    public Minecraft client() {
        return Minecraft.getInstance();
    }

    public LocalPlayer player() {
        return Minecraft.getInstance().player;
    }

    public ClientLevel world() {
        return Minecraft.getInstance().level;
    }

    // ---- output -----------------------------------------------------------------------------------------------

    public void message(Object text) {
        String value = job.text(text);
        sync(() -> {
            LocalPlayer player = Minecraft.getInstance().player;
            if (player != null) {
                player.sendSystemMessage(Component.literal(value));
            }
        });
    }

    public void actionbar(Object text) {
        String value = job.text(text);
        sync(() -> {
            LocalPlayer player = Minecraft.getInstance().player;
            if (player != null) {
                player.sendOverlayMessage(Component.literal(value));
            }
        });
    }

    public void chat(Object text) {
        String value = job.text(text);
        if (value.isBlank()) {
            return;
        }
        sync(() -> {
            LocalPlayer player = Minecraft.getInstance().player;
            if (player != null) {
                player.connection.sendChat(value);
            }
        });
    }

    public void command(Object text) {
        String value = job.text(text).trim();
        if (value.startsWith("/")) {
            value = value.substring(1);
        }
        if (value.isBlank()) {
            return;
        }
        String command = value;
        sync(() -> {
            LocalPlayer player = Minecraft.getInstance().player;
            if (player != null) {
                player.connection.sendCommand(command);
            }
        });
    }

    /** A line in the script editor's Console tab (and the log). */
    public void print(Object text) {
        String value = job.text(text);
        ScriptConsole.add(ScriptConsole.Level.INFO, value);
        ModInfo.LOGGER.info("[script {}] {}", job.name(), value);
    }

    public void log(Object text) {
        ModInfo.LOGGER.info("[script {}] {}", job.name(), job.text(text));
    }

    /** One-line help for each helper, shown next to the editor's completion suggestions. */
    public static String describe(String method) {
        return switch (method) {
            case "print" -> "line in the Console tab";
            case "log" -> "write to the game log";
            case "message" -> "chat line only you see";
            case "actionbar" -> "action bar text";
            case "chat" -> "send a chat message";
            case "command" -> "send a command ('/' optional)";
            case "placeholders" -> "expand {placeholders}";
            case "macro" -> "run a saved macro by id";
            case "sleep" -> "wait (async scripts only)";
            case "sync" -> "run on the game thread";
            case "call" -> "run on the game thread, return value";
            case "checkCancelled" -> "stop here if cancelled";
            case "isCancelled" -> "true after stop/timeout";
            case "isAsync" -> "true in @async scripts";
            case "scriptName" -> "this script's file name";
            case "client", "player", "world" -> "Minecraft " + method;
            case "getVars", "vars" -> "saved variables: get, set, add, toggle";
            case "getModules", "modules" -> "switch modules: toggle, enable, list";
            case "getInventory", "inventory" -> "count, find, select items";
            case "getFs", "fs" -> "small files: read, write, append";
            case "getHttp", "http" -> "get / post (@async scripts)";
            case "getClipboard", "setClipboard" -> "read or set the clipboard";
            case "definePlaceholder" -> "make {name} expand to a template";
            case "removePlaceholder" -> "remove your placeholder";
            case "blockAt" -> "block id at x, y, z";
            case "lookingAt" -> "block or entity under the crosshair";
            case "nearbyEntities" -> "entities within a radius";
            case "on" -> "run a function on every chat/tick/... event";
            case "every" -> "run a function every N ticks";
            case "after" -> "run a function once after N ticks";
            case "cancel" -> "stop a hook or timer by its id";
            case "clearHooks" -> "stop all hooks of this script";
            default -> "";
        };
    }

    // ---- helpers: variables, modules, inventory, files, network ------------------------------------------------

    private static final ScriptHelpers.Vars VARS = new ScriptHelpers.Vars();
    private static final ScriptHelpers.Fs FS = new ScriptHelpers.Fs();
    private static final ScriptHelpers.Http HTTP = new ScriptHelpers.Http();
    private ScriptHelpers.Modules modules;
    private ScriptHelpers.Inventory inventory;

    /** Saved values shared with rules, macros and the HUD: m0.vars.set("kills", 3); {var.kills} shows it. */
    public ScriptHelpers.Vars getVars() {
        return VARS;
    }

    /** Turn the mod's modules on and off: m0.modules.toggle("xray"). */
    public ScriptHelpers.Modules getModules() {
        if (modules == null) {
            modules = new ScriptHelpers.Modules(this);
        }
        return modules;
    }

    /** Count, find and select items: m0.inventory.count("diamond"). */
    public ScriptHelpers.Inventory getInventory() {
        if (inventory == null) {
            inventory = new ScriptHelpers.Inventory(this);
        }
        return inventory;
    }

    /** Small files in config/m0-dev-tools/script-data: m0.fs.write("notes.txt", "hi"). */
    public ScriptHelpers.Fs getFs() {
        return FS;
    }

    /** m0.http.get(url) / post(url, body); @async scripts only. */
    public ScriptHelpers.Http getHttp() {
        return HTTP;
    }

    /** Makes {name} expand to {@code template} everywhere placeholders work; returns false for an invalid name. */
    public boolean definePlaceholder(String name, String template) {
        return me.m0dii.modules.variables.CustomPlaceholders.define(name, template);
    }

    public boolean removePlaceholder(String name) {
        return me.m0dii.modules.variables.CustomPlaceholders.remove(name);
    }

    public String getClipboard() {
        return call(() -> Minecraft.getInstance().keyboardHandler.getClipboard());
    }

    public void setClipboard(Object text) {
        String value = job.text(text);
        sync(() -> Minecraft.getInstance().keyboardHandler.setClipboard(value));
    }

    // ---- world --------------------------------------------------------------------------------------------------

    /** The block id at a position, e.g. "minecraft:stone"; "minecraft:air" when unloaded. */
    public String blockAt(int x, int y, int z) {
        return call(() -> {
            ClientLevel level = Minecraft.getInstance().level;
            return level == null ? "minecraft:air"
                    : net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(level.getBlockState(new net.minecraft.core.BlockPos(x, y, z)).getBlock()).toString();
        });
    }

    /** What the crosshair points at: {type: "block"|"entity", id, name, x, y, z}, or null. */
    public java.util.Map<String, Object> lookingAt() {
        return call(() -> {
            Minecraft mc = Minecraft.getInstance();
            java.util.Map<String, Object> out = new java.util.LinkedHashMap<>();
            if (mc.level != null && mc.hitResult instanceof net.minecraft.world.phys.BlockHitResult hit
                    && hit.getType() == net.minecraft.world.phys.HitResult.Type.BLOCK) {
                var state = mc.level.getBlockState(hit.getBlockPos());
                out.put("type", "block");
                out.put("id", net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString());
                out.put("name", state.getBlock().getName().getString());
                out.put("x", hit.getBlockPos().getX());
                out.put("y", hit.getBlockPos().getY());
                out.put("z", hit.getBlockPos().getZ());
                return out;
            }
            if (mc.hitResult instanceof net.minecraft.world.phys.EntityHitResult hit) {
                var e = hit.getEntity();
                out.put("type", "entity");
                out.put("id", net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).toString());
                out.put("name", e.getName().getString());
                out.put("x", e.getX());
                out.put("y", e.getY());
                out.put("z", e.getZ());
                return out;
            }
            return null;
        });
    }

    /** Entities within {@code radius} blocks (max 64), nearest first: {type, name, distance, x, y, z, hostile, player}. */
    public java.util.List<java.util.Map<String, Object>> nearbyEntities(double radius) {
        return call(() -> {
            java.util.List<java.util.Map<String, Object>> out = new java.util.ArrayList<>();
            LocalPlayer p = Minecraft.getInstance().player;
            if (p == null) {
                return out;
            }
            double r = Math.clamp(radius, 1.0D, 64.0D);
            for (var e : p.level().getEntities(p, p.getBoundingBox().inflate(r))) {
                double d = Math.sqrt(e.distanceToSqr(p));
                if (d > r) {
                    continue;
                }
                java.util.Map<String, Object> row = new java.util.LinkedHashMap<>();
                row.put("type", net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).toString());
                row.put("name", e.getName().getString());
                row.put("distance", Math.round(d * 10.0D) / 10.0D);
                row.put("x", e.getX());
                row.put("y", e.getY());
                row.put("z", e.getZ());
                row.put("hostile", e instanceof net.minecraft.world.entity.monster.Enemy);
                row.put("player", e instanceof net.minecraft.world.entity.player.Player);
                out.add(row);
            }
            out.sort(java.util.Comparator.comparingDouble(m -> (Double) m.get("distance")));
            return out;
        });
    }

    // ---- hooks and timers ---------------------------------------------------------------------------------------

    /**
     * Calls {@code handler(event)} for every event of that kind, until cancelled. Events: chat, tick, move, join,
     * leave, death, health, food, level, key, or any automation event name (item_gained, entity_nearby, ...). The
     * event is a map of its fields ({@code event.message} for chat). Returns an id for {@link #cancel(long)}.
     */
    public long on(String event, java.util.function.Consumer<java.util.Map<String, Object>> handler) {
        return ScriptHooks.on(job.name(), event, handler);
    }

    /** Runs {@code task} every {@code ticks} game ticks (20 = one second) until cancelled. */
    public long every(int ticks, Runnable task) {
        return ScriptHooks.every(job.name(), ticks, task);
    }

    /** Runs {@code task} once after {@code ticks} game ticks. */
    public long after(int ticks, Runnable task) {
        return ScriptHooks.after(job.name(), ticks, task);
    }

    public boolean cancel(long hookId) {
        return ScriptHooks.cancel(hookId);
    }

    /** Cancels every hook and timer this script registered. */
    public int clearHooks() {
        return ScriptHooks.clear(job.name());
    }

    // ---- macros -----------------------------------------------------------------------------------------------

    public String placeholders(Object text) {
        String value = job.text(text);
        return call(() -> MacroPlaceholders.expand(Minecraft.getInstance(), value));
    }

    public boolean macro(String macroId) {
        return Boolean.TRUE.equals(call(() -> CommandMacros.runMacroById(macroId)));
    }

    // ---- flow control -----------------------------------------------------------------------------------------

    public boolean isCancelled() {
        return job.isCancelled();
    }

    public void checkCancelled() {
        job.checkCancelled();
    }

    /** Pauses an {@code @async} script. Not allowed on the client thread, where it would freeze the game. */
    public void sleep(long millis) {
        if (ScriptRunner.isOnMainThread()) {
            throw new ScriptExecutionException("m0.sleep() freezes the game on the client thread; add '// @async on' to the script.");
        }
        long deadline = System.currentTimeMillis() + Math.max(0L, millis);
        while (true) {
            job.checkCancelled();
            long left = deadline - System.currentTimeMillis();
            if (left <= 0L) {
                return;
            }
            try {
                Thread.sleep(Math.min(left, MAIN_THREAD_WAIT_SLICE_MS));
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                job.checkCancelled();
                throw new ScriptExecutionException("Script '" + job.name() + "' was interrupted.");
            }
        }
    }

    /** Runs {@code action} on the client thread and waits for it. Runs directly when already on it. */
    public void sync(Runnable action) {
        call(() -> {
            action.run();
            return null;
        });
    }

    /** Runs {@code action} on the client thread and returns its value. Runs directly when already on it. */
    public <T> T call(Supplier<T> action) {
        job.checkCancelled();
        if (ScriptRunner.isOnMainThread()) {
            return action.get();
        }
        CompletableFuture<T> future = new CompletableFuture<>();
        ScriptRunner.runOnMainThread(() -> {
            try {
                job.checkCancelled();
                future.complete(action.get());
            } catch (Throwable t) {
                future.completeExceptionally(t);
            }
        });
        while (true) {
            job.checkCancelled();
            try {
                return future.get(MAIN_THREAD_WAIT_SLICE_MS, TimeUnit.MILLISECONDS);
            } catch (TimeoutException ignored) {
                // keep waiting, but stay responsive to cancellation
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                job.checkCancelled();
                throw new ScriptExecutionException("Script '" + job.name() + "' was interrupted.");
            } catch (ExecutionException e) {
                Throwable cause = e.getCause() == null ? e : e.getCause();
                if (cause instanceof RuntimeException runtime) {
                    throw runtime;
                }
                throw new ScriptExecutionException("Client-thread call failed: " + cause, cause);
            }
        }
    }

    @Override
    public String toString() {
        return "m0 (script helper; see ScriptApi for methods)";
    }
}
