package me.m0dii.modules.macros.hud;

import java.util.Locale;

/** What the HUD shape kinds are and which settings each one has; {@link HudShapes} draws them. */
public final class HudShapeInfo {
    /** Shape ids in the order the inspector lists them. */
    public static final String[] TYPES = {"rounded_rect", "rect", "pill", "circle", "ellipse", "ring", "triangle",
            "diamond", "polygon", "star", "arrow", "chevron", "heart", "cross", "line", "line_down", "line_h", "line_v"};

    private HudShapeInfo() {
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

    public static String normalize(String type) {
        return type == null ? "rounded_rect" : type.toLowerCase(Locale.ROOT);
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

    public static int roundedInset(int row, int height, int radius) {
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
}
