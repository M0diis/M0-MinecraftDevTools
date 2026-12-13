package me.m0dii.modules.datapack.ui;

import me.m0dii.modules.datapack.ModelPreview;
import me.m0dii.modules.datapack.ModelPreview.Face;
import me.m0dii.modules.datapack.ModelPreview.FaceView;

import javax.swing.*;
import java.awt.*;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.AffineTransform;
import java.awt.geom.Path2D;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.nio.file.Path;
import java.util.function.Consumer;
import java.util.function.Function;

/**
 * A 3D look at a block or item model: the model drawn from the file's text as it is typed, turnable with the mouse,
 * above the plain JSON form. Each face is a texture mapped onto a parallelogram, which is exact for an orthographic view.
 */
final class ModelFormPanel extends JPanel implements FormView {
    private static final ExecutorService WORKER = Executors.newSingleThreadExecutor(task -> {
        Thread thread = new Thread(task, "M0 model preview");
        thread.setDaemon(true);
        return thread;
    });

    private final AssetSource source;
    private final String rootId;
    private final FormView form;
    private final View view = new View();
    private final JLabel note = new JLabel(" ");
    private int generation;
    private final Consumer<String> changed;
    private String lastText = "{}";
    private ModelPreview.Model lastModel;

    ModelFormPanel(AssetSource source, String rootId, Function<Consumer<String>, FormView> formFactory, Consumer<String> changed) {
        super(new BorderLayout());
        this.source = source;
        this.rootId = rootId;
        this.changed = changed;
        this.form = formFactory.apply(changed);

        JToolBar bar = new JToolBar();
        bar.setFloatable(false);
        for (String[] preset : new String[][]{{"Isometric", "-45", "28"}, {"Front", "0", "0"}, {"Top", "0", "89"},
                {"Inventory", "-135", "28"}}) {
            JButton button = new JButton(preset[0]);
            button.setFocusable(false);
            button.putClientProperty("JButton.buttonType", "toolBarButton");
            button.addActionListener(e -> view.look(Double.parseDouble(preset[1]), Double.parseDouble(preset[2])));
            bar.add(button);
        }
        bar.add(Box.createHorizontalStrut(8));
        bar.add(note);
        JPanel top = new JPanel(new BorderLayout());
        top.add(bar, BorderLayout.NORTH);
        top.add(view, BorderLayout.CENTER);
        JScrollPane formScroll = new JScrollPane((JComponent) form);
        formScroll.setBorder(null);
        JSplitPane split = new JSplitPane(JSplitPane.VERTICAL_SPLIT, top, formScroll);
        split.setResizeWeight(0.6);
        split.setDividerLocation(330);
        SplitMemory.remember(split, "model.preview");
        split.setBorder(null);
        add(split, BorderLayout.CENTER);
        TransferHandler drops = new DropHandler();
        setTransferHandler(drops);
        view.setTransferHandler(drops);
        top.setTransferHandler(drops);
        note.setText("Drop a texture here to put it on the model.");
    }

    /** Takes a texture or model dragged from the file tree and writes it into the model file with the right id. */
    private final class DropHandler extends TransferHandler {
        private Path dropped(TransferSupport support) {
            try {
                if (support.isDataFlavorSupported(ProjectTree.PATH)) {
                    return (Path) support.getTransferable().getTransferData(ProjectTree.PATH);
                }
            } catch (java.awt.datatransfer.UnsupportedFlavorException | java.io.IOException e) {
                // Not ours.
            }
            return null;
        }

        private boolean texture(Path path) {
            String p = path.toString().replace('\\', '/');
            return p.endsWith(".png") && p.contains("/textures/");
        }

        private boolean model(Path path) {
            String p = path.toString().replace('\\', '/');
            return p.endsWith(".json") && p.contains("/models/");
        }

        @Override
        public boolean canImport(TransferSupport support) {
            Path path = dropped(support);
            return path != null && (texture(path) || model(path)) && support.isDataFlavorSupported(java.awt.datatransfer.DataFlavor.stringFlavor);
        }

        @Override
        public boolean importData(TransferSupport support) {
            Path path = dropped(support);
            if (path == null || !canImport(support)) {
                return false;
            }
            try {
                String id = (String) support.getTransferable().getTransferData(java.awt.datatransfer.DataFlavor.stringFlavor);
                Point at = support.isDrop() ? support.getDropLocation().getDropPoint() : new Point(20, 20);
                Component source = support.getComponent();
                SwingUtilities.invokeLater(() -> choose(id, texture(path), source, at));
                return true;
            } catch (java.awt.datatransfer.UnsupportedFlavorException | java.io.IOException e) {
                return false;
            }
        }
    }

    /** Asks which texture variable (or the parent) the dropped id should fill, then rewrites the file. */
    private void choose(String id, boolean isTexture, Component where, Point at) {
        JPopupMenu menu = new JPopupMenu();
        if (!isTexture) {
            JMenuItem parent = new JMenuItem("Use " + id + " as the parent model");
            parent.addActionListener(e -> write(root -> root.addProperty("parent", id)));
            menu.add(parent);
        } else {
            java.util.LinkedHashSet<String> names = new java.util.LinkedHashSet<>();
            try {
                com.google.gson.JsonObject own = com.google.gson.JsonParser.parseString(lastText).getAsJsonObject();
                if (own.has("textures") && own.get("textures").isJsonObject()) {
                    names.addAll(own.getAsJsonObject("textures").keySet());
                }
            } catch (RuntimeException e) {
                // Unparseable text: fall back to the preview's variables.
            }
            if (lastModel != null) {
                lastModel.textures().values().stream().filter(v -> v != null && v.startsWith("#")).map(v -> v.substring(1)).forEach(names::add);
                if (lastModel.flat() && names.stream().noneMatch(n -> n.startsWith("layer"))) {
                    names.add("layer0");
                }
            }
            names.remove("particle");
            for (String name : names) {
                JMenuItem item = new JMenuItem("Set \"" + name + "\" to " + id);
                item.addActionListener(e -> write(root -> textures(root).addProperty(name, id)));
                menu.add(item);
            }
            JMenuItem particle = new JMenuItem("Set \"particle\" to " + id);
            particle.addActionListener(e -> write(root -> textures(root).addProperty("particle", id)));
            menu.add(particle);
            menu.addSeparator();
            JMenuItem other = new JMenuItem("Other variable…");
            other.addActionListener(e -> {
                String name = JOptionPane.showInputDialog(this, "Texture variable name", "all");
                if (name != null && !name.isBlank()) {
                    write(root -> textures(root).addProperty(name.strip(), id));
                }
            });
            menu.add(other);
        }
        menu.show(where, at.x, at.y);
    }

    private static com.google.gson.JsonObject textures(com.google.gson.JsonObject root) {
        if (!root.has("textures") || !root.get("textures").isJsonObject()) {
            root.add("textures", new com.google.gson.JsonObject());
        }
        return root.getAsJsonObject("textures");
    }

    private void write(Consumer<com.google.gson.JsonObject> edit) {
        try {
            com.google.gson.JsonObject root = com.google.gson.JsonParser.parseString(lastText).getAsJsonObject();
            edit.accept(root);
            String updated = new com.google.gson.GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create().toJson(root) + "\n";
            changed.accept(updated);
            load(updated);
        } catch (RuntimeException e) {
            note.setText("Fix the JSON first, then drop again.");
        }
    }

    @Override
    public boolean load(String text) {
        boolean parsed = form.load(text);
        lastText = text;
        int mine = ++generation;
        WORKER.execute(() -> {
            ModelPreview.Model model = ModelPreview.load(rootId, id -> id.equals(rootId) ? text : source.modelText(id));
            Map<String, BufferedImage> pictures = new HashMap<>();
            for (var element : model.elements()) {
                for (FaceView face : element.faces().values()) {
                    if (face.texture() != null && !pictures.containsKey(face.texture())) {
                        pictures.put(face.texture(), source.texture(face.texture()));
                    }
                }
            }
            if (model.flat()) {
                for (int layer = 0; layer < 5; layer++) {
                    String id = ModelPreview.resolve("#layer" + layer, model.textures());
                    if (id != null) {
                        pictures.put(id, source.texture(id));
                    }
                }
            }
            SwingUtilities.invokeLater(() -> {
                if (mine == generation) {
                    lastModel = model;
                    view.show(model, pictures);
                    note.setText(model.problems().isEmpty() ? " " : model.problems().getFirst());
                }
            });
        });
        return parsed;
    }

    private static final class View extends JComponent {
        private ModelPreview.Model model;
        private Map<String, BufferedImage> pictures = Map.of();
        private double yaw = -45;
        private double pitch = 28;
        private double zoom = 1;
        private int lastX;
        private int lastY;
        private static final BufferedImage MISSING = missing();

        View() {
            setPreferredSize(new Dimension(300, 280));
            MouseAdapter mouse = new MouseAdapter() {
                @Override
                public void mousePressed(MouseEvent e) {
                    lastX = e.getX();
                    lastY = e.getY();
                }

                @Override
                public void mouseDragged(MouseEvent e) {
                    yaw += (e.getX() - lastX) * 0.8;
                    pitch = Math.clamp(pitch + (e.getY() - lastY) * 0.8, -89, 89);
                    lastX = e.getX();
                    lastY = e.getY();
                    repaint();
                }

                @Override
                public void mouseWheelMoved(java.awt.event.MouseWheelEvent e) {
                    zoom = Math.clamp(zoom * (e.getWheelRotation() < 0 ? 1.1 : 0.9), 0.3, 6);
                    repaint();
                }
            };
            addMouseListener(mouse);
            addMouseMotionListener(mouse);
            addMouseWheelListener(mouse);
        }

        void look(double newYaw, double newPitch) {
            yaw = newYaw;
            pitch = newPitch;
            zoom = 1;
            repaint();
        }

        void show(ModelPreview.Model next, Map<String, BufferedImage> nextPictures) {
            model = next;
            pictures = nextPictures;
            repaint();
        }

        private static BufferedImage missing() {
            BufferedImage image = new BufferedImage(2, 2, BufferedImage.TYPE_INT_ARGB);
            image.setRGB(0, 0, 0xFFF800F8);
            image.setRGB(1, 1, 0xFFF800F8);
            image.setRGB(1, 0, 0xFF000000);
            image.setRGB(0, 1, 0xFF000000);
            return image;
        }

        private record Quad(double[][] points, double depth, FaceView face, Face which) {
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setColor(new Color(0x14161A));
            g2.fillRect(0, 0, getWidth(), getHeight());
            g2.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            if (model == null) {
                g2.dispose();
                return;
            }
            if (model.flat()) {
                paintFlat(g2);
                g2.dispose();
                return;
            }
            if (model.elements().isEmpty()) {
                g2.setColor(Color.GRAY);
                g2.drawString("This model has no elements (it only sets values for its children).", 12, 24);
                g2.dispose();
                return;
            }
            double scale = Math.min(getWidth(), getHeight()) / 26.0 * zoom;
            double cx = getWidth() / 2.0;
            double cy = getHeight() / 2.0;
            double yawR = Math.toRadians(yaw);
            double pitchR = Math.toRadians(pitch);
            List<Quad> quads = new ArrayList<>();
            for (var element : model.elements()) {
                for (var entry : element.faces().entrySet()) {
                    double[][] corners = corners(entry.getKey(), element.from(), element.to());
                    double[][] projected = new double[4][3];
                    for (int i = 0; i < 4; i++) {
                        double[] p = {corners[i][0] - 8, corners[i][1] - 8, corners[i][2] - 8};
                        if (element.angle() != 0) {
                            p = rotate(p, element.axis(), Math.toRadians(element.angle()),
                                    new double[]{element.origin()[0] - 8, element.origin()[1] - 8, element.origin()[2] - 8});
                        }
                        projected[i] = view(p, yawR, pitchR);
                    }
                    double[] normal = cross(projected);
                    if (normal[2] >= 0) {
                        continue;
                    }
                    double depth = (projected[0][2] + projected[1][2] + projected[2][2] + projected[3][2]) / 4;
                    double[][] screen = new double[4][2];
                    for (int i = 0; i < 4; i++) {
                        screen[i][0] = cx + projected[i][0] * scale;
                        screen[i][1] = cy - projected[i][1] * scale;
                    }
                    quads.add(new Quad(screen, depth, entry.getValue(), entry.getKey()));
                }
            }
            quads.sort((a, b) -> Double.compare(a.depth(), b.depth()));
            for (Quad quad : quads) {
                paintQuad(g2, quad);
            }
            g2.dispose();
        }

        private void paintFlat(Graphics2D g2) {
            int size = Math.min(getWidth(), getHeight()) - 40;
            int x = (getWidth() - size) / 2;
            int y = (getHeight() - size) / 2;
            boolean any = false;
            for (int layer = 0; layer < 5; layer++) {
                String id = ModelPreview.resolve("#layer" + layer, model.textures());
                if (id == null) {
                    continue;
                }
                BufferedImage image = pictures.get(id);
                g2.drawImage(image == null ? MISSING : image, x, y, size, size, null);
                any = true;
            }
            if (!any) {
                g2.setColor(Color.GRAY);
                g2.drawString("No layer0 texture is set.", 12, 24);
            }
        }

        private void paintQuad(Graphics2D g2, Quad quad) {
            FaceView face = quad.face();
            BufferedImage image = face.texture() == null ? MISSING : pictures.get(face.texture());
            if (image == null) {
                image = MISSING;
            }
            double[][] s = quad.points();
            int k = ((face.rotation() / 90) % 4 + 4) % 4;
            double[] p0 = s[k % 4];
            double[] p1 = s[(1 + k) % 4];
            double[] p3 = s[(3 + k) % 4];
            double u1 = face.uv()[0];
            double v1 = face.uv()[1];
            double du = face.uv()[2] - u1;
            double dv = face.uv()[3] - v1;
            if (du == 0 || dv == 0) {
                return;
            }
            double dxx = (p1[0] - p0[0]) / du;
            double dxy = (p1[1] - p0[1]) / du;
            double dyx = (p3[0] - p0[0]) / dv;
            double dyy = (p3[1] - p0[1]) / dv;
            int w = image.getWidth();
            int h = Math.min(image.getHeight(), w);
            AffineTransform t = new AffineTransform(dxx * 16 / w, dxy * 16 / w, dyx * 16 / h, dyy * 16 / h,
                    p0[0] - u1 * dxx - v1 * dyx, p0[1] - u1 * dxy - v1 * dyy);
            Path2D outline = new Path2D.Double();
            outline.moveTo(s[0][0], s[0][1]);
            for (int i = 1; i < 4; i++) {
                outline.lineTo(s[i][0], s[i][1]);
            }
            outline.closePath();
            Shape oldClip = g2.getClip();
            g2.clip(outline);
            g2.drawImage(image.getSubimage(0, 0, w, h), t, null);
            g2.setClip(oldClip);
            float shade = switch (quad.which()) {
                case UP -> 0f;
                case NORTH, SOUTH -> 0.22f;
                case EAST, WEST -> 0.34f;
                case DOWN -> 0.5f;
            };
            if (shade > 0) {
                g2.setColor(new Color(0, 0, 0, (int) (shade * 255)));
                g2.fill(outline);
            }
            g2.setColor(new Color(255, 255, 255, 40));
            g2.draw(outline);
        }

        private static double[] cross(double[][] p) {
            double ax = p[1][0] - p[0][0];
            double ay = p[1][1] - p[0][1];
            double bx = p[3][0] - p[0][0];
            double by = p[3][1] - p[0][1];
            // The face's corners run clockwise seen from outside, so the screen-space turn tells which way it faces.
            return new double[]{0, 0, ax * by - ay * bx};
        }

        /** The four corners (top-left, top-right, bottom-right, bottom-left, as seen from outside) of one face. */
        private static double[][] corners(Face face, double[] a, double[] b) {
            double x1 = a[0];
            double y1 = a[1];
            double z1 = a[2];
            double x2 = b[0];
            double y2 = b[1];
            double z2 = b[2];
            return switch (face) {
                case NORTH -> new double[][]{{x2, y2, z1}, {x1, y2, z1}, {x1, y1, z1}, {x2, y1, z1}};
                case SOUTH -> new double[][]{{x1, y2, z2}, {x2, y2, z2}, {x2, y1, z2}, {x1, y1, z2}};
                case EAST -> new double[][]{{x2, y2, z2}, {x2, y2, z1}, {x2, y1, z1}, {x2, y1, z2}};
                case WEST -> new double[][]{{x1, y2, z1}, {x1, y2, z2}, {x1, y1, z2}, {x1, y1, z1}};
                case UP -> new double[][]{{x1, y2, z1}, {x2, y2, z1}, {x2, y2, z2}, {x1, y2, z2}};
                case DOWN -> new double[][]{{x1, y1, z2}, {x2, y1, z2}, {x2, y1, z1}, {x1, y1, z1}};
            };
        }

        private static double[] view(double[] p, double yaw, double pitch) {
            double x1 = p[0] * Math.cos(yaw) + p[2] * Math.sin(yaw);
            double z1 = -p[0] * Math.sin(yaw) + p[2] * Math.cos(yaw);
            double y2 = p[1] * Math.cos(pitch) - z1 * Math.sin(pitch);
            double z2 = p[1] * Math.sin(pitch) + z1 * Math.cos(pitch);
            return new double[]{x1, y2, z2};
        }

        private static double[] rotate(double[] p, char axis, double angle, double[] origin) {
            double x = p[0] - origin[0];
            double y = p[1] - origin[1];
            double z = p[2] - origin[2];
            double c = Math.cos(angle);
            double s = Math.sin(angle);
            return switch (axis) {
                case 'x' -> new double[]{x + origin[0], y * c - z * s + origin[1], y * s + z * c + origin[2]};
                case 'z' -> new double[]{x * c - y * s + origin[0], x * s + y * c + origin[1], z + origin[2]};
                default -> new double[]{x * c + z * s + origin[0], y + origin[1], -x * s + z * c + origin[2]};
            };
        }
    }
}
