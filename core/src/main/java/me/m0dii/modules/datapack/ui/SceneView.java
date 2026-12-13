package me.m0dii.modules.datapack.ui;

import me.m0dii.modules.datapack.IsoScene;

import javax.swing.*;
import java.awt.*;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.event.MouseWheelEvent;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * A 3D view of blocks. Drag to orbit in any direction, right-drag (or Shift-drag) to pan, wheel to zoom, double-click to
 * reset. Axes and a corner gizmo show which way is which; the layer range picks which heights are drawn solid, and the
 * rest can stay as a faint ghost so you keep your bearings.
 */
final class SceneView extends JPanel {
    private static final double FOV = Math.toRadians(45);
    private static final int[] DX = {1, -1, 0, 0, 0, 0};
    private static final int[] DY = {0, 0, 1, -1, 0, 0};
    private static final int[] DZ = {0, 0, 0, 0, 1, -1};
    private static final double[] SHADE = {0.82, 0.70, 1.0, 0.48, 0.64, 0.56};
    /** Corners of the face on each side as seen from outside: top-left, top-right, bottom-right, bottom-left. */
    private static final int[][][] CORNERS = {
            {{1, 1, 1}, {1, 1, 0}, {1, 0, 0}, {1, 0, 1}},
            {{0, 1, 0}, {0, 1, 1}, {0, 0, 1}, {0, 0, 0}},
            {{0, 1, 0}, {1, 1, 0}, {1, 1, 1}, {0, 1, 1}},
            {{0, 0, 1}, {1, 0, 1}, {1, 0, 0}, {0, 0, 0}},
            {{0, 1, 1}, {1, 1, 1}, {1, 0, 1}, {0, 0, 1}},
            {{1, 1, 0}, {0, 1, 0}, {0, 0, 0}, {1, 0, 0}}};
    private static final Color AXIS_X = new Color(0xE5534B);
    private static final Color AXIS_Y = new Color(0x57C75E);
    private static final Color AXIS_Z = new Color(0x4C8DF6);

    private final Surface surface = new Surface();
    private final JLabel info = new JLabel(" ");
    private final JSlider from = new JSlider(0, 0, 0);
    private final JSlider to = new JSlider(0, 0, 0);
    private final JSlider ghost = new JSlider(0, 100, 14);
    private final JCheckBox single = new JCheckBox("One layer");
    private final JCheckBox perspective = new JCheckBox("Perspective", false);
    private final JCheckBox grid = new JCheckBox("Floor grid", true);
    private final JCheckBox axes = new JCheckBox("Axes", true);
    private final JCheckBox textured = new JCheckBox("Block textures", true);
    private BlockTextures blockTextures;
    private java.util.List<String> names = java.util.List.of();
    private java.util.Map<String, Integer> nameIndex = java.util.Map.of();
    private java.awt.image.BufferedImage[][] byName = new java.awt.image.BufferedImage[0][];
    private int[] faceName = new int[0];
    private int loadGeneration;
    private final JLabel layerText = new JLabel(" ");

    private List<IsoScene.Voxel> voxels = List.of();
    private int minX;
    private int maxX;
    private int minY;
    private int maxY;
    private int minZ;
    private int maxZ;
    private double yaw = 35;
    private double pitch = 30;
    private double dist = 30;
    private double tx;
    private double ty;
    private double tz;
    private boolean fitted;
    private boolean updating;

    // The faces to draw, rebuilt when the layers or the ghost opacity change (not when the camera moves).
    private int faces;
    private int[] faceX = new int[0];
    private int[] faceY = new int[0];
    private int[] faceZ = new int[0];
    private byte[] faceDir = new byte[0];
    private int[] faceRgb = new int[0];
    private boolean[] faceGhost = new boolean[0];
    private int drawnLastFrame;

    SceneView() {
        super(new BorderLayout());
        JToolBar view = new JToolBar();
        view.setFloatable(false);
        view.add(button("Iso", "Reset to the default angle", () -> look(35, 30)));
        view.add(button("Top", "Look straight down", () -> look(0, 89.5)));
        view.add(button("Front", "Look from the south (+Z)", () -> look(0, 0)));
        view.add(button("Back", "Look from the north (-Z)", () -> look(180, 0)));
        view.add(button("Right", "Look from the east (+X)", () -> look(90, 0)));
        view.add(button("Left", "Look from the west (-X)", () -> look(270, 0)));
        view.addSeparator();
        view.add(button("Fit", "Centre and zoom to the whole thing", this::fit));
        for (JCheckBox box : new JCheckBox[]{textured, perspective, grid, axes}) {
            box.setFocusable(false);
            box.addActionListener(e -> surface.repaint());
            view.add(box);
        }
        view.addSeparator();
        view.add(info);

        JToolBar layers = new JToolBar();
        layers.setFloatable(false);
        layers.add(new JLabel("Layers (height) "));
        from.setPreferredSize(new Dimension(130, 22));
        to.setPreferredSize(new Dimension(130, 22));
        from.setToolTipText("Lowest layer drawn solid");
        to.setToolTipText("Highest layer drawn solid");
        layers.add(new JLabel("from "));
        layers.add(from);
        layers.add(new JLabel(" to "));
        layers.add(to);
        layers.add(Box.createHorizontalStrut(6));
        layers.add(layerText);
        layers.add(Box.createHorizontalStrut(6));
        single.setFocusable(false);
        single.setToolTipText("Show one layer at a time; the lower slider moves it.");
        layers.add(single);
        layers.addSeparator();
        layers.add(new JLabel("Hidden layers "));
        ghost.setPreferredSize(new Dimension(110, 22));
        ghost.setToolTipText("How visible the layers outside the range stay: 0 hides them completely.");
        layers.add(ghost);

        from.addChangeListener(e -> {
            if (updating) {
                return;
            }
            updating = true;
            if (single.isSelected() || from.getValue() > to.getValue()) {
                to.setValue(from.getValue());
            }
            updating = false;
            layersChanged();
        });
        to.addChangeListener(e -> {
            if (updating) {
                return;
            }
            updating = true;
            if (to.getValue() < from.getValue()) {
                from.setValue(to.getValue());
            }
            updating = false;
            layersChanged();
        });
        single.addActionListener(e -> {
            to.setEnabled(!single.isSelected());
            if (single.isSelected()) {
                updating = true;
                to.setValue(from.getValue());
                updating = false;
            }
            layersChanged();
        });
        ghost.addChangeListener(e -> layersChanged());

        JPanel top = new JPanel();
        top.setLayout(new BoxLayout(top, BoxLayout.Y_AXIS));
        top.add(view);
        top.add(layers);
        add(top, BorderLayout.NORTH);
        add(surface, BorderLayout.CENTER);
    }

    private static JButton button(String text, String tip, Runnable action) {
        JButton b = new JButton(text);
        b.setToolTipText(tip);
        b.setFocusable(false);
        b.addActionListener(e -> action.run());
        return b;
    }

    /** Lets the view draw each block with its own pictures instead of one flat colour. */
    void setTextures(BlockTextures textures) {
        this.blockTextures = textures;
        loadTextures();
    }

    private void loadTextures() {
        java.util.Set<String> distinct = new java.util.LinkedHashSet<>();
        for (IsoScene.Voxel v : voxels) {
            if (v.block() != null) {
                distinct.add(v.block().replaceAll("\\[.*", ""));
            }
        }
        names = List.copyOf(distinct);
        java.util.Map<String, Integer> index = new java.util.HashMap<>();
        for (int i = 0; i < names.size(); i++) {
            index.put(names.get(i), i);
        }
        nameIndex = index;
        java.awt.image.BufferedImage[][] resolved = new java.awt.image.BufferedImage[names.size()][];
        byName = resolved;
        BlockTextures source = blockTextures;
        if (source == null || names.isEmpty()) {
            return;
        }
        int mine = ++loadGeneration;
        List<String> list = names;
        Thread worker = new Thread(() -> {
            for (int i = 0; i < list.size() && mine == loadGeneration; i++) {
                resolved[i] = source.of(list.get(i));
                if (i % 8 == 7) {
                    SwingUtilities.invokeLater(surface::repaint);
                }
            }
            SwingUtilities.invokeLater(surface::repaint);
        }, "m0-block-textures");
        worker.setDaemon(true);
        worker.start();
    }

    void show(List<IsoScene.Voxel> blocks) {
        this.voxels = blocks;
        if (blocks.isEmpty()) {
            updating = true;
            from.setEnabled(false);
            to.setEnabled(false);
            updating = false;
            faces = 0;
            info.setText("Nothing to show");
            layerText.setText(" ");
            surface.repaint();
            return;
        }
        minX = Integer.MAX_VALUE;
        maxX = Integer.MIN_VALUE;
        minY = Integer.MAX_VALUE;
        maxY = Integer.MIN_VALUE;
        minZ = Integer.MAX_VALUE;
        maxZ = Integer.MIN_VALUE;
        for (IsoScene.Voxel v : blocks) {
            minX = Math.min(minX, v.x());
            maxX = Math.max(maxX, v.x());
            minY = Math.min(minY, v.y());
            maxY = Math.max(maxY, v.y());
            minZ = Math.min(minZ, v.z());
            maxZ = Math.max(maxZ, v.z());
        }
        updating = true;
        from.setMinimum(minY);
        from.setMaximum(maxY);
        to.setMinimum(minY);
        to.setMaximum(maxY);
        from.setValue(minY);
        to.setValue(maxY);
        from.setEnabled(maxY > minY);
        to.setEnabled(maxY > minY && !single.isSelected());
        single.setEnabled(maxY > minY);
        ghost.setEnabled(maxY > minY);
        updating = false;
        loadTextures();
        fit();
        layersChanged();
    }

    private void look(double newYaw, double newPitch) {
        yaw = newYaw;
        pitch = newPitch;
        surface.repaint();
    }

    private void fit() {
        tx = (minX + maxX + 1) / 2.0;
        ty = (minY + maxY + 1) / 2.0;
        tz = (minZ + maxZ + 1) / 2.0;
        double sx = maxX - minX + 1;
        double sy = maxY - minY + 1;
        double sz = maxZ - minZ + 1;
        double radius = Math.sqrt(sx * sx + sy * sy + sz * sz) / 2;
        dist = Math.max(4, radius / Math.sin(FOV / 2) * 1.05);
        fitted = true;
        surface.repaint();
    }

    private static long key(int x, int y, int z) {
        return ((long) x & 0x1FFFFF) << 42 | ((long) y & 0x1FFFFF) << 21 | ((long) z & 0x1FFFFF);
    }

    /** Works out which faces can be seen for the chosen layer range: solid ones, and ghost ones at the chosen opacity. */
    private void layersChanged() {
        if (voxels.isEmpty()) {
            return;
        }
        int lo = from.getValue();
        int hi = to.getValue();
        boolean showGhost = ghost.getValue() > 0;
        layerText.setText(lo == hi ? "y " + lo : "y " + lo + " to " + hi + "  (of " + minY + " to " + maxY + ")");
        Set<Long> all = new HashSet<>(voxels.size() * 2);
        Set<Long> solid = new HashSet<>(voxels.size() * 2);
        for (IsoScene.Voxel v : voxels) {
            long k = key(v.x(), v.y(), v.z());
            all.add(k);
            if (v.y() >= lo && v.y() <= hi) {
                solid.add(k);
            }
        }
        int capacity = Math.max(16, voxels.size() * 3);
        faceX = new int[capacity];
        faceY = new int[capacity];
        faceZ = new int[capacity];
        faceDir = new byte[capacity];
        faceRgb = new int[capacity];
        faceGhost = new boolean[capacity];
        faceName = new int[capacity];
        faces = 0;
        for (IsoScene.Voxel v : voxels) {
            boolean isSolid = v.y() >= lo && v.y() <= hi;
            if (!isSolid && !showGhost) {
                continue;
            }
            for (int d = 0; d < 6; d++) {
                long neighbour = key(v.x() + DX[d], v.y() + DY[d], v.z() + DZ[d]);
                // A solid block hides what touches it; a ghost one is only hidden by anything at all next to it.
                if (isSolid ? solid.contains(neighbour) : all.contains(neighbour)) {
                    continue;
                }
                if (faces == faceX.length) {
                    grow();
                }
                faceX[faces] = v.x();
                faceY[faces] = v.y();
                faceZ[faces] = v.z();
                faceDir[faces] = (byte) d;
                faceRgb[faces] = v.rgb();
                faceGhost[faces] = !isSolid;
                faceName[faces] = v.block() == null ? -1 : nameIndex.getOrDefault(v.block().replaceAll("\\[.*", ""), -1);
                faces++;
            }
        }
        surface.repaint();
    }

    private void grow() {
        int size = faceX.length * 2;
        faceX = Arrays.copyOf(faceX, size);
        faceY = Arrays.copyOf(faceY, size);
        faceZ = Arrays.copyOf(faceZ, size);
        faceDir = Arrays.copyOf(faceDir, size);
        faceRgb = Arrays.copyOf(faceRgb, size);
        faceGhost = Arrays.copyOf(faceGhost, size);
        faceName = Arrays.copyOf(faceName, size);
    }

    private final class Surface extends JComponent {
        private int lastX;
        private int lastY;
        private boolean panning;
        private boolean dragging;
        // The camera of the frame being drawn.
        private double camX;
        private double camY;
        private double camZ;
        private double fx;
        private double fy;
        private double fz;
        private double rx;
        private double rz;
        private double ux;
        private double uy;
        private double uz;
        private double focal;
        private double orthoScale;

        Surface() {
            setPreferredSize(new Dimension(480, 360));
            setBackground(new Color(0x14161A));
            MouseAdapter mouse = new MouseAdapter() {
                @Override
                public void mousePressed(MouseEvent e) {
                    lastX = e.getX();
                    lastY = e.getY();
                    panning = !SwingUtilities.isLeftMouseButton(e) || e.isShiftDown();
                    dragging = true;
                }

                @Override
                public void mouseReleased(MouseEvent e) {
                    dragging = false;
                    repaint();
                }

                @Override
                public void mouseClicked(MouseEvent e) {
                    if (e.getClickCount() == 2) {
                        look(35, 30);
                        fit();
                    }
                }

                @Override
                public void mouseDragged(MouseEvent e) {
                    int dx = e.getX() - lastX;
                    int dy = e.getY() - lastY;
                    lastX = e.getX();
                    lastY = e.getY();
                    if (panning) {
                        setupCamera();
                        double unit = perspective.isSelected() ? dist / focal : 1 / orthoScale;
                        tx += (-rx * dx + ux * dy) * unit;
                        ty += uy * dy * unit;
                        tz += (-rz * dx + uz * dy) * unit;
                    } else {
                        yaw -= dx * 0.4;
                        pitch = Math.clamp(pitch + dy * 0.4, -89.5, 89.5);
                    }
                    repaint();
                }

                @Override
                public void mouseWheelMoved(MouseWheelEvent e) {
                    dist = Math.clamp(dist * Math.pow(1.12, e.getPreciseWheelRotation()), 2, 4000);
                    repaint();
                }
            };
            addMouseListener(mouse);
            addMouseMotionListener(mouse);
            addMouseWheelListener(mouse);
        }

        private void setupCamera() {
            double yr = Math.toRadians(yaw);
            double pr = Math.toRadians(pitch);
            camX = tx + dist * Math.cos(pr) * Math.sin(yr);
            camY = ty + dist * Math.sin(pr);
            camZ = tz + dist * Math.cos(pr) * Math.cos(yr);
            fx = tx - camX;
            fy = ty - camY;
            fz = tz - camZ;
            double fl = Math.sqrt(fx * fx + fy * fy + fz * fz);
            fx /= fl;
            fy /= fl;
            fz /= fl;
            // right = forward x up(0,1,0), up = right x forward
            double rl = Math.sqrt(fz * fz + fx * fx);
            rx = -fz / rl;
            rz = fx / rl;
            ux = -rz * fy;
            uy = rz * fx - rx * fz;
            uz = rx * fy;
            focal = Math.min(getWidth(), getHeight()) / 2.0 / Math.tan(FOV / 2);
            orthoScale = focal / dist;
        }

        /** Screen position of a point, or null when it is behind the camera. */
        private double[] project(double x, double y, double z) {
            double vx = x - camX;
            double vy = y - camY;
            double vz = z - camZ;
            double sx = vx * rx + vz * rz;
            double sy = vx * ux + vy * uy + vz * uz;
            double depth = vx * fx + vy * fy + vz * fz;
            if (perspective.isSelected()) {
                if (depth < 0.05) {
                    return null;
                }
                return new double[]{getWidth() / 2.0 + sx / depth * focal, getHeight() / 2.0 - sy / depth * focal, depth};
            }
            return new double[]{getWidth() / 2.0 + sx * orthoScale, getHeight() / 2.0 - sy * orthoScale, depth};
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setColor(getBackground());
            g2.fillRect(0, 0, getWidth(), getHeight());
            if (voxels.isEmpty() || !fitted) {
                g2.setColor(Color.GRAY);
                g2.drawString("Nothing to show.", 14, 24);
                g2.dispose();
                return;
            }
            setupCamera();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            if (grid.isSelected()) {
                paintGrid(g2);
            }
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_OFF);
            paintFaces(g2);
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            if (axes.isSelected()) {
                paintAxes(g2);
            }
            paintGizmo(g2);
            info.setText(voxels.size() + " blocks, " + drawnLastFrame + " faces drawn");
            g2.dispose();
        }

        private void paintFaces(Graphics2D g2) {
            boolean persp = perspective.isSelected();
            long[] order = new long[faces];
            int visible = 0;
            for (int i = 0; i < faces; i++) {
                int d = faceDir[i];
                double cx = faceX[i] + 0.5 + DX[d] * 0.5;
                double cy = faceY[i] + 0.5 + DY[d] * 0.5;
                double cz = faceZ[i] + 0.5 + DZ[d] * 0.5;
                double facing = persp ? DX[d] * (camX - cx) + DY[d] * (camY - cy) + DZ[d] * (camZ - cz)
                        : -(DX[d] * fx + DY[d] * fy + DZ[d] * fz);
                if (facing <= 0) {
                    continue;
                }
                double dx = cx - camX;
                double dy = cy - camY;
                double dz = cz - camZ;
                float far = persp ? (float) (dx * dx + dy * dy + dz * dz) : (float) (dx * fx + dy * fy + dz * fz + 100000);
                // Positive floats sort like their bits, so distance and face number fit one long.
                order[visible++] = ((long) Float.floatToIntBits(far)) << 32 | i;
            }
            Arrays.sort(order, 0, visible);
            int[] xs = new int[4];
            int[] ys = new int[4];
            int drawn = 0;
            int opacity = ghost.getValue() * 255 / 100;
            boolean outline = visible < 30000 && !dragging;
            boolean pictures = textured.isSelected() && blockTextures != null && !(dragging && visible > 9000);
            g2.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
            double[] px = new double[4];
            double[] py = new double[4];
            for (int n = visible - 1; n >= 0; n--) {
                int i = (int) (order[n] & 0xFFFFFFFFL);
                int d = faceDir[i];
                boolean ok = true;
                for (int c = 0; c < 4; c++) {
                    int[] o = CORNERS[d][c];
                    double[] p = project(faceX[i] + o[0], faceY[i] + o[1], faceZ[i] + o[2]);
                    if (p == null) {
                        ok = false;
                        break;
                    }
                    px[c] = p[0];
                    py[c] = p[1];
                    xs[c] = (int) Math.round(p[0]);
                    ys[c] = (int) Math.round(p[1]);
                }
                if (!ok) {
                    continue;
                }
                int rgb = faceRgb[i];
                double shade = SHADE[d];
                int r = (int) Math.min(255, ((rgb >> 16) & 0xFF) * shade);
                int gr = (int) Math.min(255, ((rgb >> 8) & 0xFF) * shade);
                int b = (int) Math.min(255, (rgb & 0xFF) * shade);
                java.awt.image.BufferedImage picture = null;
                if (pictures && faceName[i] >= 0 && faceName[i] < byName.length && byName[faceName[i]] != null) {
                    picture = byName[faceName[i]][d];
                }
                if (picture != null) {
                    Composite before = g2.getComposite();
                    if (faceGhost[i]) {
                        g2.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, opacity / 255f));
                    }
                    int w = picture.getWidth();
                    int h = picture.getHeight();
                    drawPicture(g2, picture, i, d, px, py);
                    if (BlockTextures.tinted(names.get(faceName[i]), d)) {
                        g2.setColor(new Color(0x79, 0xC0, 0x5A, 150));
                        g2.fillPolygon(xs, ys, 4);
                    }
                    g2.setColor(new Color(0, 0, 0, (int) ((1 - shade) * 255)));
                    g2.fillPolygon(xs, ys, 4);
                    g2.setComposite(before);
                } else if (faceGhost[i]) {
                    g2.setColor(new Color(r, gr, b, opacity));
                    g2.fillPolygon(xs, ys, 4);
                } else {
                    Color fill = new Color(r, gr, b);
                    g2.setColor(fill);
                    g2.fillPolygon(xs, ys, 4);
                    g2.drawPolygon(xs, ys, 4);
                    if (outline) {
                        g2.setColor(new Color(0, 0, 0, 38));
                        g2.drawPolygon(xs, ys, 4);
                    }
                }
                drawn++;
            }
            drawnLastFrame = drawn;
        }

        /**
         * Draws a face's picture. A flat stretch is exact for a sideways view; with perspective a big face needs cutting
         * into cells, each stretched on its own, or its picture bends.
         */
        private void drawPicture(Graphics2D g2, java.awt.image.BufferedImage picture, int face, int d, double[] px, double[] py) {
            int w = picture.getWidth();
            int h = picture.getHeight();
            double edge = Math.max(Math.max(Math.hypot(px[1] - px[0], py[1] - py[0]), Math.hypot(px[3] - px[0], py[3] - py[0])),
                    Math.max(Math.hypot(px[2] - px[1], py[2] - py[1]), Math.hypot(px[3] - px[2], py[3] - py[2])));
            int n = perspective.isSelected() ? (int) Math.min(8, Math.ceil(edge / 28)) : 1;
            if (n > 1) {
                double[][][] grid = new double[n + 1][n + 1][];
                int[][] c = CORNERS[d];
                boolean ok = true;
                for (int a = 0; a <= n && ok; a++) {
                    for (int b = 0; b <= n && ok; b++) {
                        double s = a / (double) n;
                        double t = b / (double) n;
                        double x = faceX[face] + c[0][0] + s * (c[1][0] - c[0][0]) + t * (c[3][0] - c[0][0]);
                        double y = faceY[face] + c[0][1] + s * (c[1][1] - c[0][1]) + t * (c[3][1] - c[0][1]);
                        double z = faceZ[face] + c[0][2] + s * (c[1][2] - c[0][2]) + t * (c[3][2] - c[0][2]);
                        grid[a][b] = project(x, y, z);
                        ok = grid[a][b] != null;
                    }
                }
                if (ok) {
                    double cw = w / (double) n;
                    double ch = h / (double) n;
                    Shape before = g2.getClip();
                    for (int a = 0; a < n; a++) {
                        for (int b = 0; b < n; b++) {
                            double[] tl = grid[a][b];
                            double[] tr = grid[a + 1][b];
                            double[] bl = grid[a][b + 1];
                            double[] br = grid[a + 1][b + 1];
                            Polygon cell = new Polygon(
                                    new int[]{(int) Math.floor(tl[0]), (int) Math.ceil(tr[0]), (int) Math.ceil(br[0]), (int) Math.floor(bl[0])},
                                    new int[]{(int) Math.floor(tl[1]), (int) Math.floor(tr[1]), (int) Math.ceil(br[1]), (int) Math.ceil(bl[1])}, 4);
                            g2.setClip(cell);
                            g2.drawImage(picture, new java.awt.geom.AffineTransform((tr[0] - tl[0]) / cw, (tr[1] - tl[1]) / cw,
                                    (bl[0] - tl[0]) / ch, (bl[1] - tl[1]) / ch,
                                    tl[0] - a * (tr[0] - tl[0]) - b * (bl[0] - tl[0]), tl[1] - a * (tr[1] - tl[1]) - b * (bl[1] - tl[1])), null);
                        }
                    }
                    g2.setClip(before);
                    return;
                }
            }
            g2.drawImage(picture, new java.awt.geom.AffineTransform((px[1] - px[0]) / w, (py[1] - py[0]) / w,
                    (px[3] - px[0]) / h, (py[3] - py[0]) / h, px[0], py[0]), null);
        }

        private void line(Graphics2D g2, double[] a, double[] b) {
            if (a != null && b != null) {
                g2.drawLine((int) Math.round(a[0]), (int) Math.round(a[1]), (int) Math.round(b[0]), (int) Math.round(b[1]));
            }
        }

        private void paintGrid(Graphics2D g2) {
            int step = Math.max(maxX - minX, maxZ - minZ) > 64 ? 8 : 1;
            double y = minY;
            g2.setStroke(new BasicStroke(1f));
            g2.setColor(new Color(255, 255, 255, 26));
            int x0 = minX - 1;
            int x1 = maxX + 2;
            int z0 = minZ - 1;
            int z1 = maxZ + 2;
            for (int x = x0; x <= x1; x += step) {
                line(g2, project(x, y, z0), project(x, y, z1));
            }
            for (int z = z0; z <= z1; z += step) {
                line(g2, project(x0, y, z), project(x1, y, z));
            }
        }

        private void paintAxes(Graphics2D g2) {
            double ox = minX;
            double oy = minY;
            double oz = minZ;
            g2.setFont(g2.getFont().deriveFont(Font.BOLD, 12f));
            axis(g2, AXIS_X, "X", ox, oy, oz, maxX + 1 - minX + 1, 0, 0, maxX + 1 - minX);
            axis(g2, AXIS_Y, "Y", ox, oy, oz, 0, maxY + 1 - minY + 1, 0, maxY + 1 - minY);
            axis(g2, AXIS_Z, "Z", ox, oy, oz, 0, 0, maxZ + 1 - minZ + 1, maxZ + 1 - minZ);
        }

        private void axis(Graphics2D g2, Color colour, String name, double ox, double oy, double oz, double dx, double dy, double dz, int size) {
            double[] a = project(ox, oy, oz);
            double[] b = project(ox + dx, oy + dy, oz + dz);
            if (a == null || b == null) {
                return;
            }
            g2.setColor(colour);
            g2.setStroke(new BasicStroke(2.4f));
            line(g2, a, b);
            // Ticks every 4 blocks help counting.
            g2.setStroke(new BasicStroke(1f));
            double len = Math.sqrt(dx * dx + dy * dy + dz * dz);
            for (int t = 4; t < len - 1; t += 4) {
                double[] p = project(ox + dx / len * t, oy + dy / len * t, oz + dz / len * t);
                if (p != null) {
                    g2.fillOval((int) p[0] - 2, (int) p[1] - 2, 4, 4);
                }
            }
            g2.drawString(name + " " + size, (int) b[0] + 5, (int) b[1] - 3);
        }

        /** A little compass in the corner that turns with the view. */
        private void paintGizmo(Graphics2D g2) {
            int cx = 46;
            int cy = getHeight() - 46;
            double len = 30;
            double[][] dirs = {{1, 0, 0}, {0, 1, 0}, {0, 0, 1}};
            Color[] colours = {AXIS_X, AXIS_Y, AXIS_Z};
            String[] names = {"X", "Y", "Z"};
            g2.setColor(new Color(0, 0, 0, 70));
            g2.fillOval(cx - 40, cy - 40, 80, 80);
            // Draw the axes pointing away from you first, so the near ones lie on top.
            Integer[] order = {0, 1, 2};
            Arrays.sort(order, (p, q) -> Double.compare(depthOf(dirs[q]), depthOf(dirs[p])));
            g2.setFont(g2.getFont().deriveFont(Font.BOLD, 11f));
            for (int i : order) {
                double[] d = dirs[i];
                double sx = d[0] * rx + d[2] * rz;
                double sy = d[0] * ux + d[1] * uy + d[2] * uz;
                int ex = (int) Math.round(cx + sx * len);
                int ey = (int) Math.round(cy - sy * len);
                g2.setColor(colours[i]);
                g2.setStroke(new BasicStroke(2.4f));
                g2.drawLine(cx, cy, ex, ey);
                g2.fillOval(ex - 4, ey - 4, 8, 8);
                g2.setColor(Color.WHITE);
                g2.drawString(names[i], ex + 5, ey + 4);
            }
        }

        private double depthOf(double[] d) {
            return d[0] * fx + d[1] * fy + d[2] * fz;
        }
    }
}
