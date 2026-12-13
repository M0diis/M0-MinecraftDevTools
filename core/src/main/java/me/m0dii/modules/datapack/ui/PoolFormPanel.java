package me.m0dii.modules.datapack.ui;

import me.m0dii.modules.datapack.IsoScene;
import me.m0dii.modules.datapack.SceneBuilder;
import me.m0dii.modules.datapack.Structure;
import me.m0dii.modules.datapack.TemplatePool;

import javax.swing.*;
import javax.swing.table.DefaultTableModel;
import java.awt.*;
import java.util.List;
import java.util.function.Consumer;

/** A template pool as a table of its pieces: odds, structure, whether the file exists, how big it is, how many jigsaws it has. */
final class PoolFormPanel extends JPanel implements FormView {
    private final AssetSource assets;
    private final String poolId;
    private final DefaultTableModel model = new DefaultTableModel(new String[]{"Chance", "Kind", "Structure", "Size", "Jigsaws"}, 0) {
        @Override
        public boolean isCellEditable(int row, int column) {
            return false;
        }
    };
    private final JTable table = new JTable(model);
    private final JLabel header = new JLabel(" ");
    private TemplatePool pool;
    private int generation;

    PoolFormPanel(AssetSource assets, String poolId) {
        super(new BorderLayout(0, 6));
        this.assets = assets;
        this.poolId = poolId;
        setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));
        JButton assemble = new JButton("Assemble from this pool…");
        assemble.setToolTipText("Play out jigsaw generation from this pool and look at the result in 3D");
        assemble.addActionListener(e -> new JigsawDialog(SwingUtilities.getWindowAncestor(this), assets, poolId).setVisible(true));
        JButton view = new JButton("View piece");
        view.setToolTipText("Look at the selected piece in 3D, with its jigsaw blocks marked");
        view.addActionListener(e -> viewSelected());
        JPanel bar = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        bar.add(assemble);
        bar.add(view);
        JPanel top = new JPanel(new BorderLayout(0, 4));
        top.add(header, BorderLayout.NORTH);
        top.add(bar, BorderLayout.SOUTH);
        add(top, BorderLayout.NORTH);
        table.setRowHeight(22);
        table.getColumnModel().getColumn(0).setMaxWidth(70);
        table.getColumnModel().getColumn(1).setPreferredWidth(110);
        table.getColumnModel().getColumn(2).setPreferredWidth(220);
        add(new JScrollPane(table), BorderLayout.CENTER);
    }

    @Override
    public boolean load(String text) {
        TemplatePool parsed;
        try {
            parsed = TemplatePool.parse(text);
        } catch (RuntimeException e) {
            return false;
        }
        pool = parsed;
        int total = Math.max(1, parsed.totalWeight());
        header.setText(poolId + "   fallback: " + parsed.fallback() + "   " + parsed.entries().size() + " entries");
        model.setRowCount(0);
        for (TemplatePool.Entry entry : parsed.entries()) {
            model.addRow(new Object[]{Math.round(100.0 * entry.weight() / total) + "%", entry.kind().replace("_pool_element", ""),
                    entry.location() == null ? "(nothing)" : entry.parts().size() > 1 ? String.join(" + ", entry.parts()) : entry.location(),
                    "…", "…"});
        }
        int mine = ++generation;
        Thread worker = new Thread(() -> {
            for (int row = 0; row < parsed.entries().size(); row++) {
                TemplatePool.Entry entry = parsed.entries().get(row);
                String size = "";
                String jigsaws = "";
                if (entry.location() != null) {
                    Structure structure = assets.structure(entry.location());
                    if (structure == null) {
                        size = "missing";
                    } else {
                        size = structure.size()[0] + "×" + structure.size()[1] + "×" + structure.size()[2];
                        jigsaws = String.valueOf(structure.jigsaws().size());
                    }
                }
                int r = row;
                String s = size;
                String j = jigsaws;
                SwingUtilities.invokeLater(() -> {
                    if (mine == generation && r < model.getRowCount()) {
                        model.setValueAt(s, r, 3);
                        model.setValueAt(j, r, 4);
                    }
                });
            }
        }, "m0-pool-sizes");
        worker.setDaemon(true);
        worker.start();
        return true;
    }

    private void viewSelected() {
        int row = table.getSelectedRow();
        if (pool == null || row < 0 || row >= pool.entries().size() || pool.entries().get(row).location() == null) {
            return;
        }
        String id = pool.entries().get(row).location();
        SceneView scene = new SceneView();
        scene.setTextures(new BlockTextures(assets::modelText, assets::texture));
        JDialog dialog = new JDialog(SwingUtilities.getWindowAncestor(this), id, Dialog.ModalityType.MODELESS);
        dialog.add(scene);
        dialog.setSize(800, 600);
        dialog.setLocationRelativeTo(this);
        dialog.setVisible(true);
        Consumer<List<IsoScene.Voxel>> show = scene::show;
        Thread worker = new Thread(() -> {
            Structure structure = assets.structure(id);
            List<IsoScene.Voxel> voxels = structure == null ? List.of() : SceneBuilder.single(structure, assets::blockColour, 0xE040FB);
            SwingUtilities.invokeLater(() -> show.accept(voxels));
        }, "m0-pool-view");
        worker.setDaemon(true);
        worker.start();
    }
}
