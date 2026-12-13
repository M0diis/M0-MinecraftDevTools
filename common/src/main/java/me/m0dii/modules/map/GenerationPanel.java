package me.m0dii.modules.map;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.world.level.block.Block;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * The timeline of the 3D world map: what the world generator is doing right now, how the decoration passes (lakes, ores,
 * trees ...) add up, and a stage bar to look at the chunks as they were after each pass.
 */
final class GenerationPanel {
    private static final int PANEL = 0xD0101018;
    private static final int TITLE = 0xFFFFFFFF;
    private static final int TEXT = 0xFFCCCCDD;
    private static final int DIM = 0xFF8A8AA0;
    private static final int ACCENT = 0xFF6FB4FF;
    private static final int GOOD = 0xFF7CD67C;
    private static final int SELECTED = 0xFFFFD866;
    private static final int LINE = 10;

    private static final String[] STATUS_NAMES = {
            "", "Structure starts", "Structure references", "Biomes", "Terrain: noise, water, caves",
            "Features: trees, ores, structures", "Light preparation", "Light", "Mobs", "Finished"};
    private static final String[] SHORT_STEPS = {
            "Raw", "Lakes", "Local", "Under. structures", "Surface structures", "Strongholds", "Ores",
            "Under. decoration", "Springs", "Vegetation", "Top layer"};

    private record Chip(int x, int y, int width, int height, int stage) {
        boolean contains(double mx, double my) {
            return mx >= x && mx < x + width && my >= y && my < y + height;
        }
    }

    private final List<Chip> chips = new ArrayList<>();
    private int playX;
    private int playY;
    private int playWidth;
    private record Row(int top, int bottom, boolean feature, int id) {
    }

    private final List<Row> rows = new ArrayList<>();
    private int panelLeft;
    private int panelRight;

    /** Where the next line goes, and whether there is room for it. */
    private static final class Cursor {
        int y;
        final int limit;

        Cursor(int y, int limit) {
            this.y = y;
            this.limit = limit;
        }

        boolean fits(int lines) {
            return y + lines * LINE <= limit;
        }
    }

    /** The panel with the live numbers. Returns the y below it. Most important first; what does not fit is left out. */
    int render(GuiGraphicsExtractor context, Font font, MapWorldView view, int x, int y, int width, int maxBottom,
               List<String> chunkLines) {
        int bottom = Math.max(y + 40, maxBottom);
        context.fill(x, y, x + width, bottom, PANEL);
        panelLeft = x;
        panelRight = x + width;
        int cx = x + 6;
        Cursor cursor = new Cursor(y + 5, bottom - 3);

        context.text(font, "What is happening", cx, cursor.y, TITLE);
        cursor.y += LINE;
        context.text(font, font.plainSubstrByWidth(view.stats() + (view.exactAvailable() ? "" : "  (seed preview only)"), width - 12),
                cx, cursor.y, TEXT);
        cursor.y += LINE + 3;

        rows.clear();
        if (view.exactAvailable()) {
            passes(context, font, view, cursor, x, width, cx);
            statuses(context, font, view, cursor, x, width, cx);
        }

        if (cursor.fits(2)) {
            context.text(font, "Now placing", cx, cursor.y, ACCENT);
            cursor.y += LINE;
            List<String> placing = GenerationMonitor.placingNow(System.nanoTime());
            for (int i = 0; i < Math.min(4, placing.size()) && cursor.fits(1); i++) {
                context.text(font, font.plainSubstrByWidth(placing.get(i), width - 12), cx, cursor.y, TEXT);
                cursor.y += LINE;
            }
            if (placing.isEmpty() && cursor.fits(1)) {
                context.text(font, "nothing right now", cx, cursor.y, DIM);
                cursor.y += LINE;
            }
            cursor.y += 3;
        }
        if (cursor.fits(1)) {
            context.text(font, font.plainSubstrByWidth("Seed preview: " + view.previewCount() + " chunks, "
                    + String.format("%.0f", view.previewMillis()) + " ms each", width - 12), cx, cursor.y, TEXT);
            cursor.y += LINE;
        }
        if (cursor.fits(1)) {
            boolean drawn = Minecraft.getInstance().levelRenderer.hasRenderedAllSections();
            context.text(font, drawn ? "Drawing: everything is drawn" : "Drawing: building meshes...", cx, cursor.y,
                    drawn ? GOOD : SELECTED);
            cursor.y += LINE + 3;
        }
        for (String line : chunkLines) {
            if (!cursor.fits(1)) {
                break;
            }
            context.text(font, font.plainSubstrByWidth(line, width - 12), cx, cursor.y, line.startsWith("Chunk") ? TITLE : TEXT);
            cursor.y += LINE;
        }
        return bottom;
    }

    private static void checkbox(GuiGraphicsExtractor context, int x, int y, boolean on) {
        context.fill(x, y, x + 8, y + 8, on ? 0xFF8FD18F : 0xFF55556A);
        context.fill(x + 1, y + 1, x + 7, y + 7, on ? 0xFF2E6B2E : 0xFF1A1A26);
        if (on) {
            context.fill(x + 2, y + 2, x + 6, y + 6, 0xFF8FD18F);
        }
    }

    private static String compact(long count) {
        return count >= 1_000_000 ? String.format("%.1fM", count / 1.0e6) : count >= 1000 ? String.format("%.1fk", count / 1.0e3)
                : Long.toString(count);
    }

    private void passes(GuiGraphicsExtractor context, Font font, MapWorldView view, Cursor cursor, int x, int width, int cx) {
        if (!cursor.fits(3)) {
            return;
        }
        context.text(font, "Decoration passes (click to show or hide)", cx, cursor.y, ACCENT);
        cursor.y += LINE;
        boolean any = false;
        for (int step = 0; step < GenerationMonitor.STEPS.length; step++) {
            long chunks = GenerationMonitor.stepChunks(step);
            if (chunks == 0) {
                continue;
            }
            String added = addedText(GenerationMonitor.stepAdded(step, 3));
            int rowLines = added.isEmpty() ? 1 : 2;
            if (!cursor.fits(rowLines + 2)) {
                break;
            }
            any = true;
            boolean visible = view.passVisible(step);
            boolean focused = view.focusPass() == step;
            int top = cursor.y;
            if (focused) {
                context.fill(x + 2, cursor.y - 1, x + width - 2, cursor.y + rowLines * LINE - 1, 0x30FFD866);
            }
            checkbox(context, cx, cursor.y + 1, visible);
            context.text(font, SHORT_STEPS[step], cx + 12, cursor.y, visible ? (focused ? SELECTED : TEXT) : DIM);
            String time = String.format("%.1f ms", GenerationMonitor.stepMillis(step));
            context.text(font, time, x + width - 6 - font.width(time), cursor.y, DIM);
            cursor.y += LINE;
            if (!added.isEmpty()) {
                context.text(font, font.plainSubstrByWidth("   " + added, width - 12), cx + 12, cursor.y, DIM);
                cursor.y += LINE;
            }
            rows.add(new Row(top, cursor.y, false, step));
            if (focused) {
                // The features of this pass: what generates what.
                for (Map.Entry<Short, Long> feature : GenerationMonitor.featuresOf(step, 8)) {
                    if (!cursor.fits(2)) {
                        break;
                    }
                    boolean hidden = view.featureHidden(feature.getKey());
                    checkbox(context, cx + 12, cursor.y + 1, !hidden);
                    String name = font.plainSubstrByWidth(GenerationMonitor.featureName(feature.getKey()), width - 80);
                    context.text(font, name, cx + 25, cursor.y, hidden || !visible ? DIM : TEXT);
                    String count = compact(feature.getValue());
                    context.text(font, count, x + width - 6 - font.width(count), cursor.y, DIM);
                    rows.add(new Row(cursor.y, cursor.y + LINE, true, feature.getKey()));
                    cursor.y += LINE;
                }
            }
        }
        if (!any) {
            context.text(font, "none yet", cx, cursor.y, DIM);
            cursor.y += LINE;
        }
        cursor.y += 3;
    }

    private void statuses(GuiGraphicsExtractor context, Font font, MapWorldView view, Cursor cursor, int x, int width, int cx) {
        int[] counts = view.statusCounts();
        int most = 1;
        for (int count : counts) {
            most = Math.max(most, count);
        }
        if (cursor.fits(3)) {
            context.text(font, "Real chunks being made", cx, cursor.y, ACCENT);
            cursor.y += LINE;
        }
        for (int status = STATUS_NAMES.length - 1; status >= 1 && cursor.fits(2); status--) {
            int count = counts[status];
            if (count == 0) {
                continue;
            }
            context.text(font, STATUS_NAMES[status], cx, cursor.y, TEXT);
            int barX = x + width - 70;
            int barWidth = Math.max(2, (int) (44.0 * count / most));
            context.fill(barX, cursor.y + 1, barX + barWidth, cursor.y + LINE - 2, ACCENT);
            context.text(font, Integer.toString(count), x + width - 22, cursor.y, TITLE);
            cursor.y += LINE;
        }
        if (cursor.fits(1)) {
            context.text(font, font.plainSubstrByWidth(view.exactCount() + " finished, " + GenerationMonitor.decoratedChunks()
                    + " decorated now, " + String.format("%.0f", GenerationMonitor.averageDecorationMillis()) + " ms each",
                    width - 12), cx, cursor.y, GOOD);
            cursor.y += LINE + 3;
        }
    }

    private static String addedText(List<Map.Entry<Block, Long>> added) {
        if (added.isEmpty()) {
            return "";
        }
        StringBuilder text = new StringBuilder("+");
        for (Map.Entry<Block, Long> entry : added) {
            text.append(entry.getValue()).append(' ').append(GenerationMonitor.name(entry.getKey())).append(", ");
        }
        return text.substring(0, text.length() - 2);
    }

    /** The row of stages to look at. */
    /** Draws the bar and returns its top edge. */
    int renderStageBar(GuiGraphicsExtractor context, Font font, MapWorldView view, int screenWidth, int bottomY,
                       int mouseX, int mouseY) {
        chips.clear();
        List<Integer> stages = view.interestingStages();
        int x = 6;
        int rows = 1;
        int chipHeight = 14;
        int y = bottomY - chipHeight;
        // Measure first, to know how many rows.
        List<Integer> widths = new ArrayList<>();
        int total = 0;
        for (int stage : stages) {
            int width = font.width(label(stage)) + 10;
            widths.add(width);
            total += width + 3;
        }
        playWidth = font.width(view.playing() ? "Stop" : "Play") + 12;
        if (total + playWidth + 60 > screenWidth) {
            rows = 2;
        }
        y = bottomY - chipHeight * rows - (rows - 1) * 2;
        context.fill(0, y - 4, screenWidth, bottomY + 2, 0xB0101018);
        context.text(font, "Stage", x, y + 3, DIM);
        x += font.width("Stage") + 8;
        playX = x;
        playY = y;
        boolean playHover = mouseX >= playX && mouseX < playX + playWidth && mouseY >= playY && mouseY < playY + chipHeight;
        context.fill(playX, playY, playX + playWidth, playY + chipHeight, view.playing() ? 0xFF7A3B3B : playHover ? 0xFF3A5A3A : 0xFF2C4A2C);
        context.text(font, view.playing() ? "Stop" : "Play", playX + 6, playY + 3, TITLE);
        x += playWidth + 6;
        int rowStart = x;
        int rowY = y;
        for (int i = 0; i < stages.size(); i++) {
            int width = widths.get(i);
            if (x + width > screenWidth - 4 && x > rowStart) {
                x = rowStart;
                rowY += chipHeight + 2;
            }
            int stage = stages.get(i);
            boolean selected = view.stage() == stage;
            boolean hover = mouseX >= x && mouseX < x + width && mouseY >= rowY && mouseY < rowY + chipHeight;
            context.fill(x, rowY, x + width, rowY + chipHeight, selected ? 0xFF8A6D1F : hover ? 0xFF3A3A55 : 0xFF26263A);
            context.text(font, label(stage), x + 5, rowY + 3, selected ? TITLE : TEXT);
            chips.add(new Chip(x, rowY, width, chipHeight, stage));
            x += width + 3;
        }
        int stage = view.stage();
        if (!view.allVisible()) {
            String note;
            if (stage == MapWorldView.STAGE_TERRAIN) {
                note = "Terrain only: stone, water, caves and the surface layers";
            } else if (stage > 0) {
                note = "Up to: " + GenerationMonitor.STEPS[stage - 1];
            } else {
                StringBuilder hidden = new StringBuilder("Hidden: ");
                for (int step = 0; step < GenerationMonitor.STEPS.length; step++) {
                    if (!view.passVisible(step) && GenerationMonitor.stepChunks(step) > 0) {
                        hidden.append(SHORT_STEPS[step]).append(", ");
                    }
                }
                note = hidden.length() > 8 ? hidden.substring(0, hidden.length() - 2) : "Some features are hidden";
            }
            context.text(font, note, 6, y - 14, SELECTED);
        }
        return y - 4;
    }

    private static String label(int stage) {
        if (stage == MapWorldView.STAGE_TERRAIN) {
            return "Terrain";
        }
        if (stage == MapWorldView.STAGE_FINAL) {
            return "Finished";
        }
        return SHORT_STEPS[stage - 1];
    }

    /** A click on the stage bar or a pass in the panel; {@code true} when it was one. */
    boolean click(MapWorldView view, double mouseX, double mouseY) {
        if (mouseX >= playX && mouseX < playX + playWidth && mouseY >= playY && mouseY < playY + 14 && !chips.isEmpty()) {
            view.togglePlaying();
            return true;
        }
        for (Chip chip : chips) {
            if (chip.contains(mouseX, mouseY)) {
                if (view.playing()) {
                    view.togglePlaying();
                }
                view.setStage(chip.stage());
                return true;
            }
        }
        if (mouseX >= panelLeft && mouseX < panelRight) {
            for (Row row : rows) {
                if (mouseY >= row.top() && mouseY < row.bottom()) {
                    if (view.playing()) {
                        view.togglePlaying();
                    }
                    if (row.feature()) {
                        view.toggleFeature((short) row.id());
                    } else {
                        view.togglePass(row.id());
                    }
                    return true;
                }
            }
        }
        return false;
    }

    boolean covers(double mouseX, double mouseY, int panelBottom) {
        return mouseX >= panelLeft && mouseX < panelRight && mouseY < panelBottom;
    }
}
