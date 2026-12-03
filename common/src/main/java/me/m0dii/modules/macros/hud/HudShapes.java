package me.m0dii.modules.macros.hud;

import me.m0dii.modules.macros.hud.MacroHudDataHandler.BorderMode;
import me.m0dii.modules.macros.hud.MacroHudDataHandler.HudElement;
import me.m0dii.modules.macros.hud.MacroHudDataHandler.ShapeGradient;
import net.minecraft.client.gui.GuiGraphicsExtractor;

import java.util.Locale;

/**
 * Draws the canvas SHAPE element. The HUD and the editor preview both call {@link #render}, so they always match.
 * Round shapes are drawn row by row; everything with corners is a polygon that is rotated, fitted to the box,
 * filled with a scanline and outlined edge by edge.
 */
public final class HudShapes {
    /** Shape ids in the order the inspector lists them. */
    public static final String[] TYPES = {"rounded_rect", "rect", "pill", "circle", "ellipse", "ring", "triangle",
            "diamond", "polygon", "star", "arrow", "chevron", "heart", "cross", "line", "line_down", "line_h", "line_v"};

    private static final double STAR_INNER = 0.42;

    private HudShapes() {
    }

    public static boolean usesRotation(String type) {
        return switch (normalize(type)) {
            case "triangle", "diamond", "polygon", "star", "arrow", "chevron", "heart" -> true;
            default -> false;
        };
    }

    public static boolean usesPoints(String type) {
        String t = normalize(type);
        return t.equals("polygon") || t.equals("star");
    }

    public static boolean usesRadius(String type) {
        return normalize(type).equals("rounded_rect");
    }

    private static String normalize(String type) {
        return type == null ? "rounded_rect" : type.toLowerCase(Locale.ROOT);
    }

    /**
     * @param fill   fill colour (ARGB, opacity already applied)
     * @param stroke outline colour (ARGB)
     */
    public static void render(GuiGraphicsExtractor ctx, HudElement e, int x, int y, int w, int h, int fill, int stroke) {
        if (w <= 0 || h <= 0) {
            return;
        }
        String type = normalize(e.shapeType);
        boolean filled = e.shapeFilled || e.drawBackground;
        boolean outlined = e.drawBorder;
        int t = Math.clamp(e.shapeThickness, 1, Math.max(1, Math.min(w, h) / 2));
        ShapeGradient mode = e.shapeGradient == null ? ShapeGradient.NONE : e.shapeGradient;
        Paint paint = new Paint(ctx, fill, mode == ShapeGradient.NONE ? fill : e.shapeFillEnd, mode, x, y, w, h);
        switch (type) {
            case "rect" -> rect(ctx, e, paint, x, y, w, h, stroke, filled, outlined, t);
            case "pill" -> rounded(ctx, paint, x, y, w, h, Math.min(w, h) / 2, stroke, filled, outlined, t);
            case "circle" -> {
                int d = Math.min(w, h);
                Paint square = new Paint(ctx, fill, paint.end, mode, x + (w - d) / 2, y + (h - d) / 2, d, d);
                rounded(ctx, square, x + (w - d) / 2, y + (h - d) / 2, d, d, d / 2, stroke, filled, outlined, t);
            }
            case "ellipse" -> ellipse(ctx, paint, x, y, w, h, stroke, filled, outlined, t, false);
            case "ring" -> ellipse(ctx, paint, x, y, w, h, stroke, false, true, t, true);
            case "triangle", "diamond", "polygon", "star", "arrow", "chevron", "heart" ->
                    polygon(ctx, paint, outline(type, e.shapePoints), e.shapeRotation, x, y, w, h, stroke, filled, outlined, t);
            case "cross" -> cross(ctx, x, y, w, h, outlined ? stroke : fill, t, outlined || e.shapeFilled);
            case "line", "line_down", "line_h", "line_v" ->
                    line(ctx, type, x, y, w, h, outlined ? stroke : fill, t, outlined || e.shapeFilled);
            default -> rounded(ctx, paint, x, y, w, h, Math.max(0, e.shapeRadius), stroke, filled, outlined, t);
        }
    }

    // ---- Gradient-aware fills --------------------------------------------------------------------------

    private record Paint(GuiGraphicsExtractor ctx, int start, int end, ShapeGradient mode, int bx, int by, int bw, int bh) {
        void span(int x0, int x1, int row) {
            if (x1 <= x0) {
                return;
            }
            switch (mode) {
                case NONE -> ctx.fill(x0, row, x1, row + 1, start);
                case VERTICAL -> ctx.fill(x0, row, x1, row + 1, lerp(start, end, (row + 0.5f - by) / bh));
                case HORIZONTAL -> {
                    int step = Math.max(1, (x1 - x0) / 48);
                    for (int xx = x0; xx < x1; xx += step) {
                        ctx.fill(xx, row, Math.min(x1, xx + step), row + 1, lerp(start, end, (xx + step / 2f - bx) / bw));
                    }
                }
            }
        }
    }

    public static int lerp(int a, int b, float f) {
        float t = Math.clamp(f, 0f, 1f);
        int out = 0;
        for (int shift = 24; shift >= 0; shift -= 8) {
            int ca = (a >>> shift) & 0xFF;
            int cb = (b >>> shift) & 0xFF;
            out |= Math.round(ca + (cb - ca) * t) << shift;
        }
        return out;
    }

    // ---- Rectangles and round shapes --------------------------------------------------------------------

    private static void rect(GuiGraphicsExtractor ctx, HudElement e, Paint paint, int x, int y, int w, int h,
                             int stroke, boolean filled, boolean outlined, int t) {
        if (filled) {
            for (int row = y; row < y + h; row++) {
                paint.span(x, x + w, row);
            }
        }
        if (!outlined) {
            return;
        }
        BorderMode mode = e.borderMode == null ? BorderMode.FULL : e.borderMode;
        boolean top = mode == BorderMode.FULL || mode == BorderMode.TOP;
        boolean bottom = mode == BorderMode.FULL || mode == BorderMode.BOTTOM;
        boolean left = mode == BorderMode.FULL || mode == BorderMode.LEFT;
        boolean right = mode == BorderMode.FULL || mode == BorderMode.RIGHT;
        if (top) {
            ctx.fill(x, y, x + w, y + t, stroke);
        }
        if (bottom) {
            ctx.fill(x, y + h - t, x + w, y + h, stroke);
        }
        int yTop = top ? y + t : y;
        int yBottom = bottom ? y + h - t : y + h;
        if (left) {
            ctx.fill(x, yTop, x + t, yBottom, stroke);
        }
        if (right) {
            ctx.fill(x + w - t, yTop, x + w, yBottom, stroke);
        }
    }

    private static void rounded(GuiGraphicsExtractor ctx, Paint paint, int x, int y, int w, int h, int radius,
                                int stroke, boolean filled, boolean outlined, int t) {
        int r = Math.clamp(radius, 0, Math.min(w, h) / 2);
        int bt = outlined ? t : 0;
        int innerW = w - bt * 2;
        int innerH = h - bt * 2;
        int innerR = Math.max(0, r - bt);
        for (int row = 0; row < h; row++) {
            int outerInset = roundedInset(row, h, r);
            int left = x + outerInset;
            int right = x + w - outerInset;
            int innerRow = row - bt;
            boolean hasInner = innerW > 0 && innerH > 0 && innerRow >= 0 && innerRow < innerH;
            int innerLeft = left;
            int innerRight = left;
            if (hasInner) {
                int innerInset = roundedInset(innerRow, innerH, innerR);
                innerLeft = x + bt + innerInset;
                innerRight = x + bt + innerW - innerInset;
            }
            int yy = y + row;
            if (filled) {
                if (hasInner && innerRight > innerLeft) {
                    paint.span(innerLeft, innerRight, yy);
                } else if (!outlined) {
                    paint.span(left, right, yy);
                }
            }
            if (outlined) {
                if (!hasInner || innerRight <= innerLeft) {
                    ctx.fill(left, yy, right, yy + 1, stroke);
                } else {
                    ctx.fill(left, yy, innerLeft, yy + 1, stroke);
                    ctx.fill(innerRight, yy, right, yy + 1, stroke);
                }
            }
        }
    }

    private static int roundedInset(int row, int height, int radius) {
        if (radius <= 0) {
            return 0;
        }
        int fromEdge = Math.min(row, height - 1 - row);
        if (fromEdge >= radius) {
            return 0;
        }
        double dy = radius - fromEdge - 0.5;
        return (int) Math.round(radius - Math.sqrt(Math.max(0.0, radius * (double) radius - dy * dy)));
    }

    /** Ellipse filling its box. {@code ring} paints the band itself with the fill colour. */
    private static void ellipse(GuiGraphicsExtractor ctx, Paint paint, int x, int y, int w, int h, int stroke,
                                boolean filled, boolean outlined, int t, boolean ring) {
        double rx = w / 2.0;
        double ry = h / 2.0;
        double irx = rx - t;
        double iry = ry - t;
        double cx = x + rx;
        double cy = y + ry;
        for (int row = 0; row < h; row++) {
            double dy = (y + row + 0.5) - cy;
            int[] outer = ellipseSpan(cx, dy, rx, ry);
            if (outer == null) {
                continue;
            }
            int[] inner = (outlined || ring) && irx > 0 && iry > 0 ? ellipseSpan(cx, dy, irx, iry) : null;
            int yy = y + row;
            if (ring) {
                if (inner == null) {
                    paint.span(outer[0], outer[1], yy);
                } else {
                    paint.span(outer[0], inner[0], yy);
                    paint.span(inner[1], outer[1], yy);
                }
                continue;
            }
            if (outlined) {
                if (inner == null) {
                    ctx.fill(outer[0], yy, outer[1], yy + 1, stroke);
                } else {
                    ctx.fill(outer[0], yy, inner[0], yy + 1, stroke);
                    ctx.fill(inner[1], yy, outer[1], yy + 1, stroke);
                    if (filled) {
                        paint.span(inner[0], inner[1], yy);
                    }
                }
            } else if (filled) {
                paint.span(outer[0], outer[1], yy);
            }
        }
    }

    private static int[] ellipseSpan(double cx, double dy, double rx, double ry) {
        double q = 1.0 - (dy * dy) / (ry * ry);
        if (q <= 0) {
            return null;
        }
        double half = rx * Math.sqrt(q);
        int left = (int) Math.round(cx - half);
        int right = (int) Math.round(cx + half);
        return right > left ? new int[]{left, right} : null;
    }

    // ---- Lines ---------------------------------------------------------------------------------------------

    private static void cross(GuiGraphicsExtractor ctx, int x, int y, int w, int h, int color, int t, boolean visible) {
        if (!visible) {
            return;
        }
        int cx = x + w / 2;
        int cy = y + h / 2;
        ctx.fill(cx - t / 2, y, cx - t / 2 + t, y + h, color);
        ctx.fill(x, cy - t / 2, x + w, cy - t / 2 + t, color);
    }

    private static void line(GuiGraphicsExtractor ctx, String type, int x, int y, int w, int h, int color, int t,
                             boolean visible) {
        if (!visible) {
            return;
        }
        switch (type) {
            case "line_h" -> ctx.fill(x, y + (h - t) / 2, x + w, y + (h - t) / 2 + t, color);
            case "line_v" -> ctx.fill(x + (w - t) / 2, y, x + (w - t) / 2 + t, y + h, color);
            case "line_down" -> stroke(ctx, x, y, x + w - 1, y + h - 1, t, color);
            default -> stroke(ctx, x, y + h - 1, x + w - 1, y, t, color);
        }
    }

    /** A thick line from (x0,y0) to (x1,y1), stepped along its longer axis. */
    public static void stroke(GuiGraphicsExtractor ctx, double x0, double y0, double x1, double y1, int t, int color) {
        int steps = (int) Math.ceil(Math.max(Math.abs(x1 - x0), Math.abs(y1 - y0)));
        int half = t / 2;
        for (int i = 0; i <= Math.max(1, steps); i++) {
            double f = steps == 0 ? 0 : i / (double) steps;
            int px = (int) Math.round(x0 + (x1 - x0) * f) - half;
            int py = (int) Math.round(y0 + (y1 - y0) * f) - half;
            ctx.fill(px, py, px + t, py + t, color);
        }
    }

    // ---- Polygons ------------------------------------------------------------------------------------------

    /** Outline in a -1..1 box, y pointing down. Arrow and chevron point right at rotation 0. */
    private static double[][] outline(String type, int points) {
        switch (type) {
            case "triangle":
                return new double[][]{{0, -1}, {1, 1}, {-1, 1}};
            case "diamond":
                return new double[][]{{0, -1}, {1, 0}, {0, 1}, {-1, 0}};
            case "arrow":
                return new double[][]{{-1, -0.3}, {0.1, -0.3}, {0.1, -1}, {1, 0}, {0.1, 1}, {0.1, 0.3}, {-1, 0.3}};
            case "chevron":
                return new double[][]{{-1, -1}, {-0.2, -1}, {1, 0}, {-0.2, 1}, {-1, 1}, {0.2, 0}};
            case "heart": {
                double[][] pts = new double[40][];
                for (int i = 0; i < pts.length; i++) {
                    double a = i * 2 * Math.PI / pts.length;
                    double hx = 16 * Math.pow(Math.sin(a), 3);
                    double hy = 13 * Math.cos(a) - 5 * Math.cos(2 * a) - 2 * Math.cos(3 * a) - Math.cos(4 * a);
                    pts[i] = new double[]{hx / 16.0, -hy / 16.0};
                }
                return pts;
            }
            case "star": {
                int n = Math.clamp(points, 3, 12);
                double[][] pts = new double[n * 2][];
                for (int i = 0; i < pts.length; i++) {
                    double a = -Math.PI / 2 + i * Math.PI / n;
                    double r = i % 2 == 0 ? 1.0 : STAR_INNER;
                    pts[i] = new double[]{Math.cos(a) * r, Math.sin(a) * r};
                }
                return pts;
            }
            default: {
                int n = Math.clamp(points, 3, 12);
                double[][] pts = new double[n][];
                for (int i = 0; i < n; i++) {
                    double a = -Math.PI / 2 + i * 2 * Math.PI / n;
                    pts[i] = new double[]{Math.cos(a), Math.sin(a)};
                }
                return pts;
            }
        }
    }

    private static void polygon(GuiGraphicsExtractor ctx, Paint paint, double[][] unit, int rotationDeg,
                                int x, int y, int w, int h, int stroke, boolean filled, boolean outlined, int t) {
        double rad = Math.toRadians(rotationDeg);
        double cos = Math.cos(rad);
        double sin = Math.sin(rad);
        int n = unit.length;
        double[] px = new double[n];
        double[] py = new double[n];
        double minX = Double.MAX_VALUE;
        double minY = Double.MAX_VALUE;
        double maxX = -Double.MAX_VALUE;
        double maxY = -Double.MAX_VALUE;
        for (int i = 0; i < n; i++) {
            // Rotate in a square first so the shape keeps its proportions, then fit the result to the box.
            double rx = unit[i][0] * cos - unit[i][1] * sin;
            double ry = unit[i][0] * sin + unit[i][1] * cos;
            px[i] = rx;
            py[i] = ry;
            minX = Math.min(minX, rx);
            maxX = Math.max(maxX, rx);
            minY = Math.min(minY, ry);
            maxY = Math.max(maxY, ry);
        }
        double inset = outlined ? t / 2.0 : 0;
        double boxW = Math.max(1, w - inset * 2);
        double boxH = Math.max(1, h - inset * 2);
        double spanX = Math.max(1e-6, maxX - minX);
        double spanY = Math.max(1e-6, maxY - minY);
        for (int i = 0; i < n; i++) {
            px[i] = x + inset + (px[i] - minX) / spanX * boxW;
            py[i] = y + inset + (py[i] - minY) / spanY * boxH;
        }
        if (filled) {
            fillPolygon(paint, px, py, y, h);
        }
        if (outlined) {
            for (int i = 0; i < n; i++) {
                int j = (i + 1) % n;
                stroke(ctx, px[i], py[i], px[j], py[j], t, stroke);
            }
        }
    }

    private static void fillPolygon(Paint paint, double[] px, double[] py, int top, int height) {
        int n = px.length;
        double[] xs = new double[n];
        for (int row = top; row < top + height; row++) {
            double yc = row + 0.5;
            int count = 0;
            for (int i = 0; i < n; i++) {
                int j = (i + 1) % n;
                if ((py[i] <= yc) != (py[j] <= yc)) {
                    xs[count++] = px[i] + (yc - py[i]) / (py[j] - py[i]) * (px[j] - px[i]);
                }
            }
            java.util.Arrays.sort(xs, 0, count);
            for (int k = 0; k + 1 < count; k += 2) {
                paint.span((int) Math.round(xs[k]), (int) Math.round(xs[k + 1]), row);
            }
        }
    }
}
