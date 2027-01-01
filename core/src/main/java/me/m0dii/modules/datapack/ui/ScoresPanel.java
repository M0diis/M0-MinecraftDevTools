package me.m0dii.modules.datapack.ui;

import me.m0dii.modules.datapack.DatapackGame;
import me.m0dii.modules.datapack.DatapackGame.ObjectiveView;
import me.m0dii.modules.datapack.DatapackGame.ScoreEvent;

import javax.swing.*;
import javax.swing.table.AbstractTableModel;
import java.awt.*;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Every objective and score in the world, and, while tracking, a log of each change: who it was for, what it was
 * before and after, and which function command made it (double-click to jump there).
 */
final class ScoresPanel extends JPanel {
    /** Turns {@code function_id#index} into something readable, and opens it. */
    interface Sources {
        String describe(String source);

        void open(String source);
    }

    private static final int KEEP = 5000;

    private final DatapackGame game;
    private final Sources sources;
    private final JToggleButton track = new JToggleButton("Track changes");
    private final JTextField filter = new JTextField(14);
    private final JLabel summary = new JLabel("Press Track changes, then play: every score change is listed with where it came from.");
    private final Timer refresh;
    private List<Row> rows = List.of();
    private final List<ScoreEvent> events = new ArrayList<>();
    private long lastId;

    private record Row(String objective, String criteria, String holder, int value) {
    }

    private final AbstractTableModel scoreModel = new AbstractTableModel() {
        private final String[] columns = {"Objective", "Holder", "Value"};

        @Override
        public int getRowCount() {
            return shown().size();
        }

        @Override
        public int getColumnCount() {
            return columns.length;
        }

        @Override
        public String getColumnName(int column) {
            return columns[column];
        }

        @Override
        public Object getValueAt(int row, int column) {
            Row r = shown().get(row);
            return column == 0 ? r.objective() : column == 1 ? r.holder() : (Object) r.value();
        }
    };

    private final AbstractTableModel eventModel = new AbstractTableModel() {
        private final String[] columns = {"Tick", "What", "Objective", "Holder", "Change", "Where"};

        @Override
        public int getRowCount() {
            return shownEvents().size();
        }

        @Override
        public int getColumnCount() {
            return columns.length;
        }

        @Override
        public String getColumnName(int column) {
            return columns[column];
        }

        @Override
        public Object getValueAt(int row, int column) {
            ScoreEvent e = shownEvents().get(row);
            return switch (column) {
                case 0 -> e.tick();
                case 1 -> e.kind();
                case 2 -> e.objective();
                case 3 -> e.holder();
                case 4 -> change(e);
                default -> e.source() == null ? "outside functions (command, game or another mod)" : sources.describe(e.source());
            };
        }
    };

    private final JTable eventTable = new JTable(eventModel);

    ScoresPanel(DatapackGame game, Sources sources) {
        super(new BorderLayout(0, 4));
        this.game = game;
        this.sources = sources;
        setBorder(BorderFactory.createEmptyBorder(4, 4, 4, 4));

        track.setToolTipText("Remember every score change from now on, and which function line made it");
        track.addActionListener(e -> toggle());
        JButton clear = new JButton("Clear log");
        clear.addActionListener(e -> {
            events.clear();
            eventModel.fireTableDataChanged();
        });
        JButton update = new JButton("Refresh");
        update.addActionListener(e -> poll());
        filter.putClientProperty("JTextField.placeholderText", "Filter objective or holder");
        filter.getDocument().addDocumentListener(new javax.swing.event.DocumentListener() {
            @Override
            public void insertUpdate(javax.swing.event.DocumentEvent e) {
                changed();
            }

            @Override
            public void removeUpdate(javax.swing.event.DocumentEvent e) {
                changed();
            }

            @Override
            public void changedUpdate(javax.swing.event.DocumentEvent e) {
            }

            private void changed() {
                scoreModel.fireTableDataChanged();
                eventModel.fireTableDataChanged();
            }
        });
        JPanel bar = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 0));
        bar.add(track);
        bar.add(clear);
        bar.add(update);
        bar.add(filter);
        bar.add(summary);
        add(bar, BorderLayout.NORTH);

        JTable scores = new JTable(scoreModel);
        JSplitPane split = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, new JScrollPane(scores), new JScrollPane(eventTable));
        SplitMemory.remember(split, "scores");
        split.setResizeWeight(0.35);
        add(split, BorderLayout.CENTER);
        eventTable.getColumnModel().getColumn(0).setPreferredWidth(60);
        eventTable.getColumnModel().getColumn(5).setPreferredWidth(220);
        eventTable.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                int row = eventTable.rowAtPoint(e.getPoint());
                if (e.getClickCount() == 2 && row >= 0) {
                    String source = shownEvents().get(eventTable.convertRowIndexToModel(row)).source();
                    if (source != null) {
                        sources.open(source);
                    }
                }
            }
        });
        eventTable.setAutoCreateRowSorter(false);

        refresh = new Timer(1000, e -> {
            if (isShowing()) {
                poll();
            }
        });
    }

    // The timer runs only while the panel is in a window: left running, its events keep Java from exiting.

    @Override
    public void addNotify() {
        super.addNotify();
        refresh.start();
    }

    @Override
    public void removeNotify() {
        refresh.stop();
        super.removeNotify();
    }

    private static String change(ScoreEvent e) {
        if (e.objective() != null && e.holder().isEmpty()) {
            return "";
        }
        if (e.after() == null) {
            return (e.before() == null ? "?" : e.before()) + " → removed";
        }
        if (e.before() == null) {
            return "new → " + e.after();
        }
        int delta = e.after() - e.before();
        return e.before() + " → " + e.after() + " (" + (delta >= 0 ? "+" : "") + delta + ")";
    }

    private List<Row> shown() {
        String query = filter.getText().strip().toLowerCase(Locale.ROOT);
        return query.isEmpty() ? rows : rows.stream().filter(r -> r.objective().toLowerCase(Locale.ROOT).contains(query)
                || r.holder().toLowerCase(Locale.ROOT).contains(query)).toList();
    }

    /** Newest first. */
    private List<ScoreEvent> shownEvents() {
        String query = filter.getText().strip().toLowerCase(Locale.ROOT);
        List<ScoreEvent> out = new ArrayList<>();
        for (int i = events.size() - 1; i >= 0; i--) {
            ScoreEvent e = events.get(i);
            if (query.isEmpty() || e.objective().toLowerCase(Locale.ROOT).contains(query)
                    || e.holder().toLowerCase(Locale.ROOT).contains(query)) {
                out.add(e);
            }
        }
        return out;
    }

    private void toggle() {
        boolean on = track.isSelected();
        game.scoreTracking(on, on).whenComplete((v, failure) -> SwingUtilities.invokeLater(() -> {
            if (failure != null) {
                track.setSelected(false);
                summary.setText(failure.getCause() != null ? failure.getCause().getMessage() : failure.getMessage());
                return;
            }
            if (on) {
                events.clear();
                lastId = 0;
                eventModel.fireTableDataChanged();
            }
            poll();
        }));
    }

    private void poll() {
        game.scoreboard().whenComplete((objectives, failure) -> SwingUtilities.invokeLater(() -> {
            if (failure != null) {
                summary.setText(failure.getCause() != null ? failure.getCause().getMessage() : failure.getMessage());
                return;
            }
            List<Row> next = new ArrayList<>();
            for (ObjectiveView objective : objectives) {
                if (objective.scores().isEmpty()) {
                    continue;
                }
                objective.scores().forEach((holder, value) ->
                        next.add(new Row(objective.name(), objective.criteria(), holder, value)));
            }
            rows = next;
            scoreModel.fireTableDataChanged();
            summary.setText(objectives.size() + " objectives, " + next.size() + " scores"
                    + (track.isSelected() ? ", tracking: " + events.size() + " changes" : ""));
        }));
        if (track.isSelected()) {
            game.scoreEvents(lastId).whenComplete((found, failure) -> SwingUtilities.invokeLater(() -> {
                if (failure != null || found.isEmpty()) {
                    return;
                }
                events.addAll(found);
                lastId = found.getLast().id();
                while (events.size() > KEEP) {
                    events.removeFirst();
                }
                eventModel.fireTableDataChanged();
            }));
        }
    }
}
