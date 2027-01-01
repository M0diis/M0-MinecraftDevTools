package me.m0dii.modules.datapack;

import net.minecraft.server.MinecraftServer;
import net.minecraft.world.scores.Objective;
import net.minecraft.world.scores.PlayerScoreEntry;
import net.minecraft.world.scores.ScoreHolder;
import net.minecraft.world.scores.Scoreboard;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Remembers every scoreboard change while on, with the function command that made it when there was one. */
public final class ScoreTracker {
    private static final int KEEP = 5000;

    private static volatile boolean on;
    private static final ArrayDeque<DatapackGame.ScoreEvent> EVENTS = new ArrayDeque<>();
    private static final Map<String, Integer> LAST = new HashMap<>();
    private static long nextId = 1;
    private static MinecraftServer server;

    private ScoreTracker() {
    }

    public static boolean on() {
        return on;
    }

    /** Server thread only. */
    public static void set(MinecraftServer current, boolean value, boolean reset) {
        server = current;
        on = value;
        if (reset) {
            EVENTS.clear();
            LAST.clear();
        }
        if (value) {
            seed(current.getScoreboard());
        }
    }

    /** The world is gone: forgets it, so nothing carries over into the next one. */
    public static void stop() {
        on = false;
        server = null;
        EVENTS.clear();
        LAST.clear();
    }

    private static void seed(Scoreboard scoreboard) {
        LAST.clear();
        for (Objective objective : scoreboard.getObjectives()) {
            for (PlayerScoreEntry entry : scoreboard.listPlayerScores(objective)) {
                LAST.put(key(objective.getName(), entry.owner()), entry.value());
            }
        }
    }

    private static String key(String objective, String holder) {
        return objective + "\u0000" + holder;
    }

    private static void add(String kind, String objective, String holder, Integer before, Integer after) {
        long tick = server == null ? 0 : server.getTickCount();
        EVENTS.addLast(new DatapackGame.ScoreEvent(nextId++, tick, kind, objective, holder, before, after, FunctionProbe.current()));
        while (EVENTS.size() > KEEP) {
            EVENTS.removeFirst();
        }
    }

    public static void scoreChanged(ScoreHolder holder, Objective objective, int value) {
        if (!on) {
            return;
        }
        String key = key(objective.getName(), holder.getScoreboardName());
        Integer before = LAST.put(key, value);
        if (before == null || before != value) {
            add(before == null ? "added" : "changed", objective.getName(), holder.getScoreboardName(), before, value);
        }
    }

    public static void scoreRemoved(ScoreHolder holder, Objective objective) {
        if (on) {
            Integer before = LAST.remove(key(objective.getName(), holder.getScoreboardName()));
            add("removed", objective.getName(), holder.getScoreboardName(), before, null);
        }
    }

    public static void holderRemoved(ScoreHolder holder) {
        if (on) {
            String name = holder.getScoreboardName();
            List<String> gone = new ArrayList<>();
            LAST.forEach((key, value) -> {
                if (key.endsWith("\u0000" + name)) {
                    gone.add(key);
                }
            });
            for (String key : gone) {
                add("removed", key.substring(0, key.indexOf('\u0000')), name, LAST.remove(key), null);
            }
        }
    }

    public static void objectiveAdded(Objective objective) {
        if (on) {
            add("objective added", objective.getName(), "", null, null);
        }
    }

    public static void objectiveRemoved(Objective objective) {
        if (on) {
            LAST.keySet().removeIf(key -> key.startsWith(objective.getName() + "\u0000"));
            add("objective removed", objective.getName(), "", null, null);
        }
    }

    public static List<DatapackGame.ScoreEvent> after(long id) {
        List<DatapackGame.ScoreEvent> found = new ArrayList<>();
        for (DatapackGame.ScoreEvent event : EVENTS) {
            if (event.id() > id) {
                found.add(event);
            }
        }
        return found;
    }

    /** Every objective with its scores, for the table. */
    public static List<DatapackGame.ObjectiveView> snapshot(MinecraftServer current) {
        Scoreboard scoreboard = current.getScoreboard();
        List<DatapackGame.ObjectiveView> views = new ArrayList<>();
        for (Objective objective : scoreboard.getObjectives()) {
            Map<String, Integer> scores = new java.util.TreeMap<>();
            for (PlayerScoreEntry entry : scoreboard.listPlayerScores(objective)) {
                scores.put(entry.owner(), entry.value());
            }
            views.add(new DatapackGame.ObjectiveView(objective.getName(), objective.getCriteria().getName(),
                    objective.getDisplayName().getString(), scores));
        }
        views.sort(java.util.Comparator.comparing(DatapackGame.ObjectiveView::name));
        return views;
    }
}
