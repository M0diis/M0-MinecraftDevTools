package me.m0dii.modules.datapack.ui;

import me.m0dii.modules.datapack.DialogGraph;
import me.m0dii.modules.datapack.DialogLayout;

import javax.swing.*;
import java.awt.*;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.Path2D;
import java.awt.geom.Point2D;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/**
 * A map of the dialogs: a box for each, one line for every pair that open each other. Hover a box or a line to light up
 * what it connects and read the button names; click a box to open that dialog's file. The layout menu picks how the
 * boxes are placed ("fewest crossings" tries to keep lines from crossing).
 */
final class DialogGraphPanel extends JPanel {
    private static final DialogLayout.Metrics METRICS = new DialogLayout.Metrics(190, 54, 130, 22, 30);
    private static final Color LINE = new Color(0x6B7385);
    private static final Color HOT = new Color(0x4FB66A);

    private final Consumer<String> open;
    private final JLabel info = new JLabel(" ");
    private final Canvas canvas = new Canvas();
    private final JComboBox<DialogLayout.Mode> modes = new JComboBox<>(DialogLayout.Mode.values());
    private final JCheckBox back = new JCheckBox("Links back", true);
    private final JCheckBox labels = new JCheckBox("Button names", false);
    private DialogGraph.Graph graph = new DialogGraph.Graph(List.of(), List.of());
    private DialogLayout.Result layout = new DialogLayout.Result(java.util.Map.of(), List.of(), 0, 0, 0);
    private final List<Path2D> paths = new ArrayList<>();
    private final List<List<DialogLayout.Pt>> shown = new ArrayList<>();
    /** How far the user has dragged each box from where the layout put it. */
    private final java.util.Map<String, double[]> moved = new java.util.HashMap<>();
    private final List<Shape> hitAreas = new ArrayList<>();
    private String current;
    private String hovered;
    private int hoveredRoute = -1;
    private String summary = "";

    /** @param open called with a dialog id when its box is clicked; @param refresh asks the window to rescan the packs */
    DialogGraphPanel(Consumer<String> open, Runnable refresh) {
        super(new BorderLayout());
        this.open = open;
        JToolBar bar = new JToolBar();
        bar.setFloatable(false);
        JButton reload = new JButton("Refresh");
        reload.putClientProperty("JButton.buttonType", "toolBarButton");
        reload.setFocusable(false);
        reload.addActionListener(e -> refresh.run());
        bar.add(reload);
        bar.addSeparator();
        bar.add(new JLabel("Layout "));
        modes.setFocusable(false);
        modes.setMaximumSize(modes.getPreferredSize());
        modes.addActionListener(e -> relayout());
        bar.add(modes);
        bar.addSeparator();
        back.setFocusable(false);
        back.setToolTipText("Show the lines of buttons that go back to a dialog opened earlier (such as Back buttons).");
        back.addActionListener(e -> relayout());
        bar.add(back);
        labels.setFocusable(false);
        labels.setToolTipText("Write the button name on every line. Hovering always shows it.");
        labels.addActionListener(e -> canvas.repaint());
        bar.add(labels);
        JButton reset = new JButton("Reset boxes");
        reset.putClientProperty("JButton.buttonType", "toolBarButton");
        reset.setFocusable(false);
        reset.setToolTipText("Put every box back where the layout placed it. Drag a box to move it.");
        reset.addActionListener(e -> {
            moved.clear();
            rebuildPaths();
            canvas.revalidate();
            canvas.repaint();
        });
        bar.add(reset);
        JButton fitView = new JButton("Fit");
        fitView.putClientProperty("JButton.buttonType", "toolBarButton");
        fitView.setFocusable(false);
        fitView.setToolTipText("Zoom and move the view so that every box is in sight");
        fitView.addActionListener(e -> {
            canvas.fit();
            canvas.repaint();
        });
        bar.add(fitView);
        bar.addSeparator();
        bar.add(info);
        add(bar, BorderLayout.NORTH);
        add(canvas, BorderLayout.CENTER);
    }

    void show(DialogGraph.Graph graph, String current) {
        this.graph = graph;
        this.current = current;
        long dialogs = graph.nodes().stream().filter(n -> !n.entry()).count();
        long missing = graph.nodes().stream().filter(n -> !n.exists()).count();
        summary = dialogs + " dialog(s), " + graph.edges().size() + " link(s)" + (missing > 0 ? ", " + missing + " point to a dialog that is not in your packs" : "");
        relayout();
    }

    void focus(String id) {
        this.current = id;
        canvas.repaint();
    }

    private void relayout() {
        layout = DialogLayout.layout(graph, (DialogLayout.Mode) modes.getSelectedItem(), METRICS, back.isSelected());
        moved.clear();
        rebuildPaths();
        hovered = null;
        hoveredRoute = -1;
        info.setText(summary + (layout.crossings() >= 0 ? ", " + layout.crossings() + " crossing(s)" : "") + ". Click a box to open it, drag it to move it; drag empty space (or use the middle or right button) to pan, wheel to zoom.");
        canvas.needFit = true;
        canvas.revalidate();
        canvas.repaint();
    }

    private DialogLayout.Box box(String id) {
        DialogLayout.Box base = layout.boxes().get(id);
        double[] by = moved.get(id);
        return base == null || by == null ? base : new DialogLayout.Box(base.x() + by[0], base.y() + by[1], base.w(), base.h());
    }

    private DialogLayout.Pt shift(DialogLayout.Pt p, String id) {
        double[] by = moved.get(id);
        return by == null ? p : new DialogLayout.Pt(p.x() + by[0], p.y() + by[1]);
    }

    /** The routes with the ends following their boxes. */
    private void rebuildPaths() {
        paths.clear();
        hitAreas.clear();
        shown.clear();
        for (DialogLayout.Route route : layout.routes()) {
            List<DialogLayout.Pt> p = new ArrayList<>(route.points());
            int last = p.size() - 1;
            p.set(0, shift(p.get(0), route.lower()));
            p.set(last, shift(p.get(last), route.higher()));
            if (route.kind() == DialogLayout.Kind.ARC) {
                DialogLayout.Pt a = shift(new DialogLayout.Pt(0, 0), route.lower());
                DialogLayout.Pt b = shift(new DialogLayout.Pt(0, 0), route.higher());
                p.set(1, new DialogLayout.Pt(p.get(1).x() + (a.x() + b.x()) / 2, p.get(1).y() + (a.y() + b.y()) / 2));
            }
            shown.add(p);
            Path2D path = path(route.kind(), p);
            paths.add(path);
            hitAreas.add(new BasicStroke(9f).createStrokedShape(path));
        }
    }

    private static Path2D path(DialogLayout.Kind kind, List<DialogLayout.Pt> p) {
        Path2D path = new Path2D.Double();
        path.moveTo(p.getFirst().x(), p.getFirst().y());
        switch (kind) {
            case HORIZONTAL -> {
                for (int i = 0; i + 1 < p.size(); i++) {
                    DialogLayout.Pt a = p.get(i);
                    DialogLayout.Pt b = p.get(i + 1);
                    double dx = Math.max(24, Math.abs(b.x() - a.x()) / 2);
                    path.curveTo(a.x() + dx, a.y(), b.x() - dx, b.y(), b.x(), b.y());
                }
            }
            case LOOP -> {
                DialogLayout.Pt a = p.get(0);
                DialogLayout.Pt b = p.get(1);
                double bulge = 34 + Math.abs(b.y() - a.y()) * 0.12;
                path.curveTo(Math.max(a.x(), b.x()) + bulge, a.y(), Math.max(a.x(), b.x()) + bulge, b.y(), b.x(), b.y());
            }
            case ARC -> path.quadTo(p.get(1).x(), p.get(1).y(), p.get(2).x(), p.get(2).y());
        }
        return path;
    }

    private final class Canvas extends JComponent {
        double zoom = 1;
        double panX = 20;
        double panY = 20;
        boolean needFit = true;

        /** A point of the window as a point of the drawing (before the pan and zoom). */
        private Point2D.Double model(Point p) {
            return new Point2D.Double((p.x - panX) / zoom, (p.y - panY) / zoom);
        }

        /** Zooms and moves the view so that all the boxes fit, centred; never magnifies past 100%. */
        void fit() {
            double minX = Double.MAX_VALUE;
            double minY = Double.MAX_VALUE;
            double maxX = -Double.MAX_VALUE;
            double maxY = -Double.MAX_VALUE;
            for (String id : layout.boxes().keySet()) {
                DialogLayout.Box b = box(id);
                minX = Math.min(minX, b.x());
                minY = Math.min(minY, b.y());
                maxX = Math.max(maxX, b.x() + b.w());
                maxY = Math.max(maxY, b.y() + b.h());
            }
            if (minX == Double.MAX_VALUE || getWidth() <= 0 || getHeight() <= 0) {
                return;
            }
            double w = maxX - minX + 60;
            double h = maxY - minY + 60;
            zoom = Math.max(0.25, Math.min(1.0, Math.min(getWidth() / w, getHeight() / h)));
            panX = (getWidth() - (maxX - minX) * zoom) / 2 - minX * zoom;
            panY = (getHeight() - (maxY - minY) * zoom) / 2 - minY * zoom;
            needFit = false;
        }

        Canvas() {
            setOpaque(true);
            addMouseWheelListener(e -> {
                // The wheel zooms around the pointer, so what is under it stays under it.
                Point2D.Double at = model(e.getPoint());
                double next = Math.max(0.2, Math.min(2.5, zoom * Math.pow(1.12, -e.getPreciseWheelRotation())));
                panX = e.getX() - at.x * next;
                panY = e.getY() - at.y * next;
                zoom = next;
                needFit = false;
                repaint();
            });
            addMouseMotionListener(new MouseAdapter() {
                @Override
                public void mouseMoved(MouseEvent e) {
                    String now = at(e.getPoint());
                    int route = now == null ? routeAt(e.getPoint()) : -1;
                    if (!java.util.Objects.equals(now, hovered) || route != hoveredRoute) {
                        hovered = now;
                        hoveredRoute = route;
                        setCursor(now == null ? Cursor.getDefaultCursor() : Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
                        repaint();
                    }
                }
            });
            MouseAdapter press = new MouseAdapter() {
                private String grabbed;
                private double grabX;
                private double grabY;
                private Point start;
                private Point last;
                private boolean dragged;
                private boolean panning;

                @Override
                public void mousePressed(MouseEvent e) {
                    // The left button on a box moves the box; anywhere else, or another button, moves the view.
                    grabbed = SwingUtilities.isLeftMouseButton(e) ? at(e.getPoint()) : null;
                    panning = grabbed == null;
                    start = e.getPoint();
                    last = e.getPoint();
                    dragged = false;
                    if (grabbed != null) {
                        DialogLayout.Box b = box(grabbed);
                        Point2D.Double m = model(e.getPoint());
                        grabX = m.x - b.x();
                        grabY = m.y - b.y();
                    }
                }

                @Override
                public void mouseDragged(MouseEvent e) {
                    if (!dragged && start.distance(e.getPoint()) < 5) {
                        return;
                    }
                    dragged = true;
                    setCursor(Cursor.getPredefinedCursor(Cursor.MOVE_CURSOR));
                    if (panning) {
                        panX += e.getX() - last.x;
                        panY += e.getY() - last.y;
                        last = e.getPoint();
                        needFit = false;
                        repaint();
                        return;
                    }
                    DialogLayout.Box base = layout.boxes().get(grabbed);
                    Point2D.Double m = model(e.getPoint());
                    double x = Math.max(4, m.x - grabX);
                    double y = Math.max(4, m.y - grabY);
                    moved.put(grabbed, new double[]{x - base.x(), y - base.y()});
                    rebuildPaths();
                    repaint();
                }

                @Override
                public void mouseReleased(MouseEvent e) {
                    if (grabbed != null && !dragged) {
                        DialogGraph.Node node = graph.node(grabbed);
                        if (node != null && node.exists() && !node.entry()) {
                            current = grabbed;
                            repaint();
                            open.accept(grabbed);
                        }
                    }
                    grabbed = null;
                    panning = false;
                    setCursor(Cursor.getDefaultCursor());
                }

                @Override
                public void mouseExited(MouseEvent e) {
                    hovered = null;
                    hoveredRoute = -1;
                    repaint();
                }
            };
            addMouseListener(press);
            addMouseMotionListener(press);
        }

        private String at(Point point) {
            Point2D.Double m = model(point);
            for (String id : layout.boxes().keySet()) {
                if (box(id).contains(m.x, m.y)) {
                    return id;
                }
            }
            return null;
        }

        private int routeAt(Point point) {
            Point2D.Double m = model(point);
            for (int i = hitAreas.size() - 1; i >= 0; i--) {
                if (hitAreas.get(i).contains(m)) {
                    return i;
                }
            }
            return -1;
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setColor(new Color(0x14161A));
            g2.fillRect(0, 0, getWidth(), getHeight());
            if (needFit) {
                fit();
            }
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            if (graph.nodes().isEmpty()) {
                g2.setColor(Color.GRAY);
                g2.drawString("No dialogs yet. Make one with New Content, then it shows here with everything it opens.", 30, 40);
                g2.dispose();
                return;
            }
            g2.translate(panX, panY);
            g2.scale(zoom, zoom);
            String focus = hovered != null ? hovered : current;
            boolean any = hoveredRoute >= 0 || (focus != null && layout.routes().stream().anyMatch(r -> r.lower().equals(focus) || r.higher().equals(focus)));
            List<Integer> hot = new ArrayList<>();
            for (int i = 0; i < paths.size(); i++) {
                DialogLayout.Route route = layout.routes().get(i);
                boolean lit = i == hoveredRoute || (hoveredRoute < 0 && focus != null && (route.lower().equals(focus) || route.higher().equals(focus)));
                if (lit) {
                    hot.add(i);
                } else {
                    paintRoute(g2, i, false, any);
                }
            }
            for (int i : hot) {
                paintRoute(g2, i, true, any);
            }
            for (String id : layout.boxes().keySet()) {
                DialogGraph.Node node = graph.node(id);
                if (node != null) {
                    paintNode(g2, node, box(id));
                }
            }
            for (int i = 0; i < paths.size(); i++) {
                if (labels.isSelected() || hot.contains(i)) {
                    paintLabel(g2, layout.routes().get(i), shown.get(i), hot.contains(i));
                }
            }
            g2.dispose();
        }

        private void paintRoute(Graphics2D g2, int index, boolean hot, boolean dim) {
            DialogLayout.Route route = layout.routes().get(index);
            boolean backLink = route.towardLower() && !route.towardHigher();
            Color base = hot ? HOT : backLink ? new Color(0xC792EA) : LINE;
            Color color = !hot && dim ? new Color(base.getRed(), base.getGreen(), base.getBlue(), 55) : base;
            g2.setColor(color);
            g2.setStroke(new BasicStroke(hot ? 2.6f : 1.5f));
            g2.draw(paths.get(index));
            List<DialogLayout.Pt> p = shown.get(index);
            if (route.towardHigher()) {
                DialogLayout.Pt tip = p.getLast();
                head(g2, tip, switch (route.kind()) {
                    case HORIZONTAL -> 0;
                    case LOOP -> Math.PI;
                    case ARC -> Math.atan2(tip.y() - p.get(1).y(), tip.x() - p.get(1).x());
                });
            }
            if (route.towardLower()) {
                DialogLayout.Pt tip = p.getFirst();
                head(g2, tip, switch (route.kind()) {
                    case HORIZONTAL, LOOP -> Math.PI;
                    case ARC -> Math.atan2(tip.y() - p.get(1).y(), tip.x() - p.get(1).x());
                });
            }
        }

        private void head(Graphics2D g2, DialogLayout.Pt tip, double angle) {
            Path2D arrow = new Path2D.Double();
            arrow.moveTo(tip.x(), tip.y());
            arrow.lineTo(tip.x() - 9 * Math.cos(angle - 0.4), tip.y() - 9 * Math.sin(angle - 0.4));
            arrow.lineTo(tip.x() - 9 * Math.cos(angle + 0.4), tip.y() - 9 * Math.sin(angle + 0.4));
            arrow.closePath();
            g2.fill(arrow);
        }

        private void paintLabel(Graphics2D g2, DialogLayout.Route route, List<DialogLayout.Pt> p, boolean hot) {
            double x;
            double y;
            if (route.kind() == DialogLayout.Kind.ARC) {
                DialogLayout.Pt a = p.get(0);
                DialogLayout.Pt b = p.get(1);
                DialogLayout.Pt c = p.get(2);
                x = (a.x() + 2 * b.x() + c.x()) / 4;
                y = (a.y() + 2 * b.y() + c.y()) / 4;
            } else if (route.kind() == DialogLayout.Kind.LOOP) {
                x = Math.max(p.get(0).x(), p.get(1).x()) + 34;
                y = (p.get(0).y() + p.get(1).y()) / 2;
            } else {
                int mid = (p.size() - 1) / 2;
                x = (p.get(mid).x() + p.get(mid + 1).x()) / 2;
                y = (p.get(mid).y() + p.get(mid + 1).y()) / 2;
            }
            String text = String.join(", ", route.labels());
            if (text.length() > 44) {
                text = text.substring(0, 43) + "…";
            }
            g2.setFont(g2.getFont().deriveFont(Font.PLAIN, 10.5f));
            FontMetrics fm = g2.getFontMetrics();
            int w = fm.stringWidth(text) + 10;
            int h = fm.getHeight() + 2;
            g2.setColor(new Color(0x14161A, false));
            g2.fillRoundRect((int) (x - w / 2.0), (int) (y - h / 2.0), w, h, 8, 8);
            g2.setColor(hot ? HOT : new Color(0x4A5060));
            g2.drawRoundRect((int) (x - w / 2.0), (int) (y - h / 2.0), w, h, 8, 8);
            g2.setColor(hot ? Color.WHITE : new Color(0x9AA3B5));
            g2.drawString(text, (float) (x - w / 2.0 + 5), (float) (y - h / 2.0 + fm.getAscent() + 1));
        }

        private void paintNode(Graphics2D g2, DialogGraph.Node node, DialogLayout.Box rect) {
            Rectangle box = new Rectangle((int) rect.x(), (int) rect.y(), (int) rect.w(), (int) rect.h());
            boolean hot = node.id().equals(hovered);
            boolean isCurrent = node.id().equals(current);
            Color fill = node.entry() ? new Color(0x2D3A4A) : !node.exists() ? new Color(0x4A2D2D) : new Color(0x2A2E37);
            g2.setColor(fill);
            g2.fillRoundRect(box.x, box.y, box.width, box.height, 12, 12);
            g2.setStroke(new BasicStroke(isCurrent || hot ? 2.5f : 1.2f));
            g2.setColor(isCurrent ? EditorTheme.ACCENT : hot ? new Color(0xE0E3EA) : node.exists() ? new Color(0x4A5060) : new Color(0xE0674F));
            g2.drawRoundRect(box.x, box.y, box.width, box.height, 12, 12);
            g2.setFont(g2.getFont().deriveFont(Font.BOLD, 12.5f));
            g2.setColor(Color.WHITE);
            g2.drawString(clip(g2, node.title(), box.width - 18), box.x + 10, box.y + 21);
            g2.setFont(g2.getFont().deriveFont(Font.PLAIN, 10.5f));
            g2.setColor(new Color(0x9AA3B5));
            String sub = node.entry() ? "opened by the game" : node.exists() ? node.kind() + "  ·  " + node.id() : "not in your packs  ·  " + node.id();
            g2.drawString(clip(g2, sub, box.width - 18), box.x + 10, box.y + 40);
        }

        private String clip(Graphics2D g2, String text, int width) {
            FontMetrics fm = g2.getFontMetrics();
            if (fm.stringWidth(text) <= width) {
                return text;
            }
            String cut = text;
            while (cut.length() > 1 && fm.stringWidth(cut + "…") > width) {
                cut = cut.substring(0, cut.length() - 1);
            }
            return cut + "…";
        }
    }
}
