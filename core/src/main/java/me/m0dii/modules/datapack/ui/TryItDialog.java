package me.m0dii.modules.datapack.ui;

import me.m0dii.modules.datapack.DatapackGame;

import javax.swing.*;
import java.awt.*;
import java.awt.datatransfer.StringSelection;
import java.util.List;
import java.util.Locale;

/**
 * Commands to try a new item or block in the world: give it to yourself, or put it on the ground below you. Offsets
 * are relative to you and can be changed. Items are shown through the {@code item_model} component, so no mod is needed.
 */
final class TryItDialog extends JDialog {
    private final DatapackGame game;
    private final String packFolder;
    private final String id;
    private final JLabel packState = new JLabel("Checking the resource pack…");
    private final SuggestField base;
    private final JSpinner count = new JSpinner(new SpinnerNumberModel(1, 1, 99, 1));
    private final JTextField customName = new JTextField(14);
    private final JSpinner dx = offset(0.0);
    private final JSpinner dy;
    private final JSpinner dz = offset(0.0);
    private final JSpinner scale = new JSpinner(new SpinnerNumberModel(1.0, 0.1, 16.0, 0.25));
    private final JTextArea give = area();
    private final JTextArea place = area();
    private final JTextArea remove = area();
    private final JLabel status = new JLabel(" ");

    TryItDialog(Window owner, DatapackGame game, String packFolder, String id, boolean flat, String placement) {
        super(owner, "Try " + id + " in the game", ModalityType.MODELESS);
        this.game = game;
        this.packFolder = packFolder;
        this.id = id;
        this.base = new SuggestField("minecraft:paper", 22, () -> game.registryIds("minecraft:item"));
        this.dy = offset(flat ? 0.0 : -0.5);
        JPanel form = new JPanel(new GridBagLayout());
        form.setBorder(BorderFactory.createEmptyBorder(10, 12, 6, 12));
        GridBagConstraints c = new GridBagConstraints();
        c.insets = new Insets(3, 4, 3, 4);
        c.anchor = GridBagConstraints.WEST;
        int row = 0;
        row = line(form, c, row, "Shown on item", base);
        row = line(form, c, row, "Amount", count);
        row = line(form, c, row, "Name (blank: from the id)", customName);
        JPanel offsets = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        offsets.add(new JLabel("right/left"));
        offsets.add(dx);
        offsets.add(new JLabel("up/down"));
        offsets.add(dy);
        offsets.add(new JLabel("forward/back"));
        offsets.add(dz);
        offsets.add(new JLabel("size"));
        offsets.add(scale);
        row = line(form, c, row, "Place at (~ ~ ~)", offsets);

        c.gridx = 0;
        c.gridy = row++;
        c.gridwidth = 2;
        form.add(packState, c);
        refreshState();
        JButton enable = new JButton("Turn on this resource pack and reload");
        enable.setToolTipText("The pack has to be on for textures and models to show");
        enable.addActionListener(e -> {
            status.setText("Reloading resources…");
            game.enableResourcePack(packFolder).whenComplete((message, failure) -> SwingUtilities.invokeLater(() -> {
                status.setText(failure != null ? "Failed: " + failure.getMessage() : message);
                refreshState();
            }));
        });
        c.gridx = 0;
        c.gridy = row;
        c.gridwidth = 2;
        form.add(enable, c);

        JPanel commands = new JPanel();
        commands.setLayout(new BoxLayout(commands, BoxLayout.Y_AXIS));
        commands.add(block("Give to you", give));
        commands.add(block("Put it on the ground (an item display)", place));
        commands.add(block("Remove what you placed nearby", remove));
        if (placement != null) {
            JTextArea placeBlock = area();
            placeBlock.setText("execute at @s positioned ^ ^ ^2 align xyz run function " + placement);
            JTextArea removeBlock = area();
            removeBlock.setText("execute at @s positioned ^ ^ ^2 align xyz run function " + placement + "_remove");
            commands.add(block("Place it as a block, 2 blocks ahead (your placement function; reload first if you just added it)", placeBlock));
            commands.add(block("Remove that block", removeBlock));
        }

        add(form, BorderLayout.NORTH);
        add(commands, BorderLayout.CENTER);
        status.setBorder(BorderFactory.createEmptyBorder(4, 12, 8, 12));
        add(status, BorderLayout.SOUTH);

        Runnable update = this::update;
        base.addActionListener(e -> update.run());
        base.getDocument().addDocumentListener(new SimpleListener(update));
        customName.getDocument().addDocumentListener(new SimpleListener(update));
        for (JSpinner spinner : List.of(count, dx, dy, dz, scale)) {
            spinner.addChangeListener(e -> update.run());
        }
        update();
        setSize(760, 560);
        setLocationRelativeTo(owner);
    }

    /** Without the pack on, the game cannot find the item's model and draws the purple-and-black missing model. */
    private java.util.concurrent.CompletableFuture<Boolean> ensurePackOn() {
        return game.resourcePackState(packFolder).thenCompose(state -> {
            if (state.equals("on")) {
                return java.util.concurrent.CompletableFuture.completedFuture(true);
            }
            SwingUtilities.invokeLater(() -> status.setText("Turning on the resource pack first…"));
            return game.enableResourcePack(packFolder).thenApply(message -> {
                SwingUtilities.invokeLater(this::refreshState);
                return true;
            });
        });
    }

    private void refreshState() {
        game.resourcePackState(packFolder).whenComplete((state, failure) -> SwingUtilities.invokeLater(() -> {
            if (failure != null) {
                packState.setText(" ");
                return;
            }
            packState.setText(switch (state) {
                case "on" -> "Resource pack " + packFolder + " is on.";
                case "off" -> "Resource pack " + packFolder + " is OFF, so the item will show as a purple-and-black cube. Running a command turns it on.";
                default -> "The game does not list " + packFolder + " as a resource pack (it needs a valid pack.mcmeta).";
            });
        }));
    }

    private static JSpinner offset(double start) {
        JSpinner spinner = new JSpinner(new SpinnerNumberModel(start, -64.0, 64.0, 0.5));
        ((JSpinner.DefaultEditor) spinner.getEditor()).getTextField().setColumns(4);
        return spinner;
    }

    private static JTextArea area() {
        JTextArea area = new JTextArea(3, 60);
        area.setEditable(false);
        area.setLineWrap(true);
        area.setWrapStyleWord(false);
        area.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 12));
        return area;
    }

    private static int line(JPanel form, GridBagConstraints c, int row, String label, JComponent field) {
        c.gridx = 0;
        c.gridy = row;
        c.gridwidth = 1;
        form.add(new JLabel(label), c);
        c.gridx = 1;
        form.add(field, c);
        return row + 1;
    }

    private JComponent block(String title, JTextArea area) {
        JPanel panel = new JPanel(new BorderLayout(6, 0));
        panel.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createEmptyBorder(4, 12, 4, 12),
                BorderFactory.createTitledBorder(title)));
        panel.add(new JScrollPane(area), BorderLayout.CENTER);
        JPanel buttons = new JPanel(new GridLayout(0, 1, 0, 4));
        JButton run = new JButton("Run", Icons.of(Icons.Name.RUN));
        run.addActionListener(e -> {
            status.setText("Running…");
            ensurePackOn().thenCompose(ready -> game.run(List.of(area.getText()))).whenComplete((lines, failure) -> SwingUtilities.invokeLater(() -> status.setText(
                    failure != null ? "Failed: " + failure.getMessage() : lines.isEmpty() ? "Ran it." : String.join(" ", lines))));
        });
        JButton copy = new JButton("Copy", Icons.of(Icons.Name.COPY));
        copy.addActionListener(e -> {
            Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new StringSelection(area.getText()), null);
            status.setText("Copied.");
        });
        buttons.add(run);
        buttons.add(copy);
        panel.add(buttons, BorderLayout.EAST);
        return panel;
    }

    private static String number(double value) {
        return String.format(Locale.ROOT, "%s", value == Math.rint(value) ? String.valueOf((long) value) : String.valueOf(value));
    }

    private static String relative(double value) {
        return value == 0 ? "~" : "~" + number(value);
    }

    private void update() {
        String item = base.getText().strip().isEmpty() ? "minecraft:paper" : base.getText().strip();
        String typed = customName.getText().strip();
        // Without a typed name the item is named like a normal one ("Ruby Ore"), not after the item it is shown on.
        String name = (typed.isEmpty() ? me.m0dii.modules.datapack.PlacementFunctions.titleOf(id.substring(id.indexOf(':') + 1)) : typed)
                .replace("\\", "\\\\").replace("\"", "\\\"");
        String giveComponents = "minecraft:item_model=\"" + id + "\"" + (name.isEmpty() ? "" : ",minecraft:item_name={text:\"" + name + "\"}");
        String components = "\"minecraft:item_model\":\"" + id + "\"" + (name.isEmpty() ? "" : ",\"minecraft:item_name\":{text:\"" + name + "\"}");
        give.setText("give @s " + item + "[" + giveComponents + "] " + count.getValue());
        double size = ((Number) scale.getValue()).doubleValue();
        String transform = size == 1.0 ? "" : ",transformation:{left_rotation:[0f,0f,0f,1f],right_rotation:[0f,0f,0f,1f],translation:[0f,0f,0f],scale:["
                + number(size) + "f," + number(size) + "f," + number(size) + "f]}";
        place.setText("summon minecraft:item_display " + relative(((Number) dx.getValue()).doubleValue()) + " "
                + relative(((Number) dy.getValue()).doubleValue()) + " " + relative(((Number) dz.getValue()).doubleValue())
                + " {Tags:[\"m0preview\"],item:{id:\"" + item + "\",count:1,components:{" + components + "}},item_display:\"none\"" + transform + "}");
        remove.setText("kill @e[type=minecraft:item_display,tag=m0preview,distance=..16]");
    }

    private record SimpleListener(Runnable action) implements javax.swing.event.DocumentListener {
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
