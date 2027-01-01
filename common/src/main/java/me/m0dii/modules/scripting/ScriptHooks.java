package me.m0dii.modules.scripting;

import me.m0dii.modules.automation.AutomationEngine;
import me.m0dii.modules.automation.AutomationEvent;
import me.m0dii.modules.automation.AutomationEventType;
import me.m0dii.modules.automation.AutomationModule;
import me.m0dii.modules.automation.EventBus;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

/**
 * Event hooks and timers that scripts register with {@code m0.on}, {@code m0.every} and {@code m0.after}. They keep
 * running after the script itself has finished, on the client thread, until cancelled or the game closes.
 */
public final class ScriptHooks {
    public record Hook(long id, String owner, String kind, String what) {
        public String describe() {
            return "#" + id + " " + kind + " " + what + "  (" + owner + ")";
        }
    }

    private static final int MAX_HOOKS = 100;
    private static final int MAX_CONSECUTIVE_ERRORS = 5;
    private static final Map<Long, Entry> HOOKS = new LinkedHashMap<>();
    private static long nextId = 1L;

    private record Entry(Hook info, Runnable cancel) {
    }

    private ScriptHooks() {
    }

    /** Accepts enum names in any case, plus short names: chat, tick, move, join, leave, death, health, food, level, key. */
    public static AutomationEventType resolve(String name) {
        String n = name == null ? "" : name.trim().toLowerCase(Locale.ROOT).replace('-', '_').replace(' ', '_');
        switch (n) {
            case "chat" -> {
                return AutomationEventType.CHAT_RECEIVED_REGEX;
            }
            case "tick" -> {
                return AutomationEventType.TICK_INTERVAL;
            }
            case "move" -> {
                return AutomationEventType.PLAYER_MOVE;
            }
            case "join" -> {
                return AutomationEventType.WORLD_JOIN;
            }
            case "leave" -> {
                return AutomationEventType.WORLD_LEAVE;
            }
            case "death" -> {
                return AutomationEventType.PLAYER_DEATH;
            }
            case "health" -> {
                return AutomationEventType.PLAYER_HEALTH_CHANGED;
            }
            case "food" -> {
                return AutomationEventType.PLAYER_FOOD_CHANGED;
            }
            case "level" -> {
                return AutomationEventType.PLAYER_LEVEL_CHANGED;
            }
            case "key" -> {
                return AutomationEventType.KEY_PRESSED;
            }
            case "time" -> {
                return AutomationEventType.AT_TIME;
            }
            default -> {
                for (AutomationEventType t : AutomationEventType.values()) {
                    if (t.name().toLowerCase(Locale.ROOT).equals(n)) {
                        return t;
                    }
                }
                throw new ScriptExecutionException("Unknown event '" + name + "'. Use chat, tick, move, join, leave, death, health, food, level, key, "
                        + "or an event name such as item_gained, entity_nearby, variable_changed.");
            }
        }
    }

    public static long on(String owner, String event, Consumer<Map<String, Object>> handler) {
        AutomationEventType type = resolve(event);
        AtomicBoolean alive = new AtomicBoolean(true);
        int[] errors = {0};
        long[] id = {0L};
        EventBus.Listener listener = e -> {
            if (e.type() == type && alive.get()) {
                invoke(owner, id[0], errors, alive, () -> handler.accept(attributes(e)));
            }
        };
        synchronized (ScriptHooks.class) {
            ensureRoom();
            id[0] = nextId++;
            EventBus.getInstance().register(listener);
            AutomationEngine.watch(type);
            HOOKS.put(id[0], new Entry(new Hook(id[0], owner, "on", type.name().toLowerCase(Locale.ROOT)), () -> {
                if (alive.getAndSet(false)) {
                    EventBus.getInstance().unregister(listener);
                    AutomationEngine.unwatch(type);
                }
            }));
        }
        return id[0];
    }

    public static long every(String owner, int ticks, Runnable task) {
        int period = Math.max(1, ticks);
        AtomicBoolean alive = new AtomicBoolean(true);
        int[] errors = {0};
        long[] id = {0L};
        synchronized (ScriptHooks.class) {
            ensureRoom();
            id[0] = nextId++;
            HOOKS.put(id[0], new Entry(new Hook(id[0], owner, "every", period + " ticks"), () -> alive.set(false)));
        }
        Runnable[] loop = new Runnable[1];
        loop[0] = () -> {
            if (!alive.get()) {
                return;
            }
            invoke(owner, id[0], errors, alive, task);
            if (alive.get()) {
                AutomationModule.runLaterTicks(period, loop[0]);
            }
        };
        AutomationModule.runLaterTicks(period, loop[0]);
        return id[0];
    }

    public static long after(String owner, int ticks, Runnable task) {
        AtomicBoolean alive = new AtomicBoolean(true);
        long[] id = {0L};
        synchronized (ScriptHooks.class) {
            ensureRoom();
            id[0] = nextId++;
            HOOKS.put(id[0], new Entry(new Hook(id[0], owner, "after", Math.max(1, ticks) + " ticks"), () -> alive.set(false)));
        }
        AutomationModule.runLaterTicks(Math.max(1, ticks), () -> {
            if (alive.get()) {
                invoke(owner, id[0], new int[1], alive, task);
                cancel(id[0]);
            }
        });
        return id[0];
    }

    private static void ensureRoom() {
        if (HOOKS.size() >= MAX_HOOKS) {
            throw new ScriptExecutionException("Too many hooks (" + MAX_HOOKS + "). Cancel some with m0.cancel(id) or /runscript hooks clear.");
        }
    }

    private static void invoke(String owner, long id, int[] errors, AtomicBoolean alive, Runnable body) {
        try {
            GroovyTimeLimit.limited(body);
            errors[0] = 0;
        } catch (Throwable t) {
            ScriptErrors.record(owner + " (hook #" + id + ")", t, String.valueOf(t.getMessage() == null ? t : t.getMessage()));
            if (++errors[0] >= MAX_CONSECUTIVE_ERRORS && alive.get()) {
                ScriptConsole.add(ScriptConsole.Level.ERROR, "Hook #" + id + " of " + owner + " failed " + MAX_CONSECUTIVE_ERRORS + " times in a row and was removed.");
                cancel(id);
            }
        }
    }

    private static Map<String, Object> attributes(AutomationEvent e) {
        Map<String, Object> map = new LinkedHashMap<>(e.attributes());
        map.put("type", e.type().name().toLowerCase(Locale.ROOT));
        map.put("timestampMs", e.timestampMs());
        map.put("clientTick", e.clientTick());
        return map;
    }

    public static boolean cancel(long id) {
        Entry entry;
        synchronized (ScriptHooks.class) {
            entry = HOOKS.remove(id);
        }
        if (entry == null) {
            return false;
        }
        entry.cancel().run();
        return true;
    }

    public static int clear(String owner) {
        List<Long> ids = new ArrayList<>();
        synchronized (ScriptHooks.class) {
            HOOKS.forEach((id, e) -> {
                if (owner == null || e.info().owner().equals(owner)) {
                    ids.add(id);
                }
            });
        }
        ids.forEach(ScriptHooks::cancel);
        return ids.size();
    }

    public static synchronized List<Hook> list() {
        List<Hook> out = new ArrayList<>();
        HOOKS.values().forEach(e -> out.add(e.info()));
        return out;
    }
}
