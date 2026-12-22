package me.m0dii.modules.profiler;

import me.m0dii.gui.theme.Theme;
import me.m0dii.gui.theme.ThemeDraw;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The profiler's numbers as a page region: a summary card and a table of who spends the tick (by entity type, block
 * entity type, chunk or single entity). Shared by the full-screen profiler and the Canvas sidebar tab.
 */
public final class ProfilerView {
    private static final int ROW_H = 18;
    private static final int COL_W = 58;

    public enum Tab {
        ENTITIES("Entity types"), BLOCK_ENTITIES("Block entity types"), CHUNKS("Chunks"), INSTANCES("Single");

        public final String label;

        Tab(String label) {
            this.label = label;
        }
    }

    /** One row on screen. {@code teleport} is the command a click copies, or null. */
    private record Row(String name, double msPerTick, long count, double avgMicros, double worstMs,
                       @Nullable String teleport) {
    }

    private static Tab tab = Tab.ENTITIES;

    private List<Row> rows = List.of();
    private int listTop;
    private int left;
    private int right;

    public static Tab tab() {
        return tab;
    }

    public static void setTab(Tab next) {
        tab = next;
    }

    private static List<Row> rowsFor(TickProfiler.Report report) {
        List<Row> result = new ArrayList<>();
        int ticks = report.ticks();
        switch (tab) {
            case ENTITIES -> report.entityTypes().forEach(entry -> result.add(typeRow(entry, ticks)));
            case BLOCK_ENTITIES -> report.blockEntityTypes().forEach(entry -> result.add(typeRow(entry, ticks)));
            case CHUNKS -> report.chunks().forEach(chunk -> result.add(new Row(ProfilerFormat.chunkLabel(chunk),
                    chunk.msPerTick(ticks), chunk.count(), chunk.count() <= 0 ? 0
                    : chunk.totalNanos() / 1000.0 / chunk.count(), chunk.maxNanos() / 1_000_000.0,
                    "/tp @s " + ((chunk.chunkX() << 4) + 8) + " ~ " + ((chunk.chunkZ() << 4) + 8))));
            case INSTANCES -> report.instances().forEach(instance -> result.add(new Row(
                    TickProfiler.shortName(instance.type()) + " " + instance.x() + " " + instance.y() + " "
                            + instance.z(), instance.msPerTick(ticks), instance.count(),
                    instance.count() <= 0 ? 0 : instance.totalNanos() / 1000.0 / instance.count(),
                    instance.maxNanos() / 1_000_000.0,
                    "/tp @s " + instance.x() + " " + instance.y() + " " + instance.z())));
        }
        return result;
    }

    private static Row typeRow(TickProfiler.Entry entry, int ticks) {
        return new Row(TickProfiler.shortName(entry.key()), entry.msPerTick(ticks), entry.count(),
                entry.avgMicros(), entry.maxNanos() / 1_000_000.0, null);
    }

    /** Whether clicking a row of the current tab copies a teleport command. */
    public static boolean clickable() {
        return tab == Tab.CHUNKS || tab == Tab.INSTANCES;
    }

    /**
     * Draws the summary card at {@code top} and the table under it, down to {@code bottom}.
     *
     * @param idle text for the table when there is nothing to show yet, or null for the default
     */
    public void draw(GuiGraphicsExtractor context, Font font, int left, int right, int top, int bottom, int mouseX,
                     int mouseY, @Nullable String idle) {
        this.left = left;
        this.right = right;
        ProfilerModule module = ProfilerModule.INSTANCE;
        TickProfiler.Report report = module.report();
        rows = rowsFor(report);

        List<ProfilerFormat.OverlayLine> head = report.ticks() > 0
                ? ProfilerFormat.overlay(module.effectiveSource().label(), report, 0) : List.of();
        int cardH = Math.max(1, head.size()) * 11 + 8;
        ThemeDraw.box(context, left, top, right - left, cardH, Theme.SURFACE);
        int y = top + 4;
        for (ProfilerFormat.OverlayLine line : head) {
            context.text(font, line.text(), left + 6, y, ProfilerModule.color(line.level()), false);
            y += 11;
        }
        if (head.isEmpty()) {
            context.text(font, idle != null ? idle : "Waiting for samples...", left + 6, y, Theme.TEXT_DIM, false);
        }
        listTop = top + cardH + 22;

        int nameW = Math.max(110, (right - left) / 3);
        int barLeft = left + nameW + 6;
        int statsRight = right - 4;
        int barRight = Math.max(barLeft + 20, statsRight - COL_W * 4 - 8);
        double max = rows.stream().mapToDouble(Row::msPerTick).max().orElse(0);
        int rowY = listTop;
        // The column titles take the right side; the heading gives way to them.
        if (font.width(tab.label) <= statsRight - COL_W * 3 - font.width("ms/tick") - left - 8) {
            context.text(font, tab.label, left + 2, rowY - 14, Theme.ACCENT_TEXT, false);
        }
        String[] titles = {"ms/tick", "x/tick", "µs each", "worst ms"};
        for (int i = 0; i < 4; i++) {
            context.text(font, titles[i], statsRight - COL_W * (3 - i) - font.width(titles[i]), rowY - 14,
                    Theme.TEXT_MUTED, false);
        }
        context.fill(left, rowY - 3, right, rowY - 2, Theme.DIVIDER);
        if (rows.isEmpty()) {
            context.text(font, "No samples yet.", left + 2, rowY + 4, Theme.TEXT_DIM, false);
        }
        int index = 0;
        for (Row row : rows) {
            if (rowY + ROW_H > bottom) {
                break;
            }
            boolean hover = row.teleport() != null && mouseX >= left && mouseX < right && mouseY >= rowY
                    && mouseY < rowY + ROW_H;
            if (hover) {
                ThemeDraw.box(context, left, rowY, right - left, ROW_H, Theme.SURFACE_HOVER);
            } else if (index % 2 == 0) {
                context.fill(left, rowY, right, rowY + ROW_H, Theme.SURFACE);
            }
            index++;
            context.text(font, ThemeDraw.fit(font, row.name(), nameW - 4), left + 4, rowY + 5, Theme.TEXT, false);
            int filled = max <= 0 ? 0 : (int) Math.round((barRight - barLeft) * (row.msPerTick() / max));
            ThemeDraw.box(context, barLeft, rowY + 4, barRight - barLeft, ROW_H - 8, Theme.SURFACE_RAISED);
            ThemeDraw.box(context, barLeft, rowY + 4, Math.max(1, filled), ROW_H - 8, Theme.ACCENT);
            String[] cells = {String.format(Locale.ROOT, "%.3f", row.msPerTick()),
                    String.format(Locale.ROOT, "%.1f", (double) row.count() / Math.max(1, report.ticks())),
                    String.format(Locale.ROOT, "%.1f", row.avgMicros()),
                    String.format(Locale.ROOT, "%.2f", row.worstMs())};
            for (int i = 0; i < 4; i++) {
                int color = i == 0 ? ProfilerModule.color(row.msPerTick() >= 5 ? ProfilerFormat.Level.BAD
                        : row.msPerTick() >= 1 ? ProfilerFormat.Level.WARN : ProfilerFormat.Level.OK) : Theme.TEXT;
                context.text(font, cells[i], statsRight - COL_W * (3 - i) - font.width(cells[i]), rowY + 5, color,
                        false);
            }
            rowY += ROW_H;
        }
    }

    /** The command copied by a click at this point, or null when the click is not on a clickable row. */
    public @Nullable String click(double mouseX, double mouseY) {
        int index = (int) ((mouseY - listTop) / ROW_H);
        if (mouseX >= left && mouseX < right && mouseY >= listTop && index >= 0 && index < rows.size()) {
            return rows.get(index).teleport();
        }
        return null;
    }
}
