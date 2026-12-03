package me.m0dii.modules.map;

import me.m0dii.modules.waypoints.WaypointHandler;
import me.m0dii.modules.waypoints.WaypointMath;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/** Marker shapes shared by the minimap and the world map. */
final class MapMarkers {
    private static final int OUTLINE = 0xFF000000;
    private static final int DEATH = 0xFFFF4040;

    private MapMarkers() {
    }

    static int colorOf(WaypointHandler.Waypoint waypoint) {
        return waypoint.death ? DEATH : 0xFF000000 | me.m0dii.modules.waypoints.WaypointHandler.colorOf(waypoint);
    }

    /** A diamond for waypoints, a cross for death points; the tracked one gets a white rim. */
    static void waypoint(GuiGraphicsExtractor context, WaypointHandler.Waypoint waypoint, int x, int y, int radius) {
        boolean tracked = WaypointHandler.getTracked() == waypoint;
        if (waypoint.death) {
            for (int i = -radius; i <= radius; i++) {
                context.fill(x + i - 1, y + i - 1, x + i + 2, y + i + 2, OUTLINE);
                context.fill(x - i - 1, y + i - 1, x - i + 2, y + i + 2, OUTLINE);
            }
            for (int i = -radius; i <= radius; i++) {
                context.fill(x + i, y + i, x + i + 1, y + i + 1, tracked ? 0xFFFFFFFF : DEATH);
                context.fill(x - i, y + i, x - i + 1, y + i + 1, tracked ? 0xFFFFFFFF : DEATH);
            }
            return;
        }
        diamond(context, x, y, radius + 1, tracked ? 0xFFFFFFFF : OUTLINE);
        diamond(context, x, y, radius, colorOf(waypoint));
    }

    /**
     * A waypoint as a badge, like Xaero's and JourneyMap's: a coloured square with its first letter. One that is
     * off the map is a smaller plain square on the edge, and the tracked one has a white rim.
     */
    static void badge(GuiGraphicsExtractor context, net.minecraft.client.gui.Font font, WaypointHandler.Waypoint waypoint,
                      int x, int y, boolean outside, boolean tracked) {
        int color = colorOf(waypoint);
        int half = outside ? 3 : 4;
        int rim = tracked ? 0xFFFFFFFF : OUTLINE;
        context.fill(x - half - 1, y - half, x + half + 2, y + half + 1, rim);
        context.fill(x - half, y - half - 1, x + half + 1, y + half + 2, rim);
        context.fill(x - half, y - half, x + half + 1, y + half + 1, color);
        // A lighter top edge gives the badge some body.
        context.fill(x - half, y - half, x + half + 1, y - half + 1, MapMath.mix(color, 0xFFFFFF, 0.35));
        if (!outside) {
            String letter = waypoint.death ? "x" : waypoint.name == null || waypoint.name.isBlank()
                    ? "?" : waypoint.name.substring(0, 1).toUpperCase(java.util.Locale.ROOT);
            int luminance = ((color >> 16 & 0xFF) * 3 + (color >> 8 & 0xFF) * 6 + (color & 0xFF)) / 10;
            context.text(font, letter, x - font.width(letter) / 2 + 1, y - 3, luminance > 140 ? 0xFF101018 : 0xFFFFFFFF, false);
        }
    }

    private static void diamond(GuiGraphicsExtractor context, int x, int y, int radius, int color) {
        for (int row = -radius; row <= radius; row++) {
            int half = radius - Math.abs(row);
            context.fill(x - half, y + row, x + half + 1, y + row + 1, color);
        }
    }

    static void dot(GuiGraphicsExtractor context, int x, int y, int color) {
        // Rounded: the corners of the 5x5 square are left out.
        context.fill(x - 2, y - 1, x + 3, y + 2, OUTLINE);
        context.fill(x - 1, y - 2, x + 2, y + 3, OUTLINE);
        context.fill(x - 1, y - 1, x + 2, y + 2, color);
    }

    /** The player arrow; 0 degrees points up, positive angles turn clockwise. */
    static void arrow(GuiGraphicsExtractor context, float x, float y, double degrees) {
        context.pose().pushMatrix();
        context.pose().translate(x, y);
        context.pose().rotate((float) Math.toRadians(degrees));
        context.pose().scale(0.65f, 0.65f);
        triangle(context, -13, 16, OUTLINE);
        triangle(context, -10, 12, 0xFFFFFFFF);
        context.pose().popMatrix();
    }

    private static void triangle(GuiGraphicsExtractor context, int top, int height, int color) {
        int bottom = top + height + (color == OUTLINE ? 5 : 4);
        for (int row = top; row < bottom; row++) {
            int half = (row - top) / 2 + (color == OUTLINE ? 1 : 0);
            // The notch at the back makes the direction readable.
            int notch = Math.max(0, row - (bottom - (color == OUTLINE ? 4 : 6)));
            if (notch == 0) {
                context.fill(-half, row, half + 1, row + 1, color);
            } else {
                context.fill(-half, row, -notch, row + 1, color);
                context.fill(notch + 1, row, half + 1, row + 1, color);
            }
        }
    }
}
