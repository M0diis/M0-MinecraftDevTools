package me.m0dii.modules.map;

import lombok.Getter;

/** Outlines of the minimap. All fit into the square from -1 to 1. */
public enum MapShape {
    CIRCLE("Circle"),
    ROUNDED("Rounded square"),
    SQUARE("Square"),
    OCTAGON("Octagon"),
    HEXAGON("Hexagon"),
    DIAMOND("Diamond");

    private static final double HALF_ROOT_THREE = Math.sqrt(3.0) / 2.0;

    @Getter
    private final String label;

    MapShape(String label) {
        this.label = label;
    }

    /**
     * How far out a point is: 0 in the middle, 1 on the outline. Scaling a point scales the result by the same
     * factor, so dividing a point by it moves the point onto the outline.
     */
    public double distance(double x, double y) {
        double ax = Math.abs(x);
        double ay = Math.abs(y);
        return switch (this) {
            case CIRCLE -> Math.sqrt(ax * ax + ay * ay);
            case ROUNDED -> Math.sqrt(Math.sqrt(ax * ax * ax * ax + ay * ay * ay * ay));
            case SQUARE -> Math.max(ax, ay);
            case OCTAGON -> Math.max(Math.max(ax, ay), (ax + ay) / Math.sqrt(2.0));
            case HEXAGON -> Math.max(ay / HALF_ROOT_THREE, ax + ay / Math.sqrt(3.0));
            case DIAMOND -> ax + ay;
        };
    }

    /** Pulls a point outside a map with the given half size back onto its outline, keeping the direction. */
    public double[] clamp(double x, double y, double half) {
        double distance = distance(x, y);
        if (distance <= half) {
            return new double[]{x, y};
        }
        double factor = half / distance;
        return new double[]{x * factor, y * factor};
    }
}
