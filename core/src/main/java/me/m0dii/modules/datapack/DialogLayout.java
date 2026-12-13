package me.m0dii.modules.datapack;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Places the boxes of a {@link DialogGraph} and works out where its links run. Two links between the same pair of
 * dialogs (one each way, or several buttons) are drawn as one line. In the layered modes a link that skips a column
 * is routed through free slots of the columns in between, so it never passes behind a box; the order of the boxes in
 * each column is then chosen to cross as few other links as it can.
 */
public final class DialogLayout {
    public enum Mode {
        LAYERED("Layers, fewest crossings"),
        TREE("Layers, in the order they open"),
        CIRCLE("Circle");

        private final String label;

        Mode(String label) {
            this.label = label;
        }

        @Override
        public String toString() {
            return label;
        }
    }

    /** HORIZONTAL leaves a box on its right and enters the next on its left; LOOP joins two boxes of one column; ARC is a bent line. */
    public enum Kind {
        HORIZONTAL, LOOP, ARC
    }

    public record Pt(double x, double y) {
    }

    public record Box(double x, double y, double w, double h) {
        public boolean contains(double px, double py) {
            return px >= x && px <= x + w && py >= y && py <= y + h;
        }
    }

    public record Metrics(double w, double h, double gapX, double gapY, double margin) {
    }

    /**
     * One drawn line. {@code points} run from {@code lower} (the box in the earlier column) to {@code higher}; the
     * arrow flags say which ends have an arrow head. An ARC has three points: start, bend, end.
     */
    public record Route(String lower, String higher, List<Pt> points, Kind kind, boolean towardHigher,
                        boolean towardLower, List<String> labels) {
    }

    /** {@code crossings} is -1 when the mode does not count them. */
    public record Result(Map<String, Box> boxes, List<Route> routes, double width, double height, int crossings) {
    }

    private static final double DUMMY_HEIGHT = 12;

    private static final class Item {
        final String id;
        final int layer;
        final double h;
        int index;
        double y;
        final List<Item> up = new ArrayList<>();
        final List<Item> down = new ArrayList<>();

        Item(String id, int layer, double h) {
            this.id = id;
            this.layer = layer;
            this.h = h;
        }

        double center() {
            return y + h / 2;
        }
    }

    private static final class Pair {
        final String lo;
        final String hi;
        boolean toHi;
        boolean toLo;
        final Set<String> labels = new LinkedHashSet<>();
        List<Item> chain = List.of();

        Pair(String lo, String hi) {
            this.lo = lo;
            this.hi = hi;
        }
    }

    private DialogLayout() {
    }

    public static Result layout(DialogGraph.Graph graph, Mode mode, Metrics m, boolean showBack) {
        Map<String, DialogGraph.Node> nodes = new LinkedHashMap<>();
        graph.nodes().forEach(n -> nodes.put(n.id(), n));
        Map<String, Pair> pairs = new LinkedHashMap<>();
        for (DialogGraph.Edge edge : graph.edges()) {
            DialogGraph.Node a = nodes.get(edge.from());
            DialogGraph.Node b = nodes.get(edge.to());
            if (a == null || b == null || a == b || (!showBack && a.layer() > b.layer())) {
                continue;
            }
            boolean fromLow = a.layer() < b.layer() || (a.layer() == b.layer() && edge.from().compareTo(edge.to()) <= 0);
            String lo = fromLow ? edge.from() : edge.to();
            String hi = fromLow ? edge.to() : edge.from();
            Pair pair = pairs.computeIfAbsent(lo + "\n" + hi, k -> new Pair(lo, hi));
            if (fromLow) {
                pair.toHi = true;
            } else {
                pair.toLo = true;
            }
            pair.labels.add(edge.via());
        }
        if (nodes.isEmpty()) {
            return new Result(Map.of(), List.of(), m.margin() * 2, m.margin() * 2, 0);
        }
        return mode == Mode.CIRCLE ? circle(nodes, pairs, m) : layered(nodes, pairs, m, mode == Mode.LAYERED);
    }

    // ---- layers ----

    private static Result layered(Map<String, DialogGraph.Node> nodes, Map<String, Pair> pairs, Metrics m, boolean optimise) {
        int layers = nodes.values().stream().mapToInt(DialogGraph.Node::layer).max().orElse(0) + 1;
        Map<String, Item> real = new LinkedHashMap<>();
        nodes.values().forEach(n -> real.put(n.id(), new Item(n.id(), n.layer(), m.h())));
        List<Pair> sideways = new ArrayList<>();
        for (Pair pair : pairs.values()) {
            Item lo = real.get(pair.lo);
            Item hi = real.get(pair.hi);
            if (lo.layer == hi.layer) {
                sideways.add(pair);
                continue;
            }
            List<Item> chain = new ArrayList<>();
            chain.add(lo);
            for (int l = lo.layer + 1; l < hi.layer; l++) {
                chain.add(new Item(null, l, DUMMY_HEIGHT));
            }
            chain.add(hi);
            for (int i = 0; i + 1 < chain.size(); i++) {
                chain.get(i).down.add(chain.get(i + 1));
                chain.get(i + 1).up.add(chain.get(i));
            }
            pair.chain = chain;
        }

        // Starting order: depth first from the roots, so what a dialog opens sits next to it.
        List<List<Item>> cols = new ArrayList<>();
        for (int i = 0; i < layers; i++) {
            cols.add(new ArrayList<>());
        }
        Set<Item> seen = java.util.Collections.newSetFromMap(new IdentityHashMap<>());
        Comparator<Item> byTitle = Comparator.comparingInt((Item i) -> i.layer)
                .thenComparing(i -> nodes.get(i.id).title().toLowerCase(java.util.Locale.ROOT)).thenComparing(i -> i.id);
        List<Item> roots = new ArrayList<>(real.values());
        roots.sort(byTitle);
        for (Item root : roots) {
            if (root.up.isEmpty()) {
                visit(root, cols, seen);
            }
        }
        for (Item root : roots) {
            visit(root, cols, seen);
        }
        cols.forEach(DialogLayout::renumber);

        int crossings = -1;
        if (optimise) {
            crossings = minimise(cols);
        } else {
            crossings = totalCrossings(cols);
        }

        place(cols, m);

        double width = m.margin() * 2 + layers * m.w() + (layers - 1) * m.gapX();
        double minTop = Double.MAX_VALUE;
        double maxBottom = 0;
        for (List<Item> col : cols) {
            for (Item item : col) {
                minTop = Math.min(minTop, item.y);
                maxBottom = Math.max(maxBottom, item.y + item.h);
            }
        }
        double shift = m.margin() - minTop;
        for (List<Item> col : cols) {
            for (Item item : col) {
                item.y += shift;
            }
        }
        double height = maxBottom + shift + m.margin();

        Map<String, Box> boxes = new LinkedHashMap<>();
        for (Item item : real.values()) {
            boxes.put(item.id, new Box(columnX(item.layer, m), item.y, m.w(), m.h()));
        }

        // Where each line meets a box: spread along the side, in the order of where the line is heading.
        Map<String, List<Object[]>> rightSide = new HashMap<>();
        Map<String, List<Object[]>> leftSide = new HashMap<>();
        List<Route> routes = new ArrayList<>();
        Map<Pair, double[]> ends = new LinkedHashMap<>();
        for (Pair pair : pairs.values()) {
            if (pair.chain.isEmpty()) {
                continue;
            }
            List<Item> chain = pair.chain;
            double towardLo = chain.get(1).center();
            double towardHi = chain.get(chain.size() - 2).center();
            rightSide.computeIfAbsent(pair.lo, k -> new ArrayList<>()).add(new Object[]{pair, towardLo});
            leftSide.computeIfAbsent(pair.hi, k -> new ArrayList<>()).add(new Object[]{pair, towardHi});
            ends.put(pair, new double[2]);
        }
        assignPorts(rightSide, boxes, ends, 0);
        assignPorts(leftSide, boxes, ends, 1);
        for (Pair pair : pairs.values()) {
            if (pair.chain.isEmpty()) {
                continue;
            }
            List<Pt> points = new ArrayList<>();
            Box a = boxes.get(pair.lo);
            Box b = boxes.get(pair.hi);
            double[] y = ends.get(pair);
            points.add(new Pt(a.x() + a.w(), y[0]));
            for (int i = 1; i < pair.chain.size() - 1; i++) {
                Item dummy = pair.chain.get(i);
                points.add(new Pt(columnX(dummy.layer, m) + m.w() / 2, dummy.center()));
            }
            points.add(new Pt(b.x(), y[1]));
            routes.add(new Route(pair.lo, pair.hi, List.copyOf(points), Kind.HORIZONTAL, pair.toHi, pair.toLo, List.copyOf(pair.labels)));
        }
        for (Pair pair : sideways) {
            Box a = boxes.get(pair.lo);
            Box b = boxes.get(pair.hi);
            routes.add(new Route(pair.lo, pair.hi, List.of(new Pt(a.x() + a.w(), a.y() + a.h() / 2), new Pt(b.x() + b.w(), b.y() + b.h() / 2)),
                    Kind.LOOP, pair.toHi, pair.toLo, List.copyOf(pair.labels)));
        }
        return new Result(boxes, List.copyOf(routes), width + 60, height, crossings);
    }

    private static double columnX(int layer, Metrics m) {
        return m.margin() + layer * (m.w() + m.gapX());
    }

    private static void assignPorts(Map<String, List<Object[]>> sides, Map<String, Box> boxes, Map<Pair, double[]> ends, int slot) {
        sides.forEach((id, list) -> {
            Box box = boxes.get(id);
            list.sort(Comparator.comparingDouble(o -> (double) o[1]));
            for (int i = 0; i < list.size(); i++) {
                ends.get((Pair) list.get(i)[0])[slot] = box.y() + (i + 1) * box.h() / (list.size() + 1);
            }
        });
    }

    private static void visit(Item item, List<List<Item>> cols, Set<Item> seen) {
        if (!seen.add(item)) {
            return;
        }
        cols.get(item.layer).add(item);
        for (Item child : item.down) {
            visit(child, cols, seen);
        }
    }

    private static void renumber(List<Item> col) {
        for (int i = 0; i < col.size(); i++) {
            col.get(i).index = i;
        }
    }

    private static int gapCrossings(List<List<Item>> cols, int gap) {
        if (gap < 0 || gap + 1 >= cols.size()) {
            return 0;
        }
        List<Item[]> links = new ArrayList<>();
        for (Item a : cols.get(gap)) {
            for (Item b : a.down) {
                links.add(new Item[]{a, b});
            }
        }
        int count = 0;
        for (int i = 0; i < links.size(); i++) {
            for (int j = i + 1; j < links.size(); j++) {
                Item[] p = links.get(i);
                Item[] q = links.get(j);
                if ((long) (p[0].index - q[0].index) * (p[1].index - q[1].index) < 0) {
                    count++;
                }
            }
        }
        return count;
    }

    private static int totalCrossings(List<List<Item>> cols) {
        int total = 0;
        for (int g = 0; g + 1 < cols.size(); g++) {
            total += gapCrossings(cols, g);
        }
        return total;
    }

    /** Barycentre sweeps and neighbour swaps; keeps the best order seen. Returns the crossings left. */
    private static int minimise(List<List<Item>> cols) {
        int best = totalCrossings(cols);
        List<List<Item>> bestOrder = snapshot(cols);
        for (int round = 0; round < 30 && best > 0; round++) {
            sweep(cols, round % 2 == 0);
            transpose(cols);
            int now = totalCrossings(cols);
            if (now < best) {
                best = now;
                bestOrder = snapshot(cols);
            }
        }
        for (int c = 0; c < cols.size(); c++) {
            cols.set(c, new ArrayList<>(bestOrder.get(c)));
            renumber(cols.get(c));
        }
        return best;
    }

    private static List<List<Item>> snapshot(List<List<Item>> cols) {
        List<List<Item>> copy = new ArrayList<>();
        cols.forEach(c -> copy.add(new ArrayList<>(c)));
        return copy;
    }

    private static void sweep(List<List<Item>> cols, boolean down) {
        int step = down ? 1 : -1;
        for (int c = down ? 1 : cols.size() - 2; c >= 0 && c < cols.size(); c += step) {
            List<Item> col = cols.get(c);
            Map<Item, Double> key = new IdentityHashMap<>();
            for (Item item : col) {
                List<Item> near = down ? item.up : item.down;
                double sum = 0;
                for (Item n : near) {
                    sum += n.index;
                }
                key.put(item, near.isEmpty() ? item.index : sum / near.size());
            }
            col.sort(Comparator.comparingDouble((Item i) -> key.get(i)).thenComparingInt(i -> i.index));
            renumber(col);
        }
    }

    private static void transpose(List<List<Item>> cols) {
        boolean improved = true;
        for (int pass = 0; improved && pass < 20; pass++) {
            improved = false;
            for (int c = 0; c < cols.size(); c++) {
                List<Item> col = cols.get(c);
                for (int i = 0; i + 1 < col.size(); i++) {
                    int before = gapCrossings(cols, c - 1) + gapCrossings(cols, c);
                    swap(col, i);
                    int after = gapCrossings(cols, c - 1) + gapCrossings(cols, c);
                    if (after < before) {
                        improved = true;
                    } else {
                        swap(col, i);
                    }
                }
            }
        }
    }

    private static void swap(List<Item> col, int i) {
        Item a = col.get(i);
        Item b = col.get(i + 1);
        col.set(i, b);
        col.set(i + 1, a);
        b.index = i;
        a.index = i + 1;
    }

    /** Stacks each column, then lets boxes slide towards the average height of what they connect to. */
    private static void place(List<List<Item>> cols, Metrics m) {
        double tallest = 0;
        for (List<Item> col : cols) {
            tallest = Math.max(tallest, stack(col, m, 0));
        }
        for (List<Item> col : cols) {
            double used = stack(col, m, 0);
            stack(col, m, (tallest - used) / 2);
        }
        for (int round = 0; round < 6; round++) {
            for (int c = 1; c < cols.size(); c++) {
                relax(cols.get(c), true, m);
            }
            for (int c = cols.size() - 2; c >= 0; c--) {
                relax(cols.get(c), false, m);
            }
        }
    }

    private static double stack(List<Item> col, Metrics m, double start) {
        double y = start;
        for (Item item : col) {
            item.y = y;
            y += item.h + m.gapY();
        }
        return col.isEmpty() ? 0 : y - m.gapY() - start;
    }

    private static void relax(List<Item> col, boolean towardUp, Metrics m) {
        double floor = Double.NEGATIVE_INFINITY;
        for (Item item : col) {
            List<Item> near = towardUp ? item.up : item.down;
            double want = item.y;
            if (!near.isEmpty()) {
                double sum = 0;
                for (Item n : near) {
                    sum += n.center();
                }
                want = sum / near.size() - item.h / 2;
            }
            item.y = Math.max(want, floor);
            floor = item.y + item.h + m.gapY();
        }
    }

    // ---- circle ----

    private static Result circle(Map<String, DialogGraph.Node> nodes, Map<String, Pair> pairs, Metrics m) {
        Map<String, List<String>> next = new HashMap<>();
        for (Pair p : pairs.values()) {
            next.computeIfAbsent(p.lo, k -> new ArrayList<>()).add(p.hi);
            next.computeIfAbsent(p.hi, k -> new ArrayList<>()).add(p.lo);
        }
        List<String> roots = new ArrayList<>(nodes.keySet());
        roots.sort(Comparator.comparingInt((String id) -> nodes.get(id).layer())
                .thenComparing(id -> nodes.get(id).title().toLowerCase(java.util.Locale.ROOT)));
        List<String> order = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (String root : roots) {
            Deque<String> stack = new ArrayDeque<>();
            stack.push(root);
            while (!stack.isEmpty()) {
                String id = stack.pop();
                if (!seen.add(id)) {
                    continue;
                }
                order.add(id);
                List<String> children = new ArrayList<>(next.getOrDefault(id, List.of()));
                children.sort(Comparator.comparing((String c) -> nodes.get(c).title().toLowerCase(java.util.Locale.ROOT)).reversed());
                children.forEach(stack::push);
            }
        }
        int n = order.size();
        double rx = Math.max(180, n * (m.w() + 30) / (2 * Math.PI));
        double ry = Math.max(140, rx * 0.72);
        double cx = m.margin() + rx + m.w() / 2;
        double cy = m.margin() + ry + m.h() / 2;
        Map<String, Box> boxes = new LinkedHashMap<>();
        for (int i = 0; i < n; i++) {
            double angle = -Math.PI / 2 + 2 * Math.PI * i / n;
            boxes.put(order.get(i), new Box(cx + rx * Math.cos(angle) - m.w() / 2, cy + ry * Math.sin(angle) - m.h() / 2, m.w(), m.h()));
        }
        List<Route> routes = new ArrayList<>();
        for (Pair pair : pairs.values()) {
            Box a = boxes.get(pair.lo);
            Box b = boxes.get(pair.hi);
            double ax = a.x() + a.w() / 2;
            double ay = a.y() + a.h() / 2;
            double bx = b.x() + b.w() / 2;
            double by = b.y() + b.h() / 2;
            // Bend towards the middle so that neighbours hug the ring and distant links cut across it.
            double mx = (ax + bx) / 2 + (cx - (ax + bx) / 2) * 0.3;
            double my = (ay + by) / 2 + (cy - (ay + by) / 2) * 0.3;
            Pt start = edge(a, mx, my);
            Pt end = edge(b, mx, my);
            routes.add(new Route(pair.lo, pair.hi, List.of(start, new Pt(mx, my), end), Kind.ARC, pair.toHi, pair.toLo, List.copyOf(pair.labels)));
        }
        return new Result(boxes, List.copyOf(routes), 2 * m.margin() + 2 * rx + m.w(), 2 * m.margin() + 2 * ry + m.h(), -1);
    }

    /** Where the line from the middle of a box towards a point leaves the box. */
    private static Pt edge(Box box, double tx, double ty) {
        double cx = box.x() + box.w() / 2;
        double cy = box.y() + box.h() / 2;
        double dx = tx - cx;
        double dy = ty - cy;
        if (dx == 0 && dy == 0) {
            return new Pt(cx, cy);
        }
        double scale = Math.min(dx == 0 ? Double.MAX_VALUE : (box.w() / 2) / Math.abs(dx), dy == 0 ? Double.MAX_VALUE : (box.h() / 2) / Math.abs(dy));
        return new Pt(cx + dx * scale, cy + dy * scale);
    }
}
