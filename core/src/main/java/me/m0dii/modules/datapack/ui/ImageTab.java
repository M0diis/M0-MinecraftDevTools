package me.m0dii.modules.datapack.ui;

import me.m0dii.modules.datapack.PackWorkspace;

import javax.imageio.ImageIO;
import javax.swing.*;
import java.awt.*;
import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.event.MouseWheelEvent;
import java.awt.geom.AffineTransform;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.function.Consumer;

/**
 * A pixel editor for textures: pencil, eraser, fill, picker, line, rectangle, mirrored drawing, undo, flips and
 * rotation, a palette taken from the image, and a tiled preview so seams show.
 */
final class ImageTab extends JPanel implements FileTab, Undoable {
    private enum Tool {
        PENCIL("Pencil"), ERASER("Eraser"), FILL("Fill"), PICKER("Picker"), LINE("Line"), RECT("Rectangle");

        final String label;

        Tool(String label) {
            this.label = label;
        }
    }

    private static final int UNDO_LIMIT = 60;

    private final PackWorkspace workspace;
    private Path file;
    private long modified;
    private final Consumer<ImageTab> changed;
    private BufferedImage image;
    private final Deque<BufferedImage> undo = new ArrayDeque<>();
    private final Deque<BufferedImage> redo = new ArrayDeque<>();
    private boolean dirty;
    private Tool tool = Tool.PENCIL;
    private Color color = new Color(0xFF55B860, true);
    private boolean mirrorX;
    private boolean mirrorY;
    private int zoom = 16;
    private final Canvas canvas = new Canvas();
    private final DefaultListModel<Integer> paletteModel = new DefaultListModel<>();
    private final JList<Integer> palette = new JList<>(paletteModel) {
        @Override
        public String getToolTipText(MouseEvent e) {
            int index = locationToIndex(e.getPoint());
            return index < 0 || !getCellBounds(index, index).contains(e.getPoint()) ? null
                    : hexOf(new Color(paletteModel.get(index), true));
        }
    };
    private int lastX = -1;
    private int lastY = -1;
    private boolean lineHint;
    private final JButton swatch = new JButton(" ");
    private final JTextField hex = new JTextField(8);
    private final JLabel info = new JLabel(" ");
    private final Preview preview = new Preview();

    ImageTab(PackWorkspace workspace, Path file, Consumer<ImageTab> changed) throws IOException {
        super(new BorderLayout());
        this.workspace = workspace;
        this.file = file;
        this.modified = EditorTab.modifiedTime(file);
        this.changed = changed;
        this.image = argb(readImage(file));
        this.saved = pixels();
        zoom = Math.clamp(256 / Math.max(image.getWidth(), image.getHeight()), 2, 32);

        add(toolbar(), BorderLayout.NORTH);
        JScrollPane scroll = new JScrollPane(canvas);
        scroll.getViewport().setBackground(new Color(0x14161A));
        JPanel side = new JPanel(new BorderLayout());
        side.setBorder(BorderFactory.createEmptyBorder(6, 6, 6, 6));
        if (me.m0dii.modules.datapack.Colormap.isColormap(file.toString())) {
            JPanel top = new JPanel();
            top.setLayout(new BoxLayout(top, BoxLayout.Y_AXIS));
            top.add(preview);
            top.add(colormapProbe());
            side.add(top, BorderLayout.NORTH);
        } else {
            side.add(preview, BorderLayout.NORTH);
        }
        // The title border lives on the scroll pane: a border on a wrapping JList skews its height and the top row can't be scrolled back to.
        palette.setBorder(BorderFactory.createEmptyBorder());
        palette.setLayoutOrientation(JList.HORIZONTAL_WRAP);
        palette.setVisibleRowCount(-1);
        palette.setFixedCellWidth(24);
        palette.setFixedCellHeight(24);
        palette.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        palette.setOpaque(false);
        palette.setCellRenderer((list, value, index, selected, focus) -> new JComponent() {
            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setColor(new Color(value, true));
                g2.fillOval(3, 3, 18, 18);
                g2.setColor(selected ? Color.WHITE : new Color(0, 0, 0, 90));
                g2.setStroke(new BasicStroke(selected ? 2f : 1f));
                g2.drawOval(3, 3, 18, 18);
                g2.dispose();
            }
        });
        palette.addMouseListener(new MouseAdapter() {
            @Override
            public void mousePressed(MouseEvent e) {
                int index = palette.locationToIndex(e.getPoint());
                if (index >= 0 && palette.getCellBounds(index, index).contains(e.getPoint())) {
                    color = new Color(paletteModel.get(index), true);
                    refreshColour();
                }
            }
        });
        ToolTipManager.sharedInstance().registerComponent(palette);
        JScrollPane paletteScroll = new JScrollPane(palette, ScrollPaneConstants.VERTICAL_SCROLLBAR_AS_NEEDED,
                ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        paletteScroll.setBorder(BorderFactory.createTitledBorder("Colours in this image"));
        side.add(paletteScroll, BorderLayout.CENTER);
        JSplitPane split = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, scroll, side);
        split.setResizeWeight(1.0);
        split.setDividerLocation(0.72);
        SplitMemory.remember(split, "image.palette");
        add(split, BorderLayout.CENTER);
        add(info, BorderLayout.SOUTH);
        info.setBorder(BorderFactory.createEmptyBorder(2, 8, 2, 8));
        refreshColour();
        refreshAll();
    }

    private BufferedImage readImage(Path from) throws IOException {
        BufferedImage read = ImageIO.read(new ByteArrayInputStream(workspace.readBytes(from)));
        if (read == null) {
            throw new IOException("Not a PNG image.");
        }
        return read;
    }

    /** For colour maps: pick a biome or type its temperature and downfall to see the colour the game reads, and where. */
    private JComponent colormapProbe() {
        JPanel panel = new JPanel(new GridBagLayout());
        panel.setBorder(BorderFactory.createTitledBorder("Biome colour"));
        JComboBox<String> biomes = new JComboBox<>();
        biomes.addItem("Custom");
        me.m0dii.modules.datapack.Colormap.BIOMES.forEach(b -> biomes.addItem(b.name()));
        JSpinner temperature = new JSpinner(new SpinnerNumberModel(0.8, 0.0, 2.0, 0.05));
        JSpinner downfall = new JSpinner(new SpinnerNumberModel(0.4, 0.0, 1.0, 0.05));
        JLabel result = new JLabel(" ");
        JPanel chip = new JPanel();
        chip.setPreferredSize(new Dimension(40, 24));
        Runnable update = () -> {
            double t = ((Number) temperature.getValue()).doubleValue();
            double d = ((Number) downfall.getValue()).doubleValue();
            int[] at = me.m0dii.modules.datapack.Colormap.pixel(image, t, d);
            int rgb = me.m0dii.modules.datapack.Colormap.lookup(image, t, d);
            chip.setBackground(new Color(rgb));
            result.setText(String.format("#%06X  at pixel %d, %d", rgb, at[0], at[1]));
            canvas.probe = at;
            canvas.repaint();
        };
        biomes.addActionListener(e -> {
            int index = biomes.getSelectedIndex() - 1;
            if (index >= 0) {
                var biome = me.m0dii.modules.datapack.Colormap.BIOMES.get(index);
                temperature.setValue(biome.temperature());
                downfall.setValue(biome.downfall());
            }
        });
        temperature.addChangeListener(e -> update.run());
        downfall.addChangeListener(e -> update.run());
        GridBagConstraints c = new GridBagConstraints();
        c.insets = new Insets(2, 4, 2, 4);
        c.anchor = GridBagConstraints.WEST;
        c.gridx = 0;
        c.gridy = 0;
        panel.add(new JLabel("Biome"), c);
        c.gridx = 1;
        panel.add(biomes, c);
        c.gridx = 0;
        c.gridy = 1;
        panel.add(new JLabel("Temperature"), c);
        c.gridx = 1;
        panel.add(temperature, c);
        c.gridx = 0;
        c.gridy = 2;
        panel.add(new JLabel("Downfall"), c);
        c.gridx = 1;
        panel.add(downfall, c);
        c.gridx = 0;
        c.gridy = 3;
        panel.add(chip, c);
        c.gridx = 1;
        panel.add(result, c);
        update.run();
        return panel;
    }

    // ---- FileTab ----

    @Override
    public Path file() {
        return file;
    }

    @Override
    public boolean dirty() {
        return dirty;
    }

    @Override
    public byte[] content() throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(image, "png", out);
        return out.toByteArray();
    }

    @Override
    public void moved(Path to) {
        file = to;
        changed.accept(this);
    }

    @Override
    public long modified() {
        return modified;
    }

    @Override
    public void reload() throws IOException {
        long time = EditorTab.modifiedTime(file);
        image = argb(readImage(file));
        saved = pixels();
        undo.clear();
        redo.clear();
        dirty = false;
        refreshAll();
        modified = time;
        changed.accept(this);
    }

    @Override
    public void save() throws IOException {
        workspace.writeBytes(file, content());
        modified = EditorTab.modifiedTime(file);
        saved = pixels();
        dirty = false;
        changed.accept(this);
    }

    @Override
    public JComponent component() {
        return this;
    }

    // ---- editing ----

    private static BufferedImage argb(BufferedImage source) {
        BufferedImage copy = new BufferedImage(source.getWidth(), source.getHeight(), BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = copy.createGraphics();
        g.drawImage(source, 0, 0, null);
        g.dispose();
        return copy;
    }

    private void remember() {
        undo.push(argb(image));
        while (undo.size() > UNDO_LIMIT) {
            undo.removeLast();
        }
        redo.clear();
    }

    /** The picture as it is now, saved or not. */
    BufferedImage current() {
        return image;
    }

    @Override
    public void undoEdit() {
        step(undo, redo);
    }

    @Override
    public void redoEdit() {
        step(redo, undo);
    }

    private void step(Deque<BufferedImage> from, Deque<BufferedImage> to) {
        if (from.isEmpty()) {
            return;
        }
        to.push(argb(image));
        image = from.pop();
        edited();
    }

    private int[] saved;

    private int[] pixels() {
        return image.getRGB(0, 0, image.getWidth(), image.getHeight(), null, 0, image.getWidth());
    }

    private void edited() {
        // Only a real difference from the saved picture counts: clicking empty space or undoing back to the start is not a change.
        dirty = saved == null || image.getWidth() * image.getHeight() != saved.length || !java.util.Arrays.equals(pixels(), saved);
        changed.accept(this);
        refreshAll();
    }

    private int cellX(int px) {
        return Math.floorDiv(px - canvas.originX(), zoom);
    }

    private int cellY(int py) {
        return Math.floorDiv(py - canvas.originY(), zoom);
    }

    private void setZoom(int z) {
        zoom = Math.clamp(z, 1, 64);
        refreshAll();
    }

    private void refreshAll() {
        canvas.setPreferredSize(new Dimension(image.getWidth() * zoom + 2, image.getHeight() * zoom + 2));
        canvas.revalidate();
        canvas.repaint();
        preview.repaint();
        Set<Integer> colours = new LinkedHashSet<>();
        for (int y = 0; y < image.getHeight() && colours.size() < 160; y++) {
            for (int x = 0; x < image.getWidth() && colours.size() < 160; x++) {
                int argb = image.getRGB(x, y);
                if ((argb >>> 24) != 0) {
                    colours.add(argb);
                }
            }
        }
        paletteModel.clear();
        for (int argb : colours) {
            paletteModel.addElement(argb);
        }
        info.setText(image.getWidth() + " × " + image.getHeight() + " px   zoom " + zoom + "×");
    }

    private static String hexOf(Color c) {
        return String.format("#%02X%02X%02X%02X", c.getRed(), c.getGreen(), c.getBlue(), c.getAlpha());
    }

    private void refreshColour() {
        swatch.setBackground(color);
        hex.setText(hexOf(color));
    }

    private JToolBar toolbar() {
        JToolBar bar = new JToolBar();
        bar.setFloatable(false);
        ButtonGroup group = new ButtonGroup();
        for (Tool t : Tool.values()) {
            JToggleButton button = new JToggleButton(t.label, t == tool);
            button.setFocusable(false);
            button.addActionListener(e -> tool = t);
            group.add(button);
            bar.add(button);
        }
        bar.addSeparator();
        action(bar, "Zoom −", () -> setZoom(zoom - Math.max(1, zoom / 4)));
        action(bar, "Zoom +", () -> setZoom(zoom + Math.max(1, zoom / 4)));
        bar.addSeparator();
        swatch.setPreferredSize(new Dimension(36, 24));
        swatch.setToolTipText("Pick a colour");
        swatch.addActionListener(e -> {
            Color picked = JColorChooser.showDialog(this, "Colour", color);
            if (picked != null) {
                color = new Color(picked.getRed(), picked.getGreen(), picked.getBlue(), color.getAlpha());
                refreshColour();
            }
        });
        bar.add(swatch);
        hex.setToolTipText("#RRGGBB or #RRGGBBAA, then Enter");
        hex.setMaximumSize(hex.getPreferredSize());
        hex.addActionListener(e -> {
            try {
                String text = hex.getText().strip().replace("#", "");
                long value = Long.parseLong(text, 16);
                color = text.length() <= 6 ? new Color((int) value) : new Color((int) (value >> 8 & 0xFFFFFF) | (int) ((value & 0xFF) << 24), true);
                refreshColour();
            } catch (NumberFormatException ex) {
                refreshColour();
            }
        });
        bar.add(hex);
        bar.addSeparator();
        JToggleButton mx = new JToggleButton("Mirror ↔");
        mx.setFocusable(false);
        mx.addActionListener(e -> mirrorX = mx.isSelected());
        JToggleButton my = new JToggleButton("Mirror ↕");
        my.setFocusable(false);
        my.addActionListener(e -> mirrorY = my.isSelected());
        bar.add(mx);
        bar.add(my);
        bar.addSeparator();
        action(bar, "Undo", () -> step(undo, redo));
        action(bar, "Redo", () -> step(redo, undo));
        action(bar, "Flip ↔", () -> transform(AffineTransform.getScaleInstance(-1, 1), false));
        action(bar, "Flip ↕", () -> transform(AffineTransform.getScaleInstance(1, -1), false));
        action(bar, "Rotate", () -> transform(null, true));
        action(bar, "Canvas size…", this::resize);
        action(bar, "Clear", () -> {
            remember();
            image = new BufferedImage(image.getWidth(), image.getHeight(), BufferedImage.TYPE_INT_ARGB);
            edited();
        });
        return bar;
    }

    private void action(JToolBar bar, String label, Runnable run) {
        JButton button = new JButton(label);
        button.setFocusable(false);
        button.putClientProperty("JButton.buttonType", "toolBarButton");
        button.addActionListener(e -> run.run());
        bar.add(button);
    }

    private void transform(AffineTransform flip, boolean rotate) {
        remember();
        int w = image.getWidth();
        int h = image.getHeight();
        BufferedImage out = new BufferedImage(rotate ? h : w, rotate ? w : h, BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                int argb = image.getRGB(x, y);
                if (rotate) {
                    out.setRGB(h - 1 - y, x, argb);
                } else {
                    out.setRGB(flip.getScaleX() < 0 ? w - 1 - x : x, flip.getScaleY() < 0 ? h - 1 - y : y, argb);
                }
            }
        }
        image = out;
        edited();
    }

    private void resize() {
        JTextField width = new JTextField(String.valueOf(image.getWidth()), 6);
        JTextField height = new JTextField(String.valueOf(image.getHeight()), 6);
        Object[] form = {"Width", width, "Height", height, "Pixels outside the new size are cut; new ones are empty."};
        if (JOptionPane.showConfirmDialog(this, form, "Canvas size", JOptionPane.OK_CANCEL_OPTION) != JOptionPane.OK_OPTION) {
            return;
        }
        try {
            int w = Integer.parseInt(width.getText().strip());
            int h = Integer.parseInt(height.getText().strip());
            if (w < 1 || h < 1 || w > 1024 || h > 1024) {
                throw new NumberFormatException();
            }
            remember();
            BufferedImage out = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
            Graphics2D g = out.createGraphics();
            g.drawImage(image, 0, 0, null);
            g.dispose();
            image = out;
            zoom = Math.clamp(256 / Math.max(w, h), 2, 32);
            edited();
        } catch (NumberFormatException e) {
            JOptionPane.showMessageDialog(this, "Sizes are whole numbers from 1 to 1024.");
        }
    }

    private void put(int x, int y, int argb) {
        if (x >= 0 && y >= 0 && x < image.getWidth() && y < image.getHeight()) {
            image.setRGB(x, y, argb);
        }
    }

    /** Draws a pixel and its mirror images. */
    private void plot(int x, int y, int argb) {
        put(x, y, argb);
        int mx = image.getWidth() - 1 - x;
        int my = image.getHeight() - 1 - y;
        if (mirrorX) {
            put(mx, y, argb);
        }
        if (mirrorY) {
            put(x, my, argb);
        }
        if (mirrorX && mirrorY) {
            put(mx, my, argb);
        }
    }

    private void line(int x0, int y0, int x1, int y1, int argb) {
        int dx = Math.abs(x1 - x0);
        int dy = -Math.abs(y1 - y0);
        int sx = x0 < x1 ? 1 : -1;
        int sy = y0 < y1 ? 1 : -1;
        int err = dx + dy;
        while (true) {
            plot(x0, y0, argb);
            if (x0 == x1 && y0 == y1) {
                return;
            }
            int e2 = 2 * err;
            if (e2 >= dy) {
                err += dy;
                x0 += sx;
            }
            if (e2 <= dx) {
                err += dx;
                y0 += sy;
            }
        }
    }

    private void fill(int x, int y, int argb) {
        if (x < 0 || y < 0 || x >= image.getWidth() || y >= image.getHeight()) {
            return;
        }
        int target = image.getRGB(x, y);
        if (target == argb) {
            return;
        }
        Deque<int[]> stack = new ArrayDeque<>();
        stack.push(new int[]{x, y});
        while (!stack.isEmpty()) {
            int[] p = stack.pop();
            if (p[0] < 0 || p[1] < 0 || p[0] >= image.getWidth() || p[1] >= image.getHeight()
                    || image.getRGB(p[0], p[1]) != target) {
                continue;
            }
            plot(p[0], p[1], argb);
            stack.push(new int[]{p[0] + 1, p[1]});
            stack.push(new int[]{p[0] - 1, p[1]});
            stack.push(new int[]{p[0], p[1] + 1});
            stack.push(new int[]{p[0], p[1] - 1});
        }
    }

    private final class Canvas extends JComponent implements Scrollable {
        /** Where the picture starts: centred when the pane is bigger than it. */
        int originX() {
            return Math.max(0, (getWidth() - image.getWidth() * zoom) / 2);
        }

        int originY() {
            return Math.max(0, (getHeight() - image.getHeight() * zoom) / 2);
        }

        @Override
        public Dimension getPreferredScrollableViewportSize() {
            return getPreferredSize();
        }

        @Override
        public int getScrollableUnitIncrement(Rectangle r, int o, int d) {
            return 16;
        }

        @Override
        public int getScrollableBlockIncrement(Rectangle r, int o, int d) {
            return o == SwingConstants.VERTICAL ? r.height : r.width;
        }

        @Override
        public boolean getScrollableTracksViewportWidth() {
            return getParent() instanceof JViewport v && v.getWidth() > getPreferredSize().width;
        }

        @Override
        public boolean getScrollableTracksViewportHeight() {
            return getParent() instanceof JViewport v && v.getHeight() > getPreferredSize().height;
        }

        private int startX;
        private int startY;
        private int hoverX = -1;
        private int hoverY = -1;
        private BufferedImage before;
        private boolean secondary;
        int[] probe;

        Canvas() {
            MouseAdapter mouse = new MouseAdapter() {
                @Override
                public void mousePressed(MouseEvent e) {
                    int x = cellX(e.getX());
                    int y = cellY(e.getY());
                    secondary = SwingUtilities.isRightMouseButton(e);
                    int paint = secondary ? 0 : color.getRGB();
                    if (tool == Tool.PICKER) {
                        if (x >= 0 && y >= 0 && x < image.getWidth() && y < image.getHeight()) {
                            color = new Color(image.getRGB(x, y), true);
                            refreshColour();
                        }
                        return;
                    }
                    remember();
                    boolean joined = (e.isShiftDown() || e.isControlDown()) && lastX >= 0
                            && (tool == Tool.PENCIL || tool == Tool.ERASER);
                    int fromX = joined ? lastX : x;
                    int fromY = joined ? lastY : y;
                    startX = x;
                    startY = y;
                    before = argb(image);
                    lastX = x;
                    lastY = y;
                    switch (tool) {
                        case PENCIL -> {
                            if (joined) {
                                line(fromX, fromY, x, y, paint);
                            } else {
                                plot(x, y, paint);
                            }
                        }
                        case ERASER -> {
                            if (joined) {
                                line(fromX, fromY, x, y, 0);
                            } else {
                                plot(x, y, 0);
                            }
                        }
                        case FILL -> fill(x, y, paint);
                        default -> {
                        }
                    }
                    edited();
                }

                @Override
                public void mouseDragged(MouseEvent e) {
                    int x = cellX(e.getX());
                    int y = cellY(e.getY());
                    hoverX = x;
                    hoverY = y;
                    int paint = secondary ? 0 : color.getRGB();
                    lastX = x;
                    lastY = y;
                    switch (tool) {
                        case PENCIL -> {
                            line(startX, startY, x, y, paint);
                            startX = x;
                            startY = y;
                        }
                        case ERASER -> {
                            line(startX, startY, x, y, 0);
                            startX = x;
                            startY = y;
                        }
                        case LINE, RECT -> {
                            image = argb(before);
                            if (tool == Tool.LINE) {
                                line(startX, startY, x, y, paint);
                            } else {
                                line(startX, startY, x, startY, paint);
                                line(x, startY, x, y, paint);
                                line(x, y, startX, y, paint);
                                line(startX, y, startX, startY, paint);
                            }
                        }
                        default -> {
                            return;
                        }
                    }
                    edited();
                }

                @Override
                public void mouseMoved(MouseEvent e) {
                    hoverX = cellX(e.getX());
                    hoverY = cellY(e.getY());
                    lineHint = (e.isShiftDown() || e.isControlDown()) && lastX >= 0
                            && (tool == Tool.PENCIL || tool == Tool.ERASER);
                    if (hoverX < image.getWidth() && hoverY < image.getHeight()) {
                        info.setText(hoverX + ", " + hoverY + "   " + hexOf(new Color(image.getRGB(hoverX, hoverY), true))
                                + "   zoom " + zoom + "×");
                    }
                    repaint();
                }

                @Override
                public void mouseWheelMoved(MouseWheelEvent e) {
                    if (e.isControlDown()) {
                        setZoom(zoom + (e.getWheelRotation() < 0 ? Math.max(1, zoom / 4) : -Math.max(1, zoom / 4)));
                    } else {
                        getParent().dispatchEvent(SwingUtilities.convertMouseEvent(Canvas.this, e, getParent()));
                    }
                }
            };
            addMouseListener(mouse);
            addMouseMotionListener(mouse);
            addMouseWheelListener(mouse);
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.translate(originX(), originY());
            int w = image.getWidth() * zoom;
            int h = image.getHeight() * zoom;
            int cell = Math.max(4, zoom / 2);
            for (int y = 0; y < h; y += cell) {
                for (int x = 0; x < w; x += cell) {
                    g2.setColor(((x / cell + y / cell) & 1) == 0 ? new Color(0x2B2E36) : new Color(0x22252B));
                    g2.fillRect(x, y, Math.min(cell, w - x), Math.min(cell, h - y));
                }
            }
            g2.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
            g2.drawImage(image, 0, 0, w, h, null);
            if (zoom >= 8) {
                g2.setColor(new Color(255, 255, 255, 28));
                for (int x = 0; x <= w; x += zoom) {
                    g2.drawLine(x, 0, x, h);
                }
                for (int y = 0; y <= h; y += zoom) {
                    g2.drawLine(0, y, w, y);
                }
            }
            if (lineHint && hoverX >= 0 && lastX >= 0) {
                // Shift or Ctrl held: show the line a click would draw from the last pixel.
                g2.setColor(new Color(255, 255, 255, 170));
                g2.setStroke(new BasicStroke(2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND, 1f, new float[]{5f, 4f}, 0f));
                g2.drawLine(lastX * zoom + zoom / 2, lastY * zoom + zoom / 2, hoverX * zoom + zoom / 2, hoverY * zoom + zoom / 2);
            }
            if (probe != null) {
                g2.setColor(Color.WHITE);
                g2.setStroke(new BasicStroke(2f));
                g2.drawOval(probe[0] * zoom - 3, probe[1] * zoom - 3, zoom + 6, zoom + 6);
            }
            if (hoverX >= 0 && hoverY >= 0 && hoverX < image.getWidth() && hoverY < image.getHeight()) {
                g2.setColor(EditorTheme.ACCENT);
                g2.drawRect(hoverX * zoom, hoverY * zoom, zoom - 1, zoom - 1);
            }
            g2.dispose();
        }
    }

    /** The image at its own size and tiled three by three, the way a block texture repeats. */
    private final class Preview extends JComponent {
        Preview() {
            setPreferredSize(new Dimension(190, 210));
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
            g2.setColor(new Color(0x14161A));
            g2.fillRect(0, 0, getWidth(), getHeight());
            int tile = Math.max(1, 150 / (3 * Math.max(image.getWidth(), image.getHeight())));
            int size = Math.max(image.getWidth(), image.getHeight());
            int cellW = image.getWidth() * Math.max(1, 56 / size);
            int cellH = image.getHeight() * Math.max(1, 56 / size);
            for (int ty = 0; ty < 3; ty++) {
                for (int tx = 0; tx < 3; tx++) {
                    g2.drawImage(image, 8 + tx * cellW, 8 + ty * cellH, cellW, cellH, null);
                }
            }
            g2.drawImage(image, 8, 24 + 3 * cellH, image.getWidth(), image.getHeight(), null);
            g2.setColor(Color.GRAY);
            g2.drawString("Tiled 3×3 and actual size", 8, 18 + 3 * cellH + image.getHeight() + 24);
            g2.dispose();
        }
    }
}
