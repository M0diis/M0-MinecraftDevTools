package me.m0dii.modules.datapack;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;
import java.util.function.Function;

/**
 * Plays out jigsaw generation on structure files: starting from a pool, every jigsaw block pulls a piece from its
 * pool, turned so that the two connect, as long as it does not run into what is already there. This follows the
 * rules the game uses (matching name and target, opposite facings, aligned tops for vertical joints, weighted
 * choice, fallback pool, depth limit) but not terrain matching, processors or the game's exact random sequence, so
 * a result shows what can connect to what, not what a world will contain.
 */
public final class JigsawAssembler {
    /** A placed piece. {@code x,y,z} is its lowest corner; sizes are after turning. */
    public record Piece(int index, int parent, String structureId, String pool, int x, int y, int z, int sizeX, int sizeY,
                        int sizeZ, int turns, int depth, Structure structure) {
        boolean overlaps(int ox, int oy, int oz, int sx, int sy, int sz) {
            return x < ox + sx && ox < x + sizeX && y < oy + sy && oy < y + sizeY && z < oz + sz && oz < z + sizeZ;
        }
    }

    /** A jigsaw block of a piece, in the piece's turned frame, facing already turned. */
    record Connector(int x, int y, int z, String name, String target, String pool, String front, String top, String joint) {
    }

    public record Result(List<Piece> pieces, List<String> notes) {
    }

    private static final String[] HORIZONTAL = {"north", "east", "south", "west"};

    private final Function<String, TemplatePool> pools;
    private final Function<String, Structure> structures;

    public JigsawAssembler(Function<String, TemplatePool> pools, Function<String, Structure> structures) {
        this.pools = pools;
        this.structures = structures;
    }

    public Result assemble(String startPool, int maxDepth, int maxDistance, long seed) {
        Random random = new Random(seed);
        List<Piece> placed = new ArrayList<>();
        List<String> notes = new ArrayList<>();
        Piece start = pick(startPool, random, notes, true);
        if (start == null) {
            notes.add("The start pool " + startPool + " gave no piece.");
            return new Result(List.of(), notes);
        }
        placed.add(start);
        // Breadth first, like the game: every piece of one level before the next.
        List<Piece> frontier = new ArrayList<>(List.of(start));
        while (!frontier.isEmpty()) {
            List<Piece> next = new ArrayList<>();
            for (Piece piece : frontier) {
                if (piece.depth() >= maxDepth) {
                    continue;
                }
                List<Connector> connectors = connectors(piece.structure(), piece.turns());
                Collections.shuffle(connectors, random);
                for (Connector c : connectors) {
                    if (c.pool().equals("minecraft:empty") || c.pool().isEmpty()) {
                        continue;
                    }
                    Piece child = connect(piece, c, placed, maxDepth, maxDistance, random, notes);
                    if (child != null) {
                        placed.add(child);
                        next.add(child);
                    }
                }
            }
            frontier = next;
        }
        return new Result(List.copyOf(placed), List.copyOf(notes));
    }

    private Piece pick(String poolId, Random random, List<String> notes, boolean start) {
        TemplatePool pool = pools.apply(poolId);
        if (pool == null) {
            notes.add("No template pool " + poolId);
            return null;
        }
        for (TemplatePool.Entry entry : shuffled(pool, random)) {
            if (!entry.placesStructure()) {
                continue;
            }
            Structure structure = structures.apply(entry.location());
            if (structure == null) {
                notes.add("No structure " + entry.location() + " (in " + poolId + ")");
                continue;
            }
            int turns = random.nextInt(4);
            int[] size = turned(structure.size(), turns);
            return new Piece(0, -1, entry.location(), poolId, 0, 0, 0, size[0], size[1], size[2], turns, 0, structure);
        }
        return null;
    }

    private Piece connect(Piece parent, Connector from, List<Piece> placed, int maxDepth, int maxDistance, Random random,
                          List<String> notes) {
        int tx = parent.x() + from.x() + dx(from.front());
        int ty = parent.y() + from.y() + dy(from.front());
        int tz = parent.z() + from.z() + dz(from.front());
        String poolId = from.pool();
        for (int round = 0; round < 2 && poolId != null; round++) {
            TemplatePool pool = pools.apply(poolId);
            if (pool == null) {
                notes.add("No template pool " + poolId);
                return null;
            }
            for (TemplatePool.Entry entry : shuffled(pool, random)) {
                if (!entry.placesStructure()) {
                    continue;
                }
                Structure structure = structures.apply(entry.location());
                if (structure == null) {
                    notes.add("No structure " + entry.location() + " (in " + poolId + ")");
                    continue;
                }
                List<Integer> turnOrder = new ArrayList<>(List.of(0, 1, 2, 3));
                Collections.shuffle(turnOrder, random);
                for (int turns : turnOrder) {
                    int[] size = turned(structure.size(), turns);
                    List<Connector> candidates = connectors(structure, turns);
                    Collections.shuffle(candidates, random);
                    for (Connector c : candidates) {
                        if (!compatible(from, c)) {
                            continue;
                        }
                        int px = tx - c.x();
                        int py = ty - c.y();
                        int pz = tz - c.z();
                        if (Math.abs(px) > maxDistance || Math.abs(pz) > maxDistance || Math.abs(py) > maxDistance) {
                            continue;
                        }
                        boolean free = true;
                        for (Piece other : placed) {
                            if (other != parent && other.overlaps(px, py, pz, size[0], size[1], size[2])) {
                                free = false;
                                break;
                            }
                        }
                        // The new piece may touch its parent but must not cut into it.
                        if (free && parent.overlaps(px, py, pz, size[0], size[1], size[2])) {
                            free = false;
                        }
                        if (free) {
                            return new Piece(placed.size(), parent.index(), entry.location(), poolId, px, py, pz, size[0], size[1],
                                    size[2], turns, parent.depth() + 1, structure);
                        }
                    }
                }
            }
            // Nothing in the pool fit: the pool's fallback gets one go.
            poolId = pool.fallback().equals("minecraft:empty") || pool.fallback().equals(poolId) ? null : pool.fallback();
        }
        return null;
    }

    private static boolean compatible(Connector from, Connector to) {
        if (!from.target().equals(to.name())) {
            return false;
        }
        if (!opposite(from.front()).equals(to.front())) {
            return false;
        }
        boolean vertical = from.front().equals("up") || from.front().equals("down");
        return !vertical || !from.joint().equals("aligned") || from.top().equals(to.top());
    }

    private static List<TemplatePool.Entry> shuffled(TemplatePool pool, Random random) {
        // Weighted order without replacement: each draw is proportional to the weight left.
        List<TemplatePool.Entry> left = new ArrayList<>(pool.entries());
        List<TemplatePool.Entry> order = new ArrayList<>();
        while (!left.isEmpty()) {
            int total = left.stream().mapToInt(TemplatePool.Entry::weight).sum();
            int roll = random.nextInt(Math.max(1, total));
            int index = 0;
            for (; index < left.size() - 1; index++) {
                roll -= left.get(index).weight();
                if (roll < 0) {
                    break;
                }
            }
            order.add(left.remove(index));
        }
        return order;
    }

    // ---- geometry ----

    static int[] turned(int[] size, int turns) {
        return turns % 2 == 0 ? new int[]{size[0], size[1], size[2]} : new int[]{size[2], size[1], size[0]};
    }

    /** The jigsaw blocks of a structure after turning it clockwise {@code turns} quarter turns. */
    static List<Connector> connectors(Structure structure, int turns) {
        List<Connector> list = new ArrayList<>();
        int[] size = structure.size();
        for (Structure.Jigsaw j : structure.jigsaws()) {
            String[] orientation = orientation(j.orientation());
            int x = j.x();
            int z = j.z();
            int sx = size[0];
            int sz = size[2];
            String front = orientation[0];
            String top = orientation[1];
            for (int i = 0; i < turns; i++) {
                int nx = sz - 1 - z;
                z = x;
                x = nx;
                int swap = sx;
                sx = sz;
                sz = swap;
                front = turnClockwise(front);
                top = turnClockwise(top);
            }
            list.add(new Connector(x, j.y(), z, j.name(), j.target(), j.pool(), front, top, j.joint()));
        }
        return list;
    }

    /** {@code {front, top}} from a block state text such as {@code minecraft:jigsaw[orientation=east_up]}. */
    static String[] orientation(String state) {
        int at = state.indexOf("orientation=");
        if (at < 0) {
            return new String[]{"up", "north"};
        }
        String value = state.substring(at + 12).replaceAll("[],].*", "");
        int split = value.indexOf('_');
        return split < 0 ? new String[]{"up", "north"} : new String[]{value.substring(0, split), value.substring(split + 1)};
    }

    static String turnClockwise(String direction) {
        for (int i = 0; i < 4; i++) {
            if (HORIZONTAL[i].equals(direction)) {
                return HORIZONTAL[(i + 1) % 4];
            }
        }
        return direction;
    }

    static String opposite(String direction) {
        return switch (direction) {
            case "north" -> "south";
            case "south" -> "north";
            case "east" -> "west";
            case "west" -> "east";
            case "up" -> "down";
            default -> "up";
        };
    }

    static int dx(String d) {
        return d.equals("east") ? 1 : d.equals("west") ? -1 : 0;
    }

    static int dy(String d) {
        return d.equals("up") ? 1 : d.equals("down") ? -1 : 0;
    }

    static int dz(String d) {
        return d.equals("south") ? 1 : d.equals("north") ? -1 : 0;
    }

    /** Where a block of the piece's file ends up inside the piece after turning, as {x, z}. */
    public static int[] turnedPosition(int x, int z, int[] size, int turns) {
        int sx = size[0];
        int sz = size[2];
        for (int i = 0; i < turns; i++) {
            int nx = sz - 1 - z;
            z = x;
            x = nx;
            int swap = sx;
            sx = sz;
            sz = swap;
        }
        return new int[]{x, z};
    }
}
