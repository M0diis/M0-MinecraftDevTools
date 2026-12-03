package me.m0dii.modules.loot;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Text layout of the loot viewer: the table's structure and the simulation, as rows and as a copyable report. */
public final class LootFormat {
    private LootFormat() {
    }

    /** The pools and entries of a table, one row each, indented by nesting. */
    public static List<String> structure(LootAnalysis.Table table) {
        List<String> rows = new ArrayList<>();
        if (table.pools().isEmpty()) {
            rows.add("This table gives nothing: it has no pools.");
        }
        int number = 1;
        for (LootAnalysis.Pool pool : table.pools()) {
            StringBuilder head = new StringBuilder("Pool " + number++ + ": rolls " + pool.rolls().text());
            if (pool.bonusRolls().known() && pool.bonusRolls().max() > 0) {
                head.append(" + ").append(pool.bonusRolls().text()).append(" per point of luck");
            }
            if (!pool.conditions().isEmpty()) {
                head.append("   only if ").append(String.join(" and ", pool.conditions()));
            }
            rows.add(head.toString());
            for (LootAnalysis.Entry entry : pool.entries()) {
                entryRows(rows, entry, 1, true);
            }
        }
        if (!table.functions().isEmpty()) {
            rows.add("Then, for every item: " + String.join(", ", table.functions()));
        }
        return rows;
    }

    private static void entryRows(List<String> rows, LootAnalysis.Entry entry, int depth, boolean weighted) {
        String indent = "  ".repeat(depth);
        String chance = weighted ? String.format(Locale.ROOT, "%5.1f%%", entry.probability() * 100) : "      ";
        StringBuilder row = new StringBuilder(indent).append(chance).append("  ").append(label(entry));
        if (entry.isItem() || entry.kind().equals("tag")) {
            row.append("  x").append(entry.count().text());
            if (entry.bonus()) {
                row.append(" (more with an enchantment)");
            }
        }
        List<String> notes = new ArrayList<>(entry.functions());
        notes.removeIf(note -> note.startsWith("count ") || note.startsWith("more with") || note.equals("lost in explosions"));
        if (!notes.isEmpty()) {
            row.append("  ").append(String.join(", ", notes));
        }
        if (!entry.conditions().isEmpty()) {
            row.append("   only if ").append(String.join(" and ", entry.conditions()));
        }
        rows.add(row.toString());
        // Children of a group all apply; of alternatives and sequences, one does, so they carry no weights.
        for (LootAnalysis.Entry child : entry.children()) {
            entryRows(rows, child, depth + 1, false);
        }
    }

    private static String label(LootAnalysis.Entry entry) {
        return switch (entry.kind()) {
            case "item" -> entry.name();
            case "tag" -> "any item tagged #" + entry.name();
            case "loot_table" -> "the loot table " + entry.name();
            case "dynamic" -> "dynamic drops: " + entry.name();
            case "empty" -> "nothing";
            case "group" -> "all of:";
            case "alternatives" -> "the first of these that applies:";
            case "sequence" -> "these, until one does not apply:";
            default -> entry.kind() + " " + entry.name();
        };
    }

    /**
     * The result of rolling a table, one row per item, with what the table's structure predicts next to it.
     *
     * @param expected per roll, as {@link LootAnalysis#expected} gives it; may be empty
     */
    public static List<String> simulation(List<LootPayloads.StatLine> stats, int rolls, int emptyRolls,
                                          Map<String, Double> expected) {
        List<String> rows = new ArrayList<>();
        if (rolls <= 0) {
            rows.add("Not rolled yet. Press Roll.");
            return rows;
        }
        rows.add(String.format(Locale.ROOT, "%d rolls, %d gave nothing (%.1f%%)", rolls, emptyRolls,
                100.0 * emptyRolls / rolls));
        if (stats.isEmpty()) {
            rows.add("Nothing came out.");
            return rows;
        }
        rows.add(String.format(Locale.ROOT, "%-30s %9s %8s %9s %9s", "item", "per roll", "chance", "least/most",
                "expected"));
        for (LootPayloads.StatLine line : stats) {
            double perRoll = (double) line.total() / rolls;
            Double predicted = expected.get(LootAnalysis.shorten(line.item()));
            rows.add(String.format(Locale.ROOT, "%-30s %9s %7.1f%% %9s %9s", LootAnalysis.shorten(line.item()),
                    decimal(perRoll), 100.0 * line.rollsWith() / rolls, line.minPerRoll() + "-" + line.maxPerRoll(),
                    predicted == null ? "-" : decimal(predicted)));
        }
        return rows;
    }

    static String decimal(double value) {
        return value >= 100 ? String.format(Locale.ROOT, "%.0f", value)
                : value >= 10 ? String.format(Locale.ROOT, "%.1f", value) : String.format(Locale.ROOT, "%.3f", value);
    }

    /** Everything, as plain text for the clipboard. */
    public static String report(String title, LootAnalysis.Table table, LootAnalysis.Expected expected,
                                List<LootPayloads.StatLine> stats, int rolls, int emptyRolls) {
        List<String> lines = new ArrayList<>();
        lines.add(title);
        lines.add("");
        lines.addAll(structure(table));
        lines.add("");
        lines.add("Simulation:");
        lines.addAll(simulation(stats, rolls, emptyRolls, expected.perRoll()));
        return String.join("\n", lines);
    }
}
