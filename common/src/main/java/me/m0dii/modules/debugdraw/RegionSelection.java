package me.m0dii.modules.debugdraw;

import me.m0dii.modules.worldedit.RegionPoints;
import net.minecraft.core.BlockPos;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The selection being made, with WorldEdit's selection types and what each click means in them. Whatever the type, the
 * result is a bounding box plus a shape inside it.
 */
public final class RegionSelection {

    public enum Mode {
        CUBOID("cuboid", "Left: first corner. Right: second corner."),
        EXTEND("extend", "Left: start over. Right: grow to include the block."),
        POLY("poly", "Left: first point. Right: add points, seen from above."),
        ELLIPSOID("ellipsoid", "Left: centre. Right: stretch each radius."),
        SPHERE("sphere", "Left: centre. Right: set the radius."),
        CYLINDER("cyl", "Left: centre. Right: set radius and height."),
        CONVEX("convex", "Left: first point. Right: add corners of a solid.");

        private final String id;
        private final String help;

        Mode(String id, String help) {
            this.id = id;
            this.help = help;
        }

        public String id() {
            return id;
        }

        public String help() {
            return help;
        }

        public static @Nullable Mode byName(String name) {
            String wanted = name == null ? "" : name.trim().toLowerCase(Locale.ROOT);
            for (Mode mode : values()) {
                if (mode.id.equals(wanted) || mode.name().toLowerCase(Locale.ROOT).equals(wanted)) {
                    return mode;
                }
            }
            return switch (wanted) {
                case "box" -> CUBOID;
                case "cylinder" -> CYLINDER;
                case "polygon" -> POLY;
                default -> null;
            };
        }

        public boolean isRound() {
            return this == ELLIPSOID || this == SPHERE || this == CYLINDER;
        }

        public boolean usesPoints() {
            return this == POLY || this == CONVEX;
        }

        boolean isBoxLike() {
            return this == CUBOID || this == EXTEND;
        }
    }

    private Mode mode = Mode.CUBOID;
    /** Corners of the box-like types. */
    private BlockPos first;
    private BlockPos second;
    /** Points of the polygon and convex types, in the order clicked. */
    private final List<BlockPos> points = new ArrayList<>();
    private int polyMinY;
    private int polyMaxY;
    /** Centre and radii of the round types; the cylinder's height is {@code minY..maxY}. */
    private BlockPos centre;
    private int radiusX;
    private int radiusY;
    private int radiusZ;
    private int cylinderMinY;
    private int cylinderMaxY;

    public Mode mode() {
        return mode;
    }

    public List<BlockPos> points() {
        return List.copyOf(points);
    }

    public @Nullable BlockPos centre() {
        return centre;
    }

    /** Changes the type. Cuboid and extend share their corners; any other change starts over. */
    public void setMode(Mode next) {
        if (next == mode) {
            return;
        }
        boolean keep = mode.isBoxLike() && next.isBoxLike();
        mode = next;
        if (!keep) {
            clear();
        }
    }

    public void clear() {
        first = null;
        second = null;
        centre = null;
        points.clear();
    }

    /** Applies a left (primary) or right (secondary) click and says what it did. */
    public String click(boolean secondary, BlockPos pos) {
        BlockPos at = pos.immutable();
        return switch (mode) {
            case CUBOID -> {
                if (secondary) {
                    second = at;
                } else {
                    first = at;
                }
                yield "Set " + (secondary ? "pos2" : "pos1") + " to " + at.toShortString();
            }
            case EXTEND -> {
                if (!secondary || first == null || second == null) {
                    first = at;
                    second = at;
                    yield "Selection started at " + at.toShortString();
                }
                BlockPos low = BlockPos.min(BlockPos.min(first, second), at);
                BlockPos high = BlockPos.max(BlockPos.max(first, second), at);
                first = low;
                second = high;
                yield "Extended to " + at.toShortString();
            }
            case POLY, CONVEX -> clickPoint(secondary, at);
            case ELLIPSOID, SPHERE, CYLINDER -> clickRound(secondary, at);
        };
    }

    private String clickPoint(boolean secondary, BlockPos at) {
        if (!secondary || points.isEmpty()) {
            points.clear();
            points.add(at);
            polyMinY = at.getY();
            polyMaxY = at.getY();
            return "Point 1 at " + at.toShortString();
        }
        if (points.contains(at)) {
            return "That point is already part of the selection";
        }
        if (points.size() >= RegionPoints.MAX_POINTS) {
            return "No more than " + RegionPoints.MAX_POINTS + " points";
        }
        points.add(at);
        polyMinY = Math.min(polyMinY, at.getY());
        polyMaxY = Math.max(polyMaxY, at.getY());
        return "Point " + points.size() + " at " + at.toShortString();
    }

    private String clickRound(boolean secondary, BlockPos at) {
        if (!secondary) {
            centre = at;
            radiusX = 0;
            radiusY = 0;
            radiusZ = 0;
            cylinderMinY = at.getY();
            cylinderMaxY = at.getY();
            return "Centre at " + at.toShortString();
        }
        if (centre == null) {
            return "Left click the centre first";
        }
        int dx = Math.abs(at.getX() - centre.getX());
        int dy = Math.abs(at.getY() - centre.getY());
        int dz = Math.abs(at.getZ() - centre.getZ());
        if (mode == Mode.SPHERE) {
            int radius = (int) Math.ceil(Math.sqrt((double) dx * dx + (double) dy * dy + (double) dz * dz));
            radiusX = radius;
            radiusY = radius;
            radiusZ = radius;
            return "Radius " + radius;
        }
        radiusX = Math.max(radiusX, dx);
        radiusZ = Math.max(radiusZ, dz);
        if (mode == Mode.ELLIPSOID) {
            radiusY = Math.max(radiusY, dy);
            return "Radius " + radiusX + " × " + radiusY + " × " + radiusZ;
        }
        cylinderMinY = Math.min(cylinderMinY, at.getY());
        cylinderMaxY = Math.max(cylinderMaxY, at.getY());
        return "Radius " + radiusX + " × " + radiusZ + ", height " + (cylinderMaxY - cylinderMinY + 1);
    }

    /** The first corner as shown to the player; for other types than cuboid and extend, the lowest corner. */
    public @Nullable BlockPos corner1() {
        return mode.isBoxLike() ? first : min();
    }

    public @Nullable BlockPos corner2() {
        return mode.isBoxLike() ? second : max();
    }

    /** Whether there is something to edit. */
    public boolean isComplete() {
        return switch (mode) {
            case CUBOID, EXTEND -> first != null && second != null;
            case POLY -> points.size() >= 3;
            case CONVEX -> !RegionPoints.hull(points).isEmpty();
            case ELLIPSOID, SPHERE, CYLINDER -> centre != null;
        };
    }

    public @Nullable BlockPos min() {
        return isComplete() ? bound(false) : null;
    }

    public @Nullable BlockPos max() {
        return isComplete() ? bound(true) : null;
    }

    private BlockPos bound(boolean high) {
        int sign = high ? 1 : -1;
        return switch (mode) {
            case CUBOID, EXTEND -> high ? BlockPos.max(first, second) : BlockPos.min(first, second);
            case ELLIPSOID, SPHERE -> centre.offset(sign * radiusX, sign * radiusY, sign * radiusZ);
            case CYLINDER -> new BlockPos(centre.getX() + sign * radiusX, high ? cylinderMaxY : cylinderMinY,
                    centre.getZ() + sign * radiusZ);
            case POLY, CONVEX -> {
                BlockPos result = points.getFirst();
                for (BlockPos point : points) {
                    result = high ? BlockPos.max(result, point) : BlockPos.min(result, point);
                }
                yield mode == Mode.POLY
                        ? new BlockPos(result.getX(), high ? polyMaxY : polyMinY, result.getZ()) : result;
            }
        };
    }

    /** Replaces everything with a plain box between two corners. */
    public void setCorners(@Nullable BlockPos a, @Nullable BlockPos b) {
        if (!mode.isBoxLike()) {
            mode = Mode.CUBOID;
            clear();
        }
        first = a;
        second = b;
    }

    /**
     * Moves or resizes the selection, as {@code //shift} and {@code //expand} do. A selection that only moved keeps its
     * type, and so does a polygon that only changed height.
     *
     * @return false when the new box could not be expressed in the current type, which became a cuboid
     */
    public boolean setBounds(BlockPos newMin, BlockPos newMax) {
        BlockPos min = min();
        BlockPos max = max();
        if (min != null && !mode.isBoxLike()) {
            BlockPos moved = newMin.subtract(min);
            if (max.offset(moved).equals(newMax)) {
                move(moved);
                return true;
            }
            if (mode == Mode.POLY && newMin.getX() == min.getX() && newMin.getZ() == min.getZ()
                    && newMax.getX() == max.getX() && newMax.getZ() == max.getZ()) {
                polyMinY = newMin.getY();
                polyMaxY = newMax.getY();
                return true;
            }
        }
        boolean kept = mode.isBoxLike();
        setCorners(newMin.immutable(), newMax.immutable());
        return kept;
    }

    private void move(BlockPos by) {
        points.replaceAll(point -> point.offset(by));
        polyMinY += by.getY();
        polyMaxY += by.getY();
        if (centre != null) {
            centre = centre.offset(by);
            cylinderMinY += by.getY();
            cylinderMaxY += by.getY();
        }
    }

    // ---- saving -------------------------------------------------------------------------------------------------

    /** The type-specific state as text: {@code mode|values}. */
    public String serialize() {
        String values = switch (mode) {
            case CUBOID, EXTEND -> positions(first, second);
            case POLY -> polyMinY + "," + polyMaxY + "/" + RegionPoints.format(points);
            case CONVEX -> RegionPoints.format(points);
            case ELLIPSOID, SPHERE, CYLINDER -> centre == null ? "" : RegionPoints.format(List.of(centre,
                    new BlockPos(radiusX, radiusY, radiusZ), new BlockPos(cylinderMinY, cylinderMaxY, 0)));
        };
        return mode.id + "|" + values;
    }

    private static String positions(BlockPos a, BlockPos b) {
        return (a == null ? "" : RegionPoints.format(List.of(a))) + "/"
                + (b == null ? "" : RegionPoints.format(List.of(b)));
    }

    /** Restores {@link #serialize}; throws on text it cannot read, leaving the selection empty. */
    public void deserialize(String text) {
        int bar = text.indexOf('|');
        Mode read = Mode.byName(bar < 0 ? "" : text.substring(0, bar));
        if (read == null) {
            throw new IllegalArgumentException("Unknown selection: " + text);
        }
        clear();
        mode = read;
        String values = text.substring(bar + 1);
        if (values.isEmpty()) {
            return;
        }
        if (mode.isBoxLike()) {
            String[] corners = values.split("/", -1);
            List<BlockPos> a = RegionPoints.parse(corners[0]);
            List<BlockPos> b = RegionPoints.parse(corners.length > 1 ? corners[1] : "");
            first = a.isEmpty() ? null : a.getFirst();
            second = b.isEmpty() ? null : b.getFirst();
        } else if (mode == Mode.POLY) {
            String[] parts = values.split("/", 2);
            String[] heights = parts[0].split(",");
            polyMinY = Integer.parseInt(heights[0]);
            polyMaxY = Integer.parseInt(heights[1]);
            points.addAll(RegionPoints.parse(parts[1]));
        } else if (mode == Mode.CONVEX) {
            points.addAll(RegionPoints.parse(values));
        } else {
            List<BlockPos> read3 = RegionPoints.parse(values);
            centre = read3.get(0);
            radiusX = read3.get(1).getX();
            radiusY = read3.get(1).getY();
            radiusZ = read3.get(1).getZ();
            cylinderMinY = read3.get(2).getX();
            cylinderMaxY = read3.get(2).getY();
        }
    }
}
