package me.m0dii.modules.datapack.ui;

import me.m0dii.modules.datapack.DialogGraph;

import javax.swing.*;
import java.awt.*;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.CubicCurve2D;
import java.awt.geom.Path2D;
import java.awt.geom.Point2D;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/**
 * A map of the dialogs: boxes in columns by how many steps away from the Esc menu or the quick-actions key they are,
 * with an arrow for every button, list or command that opens another. Click a box to open that dialog's file.
 */
final class DialogGraphPanel extends JPanel {
    private static final int W = 190;
    private static final int H = 54;
    private static final int GAP_X = 110;
    private static final int GAP_Y = 26;
    private static final int MARGIN = 30;

    private final Consumer<String> open;
    private final Runnable refresh;
    private final JLabel info = new JLabel(" ");
    private final Canvas canvas = new Canvas();
    private DialogGraph.Graph graph = new DialogGraph.Graph(List.of(), List.of());
    private String current;
    private String hovered;

    /** @param open called with a dialog id when its box is clicked; @param refresh asks the window to rescan the packs */
    DialogGraphPanel(Consumer<String> open, Runnable refresh) {
        super(new BorderLayout());
        this.open = open;
        this.refresh = refresh;
        JToolBar bar = new JToolBar();
        bar.setFloatable(false);
        JButton reload = new JButton("Refresh");
        reload.putClientProperty("JButton.buttonType", "toolBarButton");
        reload.setFocusable(false);
        reload.addActionListener(e -> refresh.run());
        bar.add(reload);
        bar.addSeparator();
        bar.add(info);
        add(bar, BorderLayout.NORTH);
        JScrollPane scroll = new JScrollPane(canvas);
        scroll.getViewport().setBackground(new Color(0x14161A));
        add(scroll, BorderLayout.CENTER);
    }

    void show(DialogGraph.Graph graph, String current) {
        this.graph = graph;
        this.current = current;
        long dialogs = graph.nodes().stream().filter(n -> !n.entry()).count();
        long missing = graph.nodes().stream().filter(n -> !n.exists()).count();
        info.setText(dialogs + " dialog(s), " + graph.edges().size() + " link(s)" + (missing > 0 ? ", " + missing + " point to a dialog that is not in your packs" : "")
                + ". Click a box to open it.");
        canvas.revalidate();
        canvas.repaint();
    }

    void focus(String id) {
        this.current = id;
        canvas.repaint();
    }

    private Rectangle box(DialogGraph.Node node) {
        return new Rectangle(MARGIN + node.layer() * (W + GAP_X), MARGIN + node.order() * (H + GAP_Y), W, H);
    }

    private final class Canvas extends JComponent {
        Canvas() {
            addMouseMotionListener(new MouseAdapter() {
                @Override
                public void mouseMoved(MouseEvent e) {
                    String now = at(e.getPoint());
                    if (!java.util.Objects.equals(now, hovered)) {
                        hovered = now;
                        setCursor(now == null ? Cursor.getDefaultCursor() : Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
                        repaint();
                    }
                }
            });
            addMouseListener(new MouseAdapter() {
                @Override
                public void mousePressed(MouseEvent e) {
                    String id = at(e.getPoint());
                    DialogGraph.Node node = id == null ? null : graph.node(id);
                    if (node != null && node.exists() && !node.entry()) {
                        current = id;
                        repaint();
                        open.accept(id);
                    }
                }
            });
        }

        private String at(Point point) {
            for (DialogGraph.Node node : graph.nodes()) {
                if (box(node).contains(point)) {
                    return node.id();
                }
            }
            return null;
        }

        @Override
        public Dimension getPreferredSize() {
            int layers = graph.nodes().stream().mapToInt(DialogGraph.Node::layer).max().orElse(0) + 1;
            int rows = graph.nodes().stream().mapToInt(DialogGraph.Node::order).max().orElse(0) + 1;
            return new Dimension(MARGIN * 2 + layers * W + (layers - 1) * GAP_X, MARGIN * 2 + rows * H + (rows - 1) * GAP_Y);
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            if (graph.nodes().isEmpty()) {
                g2.setColor(Color.GRAY);
                g2.drawString("No dialogs yet. Make one with New Content, then it shows here with everything it opens.", 30, 40);
                g2.dispose();
                return;
            }
            Map<String, Integer> outgoing = new HashMap<>();
            for (DialogGraph.Edge edge : graph.edges()) {
                paintEdge(g2, edge, outgoing);
            }
            for (DialogGraph.Node node : graph.nodes()) {
                paintNode(g2, node);
            }
            g2.dispose();
        }

        private void paintEdge(Graphics2D g2, DialogGraph.Edge edge, Map<String, Integer> outgoing) {
            DialogGraph.Node from = graph.node(edge.from());
            DialogGraph.Node to = graph.node(edge.to());
            if (from == null || to == null) {
                return;
            }
            Rectangle a = box(from);
            Rectangle b = box(to);
            boolean hot = edge.from().equals(hovered) || edge.to().equals(hovered);
            boolean forward = to.layer() > from.layer();
            int slot = outgoing.merge(edge.from(), 1, Integer::sum) - 1;
            Point2D start = new Point2D.Double(forward ? a.x + a.width : a.x + a.width / 2.0, forward ? a.y + a.height / 2.0 + (slot % 5 - 2) * 4 : a.y + a.height);
            Point2D end = new Point2D.Double(forward ? b.x : b.x + b.width / 2.0, forward ? b.y + b.height / 2.0 : b.y + b.height);
            Shape curve;
            if (forward) {
                double dx = Math.max(40, (end.getX() - start.getX()) / 2);
                curve = new CubicCurve2D.Double(start.getX(), start.getY(), start.getX() + dx, start.getY(), end.getX() - dx, end.getY(), end.getX(), end.getY());
            } else {
                // A way back loops under the boxes so that it is not mistaken for a forward link.
                double drop = 50 + slot * 10;
                curve = new CubicCurve2D.Double(start.getX(), start.getY(), start.getX(), start.getY() + drop, end.getX(), end.getY() + drop, end.getX(), end.getY());
            }
            g2.setStroke(new BasicStroke(hot ? 2.4f : 1.5f));
            g2.setColor(hot ? new Color(0x4FB66A) : forward ? new Color(0x6B7385) : new Color(0xC792EA));
            g2.draw(curve);
            // The arrow head, along the last bit of the curve.
            Point2D tip = end;
            double angle = forward ? 0 : -Math.PI / 2;
            Path2D arrow = new Path2D.Double();
            arrow.moveTo(tip.getX(), tip.getY());
            arrow.lineTo(tip.getX() - 9 * Math.cos(angle - 0.4), tip.getY() - 9 * Math.sin(angle - 0.4));
            arrow.lineTo(tip.getX() - 9 * Math.cos(angle + 0.4), tip.getY() - 9 * Math.sin(angle + 0.4));
            arrow.closePath();
            g2.fill(arrow);
            if (hot || edge.via().length() < 22) {
                g2.setFont(g2.getFont().deriveFont(10.5f));
                Point2D mid = forward ? new Point2D.Double((start.getX() + end.getX()) / 2, (start.getY() + end.getY()) / 2 - 4)
                        : new Point2D.Double((start.getX() + end.getX()) / 2, Math.max(start.getY(), end.getY()) + 50 + slot * 10 - 8);
                g2.setColor(hot ? Color.WHITE : new Color(0x9AA3B5));
                g2.drawString(edge.via(), (float) mid.getX() - g2.getFontMetrics().stringWidth(edge.via()) / 2f, (float) mid.getY());
            }
        }

        private void paintNode(Graphics2D g2, DialogGraph.Node node) {
            Rectangle box = box(node);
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
