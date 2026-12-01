package me.m0dii.modules.debugdraw;

import com.mojang.blaze3d.vertex.VertexConsumer;
import me.m0dii.modules.worldedit.RegionCount;
import me.m0dii.modules.worldedit.RegionPoints;
import me.m0dii.render.OverlayBufferSource;
import me.m0dii.render.WorldText;
import me.m0dii.utils.DrawUtil;
import me.m0dii.utils.ModText;
import net.minecraft.client.Camera;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** The parts of the selection outline that depend on its type, and the size labels. */
final class SelectionOverlay {
    private static final int SEGMENTS = 64;
    private static final int WIDTH_COLOR = 0xFF8F87;
    private static final int HEIGHT_COLOR = 0x7BE38A;
    private static final int LENGTH_COLOR = 0x8FBBFF;

    private static String countKey = "";
    private static long count;

    private SelectionOverlay() {
    }

    /** Draws lines twice: solid where visible and faint through blocks. */
    private static final class Lines {
        private final VertexConsumer visible;
        private final VertexConsumer through;
        private final Vec3 camera;

        Lines(VertexConsumer visible, VertexConsumer through, Vec3 camera) {
            this.visible = visible;
            this.through = through;
            this.camera = camera;
        }

        void line(double x1, double y1, double z1, double x2, double y2, double z2, int rgb, float width) {
            float r = (rgb >> 16 & 0xFF) / 255.0f;
            float g = (rgb >> 8 & 0xFF) / 255.0f;
            float b = (rgb & 0xFF) / 255.0f;
            DrawUtil.drawLineSafe(visible, x1 - camera.x, y1 - camera.y, z1 - camera.z,
                    x2 - camera.x, y2 - camera.y, z2 - camera.z, r, g, b, 0.95f, width);
            DrawUtil.drawLineSafe(through, x1 - camera.x, y1 - camera.y, z1 - camera.z,
                    x2 - camera.x, y2 - camera.y, z2 - camera.z, r, g, b, 0.35f, width);
        }
    }

    /** An ellipsoid filling the bounds, as three circles through the middle and two rings above and below. */
    static void ellipsoid(VertexConsumer visible, VertexConsumer through, Vec3 camera,
                          DebugDrawManager.SelectionBounds bounds, int rgb) {
        Lines lines = new Lines(visible, through, camera);
        double cx = bounds.centerX();
        double cy = bounds.centerY();
        double cz = bounds.centerZ();
        double rx = bounds.sizeX() / 2.0;
        double ry = bounds.sizeY() / 2.0;
        double rz = bounds.sizeZ() / 2.0;
        for (double level : new double[]{-0.6, 0.0, 0.6}) {
            double shrink = Math.sqrt(1 - level * level);
            ring(lines, cx, cy + ry * level, cz, rx * shrink, rz * shrink, rgb);
        }
        for (int i = 0; i < SEGMENTS; i++) {
            double a = Math.PI * 2 * i / SEGMENTS;
            double b = Math.PI * 2 * (i + 1) / SEGMENTS;
            lines.line(cx + Math.cos(a) * rx, cy + Math.sin(a) * ry, cz,
                    cx + Math.cos(b) * rx, cy + Math.sin(b) * ry, cz, rgb, 2.0f);
            lines.line(cx, cy + Math.sin(a) * ry, cz + Math.cos(a) * rz,
                    cx, cy + Math.sin(b) * ry, cz + Math.cos(b) * rz, rgb, 2.0f);
        }
    }

    /** An elliptical cylinder filling the bounds. */
    static void cylinder(VertexConsumer visible, VertexConsumer through, Vec3 camera,
                         DebugDrawManager.SelectionBounds bounds, int rgb) {
        Lines lines = new Lines(visible, through, camera);
        double cx = bounds.centerX();
        double cz = bounds.centerZ();
        double rx = bounds.sizeX() / 2.0;
        double rz = bounds.sizeZ() / 2.0;
        double bottom = bounds.min().getY();
        double top = bounds.max().getY() + 1.0;
        ring(lines, cx, bottom, cz, rx, rz, rgb);
        ring(lines, cx, top, cz, rx, rz, rgb);
        for (int i = 0; i < 8; i++) {
            double a = Math.PI * 2 * i / 8;
            double x = cx + Math.cos(a) * rx;
            double z = cz + Math.sin(a) * rz;
            lines.line(x, bottom, z, x, top, z, rgb, 1.75f);
        }
    }

    private static void ring(Lines lines, double cx, double y, double cz, double rx, double rz, int rgb) {
        for (int i = 0; i < SEGMENTS; i++) {
            double a = Math.PI * 2 * i / SEGMENTS;
            double b = Math.PI * 2 * (i + 1) / SEGMENTS;
            lines.line(cx + Math.cos(a) * rx, y, cz + Math.sin(a) * rz,
                    cx + Math.cos(b) * rx, y, cz + Math.sin(b) * rz, rgb, 2.0f);
        }
    }

    /** The polygon at its lowest and highest level with uprights at every point; also while it is unfinished. */
    static void polygon(VertexConsumer visible, VertexConsumer through, Vec3 camera, List<BlockPos> points,
                        double bottom, double top, int rgb) {
        Lines lines = new Lines(visible, through, camera);
        for (int i = 0; i < points.size(); i++) {
            BlockPos a = points.get(i);
            BlockPos b = points.get((i + 1) % points.size());
            double x = a.getX() + 0.5;
            double z = a.getZ() + 0.5;
            lines.line(x, bottom, z, x, top, z, rgb, 2.0f);
            if (points.size() > 1) {
                lines.line(x, bottom, z, b.getX() + 0.5, bottom, b.getZ() + 0.5, rgb, 2.0f);
                lines.line(x, top, z, b.getX() + 0.5, top, b.getZ() + 0.5, rgb, 2.0f);
            }
        }
    }

    /** The edges of the convex solid, or a path through the points while it has no volume yet. */
    static void convex(VertexConsumer visible, VertexConsumer through, Vec3 camera, List<BlockPos> points, int rgb) {
        Lines lines = new Lines(visible, through, camera);
        List<int[]> edges = new ArrayList<>(RegionPoints.hullEdges(points));
        if (edges.isEmpty()) {
            for (int i = 1; i < points.size(); i++) {
                edges.add(new int[]{i - 1, i});
            }
        }
        for (int[] edge : edges) {
            Vec3 a = Vec3.atCenterOf(points.get(edge[0]));
            Vec3 b = Vec3.atCenterOf(points.get(edge[1]));
            lines.line(a.x, a.y, a.z, b.x, b.y, b.z, rgb, 2.0f);
        }
    }

    /** Width, height and length on the edges nearest the camera, and a summary in the middle. */
    static void labels(OverlayBufferSource consumers, Camera camera, DebugDrawManager.SelectionBounds bounds,
                       RegionSelection selection, String shape, int revision) {
        Vec3 eye = camera.position();
        double x1 = bounds.min().getX();
        double y1 = bounds.min().getY();
        double z1 = bounds.min().getZ();
        double x2 = bounds.max().getX() + 1.0;
        double y2 = bounds.max().getY() + 1.0;
        double z2 = bounds.max().getZ() + 1.0;
        double nearX = Math.abs(eye.x - x1) < Math.abs(eye.x - x2) ? x1 : x2;
        double nearZ = Math.abs(eye.z - z1) < Math.abs(eye.z - z2) ? z1 : z2;
        double edgeY = eye.y < (y1 + y2) / 2 ? y1 : y2;

        WorldText.draw(consumers, camera, new Vec3(bounds.centerX(), edgeY, nearZ),
                List.of(new WorldText.Line("width " + bounds.sizeX(), WIDTH_COLOR)));
        WorldText.draw(consumers, camera, new Vec3(nearX, edgeY, bounds.centerZ()),
                List.of(new WorldText.Line("length " + bounds.sizeZ(), LENGTH_COLOR)));
        WorldText.draw(consumers, camera, new Vec3(nearX, bounds.centerY(), nearZ),
                List.of(new WorldText.Line("height " + bounds.sizeY(), HEIGHT_COLOR)));

        WorldText.draw(consumers, camera, new Vec3(bounds.centerX(), bounds.centerY(), bounds.centerZ()),
                summary(bounds, selection, shape, revision));
    }

    private static List<WorldText.Line> summary(DebugDrawManager.SelectionBounds bounds, RegionSelection selection,
                                                String shape, int revision) {
        // Counting a shaped selection walks all its blocks, so it is only done after a change.
        String key = revision + ":" + shape + bounds;
        if (!key.equals(countKey)) {
            countKey = key;
            count = RegionCount.count(bounds.min(), bounds.max(), shape);
        }
        List<WorldText.Line> lines = new ArrayList<>();
        lines.add(new WorldText.Line(bounds.sizeX() + " × " + bounds.sizeY() + " × " + bounds.sizeZ(), ModText.TEXT));
        String blocks = count < 0 ? String.format(Locale.ROOT, "%,d in bounds", bounds.volume())
                : String.format(Locale.ROOT, "%,d block%s", count, count == 1 ? "" : "s");
        lines.add(new WorldText.Line(blocks, ModText.ARGUMENT));
        String detail = detail(bounds, selection, shape);
        if (!detail.isEmpty()) {
            lines.add(new WorldText.Line(detail, ModText.MUTED));
        }
        return lines;
    }

    private static String detail(DebugDrawManager.SelectionBounds bounds, RegionSelection selection, String shape) {
        // Radii as WorldEdit counts them: the blocks beside the centre block.
        String rx = radius(bounds.sizeX());
        String ry = radius(bounds.sizeY());
        String rz = radius(bounds.sizeZ());
        if (shape.startsWith("POLY") || shape.startsWith("CONVEX")) {
            return selection.points().size() + " points";
        }
        return switch (shape) {
            case "SPHERE" -> rx.equals(ry) && ry.equals(rz) ? "radius " + rx : "radius " + rx + " / " + ry + " / " + rz;
            case "CYLINDER" -> (rx.equals(rz) ? "radius " + rx : "radius " + rx + " / " + rz)
                    + ", height " + bounds.sizeY();
            case "CIRCLE" -> "circle";
            default -> "";
        };
    }

    static String radius(int size) {
        return size % 2 == 1 ? String.valueOf(size / 2) : String.valueOf((size - 1) / 2.0);
    }
}
