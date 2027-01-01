package me.m0dii.modules.datapack.ui;

import me.m0dii.modules.datapack.DatapackGame;
import me.m0dii.modules.datapack.DatapackGame.FunctionStats;
import me.m0dii.modules.datapack.DatapackGame.Profile;

import javax.swing.*;
import javax.swing.table.AbstractTableModel;
import java.awt.*;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;

/**
 * Function tick cost and coverage. While recording, the game counts every command of every function and the time it
 * takes; this panel shows the totals per function and can paint which lines of an open function ran.
 */
final class ProfilePanel extends JPanel {
    /** A server tick has 50 ms. */
    private static final double TICK_MS = 50.0;
    private static final String[] COLUMNS = {"Function", "Calls", "Calls/tick", "ms/tick", "% of tick", "µs/call"};

    private final DatapackGame game;
    private final Consumer<Profile> onProfile;
    private final Consumer<String> openFunction;
    private final JToggleButton record = new JToggleButton("Record");
    private final JToggleButton coverage = new JToggleButton("Coverage");
    private final JLabel summary = new JLabel("Not recording. Press Record, play for a while, then read the table.");
    private final Timer refresh;
    private Profile profile = Profile.EMPTY;
    private final AbstractTableModel model = new AbstractTableModel() {
        @Override
        public int getRowCount() {
            return profile.functions().size();
        }

        @Override
        public int getColumnCount() {
            return COLUMNS.length;
        }

        @Override
        public String getColumnName(int column) {
            return COLUMNS[column];
        }

        @Override
        public Class<?> getColumnClass(int column) {
            return column == 0 ? String.class : Double.class;
        }

        @Override
        public Object getValueAt(int row, int column) {
            FunctionStats f = profile.functions().get(row);
            double perTick = profile.ticks() == 0 ? Double.NaN : 1.0 * f.selfNanos() / profile.ticks() / 1e6;
            return switch (column) {
                case 0 -> f.id();
                case 1 -> (double) f.calls();
                case 2 -> profile.ticks() == 0 ? Double.NaN : (double) f.calls() / profile.ticks();
                case 3 -> perTick;
                case 4 -> perTick * 100.0 / TICK_MS;
                default -> f.calls() == 0 ? 0.0 : f.selfNanos() / 1e3 / f.calls();
            };
        }
    };

    ProfilePanel(DatapackGame game, Consumer<Profile> onProfile, Consumer<String> openFunction) {
        super(new BorderLayout(0, 4));
        this.game = game;
        this.onProfile = onProfile;
        this.openFunction = openFunction;
        setBorder(BorderFactory.createEmptyBorder(4, 4, 4, 4));

        record.setToolTipText("Count function calls and time every command until you stop");
        record.addActionListener(e -> toggleRecording());
        coverage.setToolTipText("Colour the lines of open functions: green ran, red never ran while recording");
        coverage.addActionListener(e -> onProfile.accept(coverage.isSelected() ? profile : null));
        JButton reset = new JButton("Reset");
        reset.addActionListener(e -> send(record.isSelected(), true));
        JButton update = new JButton("Refresh");
        update.addActionListener(e -> poll());
        JPanel bar = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 0));
        bar.add(record);
        bar.add(reset);
        bar.add(update);
        bar.add(coverage);
        bar.add(summary);
        add(bar, BorderLayout.NORTH);

        JTable table = new JTable(model);
        table.setAutoCreateRowSorter(true);
        table.setDefaultRenderer(Double.class, new javax.swing.table.DefaultTableCellRenderer() {
            @Override
            protected void setValue(Object value) {
                double d = (Double) value;
                setHorizontalAlignment(SwingConstants.RIGHT);
                setText(Double.isNaN(d) ? "-" : d == Math.rint(d) && Math.abs(d) < 1e9
                        ? String.format(Locale.ROOT, "%.0f", d) : String.format(Locale.ROOT, "%.3f", d));
            }
        });
        table.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                int row = table.rowAtPoint(e.getPoint());
                if (e.getClickCount() == 2 && row >= 0) {
                    openFunction.accept((String) table.getValueAt(row, 0));
                }
            }
        });
        add(new JScrollPane(table), BorderLayout.CENTER);

        refresh = new Timer(1000, e -> poll());
    }

    @Override
    public void removeNotify() {
        // Left running after the window closed, the timer's events would keep Java from exiting.
        refresh.stop();
        super.removeNotify();
    }

    private void toggleRecording() {
        boolean on = record.isSelected();
        // Starting fresh makes a recording mean one thing; stopping keeps the numbers to read.
        send(on, on);
        if (on) {
            refresh.start();
        } else {
            refresh.stop();
        }
    }

    private void send(boolean on, boolean reset) {
        game.profiling(on, reset).whenComplete((result, failure) -> SwingUtilities.invokeLater(() -> {
            if (failure != null) {
                record.setSelected(false);
                refresh.stop();
                summary.setText(failure.getCause() != null ? failure.getCause().getMessage() : failure.getMessage());
                return;
            }
            show(result);
        }));
    }

    private void poll() {
        game.profile().whenComplete((result, failure) -> SwingUtilities.invokeLater(() -> {
            if (failure == null) {
                show(result);
            }
        }));
    }

    private void show(Profile result) {
        profile = result;
        model.fireTableDataChanged();
        if (result.ticks() == 0 && result.functions().isEmpty()) {
            summary.setText(result.running() ? "Recording… no function has run yet." : "Nothing recorded.");
        } else {
            summary.setText(String.format(Locale.ROOT, "%s: %d ticks, tick functions %.3f ms/tick on average (%.1f%% of 50 ms), worst %.3f ms",
                    result.running() ? "Recording" : "Stopped", result.ticks(),
                    result.ticks() == 0 ? 0.0 : result.tickNanos() / 1e6 / result.ticks(),
                    result.ticks() == 0 ? 0.0 : result.tickNanos() / 1e6 / result.ticks() * 100.0 / TICK_MS,
                    result.maxTickNanos() / 1e6));
        }
        if (coverage.isSelected()) {
            onProfile.accept(result);
        }
    }

    /** The most recent totals. */
    Profile profile() {
        return profile;
    }

    boolean coverageOn() {
        return coverage.isSelected();
    }

    static FunctionStats find(Profile profile, String id) {
        List<FunctionStats> all = profile.functions();
        for (FunctionStats f : all) {
            if (f.id().equals(id)) {
                return f;
            }
        }
        return null;
    }
}
