package me.m0dii.modules.datapack.ui;

import me.m0dii.modules.datapack.IsoScene;
import me.m0dii.modules.datapack.JigsawAssembler;
import me.m0dii.modules.datapack.SceneBuilder;

import javax.swing.*;
import javax.swing.table.DefaultTableModel;
import java.awt.*;
import java.util.List;

/** Plays out jigsaw generation from a pool and shows the result as a 3D scene, so connections can be checked without a world. */
final class JigsawDialog extends JDialog {
    private final AssetSource assets;
    private final JTextField pool = new JTextField(26);
    private final JSpinner depth = new JSpinner(new SpinnerNumberModel(6, 1, 20, 1));
    private final JSpinner distance = new JSpinner(new SpinnerNumberModel(80, 8, 256, 8));
    private final JSpinner seed = new JSpinner(new SpinnerNumberModel(1L, 0L, Long.MAX_VALUE, 1L));
    private final JComboBox<String> colours = new JComboBox<>(new String[]{"Block colours", "One colour per piece"});
    private final SceneView scene = new SceneView();
    private final DefaultTableModel pieces = new DefaultTableModel(new String[]{"#", "Piece", "Level", "Position", "Turns"}, 0) {
        @Override
        public boolean isCellEditable(int row, int column) {
            return false;
        }
    };
    private final JLabel notes = new JLabel(" ");
    private JigsawAssembler.Result last;

    JigsawDialog(Window owner, AssetSource assets, String startPool) {
        super(owner, "Jigsaw assembly preview", ModalityType.MODELESS);
        this.assets = assets;
        pool.setText(startPool);
        JToolBar bar = new JToolBar();
        bar.setFloatable(false);
        bar.add(new JLabel("Start pool "));
        bar.add(pool);
        bar.add(new JLabel("  Levels "));
        bar.add(depth);
        bar.add(new JLabel("  Range "));
        bar.add(distance);
        bar.add(new JLabel("  Seed "));
        bar.add(seed);
        JButton random = new JButton("Random");
        random.addActionListener(e -> {
            seed.setValue(Math.abs(new java.util.Random().nextLong() % 1_000_000L));
            generate();
        });
        bar.add(random);
        JButton go = new JButton("Generate");
        go.addActionListener(e -> generate());
        bar.add(go);
        bar.add(colours);
        colours.addActionListener(e -> redraw());

        JTable table = new JTable(pieces);
        table.getColumnModel().getColumn(0).setMaxWidth(36);
        JScrollPane tableScroll = new JScrollPane(table);
        scene.setTextures(new BlockTextures(assets::modelText, assets::texture));
        JSplitPane split = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, tableScroll, scene);
        split.setResizeWeight(0.25);
        split.setDividerLocation(300);
        SplitMemory.remember(split, "jigsaw");
        notes.setBorder(BorderFactory.createEmptyBorder(4, 8, 4, 8));
        add(bar, BorderLayout.NORTH);
        add(split, BorderLayout.CENTER);
        add(notes, BorderLayout.SOUTH);
        setSize(1100, 700);
        setLocationRelativeTo(owner);
        generate();
    }

    private void generate() {
        String start = pool.getText().trim();
        int levels = (Integer) depth.getValue();
        int range = (Integer) distance.getValue();
        long seedValue = ((Number) seed.getValue()).longValue();
        notes.setText("Generating…");
        Thread worker = new Thread(() -> {
            JigsawAssembler.Result result = new JigsawAssembler(assets::pool, assets::structure).assemble(start, levels, range, seedValue);
            List<IsoScene.Voxel> voxels = SceneBuilder.assembled(result, assets::blockColour, colours.getSelectedIndex() == 1);
            SwingUtilities.invokeLater(() -> {
                last = result;
                pieces.setRowCount(0);
                for (JigsawAssembler.Piece piece : result.pieces()) {
                    pieces.addRow(new Object[]{piece.index(), piece.structureId(), piece.depth(),
                            piece.x() + ", " + piece.y() + ", " + piece.z(), piece.turns() * 90 + "°"});
                }
                scene.show(voxels);
                String problems = String.join("; ", result.notes().stream().distinct().limit(3).toList());
                notes.setText(result.pieces().size() + " pieces. Simulated: ignores terrain matching and processors, and uses its own random order. "
                        + problems);
            });
        }, "m0-jigsaw");
        worker.setDaemon(true);
        worker.start();
    }

    private void redraw() {
        if (last == null) {
            return;
        }
        JigsawAssembler.Result result = last;
        boolean byPiece = colours.getSelectedIndex() == 1;
        Thread worker = new Thread(() -> {
            List<IsoScene.Voxel> voxels = SceneBuilder.assembled(result, assets::blockColour, byPiece);
            SwingUtilities.invokeLater(() -> scene.show(voxels));
        }, "m0-jigsaw-colour");
        worker.setDaemon(true);
        worker.start();
    }
}
