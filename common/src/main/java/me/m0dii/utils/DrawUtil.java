package me.m0dii.utils;

import com.mojang.blaze3d.vertex.VertexConsumer;
import org.joml.Matrix4f;

public final class DrawUtil {
    private DrawUtil() {
    }

    public static void drawLine(VertexConsumer buffer,
                                double x1,
                                double y1,
                                double z1,
                                double x2,
                                double y2,
                                double z2,
                                float r,
                                float g,
                                float b,
                                float a) {
        drawLine(buffer, x1, y1, z1, x2, y2, z2, r, g, b, a, 1.0f);
    }

    public static void drawLine(VertexConsumer buffer,
                                double x1,
                                double y1,
                                double z1,
                                double x2,
                                double y2,
                                double z2,
                                float r,
                                float g,
                                float b,
                                float a,
                                float width) {
        // The line shader widens a line sideways from its on-screen direction, which it derives from the normal:
        // anything but the line's own direction makes it warp and wobble as the camera moves.
        float[] direction = lineDirection(x2 - x1, y2 - y1, z2 - z1);
        buffer.addVertex((float) x1, (float) y1, (float) z1).setColor(r, g, b, a)
                .setNormal(direction[0], direction[1], direction[2]).setLineWidth(width);
        buffer.addVertex((float) x2, (float) y2, (float) z2).setColor(r, g, b, a)
                .setNormal(direction[0], direction[1], direction[2]).setLineWidth(width);
    }

    /** The unit vector along a line; straight up for a line of no length. */
    static float[] lineDirection(double dx, double dy, double dz) {
        double length = Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (length < 1.0e-9) {
            return new float[]{0.0f, 1.0f, 0.0f};
        }
        return new float[]{(float) (dx / length), (float) (dy / length), (float) (dz / length)};
    }

    public static void drawLine(VertexConsumer buffer,
                                Matrix4f matrix,
                                float x1,
                                float y1,
                                float z1,
                                float x2,
                                float y2,
                                float z2,
                                float r,
                                float g,
                                float b,
                                float a,
                                float nx,
                                float ny,
                                float nz,
                                float width) {
        buffer.addVertex(matrix, x1, y1, z1).setColor(r, g, b, a).setNormal(nx, ny, nz).setLineWidth(width);
        buffer.addVertex(matrix, x2, y2, z2).setColor(r, g, b, a).setNormal(nx, ny, nz).setLineWidth(width);
    }

    public static void drawLineSafe(VertexConsumer buffer,
                                    double x1,
                                    double y1,
                                    double z1,
                                    double x2,
                                    double y2,
                                    double z2,
                                    float r,
                                    float g,
                                    float b,
                                    float a,
                                    float width) {
        try {
            drawLine(buffer, x1, y1, z1, x2, y2, z2, r, g, b, a, width);
        } catch (IllegalStateException ignored) {
            // Optional pass: skip if this buffer is not building in this phase.
        }
    }

    public static void drawLineSafe(VertexConsumer buffer,
                                    double x1,
                                    double y1,
                                    double z1,
                                    double x2,
                                    double y2,
                                    double z2,
                                    float r,
                                    float g,
                                    float b,
                                    float a) {
        drawLineSafe(buffer, x1, y1, z1, x2, y2, z2, r, g, b, a, 1.0f);
    }

    public static void drawOutlinedBox(VertexConsumer buffer,
                                       double minX,
                                       double minY,
                                       double minZ,
                                       double maxX,
                                       double maxY,
                                       double maxZ,
                                       float r,
                                       float g,
                                       float b,
                                       float a,
                                       float width) {
        drawLine(buffer, minX, minY, minZ, maxX, minY, minZ, r, g, b, a, width);
        drawLine(buffer, maxX, minY, minZ, maxX, minY, maxZ, r, g, b, a, width);
        drawLine(buffer, maxX, minY, maxZ, minX, minY, maxZ, r, g, b, a, width);
        drawLine(buffer, minX, minY, maxZ, minX, minY, minZ, r, g, b, a, width);

        drawLine(buffer, minX, maxY, minZ, maxX, maxY, minZ, r, g, b, a, width);
        drawLine(buffer, maxX, maxY, minZ, maxX, maxY, maxZ, r, g, b, a, width);
        drawLine(buffer, maxX, maxY, maxZ, minX, maxY, maxZ, r, g, b, a, width);
        drawLine(buffer, minX, maxY, maxZ, minX, maxY, minZ, r, g, b, a, width);

        drawLine(buffer, minX, minY, minZ, minX, maxY, minZ, r, g, b, a, width);
        drawLine(buffer, maxX, minY, minZ, maxX, maxY, minZ, r, g, b, a, width);
        drawLine(buffer, maxX, minY, maxZ, maxX, maxY, maxZ, r, g, b, a, width);
        drawLine(buffer, minX, minY, maxZ, minX, maxY, maxZ, r, g, b, a, width);
    }

    public static void drawOutlinedBox(VertexConsumer buffer,
                                       double minX,
                                       double minY,
                                       double minZ,
                                       double maxX,
                                       double maxY,
                                       double maxZ,
                                       float r,
                                       float g,
                                       float b,
                                       float a) {
        drawOutlinedBox(buffer, minX, minY, minZ, maxX, maxY, maxZ, r, g, b, a, 1.0f);
    }

    public static void drawOutlinedBoxSafe(VertexConsumer buffer,
                                           double minX,
                                           double minY,
                                           double minZ,
                                           double maxX,
                                           double maxY,
                                           double maxZ,
                                           float r,
                                           float g,
                                           float b,
                                           float a,
                                           float width) {
        try {
            drawOutlinedBox(buffer, minX, minY, minZ, maxX, maxY, maxZ, r, g, b, a, width);
        } catch (IllegalStateException ignored) {
            // Optional pass: skip if this buffer is not building in this phase.
        }
    }

    public static void drawOutlinedBoxSafe(VertexConsumer buffer,
                                           double minX,
                                           double minY,
                                           double minZ,
                                           double maxX,
                                           double maxY,
                                           double maxZ,
                                           float r,
                                           float g,
                                           float b,
                                           float a) {
        drawOutlinedBoxSafe(buffer, minX, minY, minZ, maxX, maxY, maxZ, r, g, b, a, 1.0f);
    }
}

