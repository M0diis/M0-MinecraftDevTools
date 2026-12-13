package me.m0dii.modules.datapack;

import java.awt.*;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Draws blocks as an isometric picture of cubes, turned to one of four sides; hidden faces are skipped. */
public final class IsoScene {
    /** One block with its colour (0xRRGGBB) and, when known, its block state such as {@code minecraft:oak_log[axis=y]}. */
    public record Voxel(int x, int y, int z, int rgb, String block) {
        public Voxel(int x, int y, int z, int rgb) {
            this(x, y, z, rgb, null);
        }
    }

    public record Picture(BufferedImage image, int voxels) {
    }

    private static final int MAX_SIDE = 3600;

    private IsoScene() {
    }

    /**
     * @param yaw   quarter turns (0-3) about the vertical axis
     * @param scale half-width of a cube in pixels; shrinks automatically when the picture would be too big
     */
    public static Picture render(List<Voxel> voxels, int yaw, int scale) {
        if (voxels.isEmpty()) {
            return new Picture(new BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB), 0);
        }
        int n = voxels.size();
        int[] rx = new int[n];
        int[] ry = new int[n];
        int[] rz = new int[n];
        Set<Long> occupied = new HashSet<>(n * 2);
        for (int i = 0; i < n; i++) {
            Voxel v = voxels.get(i);
            int x = v.x();
            int z = v.z();
            for (int t = 0; t < yaw; t++) {
                int nx = -z;
                z = x;
                x = nx;
            }
            rx[i] = x;
            ry[i] = v.y();
            rz[i] = z;
            occupied.add(key(x, v.y(), z));
        }
        int minX = Integer.MAX_VALUE;
        int maxX = Integer.MIN_VALUE;
        int minY = Integer.MAX_VALUE;
        int maxY = Integer.MIN_VALUE;
        // Corners in units of one cube half-width: sx = rx - rz, sy = (rx + rz) / 2 - y.
        for (int i = 0; i < n; i++) {
            minX = Math.min(minX, rx[i] - rz[i] - 1);
            maxX = Math.max(maxX, rx[i] - rz[i] + 1);
            minY = Math.min(minY, (rx[i] + rz[i]) - 2 * (ry[i] + 1));
            maxY = Math.max(maxY, (rx[i] + rz[i] + 2) - 2 * ry[i]);
        }
        double spanX = maxX - minX;
        double spanY = (maxY - minY) / 2.0;
        double s = Math.min(scale, Math.min(MAX_SIDE / Math.max(1, spanX), MAX_SIDE / Math.max(1, spanY)));
        s = Math.max(0.5, s);
        int width = (int) Math.ceil(spanX * s) + 4;
        int height = (int) Math.ceil(spanY * s) + 4;
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = image.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_OFF);

        List<Integer> order = new ArrayList<>(n);
        for (int i = 0; i < n; i++) {
            order.add(i);
        }
        int[] depth = new int[n];
        for (int i = 0; i < n; i++) {
            depth[i] = rx[i] + rz[i] + ry[i];
        }
        order.sort((a, b) -> depth[a] != depth[b] ? Integer.compare(depth[a], depth[b]) : Integer.compare(ry[a], ry[b]));

        double originX = -minX * s + 2;
        double originY = 2 - (minY / 2.0) * s;
        int drawn = 0;
        for (int i : order) {
            boolean top = !occupied.contains(key(rx[i], ry[i] + 1, rz[i]));
            boolean left = !occupied.contains(key(rx[i], ry[i], rz[i] + 1));
            boolean right = !occupied.contains(key(rx[i] + 1, ry[i], rz[i]));
            if (!top && !left && !right) {
                continue;
            }
            drawn++;
            int rgb = voxels.get(i).rgb();
            double x = rx[i];
            double y = ry[i];
            double z = rz[i];
            if (left) {
                face(g, shade(rgb, 0.78), originX, originY, s, new double[][]{{x, y, z + 1}, {x + 1, y, z + 1}, {x + 1, y + 1, z + 1}, {x, y + 1, z + 1}});
            }
            if (right) {
                face(g, shade(rgb, 0.58), originX, originY, s, new double[][]{{x + 1, y, z}, {x + 1, y, z + 1}, {x + 1, y + 1, z + 1}, {x + 1, y + 1, z}});
            }
            if (top) {
                face(g, shade(rgb, 1.0), originX, originY, s, new double[][]{{x, y + 1, z}, {x + 1, y + 1, z}, {x + 1, y + 1, z + 1}, {x, y + 1, z + 1}});
            }
        }
        g.dispose();
        return new Picture(image, drawn);
    }

    private static void face(Graphics2D g, Color colour, double ox, double oy, double s, double[][] corners) {
        int[] xs = new int[4];
        int[] ys = new int[4];
        for (int i = 0; i < 4; i++) {
            double a = corners[i][0];
            double b = corners[i][1];
            double c = corners[i][2];
            xs[i] = (int) Math.round(ox + (a - c) * s);
            ys[i] = (int) Math.round(oy + ((a + c) / 2.0 - b) * s);
        }
        g.setColor(colour);
        g.fillPolygon(xs, ys, 4);
        g.drawPolygon(xs, ys, 4);
    }

    static Color shade(int rgb, double factor) {
        int r = (int) Math.min(255, ((rgb >> 16) & 0xFF) * factor);
        int gr = (int) Math.min(255, ((rgb >> 8) & 0xFF) * factor);
        int b = (int) Math.min(255, (rgb & 0xFF) * factor);
        return new Color(r, gr, b);
    }

    private static long key(int x, int y, int z) {
        return ((long) x & 0x1FFFFF) << 42 | ((long) y & 0x1FFFFF) << 21 | ((long) z & 0x1FFFFF);
    }
}
