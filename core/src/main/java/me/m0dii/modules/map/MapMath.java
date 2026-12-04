package me.m0dii.modules.map;

/** Coordinate, rotation and colour helpers of the maps; plain math so it can be unit tested. */
public final class MapMath {
    private MapMath() {
    }

    /**
     * World offset (blocks) of a point on a map that has {@code yaw} facing up.
     *
     * @param screenX pixels right of the map centre
     * @param screenY pixels below the map centre
     * @param yaw     Minecraft yaw that points up on the map; 180 gives a north-up map
     * @param scale   pixels per block
     * @return {@code {dx, dz}}
     */
    public static double[] screenToWorld(double screenX, double screenY, double yaw, double scale) {
        double radians = Math.toRadians(yaw);
        double sin = Math.sin(radians);
        double cos = Math.cos(radians);
        double right = screenX / scale;
        double forward = -screenY / scale;
        return new double[]{-cos * right - sin * forward, -sin * right + cos * forward};
    }

    /** Inverse of {@link #screenToWorld}: {@code {screenX, screenY}} of a world offset. */
    public static double[] worldToScreen(double dx, double dz, double yaw, double scale) {
        double radians = Math.toRadians(yaw);
        double sin = Math.sin(radians);
        double cos = Math.cos(radians);
        double right = -cos * dx - sin * dz;
        double forward = -sin * dx + cos * dz;
        return new double[]{right * scale, -forward * scale};
    }

    /** Multiplies the RGB channels of an ARGB colour, keeping alpha. */
    public static int shade(int argb, double factor) {
        int r = Math.clamp((int) (((argb >> 16) & 0xFF) * factor), 0, 255);
        int g = Math.clamp((int) (((argb >> 8) & 0xFF) * factor), 0, 255);
        int b = Math.clamp((int) ((argb & 0xFF) * factor), 0, 255);
        return (argb & 0xFF000000) | (r << 16) | (g << 8) | b;
    }

    /** Linear blend from {@code from} to {@code to}; the result is opaque. */
    public static int mix(int from, int to, double amount) {
        double t = Math.clamp(amount, 0.0, 1.0);
        int r = (int) Math.round(((from >> 16) & 0xFF) * (1 - t) + ((to >> 16) & 0xFF) * t);
        int g = (int) Math.round(((from >> 8) & 0xFF) * (1 - t) + ((to >> 8) & 0xFF) * t);
        int b = (int) Math.round((from & 0xFF) * (1 - t) + (to & 0xFF) * t);
        return 0xFF000000 | (r << 16) | (g << 8) | b;
    }

    /** Tints an ARGB colour: each channel is multiplied by the tint's, as the game does for grass and water. */
    public static int multiply(int argb, int rgbTint) {
        int r = ((argb >> 16) & 0xFF) * ((rgbTint >> 16) & 0xFF) / 255;
        int g = ((argb >> 8) & 0xFF) * ((rgbTint >> 8) & 0xFF) / 255;
        int b = (argb & 0xFF) * (rgbTint & 0xFF) / 255;
        return (argb & 0xFF000000) | (r << 16) | (g << 8) | b;
    }

    /** Draws a translucent colour over an opaque one. */
    public static int over(int base, int top) {
        int alpha = top >>> 24;
        if (alpha == 0) {
            return base;
        }
        return alpha == 255 ? top : mix(base, top, alpha / 255.0);
    }

    /** How much water of a depth (blocks) hides the ground. */
    public static double waterOpacity(int depth) {
        return Math.min(0.92, 0.55 + depth * 0.05);
    }

    /** How much darker water of a depth looks. */
    public static double waterShade(int depth) {
        return 1.0 - Math.min(0.4, depth * 0.018);
    }

    /**
     * Shadow at a texture pixel {@code distance} pixels from an edge whose neighbour is {@code rise} blocks higher:
     * darkest at the edge, gone half way across the block.
     */
    public static double edgeShadow(int rise, int distance, int texels) {
        int reach = texels / 2;
        if (rise <= 0 || distance >= reach) {
            return 1.0;
        }
        return 1.0 - 0.12 * Math.min(rise, 3) * (reach - distance) / reach;
    }

    /** Relief shading: slopes rising towards the south are lit, falling ones are in shadow (as on vanilla maps). */
    public static double slopeShade(int height, int northHeight) {
        int step = Math.clamp(height - northHeight, -4, 4);
        return step == 0 ? 1.0 : 1.0 + Math.signum(step) * (0.08 + 0.03 * Math.abs(step));
    }

    /** A folder name for a world or server key: readable, and unique through the hash. */
    public static String worldFolder(String worldKey) {
        String readable = worldKey.replaceAll("[^A-Za-z0-9._-]+", "_");
        if (readable.length() > 48) {
            readable = readable.substring(readable.length() - 48);
        }
        return readable + "-" + Integer.toHexString(worldKey.hashCode());
    }

    /** Dimension ids as folder names ({@code ':'} and {@code '/'} are not allowed on every file system). */
    public static String dimensionFolder(String dimension) {
        return dimension.replace(':', '~').replace('/', '+');
    }

    public static String dimensionFromFolder(String folder) {
        return folder.replace('~', ':').replace('+', '/');
    }
}
