package me.m0dii.modules.datapack.ui;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import me.m0dii.modules.datapack.JsonTools;

import javax.swing.*;
import java.awt.*;
import java.awt.event.FocusAdapter;
import java.awt.event.FocusEvent;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Function;

/** A form generated from the shape of a JSON document. Every change is reported as the new document text. */
final class JsonFormPanel extends JPanel implements Scrollable, FormView {
    private static final int MAX_NODES = 1500;

    private final Consumer<String> changed;
    private final Function<String, List<String>> suggestions;
    private JsonElement document = new JsonObject();
    private int nodes;

    private final java.util.function.BiFunction<String, String, List<String>> fieldHints;

    JsonFormPanel(Function<String, List<String>> suggestions, Consumer<String> changed) {
        this(suggestions, (path, type) -> List.of(), changed);
    }

    /** @param fieldHints field names the game's own files use at a path (and for a {@code type}), for the "+ field" prompt */
    JsonFormPanel(Function<String, List<String>> suggestions,
                  java.util.function.BiFunction<String, String, List<String>> fieldHints, Consumer<String> changed) {
        this.fieldHints = fieldHints;
        this.suggestions = suggestions;
        this.changed = changed;
        setLayout(new BoxLayout(this, BoxLayout.Y_AXIS));
        setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));
    }

    /** Shows the document; returns false (and a hint) when the text does not parse. */
    @Override
    public boolean load(String text) {
        boolean valid = JsonTools.syntaxError(text).isEmpty();
        if (valid) {
            document = JsonParser.parseString(text);
        }
        rebuild(valid);
        return valid;
    }

    private void rebuild(boolean valid) {
        removeAll();
        nodes = 0;
        if (!valid) {
            add(new JLabel("Fix the JSON errors to use the form."));
        } else {
            add(node(document, "", replacement -> document = replacement));
        }
        add(Box.createVerticalGlue());
        revalidate();
        repaint();
        // The button that was clicked is gone after a rebuild; keep focus here so it doesn't jump to the toolbar.
        setFocusable(true);
        requestFocusInWindow();
    }

    /** Publishes the document; a structural change also rebuilds the form. */
    private void publish(boolean structural) {
        changed.accept(JsonTools.pretty(document));
        if (structural) {
            SwingUtilities.invokeLater(() -> rebuild(true));
        }
    }

    private JComponent node(JsonElement element, String key, Consumer<JsonElement> set) {
        if (++nodes > MAX_NODES) {
            return new JLabel("Too large for the form; use the text view.");
        }
        if (element.isJsonObject()) {
            JsonObject object = element.getAsJsonObject();
            JPanel box = column();
            for (String name : new ArrayList<>(object.keySet())) {
                JsonElement child = object.get(name);
                box.add(row(name, child, node(child, key.isEmpty() ? name : key + "/" + name, v -> object.add(name, v)), () -> {
                    object.remove(name);
                    publish(true);
                }));
            }
            JButton add = smallButton("+ field");
            add.addActionListener(e -> {
                String type = object.has("type") && object.get("type").isJsonPrimitive() ? object.get("type").getAsString() : null;
                List<String> known = fieldHints.apply(key, type);
                if (known.isEmpty()) {
                    known = builtInHints(key);
                }
                List<String> hints = known.stream().filter(h -> !object.has(h)).toList();
                JComboBox<String> nameBox = new JComboBox<>(hints.toArray(String[]::new));
                nameBox.setEditable(true);
                nameBox.setSelectedItem("");
                JComboBox<String> typeBox = new JComboBox<>(KINDS);
                Object[] prompt = {hints.isEmpty() ? "Field name" : "Field name (suggestions come from the game's own files)", nameBox,
                        "Value type", typeBox};
                if (JOptionPane.showConfirmDialog(this, prompt, "Add field", JOptionPane.OK_CANCEL_OPTION,
                        JOptionPane.PLAIN_MESSAGE) != JOptionPane.OK_OPTION) {
                    return;
                }
                // An editable combo only commits typed text on Enter or focus loss; read the editor itself.
                Object typed = nameBox.getEditor().getItem();
                String name = typed == null ? "" : typed.toString().strip();
                if (!name.isBlank() && !object.has(name)) {
                    object.add(name, newValue(typeBox.getSelectedIndex()));
                    publish(true);
                }
            });
            box.add(buttonRow(add));
            return box;
        }
        if (element.isJsonArray()) {
            JsonArray array = element.getAsJsonArray();
            JPanel box = column();
            for (int i = 0; i < array.size(); i++) {
                int index = i;
                JsonElement child = array.get(i);
                box.add(row("#" + (i + 1), child, node(child, key, v -> array.set(index, v)), () -> {
                    array.remove(index);
                    publish(true);
                }));
            }
            JButton add = smallButton("+ item");
            add.addActionListener(e -> {
                if (array.isEmpty()) {
                    chooseValue(array::add);
                } else {
                    array.add(array.get(array.size() - 1).deepCopy());
                    publish(true);
                }
            });
            box.add(buttonRow(add));
            return box;
        }
        if (element.isJsonNull()) {
            return new JLabel("null");
        }
        JsonPrimitive primitive = element.getAsJsonPrimitive();
        if (primitive.isBoolean()) {
            JCheckBox box = new JCheckBox("", primitive.getAsBoolean());
            box.addActionListener(e -> {
                set.accept(new JsonPrimitive(box.isSelected()));
                publish(false);
            });
            return box;
        }
        if (primitive.isNumber()) {
            JTextField field = new JTextField(primitive.getAsString(), 10);
            commitOnLeave(field, () -> {
                try {
                    set.accept(new JsonPrimitive(new BigDecimal(field.getText().strip())));
                    field.putClientProperty("JComponent.outline", null);
                    publish(false);
                } catch (NumberFormatException e) {
                    field.putClientProperty("JComponent.outline", "error");
                }
            });
            return field;
        }
        SuggestField field = new SuggestField(primitive.getAsString(), 24, () -> suggestions.apply(key));
        field.setToolTipText("Type to see suggestions. Ctrl+Space or Down opens the list.");
        commitOnLeave(field, () -> {
            set.accept(new JsonPrimitive(field.getText()));
            publish(false);
        });
        return field;
    }

    /** Common field names for files outside data packs (models), where the game has no sample files to learn from. */
    private static List<String> builtInHints(String path) {
        return switch (path) {
            case "" -> List.of("parent", "textures", "elements", "display", "gui_light", "ambient_occlusion", "overrides");
            case "textures" -> List.of("all", "particle", "top", "bottom", "side", "front", "back", "north", "south", "east", "west",
                    "up", "down", "end", "layer0", "layer1", "layer2", "texture");
            case "display" -> List.of("gui", "ground", "fixed", "head", "firstperson_righthand", "firstperson_lefthand",
                    "thirdperson_righthand", "thirdperson_lefthand");
            default -> List.of();
        };
    }

    private static final String[] KINDS = {"Text", "Number", "Toggle", "Object", "List", "Null"};

    private static JsonElement newValue(int kind) {
        return switch (kind) {
            case 1 -> new JsonPrimitive(0);
            case 2 -> new JsonPrimitive(false);
            case 3 -> new JsonObject();
            case 4 -> new JsonArray();
            case 5 -> JsonNull.INSTANCE;
            default -> new JsonPrimitive("");
        };
    }

    private void chooseValue(Consumer<JsonElement> add) {
        int kind = JOptionPane.showOptionDialog(this, "What kind of value?", "Add", JOptionPane.DEFAULT_OPTION,
                JOptionPane.QUESTION_MESSAGE, null, KINDS, KINDS[0]);
        if (kind < 0) {
            return;
        }
        add.accept(newValue(kind));
        publish(true);
    }

    private static void commitOnLeave(JTextField field, Runnable commit) {
        String[] last = {field.getText()};
        Runnable ifChanged = () -> {
            if (!field.getText().equals(last[0])) {
                last[0] = field.getText();
                commit.run();
            }
        };
        field.addActionListener(e -> ifChanged.run());
        field.addFocusListener(new FocusAdapter() {
            @Override
            public void focusLost(FocusEvent e) {
                ifChanged.run();
            }
        });
    }

    /** Scalars sit beside their label, objects and lists below it. */
    private JComponent row(String label, JsonElement value, JComponent editor, Runnable remove) {
        JButton delete = smallButton("×");
        delete.setToolTipText("Remove " + label);
        delete.addActionListener(e -> remove.run());
        JLabel name = new JLabel(label);
        JPanel row = column();
        JPanel head = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 2));
        head.add(name);
        boolean nested = value.isJsonObject() || value.isJsonArray();
        if (!nested) {
            name.setPreferredSize(new Dimension(110, name.getPreferredSize().height));
            head.add(editor);
        } else {
            name.setFont(name.getFont().deriveFont(Font.BOLD));
        }
        head.add(delete);
        row.add(left(head));
        if (nested) {
            editor.setBorder(BorderFactory.createCompoundBorder(
                    BorderFactory.createMatteBorder(0, 2, 0, 0, UIManager.getColor("Component.borderColor")),
                    BorderFactory.createEmptyBorder(0, 10, 0, 0)));
            row.add(left(editor));
        }
        return left(row);
    }

    private static JPanel column() {
        JPanel panel = new JPanel();
        panel.setLayout(new BoxLayout(panel, BoxLayout.Y_AXIS));
        panel.setAlignmentX(LEFT_ALIGNMENT);
        return panel;
    }

    private static <T extends JComponent> T left(T component) {
        component.setAlignmentX(LEFT_ALIGNMENT);
        component.setMaximumSize(new Dimension(Integer.MAX_VALUE, component.getPreferredSize().height));
        return component;
    }

    private static JComponent buttonRow(JButton button) {
        JPanel row = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 2));
        row.add(button);
        return left(row);
    }

    private static JButton smallButton(String text) {
        JButton button = new JButton(text);
        button.putClientProperty("JButton.buttonType", "toolBarButton");
        button.setMargin(new Insets(0, 6, 0, 6));
        return button;
    }

    @Override
    public Dimension getPreferredScrollableViewportSize() {
        return getPreferredSize();
    }

    @Override
    public int getScrollableUnitIncrement(Rectangle visible, int orientation, int direction) {
        return 16;
    }

    @Override
    public int getScrollableBlockIncrement(Rectangle visible, int orientation, int direction) {
        return visible.height - 16;
    }

    @Override
    public boolean getScrollableTracksViewportWidth() {
        return false;
    }

    @Override
    public boolean getScrollableTracksViewportHeight() {
        return false;
    }
}
