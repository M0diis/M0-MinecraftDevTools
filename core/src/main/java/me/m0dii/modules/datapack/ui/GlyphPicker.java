package me.m0dii.modules.datapack.ui;

import me.m0dii.modules.datapack.glyph.GlyphFont;
import me.m0dii.modules.datapack.glyph.GlyphRenderer;

import javax.swing.*;
import java.awt.*;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.Supplier;

/** A small window to pick one glyph out of the fonts of the resource packs being edited, for putting in a dialog's text. */
final class GlyphPicker extends JDialog {
    private static final int TILE = 56;

    private final AssetSource assets;
    private final BiConsumer<String, Integer> picked;
    private final Supplier<String> createFont;
    private final DefaultListModel<String> fonts = new DefaultListModel<>();
    private final JList<String> fontList = new JList<>(fonts);
    private final Grid grid = new Grid();
    private final JLabel info = new JLabel(" ");

    /**
     * @param createFont makes a font in a resource pack and returns its id, or null when it could not
     * @param picked     gets the font id and the character
     */
    GlyphPicker(Window owner, AssetSource assets, Supplier<String> createFont, BiConsumer<String, Integer> picked,
                java.util.function.Consumer<String> editFont) {
        super(owner, "Insert a glyph", ModalityType.APPLICATION_MODAL);
        this.assets = assets;
        this.picked = picked;
        this.createFont = createFont;
        reload(null);
        fontList.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        fontList.addListSelectionListener(e -> showFont());
        JScrollPane fontScroll = new JScrollPane(fontList);
        fontScroll.setBorder(BorderFactory.createTitledBorder("Fonts in your resource packs"));
        fontScroll.setPreferredSize(new Dimension(190, 300));
        JScrollPane gridScroll = new JScrollPane(grid);
        gridScroll.getViewport().setBackground(new Color(0x14161A));
        JSplitPane split = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, fontScroll, gridScroll);
        split.setDividerLocation(190);
        JPanel bottom = new JPanel(new BorderLayout());
        bottom.setBorder(BorderFactory.createEmptyBorder(6, 8, 6, 8));
        JButton make = new JButton("New UI font…");
        make.setToolTipText("Creates a font with eight icons, a title banner and negative space in your resource pack");
        make.addActionListener(e -> {
            String id = createFont.get();
            if (id != null) {
                reload(id);
            }
        });
        JButton edit = new JButton("Edit this font…");
        edit.setToolTipText("Opens the font in the glyph editor so you can add or change glyphs; reopen this window after");
        edit.addActionListener(e -> {
            String id = fontList.getSelectedValue();
            if (id != null && editFont != null) {
                // This window blocks the editor, so close it first.
                dispose();
                editFont.accept(id);
            }
        });
        edit.setVisible(editFont != null);
        JButton insert = new JButton("Insert");
        insert.addActionListener(e -> accept());
        JButton cancel = new JButton("Cancel");
        cancel.addActionListener(e -> dispose());
        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        buttons.add(make);
        buttons.add(edit);
        buttons.add(cancel);
        buttons.add(insert);
        bottom.add(info, BorderLayout.CENTER);
        bottom.add(buttons, BorderLayout.EAST);
        add(split, BorderLayout.CENTER);
        add(bottom, BorderLayout.SOUTH);
        getRootPane().setDefaultButton(insert);
        setSize(720, 420);
        setLocationRelativeTo(owner);
    }

    private void reload(String select) {
        fonts.clear();
        assets.fontIds().forEach(fonts::addElement);
        if (select != null) {
            fontList.setSelectedValue(select, true);
        } else if (!fonts.isEmpty()) {
            fontList.setSelectedIndex(0);
        }
        showFont();
    }

    private void showFont() {
        String id = fontList.getSelectedValue();
        if (id == null) {
            grid.show(null);
            info.setText(fonts.isEmpty() ? "No fonts yet. Make one to get icons and a banner to use in dialogs." : " ");
            return;
        }
        Thread worker = new Thread(() -> {
            String text = assets.fontText(id);
            GlyphRenderer renderer = null;
            if (text != null) {
                try {
                    renderer = new GlyphRenderer(GlyphFont.resolve(GlyphFont.parse(text), assets::fontText), assets::texture);
                } catch (IllegalArgumentException e) {
                    // Not a font file.
                }
            }
            GlyphRenderer shown = renderer;
            SwingUtilities.invokeLater(() -> grid.show(shown));
        }, "m0-glyph-picker");
        worker.setDaemon(true);
        worker.start();
    }

    private void accept() {
        String id = fontList.getSelectedValue();
        if (id != null && grid.selected >= 0) {
            picked.accept(id, grid.selected);
            dispose();
        } else {
            info.setText("Pick a glyph first.");
        }
    }

    private final class Grid extends JComponent {
        private final List<Integer> codes = new ArrayList<>();
        private GlyphRenderer renderer;
        private int selected = -1;

        Grid() {
            addMouseListener(new MouseAdapter() {
                @Override
                public void mousePressed(MouseEvent e) {
                    int perRow = Math.max(1, getWidth() / TILE);
                    int index = e.getY() / TILE * perRow + e.getX() / TILE;
                    if (index >= 0 && index < codes.size()) {
                        selected = codes.get(index);
                        info.setText("\\u" + String.format("%04X", selected));
                        repaint();
                        if (e.getClickCount() == 2) {
                            accept();
                        }
                    }
                }
            });
        }

        void show(GlyphRenderer renderer) {
            this.renderer = renderer;
            codes.clear();
            selected = -1;
            if (renderer != null) {
                // Only pictures: the space characters of a font are not something to put in a button.
                for (int c : GlyphRenderer.sorted(renderer.font().used())) {
                    if (renderer.cell(c) != null) {
                        codes.add(c);
                    }
                }
            }
            revalidate();
            repaint();
        }

        @Override
        public Dimension getPreferredSize() {
            int perRow = Math.max(1, (getParent() == null ? 480 : getParent().getWidth()) / TILE);
            return new Dimension(perRow * TILE, Math.max(1, (codes.size() + perRow - 1) / perRow) * TILE + 8);
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
            int perRow = Math.max(1, getWidth() / TILE);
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
                GlyphRenderer.Cell cell = renderer.cell(code);
                if (cell != null) {
                    double scale = Math.min((TILE - 14) / (double) cell.w(), (TILE - 14) / (double) cell.h());
                    int w = (int) (cell.w() * scale);
                    int h = (int) (cell.h() * scale);
                    g2.drawImage(cell.image(), x + (TILE - w) / 2, y + (TILE - h) / 2, x + (TILE - w) / 2 + w, y + (TILE - h) / 2 + h,
                            cell.x(), cell.y(), cell.x() + cell.w(), cell.y() + cell.h(), null);
                }
            }
            g2.dispose();
        }
    }
}
