package me.m0dii.modules.datapack.ui;

import me.m0dii.modules.datapack.DatapackGame;
import me.m0dii.modules.datapack.Structure;

import javax.swing.*;
import javax.swing.table.AbstractTableModel;
import java.awt.*;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * A structure seen from above, one layer at a time or all at once, with the jigsaw blocks marked: where pieces will
 * connect, what each asks for and what pool it pulls from.
 */
final class StructureView extends JPanel {
    private static final Color JIGSAW = new Color(0xE040FB);

    private final DatapackGame game;
    private final Structure structure;
    private final Map<Long, Structure.Block> byPosition = new HashMap<>();
    private final Map<Long, Structure.Jigsaw> jigsawAt = new HashMap<>();
    private final JSlider layer;
    private final JCheckBox all = new JCheckBox("All layers (from above)", false);
    private final Canvas canvas = new Canvas();
    private final JLabel info = new JLabel(" ");

    StructureView(DatapackGame game, Structure structure) {
        super(new BorderLayout(0, 4));
        this.game = game;
        this.structure = structure;
        setBorder(BorderFactory.createEmptyBorder(6, 6, 6, 6));
        for (Structure.Block block : structure.blocks()) {
            byPosition.put(key(block.x(), block.y(), block.z()), block);
        }
        for (Structure.Jigsaw j : structure.jigsaws()) {
            jigsawAt.put(key(j.x(), j.y(), j.z()), j);
        }
        int height = Math.max(1, structure.size()[1]);
        layer = new JSlider(0, height - 1, 0);
        layer.addChangeListener(e -> canvas.repaint());
        all.addActionListener(e -> {
            layer.setEnabled(!all.isSelected());
            canvas.repaint();
        });

        JPanel bar = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        bar.add(new JLabel(structure.size()[0] + " × " + structure.size()[1] + " × " + structure.size()[2]
                + "   " + structure.blocks().size() + " blocks   " + structure.palette().size() + " kinds   "
                + structure.jigsaws().size() + " jigsaw   " + structure.entities() + " entities"));
        bar.add(new JLabel("   Layer"));
        layer.setPreferredSize(new Dimension(180, 24));
        bar.add(layer);
        bar.add(all);
        add(bar, BorderLayout.NORTH);

        JScrollPane canvasScroll = new JScrollPane(canvas);
        canvasScroll.getViewport().setBackground(new Color(0x14161A));
        JTable jigsaws = new JTable(new AbstractTableModel() {
            private final String[] names = {"Position", "Name", "Target", "Pool", "Joint", "Facing"};

            @Override
            public int getRowCount() {
                return structure.jigsaws().size();
            }

            @Override
            public int getColumnCount() {
                return names.length;
            }

            @Override
            public String getColumnName(int column) {
                return names[column];
            }

            @Override
            public Object getValueAt(int row, int column) {
                Structure.Jigsaw j = structure.jigsaws().get(row);
                return switch (column) {
                    case 0 -> j.x() + ", " + j.y() + ", " + j.z();
                    case 1 -> j.name();
                    case 2 -> j.target();
                    case 3 -> j.pool();
                    case 4 -> j.joint();
                    default -> j.orientation().replaceAll(".*orientation=([a-z_]+).*", "$1");
                };
            }
        });
        jigsaws.getSelectionModel().addListSelectionListener(e -> {
            int row = jigsaws.getSelectedRow();
            if (row >= 0 && !e.getValueIsAdjusting()) {
                Structure.Jigsaw j = structure.jigsaws().get(row);
                selectedKey = key(j.x(), j.y(), j.z());
                all.setSelected(false);
                layer.setEnabled(true);
                layer.setValue(j.y());
                canvas.repaint();
            }
        });
        JScrollPane jigsawScroll = new JScrollPane(jigsaws);
        jigsawScroll.setBorder(BorderFactory.createTitledBorder("Jigsaw blocks (connection points)"));

        Map<String, Integer> counts = new TreeMap<>();
        for (Structure.Block block : structure.blocks()) {
            counts.merge(structure.palette().get(Math.clamp(block.state(), 0, structure.palette().size() - 1)), 1, Integer::sum);
        }
        List<Map.Entry<String, Integer>> sorted = counts.entrySet().stream()
                .sorted(Map.Entry.<String, Integer>comparingByValue().reversed().thenComparing(Map.Entry.comparingByKey())).toList();
        JTable used = new JTable(new AbstractTableModel() {
            @Override
            public int getRowCount() {
                return sorted.size();
            }

            @Override
            public int getColumnCount() {
                return 2;
            }

            @Override
            public String getColumnName(int column) {
                return column == 0 ? "Block" : "Count";
            }

            @Override
            public Object getValueAt(int row, int column) {
                return column == 0 ? sorted.get(row).getKey() : sorted.get(row).getValue();
            }
        });
        JScrollPane usedScroll = new JScrollPane(used);
        usedScroll.setBorder(BorderFactory.createTitledBorder("Blocks used"));
        JSplitPane lower = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, jigsawScroll, usedScroll);
        lower.setResizeWeight(0.6);
        JSplitPane main = new JSplitPane(JSplitPane.VERTICAL_SPLIT, canvasScroll, lower);
        main.setResizeWeight(0.5);
        main.setDividerLocation(250);
        SplitMemory.remember(main, "structure.main");
        add(main, BorderLayout.CENTER);
        add(info, BorderLayout.SOUTH);
    }

    private long selectedKey = Long.MIN_VALUE;

    private static long key(int x, int y, int z) {
        return ((long) x & 0xFFFFF) << 40 | ((long) y & 0xFFFFF) << 20 | ((long) z & 0xFFFFF);
    }

    private static boolean air(String name) {
        return name.startsWith("minecraft:air") || name.startsWith("minecraft:cave_air") || name.startsWith("minecraft:void_air")
                || name.startsWith("minecraft:structure_void");
    }

    private static Color colourOf(String name) {
        int hash = name.replaceAll("\\[.*", "").hashCode();
        float hue = (hash & 0xFFFF) / 65535f;
        return Color.getHSBColor(hue, 0.45f, 0.72f);
    }

    private final class Canvas extends JComponent {
        private static final int CELL_MIN = 10;
        private int cell = 20;

        Canvas() {
            ToolTipManager.sharedInstance().registerComponent(this);
            addMouseMotionListener(new MouseAdapter() {
                @Override
                public void mouseMoved(MouseEvent e) {
                    int x = e.getX() / cell;
                    int z = e.getY() / cell;
                    Structure.Block block = find(x, z);
                    if (block == null) {
                        info.setText(x + ", " + z);
                        setToolTipText(null);
                        return;
                    }
                    String name = structure.palette().get(Math.clamp(block.state(), 0, structure.palette().size() - 1));
                    Structure.Jigsaw j = jigsawAt.get(key(block.x(), block.y(), block.z()));
                    info.setText(block.x() + ", " + block.y() + ", " + block.z() + "   " + name);
                    setToolTipText(j == null ? name : "<html>" + name + "<br>name " + j.name() + " → target " + j.target()
                            + "<br>pool " + j.pool() + "<br>joint " + j.joint() + "</html>");
                }
            });
        }

        private Structure.Block find(int x, int z) {
            if (all.isSelected()) {
                for (int y = structure.size()[1] - 1; y >= 0; y--) {
                    Structure.Block block = byPosition.get(key(x, y, z));
                    if (block != null && !air(structure.palette().get(Math.clamp(block.state(), 0, structure.palette().size() - 1)))) {
                        return block;
                    }
                }
                return null;
            }
            return byPosition.get(key(x, layer.getValue(), z));
        }

        @Override
        public Dimension getPreferredSize() {
            int w = Math.max(1, structure.size()[0]);
            int d = Math.max(1, structure.size()[2]);
            cell = Math.clamp(640 / Math.max(w, d), CELL_MIN, 28);
            return new Dimension(w * cell + 2, d * cell + 2);
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            int w = structure.size()[0];
            int d = structure.size()[2];
            for (int z = 0; z < d; z++) {
                for (int x = 0; x < w; x++) {
                    g2.setColor(((x + z) & 1) == 0 ? new Color(0x23262E) : new Color(0x1E2128));
                    g2.fillRect(x * cell, z * cell, cell, cell);
                    Structure.Block block = find(x, z);
                    if (block == null) {
                        continue;
                    }
                    String name = structure.palette().get(Math.clamp(block.state(), 0, structure.palette().size() - 1));
                    if (air(name)) {
                        continue;
                    }
                    String id = name.replaceAll("\\[.*", "");
                    Icon icon = cell >= 16 ? GameIcons.of(game, id, this) : GameIcons.BLANK;
                    if (icon == GameIcons.BLANK) {
                        g2.setColor(colourOf(name));
                        g2.fillRect(x * cell + 1, z * cell + 1, cell - 2, cell - 2);
                    } else {
                        Image image = ((ImageIcon) icon).getImage();
                        g2.drawImage(image, x * cell, z * cell, cell, cell, null);
                    }
                    long k = key(block.x(), block.y(), block.z());
                    if (jigsawAt.containsKey(k)) {
                        g2.setColor(k == selectedKey ? Color.WHITE : JIGSAW);
                        g2.setStroke(new BasicStroke(2.5f));
                        g2.drawRect(x * cell + 1, z * cell + 1, cell - 3, cell - 3);
                        g2.drawString("J", x * cell + cell / 2 - 3, z * cell + cell / 2 + 4);
                    }
                }
            }
            g2.dispose();
        }
    }
}
