package me.m0dii.modules.datapack.ui;

import me.m0dii.modules.datapack.DatapackGame;
import me.m0dii.modules.datapack.glyph.GlyphCommands;
import me.m0dii.modules.datapack.glyph.GlyphFont;
import me.m0dii.modules.datapack.glyph.GlyphRenderer;
import me.m0dii.modules.datapack.glyph.SpaceMath;

import javax.swing.*;
import java.awt.*;
import java.awt.datatransfer.DataFlavor;
import java.awt.datatransfer.StringSelection;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.image.BufferedImage;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * Edits a resource pack font: every glyph as a picture you can click, buttons to add a picture or a whole sheet (it
 * hands out the code points), the standard negative space, a preview of any text in this font, and ready-made
 * commands to show a glyph in the sidebar, the TAB list, a boss bar, the action bar and more.
 */
final class FontFormPanel extends JPanel implements FormView {
    private final AssetSource assets;
    private final DatapackGame game;
    private final String fontId;
    private final Consumer<String> changed;
    private GlyphFont font = GlyphFont.empty();
    private final GlyphMap map = new GlyphMap();
    private final JLabel info = new JLabel("Click a glyph to use it.");
    private final JTextField sample = new JTextField("\\uE000 \\uE001");
    private final PreviewStrip preview = new PreviewStrip();
    private final JComboBox<GlyphCommands.Recipe> place = new JComboBox<>();
    private final JSpinner shift = new JSpinner(new SpinnerNumberModel(0, -512, 512, 1));
    private final JTextArea commands = new JTextArea(6, 40);
    private final JLabel status = new JLabel(" ");
    private int selected = -1;
    private int generation;

    FontFormPanel(AssetSource assets, DatapackGame game, String fontId, Consumer<String> changed,
                  java.util.function.BiConsumer<String, Integer> toDialog) {
        super(new BorderLayout(0, 6));
        this.assets = assets;
        this.game = game;
        this.fontId = fontId;
        this.changed = changed;
        setBorder(BorderFactory.createEmptyBorder(6, 6, 6, 6));

        JToolBar bar = new JToolBar();
        bar.setFloatable(false);
        bar.add(tool("Add picture…", "Add one texture as a glyph", this::addPicture));
        bar.add(tool("Add sheet…", "Cut a texture into a grid of glyphs", this::addSheet));
        bar.add(tool("Negative space", "Adds characters that move text left and right by any number of pixels", () -> {
            font.addNegativeSpace();
            publish();
        }));
        bar.addSeparator();
        bar.add(info);
        add(bar, BorderLayout.NORTH);

        JScrollPane mapScroll = new JScrollPane(map);
        mapScroll.getViewport().setBackground(new Color(0x14161A));
        mapScroll.setBorder(BorderFactory.createTitledBorder("Glyphs in this font"));

        JPanel previewBox = new JPanel(new BorderLayout(0, 4));
        previewBox.setBorder(BorderFactory.createTitledBorder("Preview (type text; \\uE000 works too)"));
        previewBox.add(sample, BorderLayout.NORTH);
        previewBox.add(new JScrollPane(preview, ScrollPaneConstants.VERTICAL_SCROLLBAR_AS_NEEDED, ScrollPaneConstants.HORIZONTAL_SCROLLBAR_AS_NEEDED), BorderLayout.CENTER);
        sample.getDocument().addDocumentListener(new Listener(this::refreshPreview));

        JPanel use = new JPanel(new BorderLayout(0, 4));
        use.setBorder(BorderFactory.createTitledBorder("Use the selected glyph"));
        JPanel pick = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        pick.add(new JLabel("Where"));
        pick.add(place);
        pick.add(new JLabel("Move"));
        pick.add(shift);
        pick.add(new JLabel("px"));
        use.add(pick, BorderLayout.NORTH);
        commands.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 12));
        commands.setLineWrap(true);
        commands.setEditable(false);
        use.add(new JScrollPane(commands), BorderLayout.CENTER);
        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        JButton run = new JButton("Run", Icons.of(Icons.Name.RUN));
        run.addActionListener(e -> runCommands());
        JButton copy = new JButton("Copy", Icons.of(Icons.Name.COPY));
        copy.addActionListener(e -> {
            Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new StringSelection(commands.getText()), null);
            status.setText("Copied.");
        });
        JButton dialog = new JButton("Put in a dialog…");
        dialog.setToolTipText("Adds the selected glyph to the title or a button of a dialog you pick");
        dialog.addActionListener(e -> {
            if (selected < 0) {
                status.setText("Click a glyph above first.");
            } else {
                toDialog.accept(fontId, selected);
            }
        });
        buttons.add(run);
        buttons.add(copy);
        buttons.add(dialog);
        buttons.add(status);
        use.add(buttons, BorderLayout.SOUTH);
        place.setRenderer((list, value, index, isSelected, focus) -> {
            JLabel label = new JLabel(value == null ? "" : value.place());
            label.setOpaque(true);
            label.setBackground(isSelected ? list.getSelectionBackground() : list.getBackground());
            label.setForeground(isSelected ? list.getSelectionForeground() : list.getForeground());
            label.setBorder(BorderFactory.createEmptyBorder(2, 6, 2, 6));
            return label;
        });
        place.addActionListener(e -> showText());
        shift.addChangeListener(e -> showCommands());

        JSplitPane lower = new JSplitPane(JSplitPane.VERTICAL_SPLIT, previewBox, use);
        lower.setResizeWeight(0.5);
        lower.setDividerLocation(170);
        SplitMemory.remember(lower, "font.lower");
        JSplitPane main = new JSplitPane(JSplitPane.VERTICAL_SPLIT, mapScroll, lower);
        main.setResizeWeight(0.4);
        main.setDividerLocation(230);
        SplitMemory.remember(main, "font.main");
        add(main, BorderLayout.CENTER);

        setTransferHandler(new TransferHandler() {
            @Override
            public boolean canImport(TransferSupport support) {
                return support.isDataFlavorSupported(ProjectTree.PATH) && support.isDataFlavorSupported(DataFlavor.stringFlavor);
            }

            @Override
            public boolean importData(TransferSupport support) {
                try {
                    Path path = (Path) support.getTransferable().getTransferData(ProjectTree.PATH);
                    String id = (String) support.getTransferable().getTransferData(DataFlavor.stringFlavor);
                    if (path.toString().replace('\\', '/').contains("/textures/") && path.toString().endsWith(".png")) {
                        SwingUtilities.invokeLater(() -> askPicture(id));
                        return true;
                    }
                } catch (Exception e) {
                    // Not something we take.
                }
                return false;
            }
        });
    }

    private static JButton tool(String label, String tip, Runnable action) {
        JButton button = new JButton(label);
        button.setToolTipText(tip);
        button.setFocusable(false);
        button.putClientProperty("JButton.buttonType", "toolBarButton");
        button.addActionListener(e -> action.run());
        return button;
    }

    @Override
    public boolean load(String text) {
        GlyphFont parsed;
        try {
            parsed = GlyphFont.parse(text);
        } catch (IllegalArgumentException e) {
            return false;
        }
        font = parsed;
        int mine = ++generation;
        Thread worker = new Thread(() -> {
            GlyphRenderer renderer = new GlyphRenderer(parsed, assets::texture);
            SwingUtilities.invokeLater(() -> {
                if (mine == generation) {
                    map.show(renderer);
                    refreshPreview();
                    showCommands();
                }
            });
        }, "m0-glyph-load");
        worker.setDaemon(true);
        worker.start();
        return true;
    }

    private void publish() {
        String json = font.toJson();
        changed.accept(json);
        load(json);
    }

    private GlyphRenderer renderer;

    private void refreshPreview() {
        if (renderer != null) {
            preview.set(renderer.render(GlyphRenderer.unescape(sample.getText()), 3));
        }
    }

    // ---- adding ----

    private void addPicture() {
        askPicture("");
    }

    private void askPicture(String textureId) {
        SuggestField id = new SuggestField(textureId, 28, () -> assets.ids("textures"));
        JSpinner height = new JSpinner(new SpinnerNumberModel(16, 1, 256, 1));
        JSpinner ascent = new JSpinner(new SpinnerNumberModel(12, -64, 256, 1));
        JPanel form = new JPanel(new GridLayout(0, 2, 6, 6));
        form.add(new JLabel("Texture"));
        form.add(id);
        form.add(new JLabel("Height (pixels)"));
        form.add(height);
        form.add(new JLabel("Ascent (above the baseline)"));
        form.add(ascent);
        id.addActionListener(e -> {
            BufferedImage image = assets.texture(id.getText().strip());
            if (image != null) {
                height.setValue(image.getHeight());
                ascent.setValue(Math.max(1, image.getHeight() * 3 / 4));
            }
        });
        if (!textureId.isEmpty()) {
            BufferedImage image = assets.texture(textureId);
            if (image != null) {
                height.setValue(image.getHeight());
                ascent.setValue(Math.max(1, image.getHeight() * 3 / 4));
            }
        }
        if (JOptionPane.showConfirmDialog(this, form, "Add a glyph", JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE) != JOptionPane.OK_OPTION
                || id.getText().isBlank()) {
            return;
        }
        String file = id.getText().strip().replaceAll("\\.png$", "") + ".png";
        int code = font.addGlyph(file, (Integer) height.getValue(), (Integer) ascent.getValue());
        if (code < 0) {
            info.setText("No free code points left.");
            return;
        }
        selected = code;
        publish();
    }

    private void addSheet() {
        SuggestField id = new SuggestField("", 28, () -> assets.ids("textures"));
        JSpinner columns = new JSpinner(new SpinnerNumberModel(4, 1, 64, 1));
        JSpinner rows = new JSpinner(new SpinnerNumberModel(4, 1, 64, 1));
        JSpinner height = new JSpinner(new SpinnerNumberModel(16, 1, 256, 1));
        JSpinner ascent = new JSpinner(new SpinnerNumberModel(12, -64, 256, 1));
        JPanel form = new JPanel(new GridLayout(0, 2, 6, 6));
        form.add(new JLabel("Texture"));
        form.add(id);
        form.add(new JLabel("Columns"));
        form.add(columns);
        form.add(new JLabel("Rows"));
        form.add(rows);
        form.add(new JLabel("Height of one glyph"));
        form.add(height);
        form.add(new JLabel("Ascent"));
        form.add(ascent);
        if (JOptionPane.showConfirmDialog(this, form, "Add a sheet of glyphs", JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE) != JOptionPane.OK_OPTION
                || id.getText().isBlank()) {
            return;
        }
        String file = id.getText().strip().replaceAll("\\.png$", "") + ".png";
        int[] assigned = font.addSheet(file, (Integer) height.getValue(), (Integer) ascent.getValue(), (Integer) columns.getValue(), (Integer) rows.getValue());
        if (assigned.length == 0) {
            info.setText("No free code points left for that many glyphs.");
            return;
        }
        selected = assigned[0];
        publish();
    }

    // ---- using ----

    private boolean rebuilding;

    /** Refills the "Where" list for the selected glyph, keeping the place that was picked. */
    private void showCommands() {
        int keep = Math.max(0, place.getSelectedIndex());
        rebuilding = true;
        try {
            place.removeAllItems();
            if (selected >= 0) {
                List<GlyphCommands.Recipe> recipes = GlyphCommands.recipes(GlyphFont.escape(selected), fontId, (Integer) shift.getValue());
                recipes.forEach(place::addItem);
                place.setSelectedIndex(Math.min(keep, recipes.size() - 1));
            }
        } finally {
            rebuilding = false;
        }
        showText();
    }

    /** Shows the commands of the place that is picked; picking does not touch the list. */
    private void showText() {
        if (rebuilding) {
            return;
        }
        if (selected < 0) {
            commands.setText("Click a glyph above, then pick where to show it.");
            return;
        }
        GlyphCommands.Recipe recipe = (GlyphCommands.Recipe) place.getSelectedItem();
        commands.setText(recipe == null ? "" : "# " + recipe.note() + "\n" + String.join("\n", recipe.commands()));
        commands.setCaretPosition(0);
    }

    private void runCommands() {
        GlyphCommands.Recipe recipe = (GlyphCommands.Recipe) place.getSelectedItem();
        if (recipe == null) {
            return;
        }
        status.setText("Running…");
        game.run(recipe.commands()).whenComplete((lines, failure) -> SwingUtilities.invokeLater(() -> status.setText(
                failure != null ? "Failed: " + failure.getMessage() : "Ran it. The resource pack must be on to see the glyph.")));
    }

    // ---- views ----

    /** All glyphs of the font as a grid of tiles with their code point under them. */
    private final class GlyphMap extends JComponent {
        private static final int TILE = 64;
        private final List<Integer> codes = new ArrayList<>();
        private GlyphRenderer renderer;

        GlyphMap() {
            addMouseListener(new MouseAdapter() {
                @Override
                public void mousePressed(MouseEvent e) {
                    int perRow = Math.max(1, getWidth() / TILE);
                    int index = e.getY() / TILE * perRow + e.getX() / TILE;
                    if (index >= 0 && index < codes.size()) {
                        selected = codes.get(index);
                        info.setText("\\u" + String.format("%04X", selected) + "  (copy: " + GlyphFont.escape(selected) + ")");
                        repaint();
                        showCommands();
                    }
                    if (e.getClickCount() == 2 && selected >= 0) {
                        sample.setText(sample.getText() + GlyphFont.escape(selected));
                    }
                }
            });
            setToolTipText("Double-click to add it to the preview text");
        }

        void show(GlyphRenderer renderer) {
            this.renderer = renderer;
            FontFormPanel.this.renderer = renderer;
            codes.clear();
            codes.addAll(GlyphRenderer.sorted(renderer.font().used()));
            revalidate();
            repaint();
        }

        @Override
        public Dimension getPreferredSize() {
            int perRow = Math.max(1, (getParent() == null ? 640 : getParent().getWidth()) / TILE);
            return new Dimension(perRow * TILE, Math.max(1, (codes.size() + perRow - 1) / perRow) * TILE + 8);
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
            int perRow = Math.max(1, getWidth() / TILE);
            g2.setFont(g2.getFont().deriveFont(10f));
            for (int i = 0; i < codes.size(); i++) {
                int x = i % perRow * TILE;
                int y = i / perRow * TILE;
                int code = codes.get(i);
                g2.setColor(code == selected ? new Color(0x2D4A39) : new Color(0x23262E));
                g2.fillRoundRect(x + 3, y + 3, TILE - 6, TILE - 6, 8, 8);
                if (code == selected) {
                    g2.setColor(EditorTheme.ACCENT);
                    g2.drawRoundRect(x + 3, y + 3, TILE - 7, TILE - 7, 8, 8);
                }
                GlyphRenderer.Cell cell = renderer == null ? null : renderer.cell(code);
                if (cell != null) {
                    double scale = Math.min((TILE - 22) / (double) cell.w(), (TILE - 22) / (double) cell.h());
                    int w = (int) (cell.w() * scale);
                    int h = (int) (cell.h() * scale);
                    g2.drawImage(cell.image(), x + (TILE - w) / 2, y + 6, x + (TILE - w) / 2 + w, y + 6 + h,
                            cell.x(), cell.y(), cell.x() + cell.w(), cell.y() + cell.h(), null);
                } else {
                    g2.setColor(Color.GRAY);
                    Double advance = renderer == null ? null : renderer.font().advances().get(code);
                    g2.drawString(advance == null ? "?" : (advance > 0 ? "+" : "") + (advance == Math.rint(advance) ? String.valueOf(advance.intValue()) : advance.toString()) + " px", x + 14, y + 30);
                }
                g2.setColor(Color.LIGHT_GRAY);
                g2.drawString(String.format("%04X", code), x + 18, y + TILE - 8);
            }
            g2.dispose();
        }
    }

    private static final class PreviewStrip extends JComponent {
        private BufferedImage image;

        void set(BufferedImage image) {
            this.image = image;
            revalidate();
            repaint();
        }

        @Override
        public Dimension getPreferredSize() {
            return image == null ? new Dimension(100, 40) : new Dimension(image.getWidth(), image.getHeight());
        }

        @Override
        protected void paintComponent(Graphics g) {
            if (image != null) {
                g.drawImage(image, 0, 0, null);
            }
        }
    }

    private record Listener(Runnable action) implements javax.swing.event.DocumentListener {
        @Override
        public void insertUpdate(javax.swing.event.DocumentEvent e) {
            action.run();
        }

        @Override
        public void removeUpdate(javax.swing.event.DocumentEvent e) {
            action.run();
        }

        @Override
        public void changedUpdate(javax.swing.event.DocumentEvent e) {
            action.run();
        }
    }
}
