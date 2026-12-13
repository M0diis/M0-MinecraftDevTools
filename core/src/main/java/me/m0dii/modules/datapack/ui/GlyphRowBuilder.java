package me.m0dii.modules.datapack.ui;

import com.google.gson.JsonElement;
import me.m0dii.modules.datapack.glyph.GlyphFont;
import me.m0dii.modules.datapack.glyph.GlyphRenderer;
import me.m0dii.modules.datapack.glyph.GlyphRow;
import me.m0dii.modules.datapack.glyph.McFont;
import me.m0dii.modules.datapack.glyph.McText;

import javax.swing.*;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * Edits a line of words and font glyphs as a list of parts instead of as JSON: text, glyphs picked from your fonts, and
 * gaps in pixels, each with its own fields, in an order you can change. A glyph can be made clickable (it opens a dialog)
 * and given a hover hint. Every change is written back at once, so the dialog preview behind this window follows.
 */
final class GlyphRowBuilder extends JDialog {
    private static final String[] COLOURS = {"", "white", "gray", "dark_gray", "red", "gold", "yellow", "green", "aqua", "blue",
            "light_purple", "#8F98AB", "#5FD0A0"};

    private final AssetSource assets;
    private final DialogAssets dialogAssets;
    private final Supplier<List<String>> dialogIds;
    private final Supplier<String> createFont;
    private final Consumer<String> editFont;
    private final Consumer<String> apply;
    private final JPanel cards = new JPanel();
    private final JCheckBox tall = new JCheckBox("Empty line above");
    private final JSpinner target = new JSpinner(new SpinnerNumberModel(253, 1, 1024, 1));
    private final JLabel width = new JLabel(" ");
    private final Map<String, GlyphRenderer> renderers = new HashMap<>();
    private final List<GlyphRow.Part> parts = new ArrayList<>();

    GlyphRowBuilder(Window owner, AssetSource assets, DialogAssets dialogAssets, JsonElement start, Supplier<List<String>> dialogIds,
                    Supplier<String> createFont, Consumer<String> editFont, Consumer<String> apply) {
        super(owner, "Glyph row builder", ModalityType.MODELESS);
        this.assets = assets;
        this.dialogAssets = dialogAssets;
        this.dialogIds = dialogIds;
        this.createFont = createFont;
        this.editFont = editFont;
        this.apply = apply;
        GlyphRow.Row row = GlyphRow.parse(start);
        parts.addAll(row.parts());
        tall.setSelected(row.tall() || start == null || start.isJsonNull());
        tall.setToolTipText("Glyphs taller than a line of text reach up into the line above; this adds an empty one for them");
        tall.addActionListener(e -> commit());

        JToolBar bar = new JToolBar();
        bar.setFloatable(false);
        bar.add(tool("+ Text", "Add some words", () -> add(new GlyphRow.Words("Text", null))));
        bar.add(tool("+ Glyph", "Pick a glyph from your fonts", this::pickGlyph));
        bar.add(tool("+ Gap", "Add empty space of some pixels", () -> add(new GlyphRow.Gap(8))));
        bar.addSeparator();
        bar.add(tall);
        bar.addSeparator();
        bar.add(new JLabel("Row width "));
        target.setMaximumSize(new Dimension(70, 26));
        target.setToolTipText("What \"Fill\" on a gap pads the row to, in pixels");
        bar.add(target);
        bar.add(Box.createHorizontalGlue());
        bar.add(width);

        cards.setLayout(new BoxLayout(cards, BoxLayout.Y_AXIS));
        JPanel holder = new JPanel(new BorderLayout());
        holder.add(cards, BorderLayout.NORTH);
        JScrollPane scroll = new JScrollPane(holder);
        scroll.getVerticalScrollBar().setUnitIncrement(16);
        add(bar, BorderLayout.NORTH);
        add(scroll, BorderLayout.CENTER);
        JLabel hint = new JLabel("  Changes show in the dialog preview straight away.");
        hint.setForeground(Color.GRAY);
        add(hint, BorderLayout.SOUTH);
        rebuild();
        setSize(640, 520);
        setLocationRelativeTo(owner);
    }

    private static JButton tool(String text, String tip, Runnable action) {
        JButton b = new JButton(text);
        b.setToolTipText(tip);
        b.setFocusable(false);
        b.addActionListener(e -> action.run());
        return b;
    }

    private void add(GlyphRow.Part part) {
        parts.add(part);
        rebuild();
        commit();
        SwingUtilities.invokeLater(() -> cards.scrollRectToVisible(new Rectangle(0, cards.getHeight() - 1, 1, 1)));
    }

    private void pickGlyph() {
        new GlyphPicker(this, assets, createFont, (font, code) -> add(new GlyphRow.Glyph(font, code, null, null)), editFont).setVisible(true);
    }

    private GlyphRow.Row row() {
        return new GlyphRow.Row(tall.isSelected(), List.copyOf(parts));
    }

    /** Writes the row back and shows how wide it is by the game's own measure. */
    private void commit() {
        JsonElement json = GlyphRow.toJson(row());
        apply.accept(json.toString());
        width.setText("Width " + measure(new GlyphRow.Row(false, List.copyOf(parts))) + " px  ");
    }

    private int measure(GlyphRow.Row row) {
        try {
            McFont font = dialogAssets.font(null);
            if (font == null) {
                return 0;
            }
            return (int) Math.ceil(font.widthRuns(McText.runs(GlyphRow.toJson(row), 0xFFFFFF), dialogAssets::font));
        } catch (RuntimeException e) {
            return 0;
        }
    }

    private void rebuild() {
        cards.removeAll();
        for (int i = 0; i < parts.size(); i++) {
            cards.add(card(i));
        }
        if (parts.isEmpty()) {
            JLabel empty = new JLabel("  Nothing yet. Add text, a glyph or a gap above.");
            empty.setForeground(Color.GRAY);
            cards.add(empty);
        }
        cards.revalidate();
        cards.repaint();
        width.setText("Width " + measure(new GlyphRow.Row(false, List.copyOf(parts))) + " px  ");
    }

    private JComponent card(int index) {
        GlyphRow.Part part = parts.get(index);
        JPanel card = new JPanel(new BorderLayout(8, 0));
        card.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createEmptyBorder(3, 6, 3, 6),
                BorderFactory.createCompoundBorder(BorderFactory.createLineBorder(UIManager.getColor("Component.borderColor") != null
                        ? UIManager.getColor("Component.borderColor") : Color.DARK_GRAY), BorderFactory.createEmptyBorder(6, 8, 6, 8))));
        card.setMaximumSize(new Dimension(Integer.MAX_VALUE, 130));

        JPanel tools = new JPanel(new FlowLayout(FlowLayout.RIGHT, 2, 0));
        JButton up = small("↑", () -> shift(index, -1));
        up.setEnabled(index > 0);
        JButton down = small("↓", () -> shift(index, 1));
        down.setEnabled(index < parts.size() - 1);
        tools.add(up);
        tools.add(down);
        tools.add(small("⧉", () -> {
            parts.add(index + 1, part);
            rebuild();
            commit();
        }));
        tools.add(small("✕", () -> {
            parts.remove(index);
            rebuild();
            commit();
        }));

        JLabel kind = new JLabel(switch (part) {
            case GlyphRow.Words w -> "Text";
            case GlyphRow.Glyph g -> "Glyph";
            case GlyphRow.Gap g -> "Gap";
            case GlyphRow.Other o -> "Other";
        });
        kind.setFont(kind.getFont().deriveFont(Font.BOLD));
        kind.setPreferredSize(new Dimension(48, 20));
        card.add(kind, BorderLayout.WEST);
        card.add(tools, BorderLayout.EAST);
        card.add(switch (part) {
            case GlyphRow.Words w -> wordsEditor(index, w);
            case GlyphRow.Glyph g -> glyphEditor(index, g);
            case GlyphRow.Gap g -> gapEditor(index, g);
            case GlyphRow.Other o -> {
                JLabel label = new JLabel("<html><span style='color:gray'>" + escape(abbreviate(o.json().toString())) + "</span></html>");
                label.setToolTipText("Not editable here; it is kept as it is. Edit the text of the dialog to change it.");
                yield label;
            }
        }, BorderLayout.CENTER);
        return card;
    }

    private static String escape(String s) {
        return s.replace("&", "&amp;").replace("<", "&lt;");
    }

    private static String abbreviate(String s) {
        return s.length() > 90 ? s.substring(0, 89) + "…" : s;
    }

    private JButton small(String text, Runnable action) {
        JButton b = new JButton(text);
        b.setMargin(new Insets(1, 5, 1, 5));
        b.setFocusable(false);
        b.addActionListener(e -> action.run());
        return b;
    }

    private void shift(int index, int by) {
        GlyphRow.Part part = parts.remove(index);
        parts.add(index + by, part);
        rebuild();
        commit();
    }

    private JComponent wordsEditor(int index, GlyphRow.Words words) {
        JTextField text = new JTextField(words.text(), 18);
        JComboBox<String> colour = new JComboBox<>(COLOURS);
        colour.setEditable(true);
        colour.setSelectedItem(words.color() == null ? "" : words.color());
        colour.setToolTipText("A colour name or #RRGGBB; empty for the default");
        Runnable write = () -> {
            String c = String.valueOf(colour.getSelectedItem()).strip();
            parts.set(index, new GlyphRow.Words(text.getText(), c.isEmpty() ? null : c));
            commit();
        };
        text.getDocument().addDocumentListener(new Listener(write));
        colour.addActionListener(e -> write.run());
        JPanel p = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        p.add(text);
        p.add(new JLabel("colour"));
        p.add(colour);
        return p;
    }

    private JComponent gapEditor(int index, GlyphRow.Gap gap) {
        JSpinner pixels = new JSpinner(new SpinnerNumberModel(gap.pixels(), -1024, 1024, 1));
        pixels.addChangeListener(e -> {
            parts.set(index, new GlyphRow.Gap((Integer) pixels.getValue()));
            commit();
        });
        JButton fill = small("Fill", () -> {
            // The gap that makes the whole row as wide as the target: what the rest takes, taken away.
            List<GlyphRow.Part> without = new ArrayList<>(parts);
            without.set(index, new GlyphRow.Gap(0));
            int rest = measure(new GlyphRow.Row(false, without));
            int wanted = Math.max(0, ((Number) target.getValue()).intValue() - rest);
            pixels.setValue(wanted);
        });
        fill.setToolTipText("Make this gap as big as it takes to bring the row to the row width above, to push what follows to the right edge");
        JPanel p = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        p.add(pixels);
        p.add(new JLabel("pixels"));
        p.add(fill);
        return p;
    }

    private JComponent glyphEditor(int index, GlyphRow.Glyph glyph) {
        JLabel picture = new JLabel(thumbnail(glyph.font(), glyph.code()));
        picture.setPreferredSize(new Dimension(170, 26));
        JLabel name = new JLabel(glyph.font() + "  " + GlyphFont.escape(glyph.code()));
        name.setForeground(Color.GRAY);
        JButton change = small("Change…", () -> new GlyphPicker(this, assets, createFont, (font, code) -> {
            GlyphRow.Glyph now = (GlyphRow.Glyph) parts.get(index);
            parts.set(index, new GlyphRow.Glyph(font, code, now.click(), now.tip()));
            rebuild();
            commit();
        }, editFont).setVisible(true));

        JCheckBox clickable = new JCheckBox("Opens a dialog when clicked", glyph.click() != null);
        JComboBox<String> dialog = new JComboBox<>();
        dialog.setEditable(true);
        List<String> ids = new ArrayList<>(dialogIds.get());
        ids.forEach(dialog::addItem);
        dialog.setSelectedItem(glyph.click() == null ? "" : glyph.click());
        dialog.setEnabled(glyph.click() != null);
        JTextField tip = new JTextField(glyph.tip() == null ? "" : glyph.tip(), 16);
        tip.setToolTipText("Shown when the pointer rests on the glyph");
        Runnable write = () -> {
            String d = String.valueOf(dialog.getSelectedItem()).strip();
            String t = tip.getText().strip();
            parts.set(index, new GlyphRow.Glyph(glyph.font(), glyph.code(), clickable.isSelected() ? d : null, t.isEmpty() ? null : t));
            commit();
        };
        clickable.addActionListener(e -> {
            dialog.setEnabled(clickable.isSelected());
            write.run();
        });
        dialog.addActionListener(e -> write.run());
        tip.getDocument().addDocumentListener(new Listener(write));

        JPanel top = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        top.add(picture);
        top.add(name);
        top.add(change);
        JPanel bottom = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        bottom.add(clickable);
        bottom.add(dialog);
        bottom.add(new JLabel("hint"));
        bottom.add(tip);
        JPanel p = new JPanel(new GridLayout(2, 1, 0, 4));
        p.add(top);
        p.add(bottom);
        return p;
    }

    private Icon thumbnail(String font, int code) {
        try {
            GlyphRenderer renderer = renderers.computeIfAbsent(font, f -> {
                String text = assets.fontText(f);
                if (text == null) {
                    return null;
                }
                return new GlyphRenderer(GlyphFont.resolve(GlyphFont.parse(text), assets::fontText), assets::texture);
            });
            GlyphRenderer.Cell cell = renderer == null ? null : renderer.cell(code);
            if (cell == null) {
                return null;
            }
            BufferedImage sub = cell.image().getSubimage(cell.x(), cell.y(), cell.w(), cell.h());
            double scale = Math.min(160.0 / sub.getWidth(), 24.0 / sub.getHeight());
            scale = scale >= 1 ? Math.floor(scale) : scale;
            int w = Math.max(1, (int) Math.round(sub.getWidth() * scale));
            int h = Math.max(1, (int) Math.round(sub.getHeight() * scale));
            BufferedImage out = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
            Graphics2D g = out.createGraphics();
            g.setColor(new Color(0x2B2E36));
            g.fillRect(0, 0, w, h);
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
            g.drawImage(sub, 0, 0, w, h, null);
            g.dispose();
            return new ImageIcon(out);
        } catch (RuntimeException e) {
            return null;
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
