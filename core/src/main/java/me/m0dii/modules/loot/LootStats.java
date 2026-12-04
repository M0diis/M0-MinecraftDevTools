package me.m0dii.modules.loot;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Collects the result of rolling a loot table many times: for each item how much came out in all, how often it came
 * out at all, and the least and most in one roll. Nothing here knows about the game, so it is tested with made-up
 * rolls; the server feeds it with what the real table rolled.
 */
public final class LootStats {
    /** The totals of one item. {@code rollsWith} is the number of rolls that gave at least one of it. */
    public record Line(String item, long total, int rollsWith, int minPerRoll, int maxPerRoll) {
        /** Items per roll, counting rolls that gave none. */
        public double averagePerRoll(int rolls) {
            return rolls <= 0 ? 0 : (double) total / rolls;
        }

        /** Chance of getting at least one in a roll, 0 to 1. */
        public double chance(int rolls) {
            return rolls <= 0 ? 0 : (double) rollsWith / rolls;
        }
    }

    private static final class Acc {
        long total;
        int rollsWith;
        int min = Integer.MAX_VALUE;
        int max;
    }

    private final Map<String, Acc> items = new HashMap<>();
    private int rolls;
    private int emptyRolls;
    private long itemCount;

    /** Adds one roll: how many of each item it gave. An empty map is a roll that gave nothing. */
    public void addRoll(Map<String, Integer> given) {
        rolls++;
        if (given.isEmpty()) {
            emptyRolls++;
            return;
        }
        for (Map.Entry<String, Integer> entry : given.entrySet()) {
            int amount = entry.getValue();
            if (amount <= 0) {
                continue;
            }
            Acc acc = items.computeIfAbsent(entry.getKey(), key -> new Acc());
            acc.total += amount;
            acc.rollsWith++;
            acc.min = Math.min(acc.min, amount);
            acc.max = Math.max(acc.max, amount);
            itemCount += amount;
        }
    }

    public int rolls() {
        return rolls;
    }

    /** Rolls that gave nothing at all. */
    public int emptyRolls() {
        return emptyRolls;
    }

    public long totalItems() {
        return itemCount;
    }

    /** One line per item, the most plentiful first (ties by name). */
    public List<Line> lines() {
        List<Line> lines = new ArrayList<>();
        items.forEach((item, acc) -> lines.add(new Line(item, acc.total, acc.rollsWith,
                acc.min == Integer.MAX_VALUE ? 0 : acc.min, acc.max)));
        lines.sort(Comparator.comparingLong(Line::total).reversed().thenComparing(Line::item));
        return lines;
    }

    /**
     * How far the simulated average is from an expected one, as a share of the expectation, or {@code NaN} when
     * nothing was expected. A big number means the table does something its structure does not show (conditions,
     * enchantments, looting).
     */
    public static double deviation(double simulatedPerRoll, double expectedPerRoll) {
        return expectedPerRoll <= 0 ? Double.NaN : (simulatedPerRoll - expectedPerRoll) / expectedPerRoll;
    }
}
