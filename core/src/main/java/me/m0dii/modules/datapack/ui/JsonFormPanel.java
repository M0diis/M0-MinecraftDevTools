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
    /** Sections the user folded, by path, so a rebuild keeps them folded. */
    private final java.util.Set<String> folded = new java.util.HashSet<>();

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
        rebuild(valid, false);
        return valid;
    }

    private void rebuild(boolean valid, boolean fromForm) {
        Component focus = KeyboardFocusManager.getCurrentKeyboardFocusManager().getFocusOwner();
        boolean keepFocus = fromForm || focus != null && SwingUtilities.isDescendingFrom(focus, this);
        removeAll();
        nodes = 0;
        if (!valid) {
            add(new JLabel("Fix the JSON errors to use the form."));
        } else {
            add(node(document, "", replacement -> document = replacement, ""));
        }
        add(Box.createVerticalGlue());
        revalidate();
        repaint();
        // The button that was clicked is gone after a rebuild; keep focus here so it doesn't jump to the toolbar.
        // A rebuild caused by typing in the text editor must leave the caret there.
        setFocusable(true);
        if (keepFocus) {
            requestFocusInWindow();
        }
    }

    /** Publishes the document; a structural change also rebuilds the form. */
    private void publish(boolean structural) {
        changed.accept(JsonTools.pretty(document));
        if (structural) {
            SwingUtilities.invokeLater(() -> rebuild(true, true));
        }
    }

    private JComponent node(JsonElement element, String key, Consumer<JsonElement> set, String trail) {
        if (++nodes > MAX_NODES) {
            return new JLabel("Too large for the form; use the text view.");
        }
        if (element.isJsonObject()) {
            JsonObject object = element.getAsJsonObject();
            JPanel box = column();
            for (String name : new ArrayList<>(object.keySet())) {
                JsonElement child = object.get(name);
                String childTrail = trail + "/" + name;
                box.add(row(name, child, node(child, key.isEmpty() ? name : key + "/" + name, v -> object.add(name, v), childTrail), () -> {
                    object.remove(name);
                    publish(true);
                }, childTrail));
            }
            JButton add = smallButton("Add field");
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
                String childTrail = trail + "/" + i;
                box.add(row(String.valueOf(i + 1), child, node(child, key, v -> array.set(index, v), childTrail), () -> {
                    array.remove(index);
                    publish(true);
                }, childTrail));
            }
            JButton add = smallButton("Add item");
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
            JTextField field = new JTextField(primitive.getAsString(), 8);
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

    /**
     * A scalar is a label and its editor on one line; an object or list is a heading with a fold arrow and a count,
     * and its content below, behind a guide line.
     */
    private JComponent row(String label, JsonElement value, JComponent editor, Runnable remove, String trail) {
        JButton delete = Chrome.iconButton(Icons.Name.DELETE, "Remove " + label, remove);
        delete.setIcon(Icons.of(Icons.Name.DELETE, 14, Chrome.muted()));
        boolean nested = value.isJsonObject() || value.isJsonArray();
        JPanel row = column();
        if (!nested) {
            JPanel line = new JPanel(new BorderLayout(8, 0));
            line.setBorder(BorderFactory.createEmptyBorder(2, 0, 2, 0));
            JLabel name = new JLabel(label);
            name.setForeground(Chrome.muted());
            name.setPreferredSize(new Dimension(128, name.getPreferredSize().height));
            name.setToolTipText(label);
            line.add(name, BorderLayout.WEST);
            if (editor instanceof JTextField field && !(editor instanceof SuggestField)) {
                // Numbers stay narrow.
                JPanel narrow = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
                field.setColumns(8);
                narrow.add(field);
                line.add(narrow, BorderLayout.CENTER);
            } else if (editor instanceof JCheckBox) {
                JPanel narrow = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
                narrow.add(editor);
                line.add(narrow, BorderLayout.CENTER);
            } else {
                line.add(editor, BorderLayout.CENTER);
            }
            line.add(delete, BorderLayout.EAST);
            row.add(left(line));
            return left(row);
        }
        boolean closed = folded.contains(trail);
        int size = value.isJsonObject() ? value.getAsJsonObject().size() : value.getAsJsonArray().size();
        JPanel head = new JPanel(new BorderLayout(6, 0));
        head.setBorder(BorderFactory.createEmptyBorder(4, 0, 2, 0));
        JToggleButton fold = new JToggleButton(Icons.of(Icons.Name.CHEVRON, 14, Chrome.muted()));
        fold.setSelected(closed);
        fold.setFocusable(false);
        fold.setBorderPainted(false);
        fold.setContentAreaFilled(false);
        fold.setRolloverIcon(Icons.of(Icons.Name.CHEVRON, 14, UIManager.getColor("Label.foreground")));
        fold.setSelectedIcon(rotated(Icons.of(Icons.Name.CHEVRON, 14, Chrome.muted())));
        JLabel name = new JLabel(label);
        name.setFont(name.getFont().deriveFont(Font.BOLD));
        JLabel count = new JLabel(size + (value.isJsonObject() ? (size == 1 ? " field" : " fields") : (size == 1 ? " item" : " items")));
        count.setFont(count.getFont().deriveFont(count.getFont().getSize2D() - 1.5f));
        count.setForeground(Chrome.muted());
        count.setBorder(BorderFactory.createCompoundBorder(new Chrome.RoundedBorder(
                UIManager.getColor("Component.borderColor"), 8), BorderFactory.createEmptyBorder(0, 6, 0, 6)));
        JPanel title = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 0));
        title.add(fold);
        title.add(name);
        title.add(count);
        head.add(title, BorderLayout.WEST);
        head.add(delete, BorderLayout.EAST);
        row.add(left(head));
        editor.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createEmptyBorder(0, 9, 0, 0),
                BorderFactory.createCompoundBorder(
                        BorderFactory.createMatteBorder(0, 1, 0, 0, UIManager.getColor("Component.borderColor")),
                        BorderFactory.createEmptyBorder(0, 12, 4, 0))));
        editor.setVisible(!closed);
        fold.addActionListener(e -> {
            if (fold.isSelected()) {
                folded.add(trail);
            } else {
                folded.remove(trail);
            }
            editor.setVisible(!fold.isSelected());
            revalidate();
            repaint();
        });
        row.add(editor instanceof JComponent c ? left(c) : editor);
        return left(row);
    }

    /** The chevron turned to point right, for a folded section. */
    private static Icon rotated(Icon icon) {
        return new Icon() {
            @Override
            public void paintIcon(Component c, Graphics g, int x, int y) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.rotate(-Math.PI / 2, x + getIconWidth() / 2.0, y + getIconHeight() / 2.0);
                icon.paintIcon(c, g2, x, y);
                g2.dispose();
            }

            @Override
            public int getIconWidth() {
                return icon.getIconWidth();
            }

            @Override
            public int getIconHeight() {
                return icon.getIconHeight();
            }
        };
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
        JPanel row = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 2));
        row.add(button);
        return left(row);
    }

    private static JButton smallButton(String text) {
        JButton button = new JButton(text, Icons.of(Icons.Name.NEW_FILE, 12, Chrome.muted()));
        button.putClientProperty("JButton.buttonType", "toolBarButton");
        button.setForeground(Chrome.muted());
        button.setMargin(new Insets(0, 4, 0, 6));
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
        return true;
    }

    @Override
    public boolean getScrollableTracksViewportHeight() {
        return false;
    }
}
