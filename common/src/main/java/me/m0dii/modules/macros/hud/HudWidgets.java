package me.m0dii.modules.macros.hud;

import me.m0dii.modules.macros.hud.MacroHudDataHandler.HudElement;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Drawing for the radial gauge, sparkline, crosshair and group box canvas elements. The HUD and the editor preview
 * both call these, so they always look the same. The caller draws the element's frame where one applies.
 */
public final class HudWidgets {
    public static final String[] GRAPH_STYLES = {"line", "smooth", "steps", "bars", "dots"};
    public static final String[] CROSSHAIR_STYLES = {"plus", "plus_dot", "dot", "x", "ring", "square", "t"};
    public static final String[] GROUP_KINDS = {"box", "panel", "header", "divider"};

    private static final Map<String, Series> SERIES = new HashMap<>();

    private HudWidgets() {
    }

    // ---- Colours ---------------------------------------------------------------------------------------------

    /** The start, optional middle and end colour at {@code t} (0 to 1). */
    public static int gradient(HudElement e, float t) {
        if (e.useColorMid) {
            return t < 0.5f ? HudShapeInfo.lerp(e.colorStart, e.colorMid, t * 2f)
                    : HudShapeInfo.lerp(e.colorMid, e.colorEnd, (t - 0.5f) * 2f);
        }
        return HudShapeInfo.lerp(e.colorStart, e.colorEnd, t);
    }

    /**
     * The fill colour at one point of a bar, ring or line.
     *
     * @param along    how far along the fill this point is (0 to 1)
     * @param progress how full the whole element is (0 to 1)
     */
    public static int fillColor(HudElement e, float along, float progress) {
        MacroHudDataHandler.ColorMode mode = e.colorMode == null ? MacroHudDataHandler.ColorMode.ALONG : e.colorMode;
        return switch (mode) {
            case SOLID -> e.colorStart;
            case ALONG -> gradient(e, along);
            case BY_VALUE -> gradient(e, progress);
        };
    }

    // ---- Radial gauge ------------------------------------------------------------------------------------------

    /** A ring that fills clockwise from {@code gaugeStart} over {@code gaugeSweep} degrees; 0 degrees is straight up. */
    public static void radialGauge(GuiGraphicsExtractor ctx, Font font, HudElement e, int x, int y, int w, int h,
                                   double value, double min, double max, String text) {
        double span = max <= min ? 1.0 : max - min;
        double progress = Math.clamp((value - min) / span, 0.0, 1.0);
        int d = Math.max(4, Math.min(w, h));
        int ox = x + (w - d) / 2;
        int oy = y + (h - d) / 2;
        double outer = d / 2.0;
        double inner = Math.max(0, outer - Math.clamp(e.shapeThickness, 1, 64));
        double cx = ox + outer;
        double cy = oy + outer;
        double start = ((e.gaugeStart % 360) + 360) % 360;
        double sweep = Math.clamp(e.gaugeSweep, 10, 360);
        int track = e.trackColor;
        for (int row = 0; row < d; row++) {
            double dy = oy + row + 0.5 - cy;
            int runStart = -1;
            int runColor = 0;
            for (int col = 0; col <= d; col++) {
                int color = 0;
                if (col < d) {
                    double dx = ox + col + 0.5 - cx;
                    double r = Math.sqrt(dx * dx + dy * dy);
                    if (r <= outer && r >= inner) {
                        double ang = Math.toDegrees(Math.atan2(dx, -dy));
                        double rel = (((ang - start) % 360) + 360) % 360;
                        if (rel <= sweep) {
                            color = rel <= progress * sweep
                                    ? fillColor(e, (float) (rel / sweep), (float) progress) : track;
                        }
                    }
                }
                if (color != runColor || col == d) {
                    if (runColor != 0 && runStart >= 0) {
                        ctx.fill(ox + runStart, oy + row, ox + col, oy + row + 1, runColor);
                    }
                    runStart = col;
                    runColor = color;
                }
            }
        }
        if (text != null && !text.isEmpty()) {
            int tw = font.width(text);
            boolean label = e.label != null && !e.label.isBlank() && d >= 48;
            int ty = (int) Math.round(cy) - font.lineHeight / 2 - (label ? font.lineHeight / 2 : 0);
            ctx.text(font, text, (int) Math.round(cx) - tw / 2, ty, e.textColor);
            if (label) {
                int lw = font.width(e.label);
                ctx.text(font, e.label, (int) Math.round(cx) - lw / 2, ty + font.lineHeight + 1, 0xFF98A1B3);
            }
        }
    }

    // ---- Compass -----------------------------------------------------------------------------------------------

    private static final String[] POINTS = {"N", "NE", "E", "SE", "S", "SW", "W", "NW"};

    /** A heading strip: ticks every 5 degrees, the eight points of the compass, and the heading in the middle. */
    public static void compass(GuiGraphicsExtractor ctx, Font font, HudElement e, int x, int y, int w, int h, float heading) {
        float range = Math.clamp(e.compassRange, 60, 360);
        float start = heading - range / 2f;
        float perDegree = w / range;
        int base = y + h - 2;
        int text = e.textColor;
        int dim = (text & 0x00FFFFFF) | 0x88000000;
        for (int deg = (int) Math.floor(start / 5f) * 5; deg <= start + range; deg += 5) {
            int px = x + Math.round((deg - start) * perDegree);
            if (px < x || px >= x + w) {
                continue;
            }
            int d = ((deg % 360) + 360) % 360;
            int tick = d % 45 == 0 ? 6 : d % 15 == 0 ? 4 : 2;
            ctx.fill(px, base - tick, px + 1, base, d % 45 == 0 ? text : dim);
            if (d % 45 == 0) {
                String label = POINTS[d / 45];
                int color = d == 0 ? e.colorStart : text;
                ctx.text(font, label, px - font.width(label) / 2, y + 3, color, false);
            }
        }
        int cx = x + w / 2;
        ctx.fill(cx - 1, base - 9, cx + 1, base, e.colorStart);
        if (e.compassShowDegrees) {
            String degrees = Math.round(((heading % 360) + 360) % 360) % 360 + "\u00b0";
            ctx.text(font, degrees, cx - font.width(degrees) / 2, y + 3 + 10 > base - 9 ? y + 3 : y + 13, text, false);
        }
    }

    // ---- Sparkline ---------------------------------------------------------------------------------------------

    private static final class Series {
        final ArrayDeque<Double> values = new ArrayDeque<>();
        long lastMs;
    }

    /**
     * Records {@code sample} at the element's interval and draws the history, newest on the right.
     *
     * @param demo draw a made-up wave while there is not yet any history (for the editor)
     */
    public static void sparkline(GuiGraphicsExtractor ctx, Font font, HudElement e, int x, int y, int w, int h,
                                 Double sample, boolean demo) {
        if (SERIES.size() > 128) {
            SERIES.clear();
        }
        Series series = SERIES.computeIfAbsent(e.id, k -> new Series());
        int capacity = Math.clamp(e.graphSamples, 10, 300);
        long now = System.currentTimeMillis();
        long interval = Math.clamp(e.graphIntervalTicks, 1, 200) * 50L;
        if (sample != null && Double.isFinite(sample) && now - series.lastMs >= interval) {
            series.lastMs = now;
            series.values.addLast(sample);
        }
        while (series.values.size() > capacity) {
            series.values.removeFirst();
        }

        double[] data;
        if (series.values.size() >= 2) {
            data = series.values.stream().mapToDouble(Double::doubleValue).toArray();
        } else if (demo) {
            data = new double[capacity];
            for (int i = 0; i < data.length; i++) {
                data[i] = Math.sin(i * 0.25) * 0.5 + Math.sin(i * 0.9) * 0.15 + 0.5;
            }
        } else {
            return;
        }

        double lo = e.minValue;
        double hi = e.maxValue;
        if (e.graphAutoScale || (demo && series.values.size() < 2)) {
            lo = Double.MAX_VALUE;
            hi = -Double.MAX_VALUE;
            for (double v : data) {
                lo = Math.min(lo, v);
                hi = Math.max(hi, v);
            }
            if (hi - lo < 1e-9) {
                lo -= 1;
                hi += 1;
            }
        } else if (hi <= lo) {
            hi = lo + 1;
        }

        int pad = 2;
        int gw = Math.max(1, w - pad * 2);
        int gh = Math.max(1, h - pad * 2);
        int t = Math.clamp(e.shapeThickness, 1, 6);
        double latest = Math.clamp((data[data.length - 1] - lo) / (hi - lo), 0.0, 1.0);
        double spacing = capacity <= 1 ? gw : gw / (double) (capacity - 1);
        String style = e.graphStyle == null ? "line" : e.graphStyle;
        if (style.equals("bars") || style.equals("dots")) {
            // One mark per sample, the newest at the right edge.
            for (int i = 0; i < data.length; i++) {
                int right = x + pad + gw - (int) Math.round((data.length - 1 - i) * spacing);
                double norm = Math.clamp((data[i] - lo) / (hi - lo), 0.0, 1.0);
                int color = fillColor(e, (float) norm, (float) latest);
                int py = y + pad + (int) Math.round((1.0 - norm) * (gh - 1));
                if (style.equals("bars")) {
                    int slot = Math.max(1, (int) Math.floor(spacing));
                    int barW = Math.max(1, slot > 2 ? slot - 1 : slot);
                    ctx.fill(right - barW, py, right, y + pad + gh, color);
                } else {
                    int d = Math.max(2, t + 1);
                    ctx.fill(right - d, py - d / 2, right, py - d / 2 + d, color);
                }
            }
            drawLatest(ctx, font, e, data, x, y, w);
            return;
        }
        int prevY = Integer.MIN_VALUE;
        for (int px = 0; px < gw; px++) {
            double idx = (data.length - 1) - (gw - 1 - px) / spacing;
            if (idx < 0) {
                continue;
            }
            int i0 = (int) Math.floor(idx);
            int i1 = Math.min(data.length - 1, i0 + 1);
            double v;
            if (style.equals("steps")) {
                v = data[i0];
            } else if (style.equals("smooth")) {
                // Catmull-Rom through the samples.
                double f = idx - i0;
                double p0 = data[Math.max(0, i0 - 1)];
                double p1 = data[i0];
                double p2 = data[i1];
                double p3 = data[Math.min(data.length - 1, i1 + 1)];
                v = 0.5 * ((2 * p1) + (-p0 + p2) * f + (2 * p0 - 5 * p1 + 4 * p2 - p3) * f * f
                        + (-p0 + 3 * p1 - 3 * p2 + p3) * f * f * f);
            } else {
                v = data[i0] + (data[i1] - data[i0]) * (idx - i0);
            }
            double norm = Math.clamp((v - lo) / (hi - lo), 0.0, 1.0);
            int py = y + pad + (int) Math.round((1.0 - norm) * (gh - 1));
            int sx = x + pad + px;
            int line = fillColor(e, (float) norm, (float) latest);
            if (e.graphFilled) {
                ctx.fill(sx, py, sx + 1, y + pad + gh, (0x44 << 24) | (line & 0xFFFFFF));
            }
            int top = prevY == Integer.MIN_VALUE ? py : Math.min(prevY, py);
            int bottom = prevY == Integer.MIN_VALUE ? py : Math.max(prevY, py);
            ctx.fill(sx, top, sx + 1, bottom + t, line);
            prevY = py;
        }
        drawLatest(ctx, font, e, data, x, y, w);
    }

    private static void drawLatest(GuiGraphicsExtractor ctx, Font font, HudElement e, double[] data, int x, int y, int w) {
        if (e.graphShowValue) {
            String label = (e.prefix == null ? "" : e.prefix) + formatNumber(data[data.length - 1])
                    + (e.suffix == null ? "" : e.suffix);
            ctx.text(font, label, x + w - font.width(label) - 3, y + 2, e.textColor);
        }
    }

    private static String formatNumber(double value) {
        double rounded = Math.rint(value);
        if (Math.abs(value - rounded) < 0.0001) {
            return Integer.toString((int) rounded);
        }
        return String.format(Locale.ROOT, "%.1f", value);
    }

    // ---- Crosshair ---------------------------------------------------------------------------------------------

    /** What the player is looking at; picks which crosshair style applies. */
    public enum CrosshairTarget {
        NONE, BLOCK, MATCHED_BLOCK, ENTITY, HOSTILE, PLAYER;

        public static CrosshairTarget parse(String id) {
            if (id != null) {
                for (CrosshairTarget target : values()) {
                    if (target.name().equalsIgnoreCase(id)) {
                        return target;
                    }
                }
            }
            return NONE;
        }
    }

    /** Style ids a target can use besides the shapes: "same" falls back to the next more general one. */
    public static final String[] TARGET_STYLES = {"same", "none", "plus", "plus_dot", "dot", "x", "ring", "square", "t"};

    /** True when {@code blockId} contains one of the comma separated words of the element's block list. */
    public static boolean matchesBlockList(HudElement e, String blockId) {
        if (blockId == null || blockId.isBlank() || e.crosshairBlockList == null) {
            return false;
        }
        String id = blockId.toLowerCase(Locale.ROOT);
        for (String word : e.crosshairBlockList.toLowerCase(Locale.ROOT).split(",")) {
            String w = word.trim();
            if (!w.isEmpty() && id.contains(w)) {
                return true;
            }
        }
        return false;
    }

    private static boolean isSame(String style) {
        return style == null || style.isBlank() || style.equalsIgnoreCase("same");
    }

    private static String resolveStyle(HudElement e, CrosshairTarget target) {
        String entity = e.crosshairEntityStyle;
        String block = e.crosshairBlockStyle;
        String chosen = switch (target) {
            case HOSTILE -> isSame(e.crosshairHostileStyle) ? entity : e.crosshairHostileStyle;
            case PLAYER -> isSame(e.crosshairPlayerStyle) ? entity : e.crosshairPlayerStyle;
            case ENTITY -> entity;
            case MATCHED_BLOCK -> isSame(e.crosshairMatchStyle) ? block : e.crosshairMatchStyle;
            case BLOCK -> block;
            case NONE -> null;
        };
        return isSame(chosen) ? (e.crosshairStyle == null ? "plus" : e.crosshairStyle) : chosen;
    }

    private static int resolveColor(HudElement e, CrosshairTarget target) {
        return switch (target) {
            case HOSTILE, PLAYER, ENTITY -> e.crosshairTargetColor;
            case MATCHED_BLOCK, BLOCK -> (e.crosshairBlockColor >>> 24) == 0 ? e.crosshairColor : e.crosshairBlockColor;
            case NONE -> e.crosshairColor;
        };
    }

    public static void crosshair(GuiGraphicsExtractor ctx, HudElement e, int x, int y, int w, int h, CrosshairTarget target) {
        String style = resolveStyle(e, target).toLowerCase(Locale.ROOT);
        if (style.equals("none")) {
            return;
        }
        int size = Math.max(4, Math.min(w, h));
        int cx = x + w / 2;
        int cy = y + h / 2;
        int half = size / 2;
        int t = Math.clamp(e.shapeThickness, 1, 12);
        int gap = Math.clamp(e.crosshairGap, 0, Math.max(0, half - 1));
        int color = resolveColor(e, target);
        int lo = -t / 2;
        int hi = lo + t;
        List<int[]> rects = new ArrayList<>();
        switch (style) {
            case "dot" -> rects.add(new int[]{cx + lo, cy + lo, cx + hi, cy + hi});
            case "ring" -> {
                int d = size;
                if (e.crosshairOutline) {
                    MacroHudRuntime.drawRoundedShape(ctx, cx - half - 1, cy - half - 1, d + 2, d + 2, (d + 2) / 2,
                            0, 0xFF000000, false, true, t + 2);
                }
                MacroHudRuntime.drawRoundedShape(ctx, cx - half, cy - half, d, d, d / 2, 0, color, false, true, t);
                return;
            }
            case "square" -> {
                rects.add(new int[]{cx - half, cy - half, cx + half, cy - half + t});
                rects.add(new int[]{cx - half, cy + half - t, cx + half, cy + half});
                rects.add(new int[]{cx - half, cy - half + t, cx - half + t, cy + half - t});
                rects.add(new int[]{cx + half - t, cy - half + t, cx + half, cy + half - t});
            }
            case "x" -> {
                for (int i = gap; i <= half; i++) {
                    rects.add(new int[]{cx + i + lo, cy + i + lo, cx + i + hi, cy + i + hi});
                    rects.add(new int[]{cx - i + lo, cy + i + lo, cx - i + hi, cy + i + hi});
                    rects.add(new int[]{cx + i + lo, cy - i + lo, cx + i + hi, cy - i + hi});
                    rects.add(new int[]{cx - i + lo, cy - i + lo, cx - i + hi, cy - i + hi});
                }
            }
            default -> {
                // plus, plus_dot and t: four arms with a gap in the middle (t has no upper arm).
                rects.add(new int[]{cx + gap, cy + lo, cx + half, cy + hi});
                rects.add(new int[]{cx - half, cy + lo, cx - gap, cy + hi});
                rects.add(new int[]{cx + lo, cy + gap, cx + hi, cy + half});
                if (!style.equals("t")) {
                    rects.add(new int[]{cx + lo, cy - half, cx + hi, cy - gap});
                }
                if (style.equals("plus_dot")) {
                    rects.add(new int[]{cx + lo, cy + lo, cx + hi, cy + hi});
                }
            }
        }
        if (e.crosshairOutline) {
            for (int[] r : rects) {
                ctx.fill(r[0] - 1, r[1] - 1, r[2] + 1, r[3] + 1, 0xFF000000);
            }
        }
        for (int[] r : rects) {
            ctx.fill(r[0], r[1], r[2], r[3], color);
        }
    }

    // ---- Image -------------------------------------------------------------------------------------------------

    /** Draws the texture stretched over the box; a missing source shows a dashed placeholder in the editor. */
    public static void image(GuiGraphicsExtractor ctx, Font font, HudElement e, int x, int y, int w, int h, boolean editor) {
        net.minecraft.resources.Identifier texture = HudImages.resolve(e.imageSource);
        if (texture == null) {
            if (editor) {
                ctx.outline(x, y, w, h, 0xFF98A1B3);
                String hint = e.imageSource == null || e.imageSource.isBlank() ? "no image" : "not found";
                ctx.text(font, hint, x + (w - font.width(hint)) / 2, y + (h - font.lineHeight) / 2, 0xFF98A1B3);
            }
            return;
        }
        float u0 = e.imageFlipX ? 1f : 0f;
        float u1 = e.imageFlipX ? 0f : 1f;
        float v0 = e.imageFlipY ? 1f : 0f;
        float v1 = e.imageFlipY ? 0f : 1f;
        ctx.blit(texture, x, y, x + w, y + h, u0, u1, v0, v1);
    }

    // ---- Group box ---------------------------------------------------------------------------------------------

    /** True when the caller should draw the element frame (background, border, vanilla style) first. */
    public static boolean groupUsesFrame(HudElement e) {
        String kind = e.groupKind == null ? "box" : e.groupKind.toLowerCase(Locale.ROOT);
        return kind.equals("panel") || kind.equals("header");
    }

    public static void groupBox(GuiGraphicsExtractor ctx, Font font, HudElement e, int x, int y, int w, int h, String title) {
        String kind = e.groupKind == null ? "box" : e.groupKind.toLowerCase(Locale.ROOT);
        String text = title == null ? "" : title;
        int tw = text.isEmpty() ? 0 : font.width(text);
        int line = e.borderColor;
        switch (kind) {
            case "divider" -> {
                boolean vertical = h > w;
                if (vertical) {
                    ctx.fill(x + w / 2, y, x + w / 2 + 1, y + h, line);
                } else {
                    int ly = y + h / 2;
                    if (tw == 0) {
                        ctx.fill(x, ly, x + w, ly + 1, line);
                    } else {
                        int tx = x + (w - tw) / 2;
                        ctx.fill(x, ly, Math.max(x, tx - 4), ly + 1, line);
                        ctx.fill(Math.min(x + w, tx + tw + 4), ly, x + w, ly + 1, line);
                        ctx.text(font, text, tx, ly - font.lineHeight / 2, e.textColor);
                    }
                }
            }
            case "header" -> {
                int bar = font.lineHeight + 4;
                ctx.fill(x + 1, y + 1, x + w - 1, y + Math.min(h - 1, bar), e.groupHeaderColor);
                ctx.text(font, text, x + 5, y + 3, e.textColor);
            }
            case "panel" -> {
                if (!text.isEmpty()) {
                    ctx.text(font, text, x + 5, y + 3, e.textColor);
                }
            }
            default -> {
                // Outline with the title cut into the top edge.
                int top = y + font.lineHeight / 2;
                if (e.drawBackground) {
                    ctx.fill(x, top, x + w, y + h, e.backgroundColor);
                }
                if (e.drawBorder) {
                    int gapL = text.isEmpty() ? 0 : x + 6;
                    int gapR = text.isEmpty() ? 0 : x + 6 + tw + 6;
                    ctx.fill(x, top, text.isEmpty() ? x + w : gapL, top + 1, line);
                    if (!text.isEmpty()) {
                        ctx.fill(Math.min(x + w, gapR), top, x + w, top + 1, line);
                    }
                    ctx.fill(x, top, x + 1, y + h, line);
                    ctx.fill(x + w - 1, top, x + w, y + h, line);
                    ctx.fill(x, y + h - 1, x + w, y + h, line);
                }
                if (!text.isEmpty()) {
                    ctx.text(font, text, x + 9, y, e.textColor);
                }
            }
        }
    }
}
