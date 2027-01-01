package me.m0dii.modules.datapack.ui;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import me.m0dii.modules.datapack.JsonTools;

import javax.swing.*;
import java.awt.*;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * Form for a tag file: the {@code replace} flag and the list of entries. An entry is an id, {@code #tag} or an
 * object with {@code id} and {@code required}; objects keep their extra fields when edited.
 */
final class TagFormPanel extends JPanel implements FormView {
    private final String registry;
    private final Supplier<List<String>> candidates;
    private final Consumer<String> changed;
    private final java.util.function.Function<String, Icon> icons;
    private JsonObject document = new JsonObject();

    TagFormPanel(String registry, Supplier<List<String>> candidates, java.util.function.Function<String, Icon> icons,
                 Consumer<String> changed) {
        this.icons = icons;
        super(new BorderLayout());
        this.registry = registry;
        this.candidates = candidates;
        this.changed = changed;
        setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));
    }

    @Override
    public boolean load(String text) {
        boolean valid = JsonTools.syntaxError(text).isEmpty() && JsonParser.parseString(text).isJsonObject();
        if (valid) {
            document = JsonParser.parseString(text).getAsJsonObject();
        }
        rebuild(valid);
        return valid;
    }

    private JsonArray values() {
        JsonElement existing = document.get("values");
        if (existing == null || !existing.isJsonArray()) {
            JsonArray created = new JsonArray();
            document.add("values", created);
            return created;
        }
        return existing.getAsJsonArray();
    }

    private void rebuild(boolean valid) {
        removeAll();
        if (!valid) {
            add(new JLabel("Fix the JSON errors to use the form."), BorderLayout.NORTH);
            revalidate();
            repaint();
            return;
        }
        JPanel top = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 2));
        top.add(new JLabel("Tag of " + registry));
        JCheckBox replace = new JCheckBox("Replace entries from other packs",
                document.has("replace") && document.get("replace").getAsBoolean());
        replace.addActionListener(e -> {
            if (replace.isSelected()) {
                document.addProperty("replace", true);
            } else {
                document.remove("replace");
            }
            publish(false);
        });
        top.add(replace);

        JPanel rows = new JPanel();
        rows.setLayout(new BoxLayout(rows, BoxLayout.Y_AXIS));
        JsonArray values = values();
        for (int i = 0; i < values.size(); i++) {
            rows.add(row(values, i));
        }
        JPanel list = new JPanel(new BorderLayout());
        list.add(rows, BorderLayout.NORTH);

        SuggestField add = new SuggestField("", 24, candidates);
        add.putClientProperty("JTextField.placeholderText", "Add an id or #tag");
        JButton addButton = new JButton("Add");
        Runnable addIt = () -> {
            String id = add.getText().strip();
            if (!id.isEmpty()) {
                values().add(id);
                publish(true);
            }
        };
        addButton.addActionListener(e -> addIt.run());
        add.addActionListener(e -> addIt.run());
        JPanel bottom = new JPanel(new BorderLayout(4, 0));
        bottom.add(add, BorderLayout.CENTER);
        bottom.add(addButton, BorderLayout.EAST);

        add(top, BorderLayout.NORTH);
        add(new JScrollPane(list), BorderLayout.CENTER);
        add(bottom, BorderLayout.SOUTH);
        revalidate();
        repaint();
    }

    private JComponent row(JsonArray values, int index) {
        JsonElement entry = values.get(index);
        boolean object = entry.isJsonObject();
        String id = object ? idOf(entry.getAsJsonObject()) : entry.getAsString();
        SuggestField field = new SuggestField(id, 20, candidates);
        String[] last = {id};
        Runnable apply = () -> {
            String text = field.getText().strip();
            if (!text.equals(last[0])) {
                last[0] = text;
                edit(values, index, text);
            }
        };
        field.addActionListener(e -> apply.run());
        field.addFocusListener(new java.awt.event.FocusAdapter() {
            @Override
            public void focusLost(java.awt.event.FocusEvent e) {
                apply.run();
            }
        });
        JButton remove = new JButton("✕");
        remove.setToolTipText("Remove");
        remove.addActionListener(e -> {
            values.remove(index);
            publish(true);
        });
        JPanel row = new JPanel(new BorderLayout(4, 0));
        row.setMaximumSize(new Dimension(Integer.MAX_VALUE, 30));
        row.add(new JLabel(icons.apply(id)), BorderLayout.WEST);
        row.add(field, BorderLayout.CENTER);
        JPanel right = new JPanel(new FlowLayout(FlowLayout.RIGHT, 2, 0));
        if (object) {
            JCheckBox required = new JCheckBox("required",
                    !entry.getAsJsonObject().has("required") || entry.getAsJsonObject().get("required").getAsBoolean());
            required.addActionListener(e -> {
                entry.getAsJsonObject().addProperty("required", required.isSelected());
                publish(false);
            });
            right.add(required);
        }
        right.add(remove);
        row.add(right, BorderLayout.EAST);
        return row;
    }

    private static String idOf(JsonObject object) {
        return object.has("id") && object.get("id").isJsonPrimitive() ? object.get("id").getAsString() : "";
    }

    private void edit(JsonArray values, int index, String text) {
        if (text.isEmpty()) {
            return;
        }
        JsonElement entry = values.get(index);
        if (entry.isJsonObject()) {
            entry.getAsJsonObject().addProperty("id", text);
        } else {
            values.set(index, new JsonPrimitive(text));
        }
        publish(false);
    }

    private void publish(boolean structural) {
        changed.accept(JsonTools.pretty(document));
        if (structural) {
            SwingUtilities.invokeLater(() -> rebuild(true));
        }
    }
}
