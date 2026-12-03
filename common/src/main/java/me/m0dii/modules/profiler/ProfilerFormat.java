package me.m0dii.modules.profiler;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Plain-text layout of a profiler report, for chat, the log and exported files. */
public final class ProfilerFormat {
    private ProfilerFormat() {
    }

    /**
     * @param title which side the numbers are from, for the first line
     * @param rows  how many rows of each list to show
     */
    public static List<String> lines(String title, TickProfiler.Report report, int rows) {
        List<String> lines = new ArrayList<>();
        if (report.ticks() == 0) {
            lines.add(title + ": no samples yet.");
            return lines;
        }
        lines.add(String.format(Locale.ROOT, "%s over %d ticks: %.2f ms/tick average, %.1f ms worst.",
                title, report.ticks(), report.avgTickMs(), report.worstTickMs()));
        if (report.avgTickMs() > 0) {
            double tracked = report.trackedMsPerTick();
            lines.add(String.format(Locale.ROOT,
                    "Entities and block entities take %.2f ms/tick (%.0f%% of the tick); the rest is chunks, "
                            + "random ticks, networking and so on.", tracked, 100 * tracked / report.avgTickMs()));
        }
        section(lines, "Entity types", report.entityTypes(), report.ticks(), rows);
        section(lines, "Block entity types", report.blockEntityTypes(), report.ticks(), rows);
        if (!report.chunks().isEmpty()) {
            lines.add("Chunks:");
            report.chunks().stream().limit(rows).forEach(chunk -> lines.add(String.format(Locale.ROOT,
                    "  %s  %.3f ms/tick  (%d ticks, worst %.2f ms)", chunkLabel(chunk), chunk.msPerTick(report.ticks()),
                    chunk.count(), chunk.maxNanos() / 1_000_000.0)));
        }
        if (!report.instances().isEmpty()) {
            lines.add("Single entities and block entities:");
            report.instances().stream().limit(rows).forEach(instance -> lines.add(String.format(Locale.ROOT,
                    "  %s at %d %d %d  %.3f ms/tick  (worst %.2f ms)", TickProfiler.shortName(instance.type()),
                    instance.x(), instance.y(), instance.z(), instance.msPerTick(report.ticks()),
                    instance.maxNanos() / 1_000_000.0)));
        }
        return lines;
    }

    /** How serious a line of the overlay is, which picks its colour. */
    public enum Level {
        HEADER, OK, WARN, BAD, DIM, TEXT
    }

    public record OverlayLine(String text, Level level) {
    }

    /** A tick above this many milliseconds is a lag spike; the server has 50 ms for each tick. */
    static final double TICK_BUDGET_MS = 50.0;

    /** How loaded the tick budget is, as the colour of the header line. */
    static Level load(double msPerTick) {
        return msPerTick >= TICK_BUDGET_MS ? Level.BAD : msPerTick >= TICK_BUDGET_MS * 0.6 ? Level.WARN : Level.OK;
    }

    /** The few lines shown on screen: the tick, then the heaviest of each kind. Empty before the first sample. */
    public static List<OverlayLine> overlay(String title, TickProfiler.Report report, int rows) {
        List<OverlayLine> lines = new ArrayList<>();
        if (report.ticks() == 0) {
            return lines;
        }
        double tps = report.avgTickMs() <= 0 ? 20 : Math.min(20, 1000.0 / report.avgTickMs());
        String rate = title.equals("Server") ? String.format(Locale.ROOT, "  %.1f TPS", tps) : "";
        lines.add(new OverlayLine(String.format(Locale.ROOT, "%s  %.1f ms/tick  (worst %.0f)%s", title,
                report.avgTickMs(), report.worstTickMs(), rate), load(report.avgTickMs())));
        lines.add(new OverlayLine(String.format(Locale.ROOT, "entities %.2f ms  block entities %.2f ms",
                report.entityNanos() / 1_000_000.0 / report.ticks(),
                report.blockEntityNanos() / 1_000_000.0 / report.ticks()), Level.TEXT));
        addOverlayRows(lines, "E", report.entityTypes(), report.ticks(), rows);
        addOverlayRows(lines, "B", report.blockEntityTypes(), report.ticks(), rows);
        if (!report.chunks().isEmpty()) {
            TickProfiler.ChunkEntry chunk = report.chunks().get(0);
            lines.add(new OverlayLine(String.format(Locale.ROOT, "worst chunk %d, %d  %.2f ms", chunk.chunkX(),
                    chunk.chunkZ(), chunk.msPerTick(report.ticks())), Level.WARN));
        }
        return lines;
    }

    private static void addOverlayRows(List<OverlayLine> lines, String tag, List<TickProfiler.Entry> entries,
                                       int ticks, int rows) {
        entries.stream().limit(rows).forEach(entry -> lines.add(new OverlayLine(String.format(Locale.ROOT,
                " %s %-24s %.3f ms  x%.0f", tag, TickProfiler.shortName(entry.key()), entry.msPerTick(ticks),
                (double) entry.count() / ticks), Level.DIM)));
    }

    private static void section(List<String> lines, String heading, List<TickProfiler.Entry> entries, int ticks,
                                int rows) {
        if (entries.isEmpty()) {
            return;
        }
        lines.add(heading + ":");
        entries.stream().limit(rows).forEach(entry -> lines.add(String.format(Locale.ROOT,
                "  %-28s %.3f ms/tick  (%d ticks, %.1f µs each, worst %.2f ms)", TickProfiler.shortName(entry.key()),
                entry.msPerTick(ticks), entry.count(), entry.avgMicros(), entry.maxNanos() / 1_000_000.0)));
    }

    /** The chunk as block coordinates of its corner, which is what players type into {@code /tp}. */
    public static String chunkLabel(TickProfiler.ChunkEntry chunk) {
        return "chunk " + chunk.chunkX() + ", " + chunk.chunkZ() + " (" + (chunk.chunkX() << 4) + ", "
                + (chunk.chunkZ() << 4) + ")";
    }
}
