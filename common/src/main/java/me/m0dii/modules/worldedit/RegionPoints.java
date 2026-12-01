package me.m0dii.modules.worldedit;

import net.minecraft.core.BlockPos;

import java.math.BigInteger;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.StringJoiner;

/**
 * The geometry of selections made of points: polygons seen from above, and convex solids. All tests use whole block
 * coordinates, so points on an edge or a face count as inside, as in WorldEdit.
 */
public final class RegionPoints {
    /** Keeps the edit request small and the convex hull quick to build. */
    public static final int MAX_POINTS = 64;
    private static final int MAX_COORDINATE = 30_000_000;

    /** The half space {@code n · p <= d}. */
    public record Face(long nx, long ny, long nz, long d) {
        boolean admits(int x, int y, int z) {
            return nx * x + ny * y + nz * z <= d;
        }

        boolean touches(BlockPos pos) {
            return nx * pos.getX() + ny * pos.getY() + nz * pos.getZ() == d;
        }
    }

    private RegionPoints() {
    }

    /** {@code x,y,z;x,y,z}. */
    public static String format(List<BlockPos> points) {
        StringJoiner joiner = new StringJoiner(";");
        points.forEach(p -> joiner.add(p.getX() + "," + p.getY() + "," + p.getZ()));
        return joiner.toString();
    }

    /** Reads {@link #format}; rejects anything that is not a short list of plausible positions. */
    public static List<BlockPos> parse(String text) {
        List<BlockPos> points = new ArrayList<>();
        if (text == null || text.isBlank()) {
            return points;
        }
        String[] entries = text.split(";");
        if (entries.length > MAX_POINTS) {
            throw new IllegalArgumentException("Too many selection points (max " + MAX_POINTS + ").");
        }
        for (String entry : entries) {
            String[] parts = entry.split(",");
            if (parts.length != 3) {
                throw new IllegalArgumentException("Invalid selection point: " + entry);
            }
            int[] values = new int[3];
            for (int i = 0; i < 3; i++) {
                values[i] = Integer.parseInt(parts[i].trim());
                if (Math.abs((long) values[i]) > MAX_COORDINATE) {
                    throw new IllegalArgumentException("Selection point out of range: " + entry);
                }
            }
            points.add(new BlockPos(values[0], values[1], values[2]));
        }
        return points;
    }

    /** Whether the column at {@code x, z} lies in the polygon drawn through the points, edges included. */
    public static boolean insidePolygon(List<BlockPos> points, int x, int z) {
        boolean inside = false;
        for (int i = 0, j = points.size() - 1; i < points.size(); j = i++) {
            long ax = points.get(j).getX();
            long az = points.get(j).getZ();
            long bx = points.get(i).getX();
            long bz = points.get(i).getZ();
            long cross = (bx - ax) * (z - az) - (bz - az) * (x - ax);
            if (cross == 0 && x >= Math.min(ax, bx) && x <= Math.max(ax, bx)
                    && z >= Math.min(az, bz) && z <= Math.max(az, bz)) {
                return true;
            }
            // Ray towards +x: the edge crosses this row to the right of the column.
            if (az > z != bz > z && (bz > az ? cross > 0 : cross < 0)) {
                inside = !inside;
            }
        }
        return inside;
    }

    /** The faces of the convex solid around the points; empty when they do not enclose any volume. */
    public static List<Face> hull(List<BlockPos> points) {
        Map<Face, Face> faces = new LinkedHashMap<>();
        int n = points.size();
        for (int i = 0; i < n; i++) {
            for (int j = i + 1; j < n; j++) {
                for (int k = j + 1; k < n; k++) {
                    Face plane = plane(points.get(i), points.get(j), points.get(k));
                    if (plane == null) {
                        continue;
                    }
                    boolean below = false;
                    boolean above = false;
                    for (BlockPos p : points) {
                        long side = plane.nx() * p.getX() + plane.ny() * p.getY() + plane.nz() * p.getZ() - plane.d();
                        below |= side < 0;
                        above |= side > 0;
                    }
                    if (!below && !above) {
                        // Every point lies in one plane, so there is no volume.
                        return List.of();
                    }
                    if (below != above) {
                        Face face = below ? plane : new Face(-plane.nx(), -plane.ny(), -plane.nz(), -plane.d());
                        faces.put(face, face);
                    }
                }
            }
        }
        return List.copyOf(faces.values());
    }

    private static Face plane(BlockPos a, BlockPos b, BlockPos c) {
        long ux = (long) b.getX() - a.getX();
        long uy = (long) b.getY() - a.getY();
        long uz = (long) b.getZ() - a.getZ();
        long vx = (long) c.getX() - a.getX();
        long vy = (long) c.getY() - a.getY();
        long vz = (long) c.getZ() - a.getZ();
        long nx = uy * vz - uz * vy;
        long ny = uz * vx - ux * vz;
        long nz = ux * vy - uy * vx;
        long divisor = gcd(gcd(nx, ny), nz);
        if (divisor == 0) {
            return null;
        }
        nx /= divisor;
        ny /= divisor;
        nz /= divisor;
        return new Face(nx, ny, nz, nx * a.getX() + ny * a.getY() + nz * a.getZ());
    }

    private static long gcd(long a, long b) {
        return BigInteger.valueOf(a).gcd(BigInteger.valueOf(b)).longValue();
    }

    public static boolean insideHull(List<Face> faces, int x, int y, int z) {
        if (faces.isEmpty()) {
            return false;
        }
        for (Face face : faces) {
            if (!face.admits(x, y, z)) {
                return false;
            }
        }
        return true;
    }

    /** Index pairs of points joined by an edge of the hull: those that share at least two faces. */
    public static List<int[]> hullEdges(List<BlockPos> points) {
        List<Face> faces = hull(points);
        List<int[]> edges = new ArrayList<>();
        for (int i = 0; i < points.size(); i++) {
            for (int j = i + 1; j < points.size(); j++) {
                int shared = 0;
                for (Face face : faces) {
                    if (face.touches(points.get(i)) && face.touches(points.get(j))) {
                        shared++;
                    }
                }
                if (shared >= 2) {
                    edges.add(new int[]{i, j});
                }
            }
        }
        return edges;
    }
}
