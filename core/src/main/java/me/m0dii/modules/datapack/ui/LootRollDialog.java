package me.m0dii.modules.datapack.ui;

import me.m0dii.modules.datapack.LootRoller;

import javax.swing.*;
import javax.swing.table.DefaultTableModel;
import java.awt.*;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;
import java.util.function.Supplier;

/** Rolls the open loot table many times and shows what comes out and how often. */
final class LootRollDialog extends JDialog {
    private final Supplier<String> text;
    private final Function<String, String> tables;
    private final JSpinner times = new JSpinner(new SpinnerNumberModel(1000, 1, 1_000_000, 100));
    private final JTextField seed = new JTextField(8);
    private final DefaultTableModel model = new DefaultTableModel(new Object[]{"Item", "Total", "Per roll", "Rolls with it"}, 0) {
        @Override
        public boolean isCellEditable(int row, int column) {
            return false;
        }

        @Override
        public Class<?> getColumnClass(int column) {
            return column == 0 ? String.class : column == 1 ? Long.class : String.class;
        }
    };
    private final JLabel summary = new JLabel(" ");
    private final JTextArea notes = new JTextArea(3, 40);
    private int generation;

    LootRollDialog(Window owner, String name, Supplier<String> text, Function<String, String> tables) {
        super(owner, "Roll " + name, ModalityType.MODELESS);
        this.text = text;
        this.tables = tables;
        JPanel top = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 6));
        top.add(new JLabel("Times"));
        top.add(times);
        top.add(new JLabel("Seed (optional)"));
        top.add(seed);
        JButton roll = new JButton("Roll");
        roll.addActionListener(e -> run(((Number) times.getValue()).intValue()));
        JButton once = new JButton("Roll once");
        once.addActionListener(e -> run(1));
        top.add(roll);
        top.add(once);
        getRootPane().setDefaultButton(roll);

        JTable table = new JTable(model);
        table.setAutoCreateRowSorter(true);
        table.setFillsViewportHeight(true);
        notes.setEditable(false);
        notes.setLineWrap(true);
        notes.setWrapStyleWord(true);
        notes.setOpaque(false);
        JPanel bottom = new JPanel(new BorderLayout(0, 4));
        bottom.setBorder(BorderFactory.createEmptyBorder(4, 8, 8, 8));
        bottom.add(summary, BorderLayout.NORTH);
        bottom.add(notes, BorderLayout.CENTER);
        add(top, BorderLayout.NORTH);
        add(new JScrollPane(table), BorderLayout.CENTER);
        add(bottom, BorderLayout.SOUTH);
        setSize(560, 460);
        setLocationRelativeTo(owner);
        run(((Number) times.getValue()).intValue());
    }

    private void run(int count) {
        int mine = ++generation;
        String json = text.get();
        long seedValue;
        String typed = seed.getText().strip();
        try {
            seedValue = typed.isEmpty() ? System.nanoTime() : Long.parseLong(typed);
        } catch (NumberFormatException e) {
            seedValue = typed.hashCode();
        }
        long finalSeed = seedValue;
        summary.setText("Rolling…");
        Thread worker = new Thread(() -> {
            LootRoller.Summary result = LootRoller.simulate(json, tables, count, finalSeed);
            SwingUtilities.invokeLater(() -> {
                if (mine == generation) {
                    show(result);
                }
            });
        }, "m0-loot-roll");
        worker.setDaemon(true);
        worker.start();
    }

    private void show(LootRoller.Summary result) {
        model.setRowCount(0);
        if (result.error() != null) {
            summary.setText(result.error());
            notes.setText("");
            return;
        }
        for (Map.Entry<String, Long> e : result.totals().entrySet()) {
            double per = e.getValue() / (double) result.rolls();
            double share = 100.0 * result.appeared().getOrDefault(e.getKey(), 0) / result.rolls();
            model.addRow(new Object[]{e.getKey(), e.getValue(), String.format(Locale.ROOT, "%.3f", per),
                    String.format(Locale.ROOT, "%.1f%%", share)});
        }
        summary.setText(result.rolls() + " roll(s), " + result.totals().size() + " kind(s) of item, " + result.empty() + " gave nothing"
                + (result.rolls() > 0 ? String.format(Locale.ROOT, " (%.1f%%)", 100.0 * result.empty() / result.rolls()) : ""));
        notes.setText(result.notes().isEmpty() ? "" : "Assumed: " + String.join(" ", result.notes()));
    }
}
