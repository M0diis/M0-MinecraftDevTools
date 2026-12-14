package me.m0dii.modules.datapack.ui;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import me.m0dii.modules.datapack.DatapackGame;
import me.m0dii.modules.datapack.DialogText;

import javax.swing.*;
import javax.swing.border.Border;
import java.awt.*;
import java.awt.event.FocusAdapter;
import java.awt.event.FocusEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * A visual editor for the game's own dialog screens ({@code data/<ns>/dialog/*.json}): the form on the left builds
 * the JSON, the preview on the right draws it with its button grid, and clicking something in the preview jumps to
 * its settings. Dialogs can be shown in game, and added to the pause menu or the quick-actions key.
 */
final class DialogDesigner extends JPanel implements FormView {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();
    private static final String[] TYPES = {"notice", "confirmation", "multi_action", "server_links", "dialog_list"};
    private static final String[] ACTIONS = {"none", "run_command", "suggest_command", "open_url", "copy_to_clipboard", "show_dialog",
            "custom", "dynamic/run_command"};

    private final DatapackGame game;
    private final DialogAssets dialogAssets;
    private final AssetSource assets;
    private final Supplier<String> createFont;
    private final Consumer<String> editFont;
    private final Supplier<java.util.List<String>> dialogIds;
    private final String dialogId;
    private final Consumer<String> changed;
    private final BiConsumer<String, String> addToTag;
    private JsonObject root = new JsonObject();
    /** Always as wide as the pane it scrolls in, so a long value scrolls inside its own field instead of widening everything. */
    private static final class Column extends JPanel implements Scrollable {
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
            return 64;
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

    private final JPanel editor = new Column();
    private final Preview preview = new Preview();
    private final JLabel status = new JLabel(" ");
    private final Map<String, JComponent> cards = new HashMap<>();
    private String selected;

    DialogDesigner(DatapackGame game, AssetSource assets, String dialogId, Consumer<String> changed, BiConsumer<String, String> addToTag,
                   Supplier<String> createFont, Consumer<String> showGraph, Consumer<String> editFont,
                   Supplier<java.util.List<String>> dialogIds) {
        super(new BorderLayout());
        this.game = game;
        this.dialogAssets = new DialogAssets(assets);
        this.assets = assets;
        this.createFont = createFont;
        this.editFont = editFont;
        this.dialogIds = dialogIds;
        this.dialogId = dialogId;
        this.changed = changed;
        this.addToTag = addToTag;
        editor.setLayout(new BoxLayout(editor, BoxLayout.Y_AXIS));
        editor.setBorder(BorderFactory.createEmptyBorder(6, 6, 6, 6));

        JToolBar bar = new JToolBar();
        bar.setFloatable(false);
        bar.add(toolButton("Show in game", Icons.of(Icons.Name.RUN), "Opens this dialog in the game right now, as it is in this editor (no reload needed)", this::showInGame));
        bar.add(toolButton("Add to pause menu", null, "Puts a button for this dialog on the Esc menu (tag pause_screen_additions)", () -> {
            addToTag.accept("pause_screen_additions", dialogId);
            status.setText("Added. Dialogs load when a world opens, so leave and rejoin the world to see it.");
        }));
        bar.add(toolButton("Remove from pause menu", null, "Lists what is on the Esc menu and takes the ticked ones off", () -> {
            addToTag.accept("-pause_screen_additions", dialogId);
        }));
        bar.add(toolButton("Add to quick actions", null, "Opens from the quick-actions key (tag quick_actions)", () -> {
            addToTag.accept("quick_actions", dialogId);
            status.setText("Added. Dialogs load when a world opens, so leave and rejoin the world to see it.");
        }));
        bar.add(toolButton("Remove from quick actions", null, "Lists what is on the quick-actions key and takes the ticked ones off", () -> {
            addToTag.accept("-quick_actions", dialogId);
        }));
        bar.add(toolButton("Graph", null, "Shows which dialogs open which", () -> showGraph.accept(dialogId)));
        bar.addSeparator();
        bar.add(status);

        JScrollPane editorScroll = new JScrollPane(editor);
        editorScroll.setBorder(null);
        editorScroll.getVerticalScrollBar().setUnitIncrement(16);
        JSplitPane split = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, editorScroll, preview);
        split.setResizeWeight(0.4);
        split.setDividerLocation(350);
        SplitMemory.remember(split, "dialog.editor");
        split.setBorder(null);
        add(bar, BorderLayout.NORTH);
        add(split, BorderLayout.CENTER);
    }

    private static JButton toolButton(String label, Icon icon, String tip, Runnable action) {
        JButton button = new JButton(label, icon);
        button.setToolTipText(tip);
        button.setFocusable(false);
        button.putClientProperty("JButton.buttonType", "toolBarButton");
        button.addActionListener(e -> action.run());
        return button;
    }

    @Override
    public boolean load(String text) {
        try {
            JsonElement parsed = JsonParser.parseString(text);
            if (!parsed.isJsonObject()) {
                return false;
            }
            root = parsed.getAsJsonObject();
        } catch (RuntimeException e) {
            return false;
        }
        rebuild();
        return true;
    }

    private void publish(boolean structural) {
        changed.accept(GSON.toJson(root) + "\n");
        if (structural) {
            rebuild();
        } else {
            preview.repaint();
        }
    }

    private String type() {
        return root.has("type") ? root.get("type").getAsString().replace("minecraft:", "") : "notice";
    }

    /**
     * Opens the dialog for you straight away. {@code /dialog show} takes the dialog itself, so nothing has to be
     * saved or reloaded; dialogs in data packs only load when a world opens.
     */
    private void showInGame() {
        // The game sends a dialog together with every dialog it links to. Dialogs that link to each other in a loop (a
        // Back button on a page the menu opens) never finish, and the game drops the connection with a stack overflow.
        // So the links are switched off for this preview; they still work when the dialog is opened from its menu.
        JsonElement copy = root.deepCopy();
        int cut = unlink(copy);
        String snbt = me.m0dii.modules.datapack.DialogSnbt.of(copy);
        status.setText("Opening…");
        game.run(List.of("dialog show @s " + snbt)).whenComplete((lines, failure) -> SwingUtilities.invokeLater(() -> status.setText(
                failure != null ? "Failed: " + failure.getMessage()
                        : (cut > 0 ? cut + " link(s) to other dialogs are switched off in this preview. " : "")
                        + lines.stream().skip(1).findFirst().orElse("Opened it in the game."))));
    }

    private static boolean opensDialog(JsonElement element) {
        if (!element.isJsonObject()) {
            return false;
        }
        for (String key : new String[]{"type", "action"}) {
            JsonObject object = element.getAsJsonObject();
            if (object.has(key) && object.get(key).isJsonPrimitive()
                    && object.get(key).getAsString().replace("minecraft:", "").equals("show_dialog")) {
                return true;
            }
        }
        return false;
    }

    /** Removes every show_dialog action below {@code element}; returns how many there were. */
    private static int unlink(JsonElement element) {
        int cut = 0;
        if (element.isJsonObject()) {
            JsonObject object = element.getAsJsonObject();
            for (String key : new java.util.ArrayList<>(object.keySet())) {
                JsonElement child = object.get(key);
                if (opensDialog(child)) {
                    object.remove(key);
                    cut++;
                } else {
                    cut += unlink(child);
                }
            }
        } else if (element.isJsonArray()) {
            for (JsonElement child : element.getAsJsonArray()) {
                cut += unlink(child);
            }
        }
        return cut;
    }

    // ---- building the form ----

    private void rebuild() {
        editor.removeAll();
        cards.clear();
        editor.add(section("Dialog", dialogCard()));
        editor.add(section("Body", list("body", this::bodyCard, new String[][]{{"Text", "plain_message"}, {"Item", "item"}})));
        editor.add(section("Inputs", list("inputs", this::inputCard, new String[][]{{"Text box", "text"}, {"Toggle", "boolean"},
                {"Slider", "number_range"}, {"Choice", "single_option"}})));
        switch (type()) {
            case "multi_action" -> {
                editor.add(section("Buttons", list("actions", (array, index) -> buttonCard("actions/" + index, "Button " + (index + 1),
                        array.get(index).getAsJsonObject(), () -> move(array, index, -1), () -> move(array, index, 1),
                        () -> remove(array, index)), new String[][]{{"Button", "button"}})));
                editor.add(section("Exit button", optionalButton("exit_action", "Exit button")));
            }
            case "notice" -> editor.add(section("Button", optionalButton("action", "Button")));
            case "confirmation" -> {
                editor.add(section("Yes button", requiredButton("yes", "Yes")));
                editor.add(section("No button", requiredButton("no", "No")));
            }
            case "server_links" -> editor.add(section("Exit button", optionalButton("exit_action", "Exit button")));
            case "dialog_list" -> {
                editor.add(section("Dialogs", dialogsCard()));
                editor.add(section("Exit button", optionalButton("exit_action", "Exit button")));
            }
            default -> {
            }
        }
        editor.add(Box.createVerticalGlue());
        editor.revalidate();
        editor.repaint();
        preview.repaint();
        if (selected != null && cards.containsKey(selected)) {
            mark(selected);
        }
    }

    private static JPanel section(String title, JComponent body) {
        JPanel panel = new JPanel(new BorderLayout());
        panel.setBorder(BorderFactory.createTitledBorder(title));
        panel.add(body, BorderLayout.CENTER);
        panel.setAlignmentX(Component.LEFT_ALIGNMENT);
        panel.setMaximumSize(new Dimension(Integer.MAX_VALUE, panel.getPreferredSize().height + 4000));
        return panel;
    }

    private static JPanel column() {
        JPanel panel = new JPanel();
        panel.setLayout(new BoxLayout(panel, BoxLayout.Y_AXIS));
        return panel;
    }

    private static JComponent row(String label, JComponent field) {
        JPanel row = new JPanel(new BorderLayout(6, 0));
        JLabel name = new JLabel(label);
        name.setPreferredSize(new Dimension(110, 24));
        row.add(name, BorderLayout.WEST);
        row.add(field, BorderLayout.CENTER);
        row.setBorder(BorderFactory.createEmptyBorder(2, 0, 2, 0));
        row.setMaximumSize(new Dimension(Integer.MAX_VALUE, 32));
        return row;
    }

    private JComponent dialogCard() {
        JPanel card = column();
        JComboBox<String> kind = new JComboBox<>(TYPES);
        kind.setSelectedItem(type());
        kind.addActionListener(e -> {
            String chosen = (String) kind.getSelectedItem();
            if (chosen != null && !chosen.equals(type())) {
                root.addProperty("type", "minecraft:" + chosen);
                if (chosen.equals("multi_action") && !root.has("actions")) {
                    root.add("actions", new JsonArray());
                }
                if (chosen.equals("dialog_list") && !root.has("dialogs")) {
                    root.add("dialogs", new JsonArray());
                }
                if (chosen.equals("confirmation")) {
                    if (!root.has("yes")) {
                        root.add("yes", button("Yes"));
                    }
                    if (!root.has("no")) {
                        root.add("no", button("No"));
                    }
                }
                publish(true);
            }
        });
        card.add(row("Kind", kind));
        card.add(textRow(root, "title", "Title", true));
        card.add(textRow(root, "external_title", "Title on buttons", true));
        card.add(toggleRow(root, "can_close_with_escape", "Esc closes it", true));
        card.add(toggleRow(root, "pause", "Pauses the game", true));
        card.add(choiceRow(root, "after_action", "After a button", new String[]{"close", "none", "wait_for_response"}, "close"));
        if (!type().equals("notice") && !type().equals("confirmation")) {
            card.add(numberRow(root, "columns", "Grid columns", 1, 8, 1));
        }
        if (type().equals("server_links") || type().equals("dialog_list")) {
            card.add(numberRow(root, "button_width", "Button width", 1, 1024, 150));
        }
        return card;
    }

    private JComponent dialogsCard() {
        JPanel card = column();
        if (!root.has("dialogs") || !root.get("dialogs").isJsonArray()) {
            root.add("dialogs", new JsonArray());
        }
        JsonArray array = root.getAsJsonArray("dialogs");
        for (int i = 0; i < array.size(); i++) {
            int index = i;
            JPanel line = new JPanel(new BorderLayout(4, 0));
            SuggestField field = new SuggestField(array.get(i).getAsString(), 24, () -> game.dataIds("dialog").join());
            commit(field, () -> {
                array.set(index, new JsonPrimitive(field.getText().strip()));
                publish(false);
            });
            line.add(field, BorderLayout.CENTER);
            line.add(small("✕", () -> remove(array, index)), BorderLayout.EAST);
            line.setMaximumSize(new Dimension(Integer.MAX_VALUE, 30));
            card.add(line);
        }
        JButton add = new JButton("+ Dialog");
        add.addActionListener(e -> {
            array.add("minecraft:custom_options");
            publish(true);
        });
        card.add(add);
        return card;
    }

    // ---- lists ----

    private interface ItemCard {
        JComponent create(JsonArray array, int index);
    }

    private JComponent list(String key, ItemCard factory, String[][] kinds) {
        JPanel box = column();
        JsonArray array = root.has(key) && root.get(key).isJsonArray() ? root.getAsJsonArray(key) : null;
        if (array != null) {
            for (int i = 0; i < array.size(); i++) {
                if (array.get(i).isJsonObject()) {
                    box.add(factory.create(array, i));
                }
            }
        }
        box.add(adders(key, kinds));
        return box;
    }

    private JPanel adders(String key, String[][] kinds) {
        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 2));
        buttons.setAlignmentX(Component.LEFT_ALIGNMENT);
        for (String[] kind : kinds) {
            JButton add = new JButton("+ " + kind[0]);
            add.addActionListener(e -> {
                JsonArray array = root.has(key) && root.get(key).isJsonArray() ? root.getAsJsonArray(key) : new JsonArray();
                root.add(key, array);
                array.add(newItem(kind[1], array));
                selected = key + "/" + (array.size() - 1);
                publish(true);
            });
            buttons.add(add);
        }
        return buttons;
    }

    private static JsonObject button(String label) {
        JsonObject button = new JsonObject();
        button.addProperty("label", label);
        return button;
    }

    private JsonObject newItem(String kind, JsonArray siblings) {
        JsonObject item = new JsonObject();
        switch (kind) {
            case "plain_message" -> {
                item.addProperty("type", "minecraft:plain_message");
                item.addProperty("contents", "Some text");
            }
            case "item" -> {
                item.addProperty("type", "minecraft:item");
                JsonObject stack = new JsonObject();
                stack.addProperty("id", "minecraft:diamond");
                stack.addProperty("count", 1);
                item.add("item", stack);
            }
            case "text", "boolean", "number_range", "single_option" -> {
                item.addProperty("type", "minecraft:" + kind);
                String base = kind.equals("text") ? "text" : kind.equals("boolean") ? "toggle" : kind.equals("number_range") ? "amount" : "choice";
                item.addProperty("key", uniqueKey(siblings, base));
                item.addProperty("label", "Label");
                if (kind.equals("number_range")) {
                    item.addProperty("start", 0);
                    item.addProperty("end", 10);
                    item.addProperty("initial", 5);
                    item.addProperty("step", 1);
                }
                if (kind.equals("single_option")) {
                    JsonArray options = new JsonArray();
                    options.add(option("a", "Option A", true));
                    options.add(option("b", "Option B", false));
                    item.add("options", options);
                }
            }
            default -> {
                item.addProperty("label", "Button");
                JsonObject action = new JsonObject();
                action.addProperty("type", "minecraft:run_command");
                action.addProperty("command", "say hello");
                item.add("action", action);
            }
        }
        return item;
    }

    private static JsonObject option(String id, String display, boolean initial) {
        JsonObject option = new JsonObject();
        option.addProperty("id", id);
        option.addProperty("display", display);
        if (initial) {
            option.addProperty("initial", true);
        }
        return option;
    }

    private static String uniqueKey(JsonArray siblings, String base) {
        Set<String> used = new HashSet<>();
        for (JsonElement e : siblings) {
            if (e.isJsonObject() && e.getAsJsonObject().has("key")) {
                used.add(e.getAsJsonObject().get("key").getAsString());
            }
        }
        String key = base;
        for (int i = 2; used.contains(key); i++) {
            key = base + i;
        }
        return key;
    }

    private void move(JsonArray array, int index, int by) {
        int to = index + by;
        if (to < 0 || to >= array.size()) {
            return;
        }
        List<JsonElement> all = new ArrayList<>();
        array.forEach(all::add);
        JsonElement moved = all.remove(index);
        all.add(to, moved);
        while (array.size() > 0) {
            array.remove(0);
        }
        all.forEach(array::add);
        selected = null;
        publish(true);
    }

    private void remove(JsonArray array, int index) {
        array.remove(index);
        selected = null;
        publish(true);
    }

    private static Border cardBorder(boolean chosen) {
        return BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(chosen ? EditorTheme.ACCENT : UIManager.getColor("Component.borderColor"), chosen ? 2 : 1),
                BorderFactory.createEmptyBorder(chosen ? 3 : 4, chosen ? 5 : 6, chosen ? 3 : 4, chosen ? 5 : 6));
    }

    private JComponent card(String id, String title, JComponent body, Runnable up, Runnable down, Runnable delete) {
        JPanel card = new JPanel(new BorderLayout());
        card.setBorder(cardBorder(false));
        JPanel head = new JPanel(new BorderLayout());
        JLabel name = new JLabel(title);
        name.setFont(name.getFont().deriveFont(Font.BOLD));
        JPanel tools = new JPanel(new FlowLayout(FlowLayout.RIGHT, 2, 0));
        if (up != null) {
            tools.add(small("↑", up));
            tools.add(small("↓", down));
        }
        if (delete != null) {
            tools.add(small("✕", delete));
        }
        head.add(name, BorderLayout.WEST);
        head.add(tools, BorderLayout.EAST);
        card.add(head, BorderLayout.NORTH);
        card.add(body, BorderLayout.CENTER);
        card.setMaximumSize(new Dimension(Integer.MAX_VALUE, card.getPreferredSize().height + 2000));
        card.addMouseListener(new MouseAdapter() {
            @Override
            public void mousePressed(MouseEvent e) {
                mark(id);
            }
        });
        cards.put(id, card);
        JPanel gap = new JPanel(new BorderLayout());
        gap.setBorder(BorderFactory.createEmptyBorder(0, 0, 4, 0));
        gap.add(card);
        gap.setAlignmentX(Component.LEFT_ALIGNMENT);
        return gap;
    }

    private JButton small(String label, Runnable action) {
        JButton button = new JButton(label);
        button.setMargin(new Insets(0, 4, 0, 4));
        button.putClientProperty("JButton.buttonType", "toolBarButton");
        button.setFocusable(false);
        button.addActionListener(e -> action.run());
        return button;
    }

    /** Selects a card (from a click in the preview or on the card) and shows it. */
    private void mark(String id) {
        selected = id;
        cards.forEach((key, card) -> card.setBorder(cardBorder(key.equals(id))));
        JComponent target = cards.get(id);
        if (target != null) {
            target.scrollRectToVisible(new Rectangle(0, 0, target.getWidth(), target.getHeight()));
        }
        preview.repaint();
    }

    // ---- cards ----

    private JComponent bodyCard(JsonArray array, int index) {
        JsonObject item = array.get(index).getAsJsonObject();
        String type = item.has("type") ? item.get("type").getAsString().replace("minecraft:", "") : "plain_message";
        JPanel body = column();
        if (type.equals("item")) {
            JsonObject stack = item.has("item") && item.get("item").isJsonObject() ? item.getAsJsonObject("item") : new JsonObject();
            item.add("item", stack);
            SuggestField id = new SuggestField(stack.has("id") ? stack.get("id").getAsString() : "", 22, () -> game.registryIds("minecraft:item"));
            commit(id, () -> {
                stack.addProperty("id", id.getText().strip());
                publish(false);
            });
            body.add(row("Item", id));
            body.add(numberRow(stack, "count", "Amount", 1, 99, 1));
            body.add(textRow(item, "description", "Text beside it", true));
            body.add(toggleRow(item, "show_decorations", "Show count and bar", true));
            body.add(toggleRow(item, "show_tooltip", "Show tooltip", true));
            body.add(numberRow(item, "width", "Width", 1, 256, 16));
            body.add(numberRow(item, "height", "Height", 1, 256, 16));
        } else {
            body.add(textRow(item, "contents", "Text", true));
            body.add(numberRow(item, "width", "Width", 1, 1024, 200));
        }
        return card("body/" + index, type.equals("item") ? "Item" : "Text", body, () -> move(array, index, -1), () -> move(array, index, 1),
                () -> remove(array, index));
    }

    private JComponent inputCard(JsonArray array, int index) {
        JsonObject input = array.get(index).getAsJsonObject();
        String type = input.has("type") ? input.get("type").getAsString().replace("minecraft:", "") : "text";
        JPanel body = column();
        body.add(keyRow(input));
        body.add(textRow(input, "label", "Label", true));
        switch (type) {
            case "text" -> {
                body.add(textRow(input, "initial", "Starts as", false));
                body.add(numberRow(input, "width", "Width", 1, 1024, 200));
                body.add(numberRow(input, "max_length", "Longest", 1, 4096, 32));
                body.add(toggleRow(input, "label_visible", "Show the label", true));
                JCheckBox multi = new JCheckBox("Several lines", input.has("multiline"));
                multi.addActionListener(e -> {
                    if (multi.isSelected()) {
                        JsonObject options = new JsonObject();
                        options.addProperty("max_lines", 4);
                        input.add("multiline", options);
                    } else {
                        input.remove("multiline");
                    }
                    publish(true);
                });
                body.add(row("", multi));
                if (input.has("multiline") && input.get("multiline").isJsonObject()) {
                    body.add(numberRow(input.getAsJsonObject("multiline"), "max_lines", "Lines", 1, 64, 4));
                }
            }
            case "boolean" -> {
                body.add(toggleRow(input, "initial", "On at first", false));
                body.add(textRow(input, "on_true", "Sends when on", false));
                body.add(textRow(input, "on_false", "Sends when off", false));
            }
            case "number_range" -> {
                body.add(numberRow(input, "start", "From", -100000, 100000, 0));
                body.add(numberRow(input, "end", "To", -100000, 100000, 10));
                body.add(numberRow(input, "initial", "Starts at", -100000, 100000, 5));
                body.add(numberRow(input, "step", "Step", 1, 1000, 1));
                body.add(numberRow(input, "width", "Width", 1, 1024, 200));
                body.add(textRow(input, "label_format", "Label format", false));
            }
            default -> addOptions(body, input);
        }
        String title = switch (type) {
            case "boolean" -> "Toggle";
            case "number_range" -> "Slider";
            case "single_option" -> "Choice";
            default -> "Text box";
        };
        return card("inputs/" + index, title + " (" + (input.has("key") ? input.get("key").getAsString() : "") + ")", body,
                () -> move(array, index, -1), () -> move(array, index, 1), () -> remove(array, index));
    }

    private void addOptions(JPanel body, JsonObject input) {
        body.add(numberRow(input, "width", "Width", 1, 1024, 200));
        body.add(toggleRow(input, "label_visible", "Show the label", true));
        if (!input.has("options") || !input.get("options").isJsonArray()) {
            input.add("options", new JsonArray());
        }
        JsonArray options = input.getAsJsonArray("options");
        for (int i = 0; i < options.size(); i++) {
            int at = i;
            JsonObject option = options.get(i).getAsJsonObject();
            JPanel line = new JPanel(new GridLayout(1, 3, 4, 0));
            JTextField id = compact(option.has("id") ? option.get("id").getAsString() : "");
            commit(id, () -> {
                option.addProperty("id", id.getText().strip());
                publish(false);
            });
            JTextField shown = compact(DialogText.edit(option.get("display")));
            commit(shown, () -> {
                option.add("display", DialogText.parse(shown.getText()));
                publish(false);
            });
            JCheckBox initial = new JCheckBox("start here", option.has("initial") && option.get("initial").getAsBoolean());
            initial.addActionListener(e -> {
                for (JsonElement other : options) {
                    other.getAsJsonObject().remove("initial");
                }
                if (initial.isSelected()) {
                    option.addProperty("initial", true);
                }
                publish(true);
            });
            line.add(id);
            line.add(shown);
            line.add(initial);
            JPanel withDelete = new JPanel(new BorderLayout(4, 0));
            withDelete.add(line);
            withDelete.add(small("✕", () -> {
                options.remove(at);
                publish(true);
            }), BorderLayout.EAST);
            withDelete.setMaximumSize(new Dimension(Integer.MAX_VALUE, 30));
            body.add(withDelete);
        }
        JButton add = new JButton("+ Option");
        add.addActionListener(e -> {
            options.add(option("option" + (options.size() + 1), "Option " + (options.size() + 1), options.isEmpty()));
            publish(true);
        });
        body.add(add);
    }

    private JComponent keyRow(JsonObject input) {
        JTextField key = compact(input.has("key") ? input.get("key").getAsString() : "");
        key.setToolTipText("The name the answer is sent under, for example in a command as $(key)");
        commit(key, () -> {
            String value = key.getText().strip();
            if (!value.matches("[A-Za-z0-9_]+")) {
                key.putClientProperty("JComponent.outline", "error");
                return;
            }
            key.putClientProperty("JComponent.outline", null);
            input.addProperty("key", value);
            publish(false);
        });
        return row("Key", key);
    }

    private JComponent buttonCard(String id, String title, JsonObject button, Runnable up, Runnable down, Runnable delete) {
        JPanel body = column();
        body.add(textRow(button, "label", "Label", true));
        body.add(textRow(button, "tooltip", "Tooltip", true));
        body.add(numberRow(button, "width", "Width", 1, 1024, 150));
        JsonObject action = button.has("action") && button.get("action").isJsonObject() ? button.getAsJsonObject("action") : null;
        String kind = action == null || !action.has("type") ? "none" : action.get("type").getAsString().replace("minecraft:", "");
        JComboBox<String> chooser = new JComboBox<>(ACTIONS);
        chooser.setSelectedItem(kind);
        chooser.addActionListener(e -> {
            String chosen = (String) chooser.getSelectedItem();
            if (chosen == null || chosen.equals(kind)) {
                return;
            }
            if (chosen.equals("none")) {
                button.remove("action");
            } else {
                JsonObject fresh = new JsonObject();
                fresh.addProperty("type", "minecraft:" + chosen);
                switch (chosen) {
                    case "run_command", "suggest_command" -> fresh.addProperty("command", "say hello");
                    case "open_url" -> fresh.addProperty("url", "https://");
                    case "copy_to_clipboard" -> fresh.addProperty("value", "");
                    case "show_dialog" -> fresh.addProperty("dialog", "minecraft:custom_options");
                    case "custom" -> fresh.addProperty("id", "namespace:name");
                    default -> fresh.addProperty("template", "say $(key)");
                }
                button.add("action", fresh);
            }
            publish(true);
        });
        body.add(row("When clicked", chooser));
        if (action != null) {
            switch (kind) {
                case "run_command", "suggest_command" -> body.add(commandRow(action, "command", "Command"));
                case "open_url" -> body.add(textRow(action, "url", "Address", false));
                case "copy_to_clipboard" -> body.add(textRow(action, "value", "Text to copy", false));
                case "show_dialog" -> {
                    SuggestField dialog = new SuggestField(action.has("dialog") && action.get("dialog").isJsonPrimitive()
                            ? action.get("dialog").getAsString() : "", 22, () -> game.dataIds("dialog").join());
                    commit(dialog, () -> {
                        action.addProperty("dialog", dialog.getText().strip());
                        publish(false);
                    });
                    body.add(row("Dialog", dialog));
                }
                case "custom" -> body.add(textRow(action, "id", "Id", false));
                default -> body.add(commandRow(action, "template", "Command ($(key))"));
            }
        }
        return card(id, title, body, up, down, delete);
    }

    private JComponent commandRow(JsonObject owner, String key, String label) {
        JTextField field = compact(owner.has(key) ? owner.get(key).getAsString() : "");
        commit(field, () -> {
            owner.addProperty(key, field.getText().strip().replaceFirst("^/", ""));
            publish(false);
        });
        field.setToolTipText("A command without the leading slash. Inputs can be used as $(their key).");
        return row(label, field);
    }

    private JComponent optionalButton(String key, String title) {
        JPanel box = column();
        if (root.has(key) && root.get(key).isJsonObject()) {
            box.add(buttonCard(key, title, root.getAsJsonObject(key), null, null, () -> {
                root.remove(key);
                publish(true);
            }));
        } else {
            JButton add = new JButton("+ " + title);
            add.addActionListener(e -> {
                root.add(key, button(title));
                publish(true);
            });
            box.add(add);
        }
        return box;
    }

    private JComponent requiredButton(String key, String title) {
        if (!root.has(key) || !root.get(key).isJsonObject()) {
            root.add(key, button(title));
        }
        return buttonCard(key, title, root.getAsJsonObject(key), null, null, null);
    }

    // ---- rows ----

    private JComponent textRow(JsonObject owner, String key, String label, boolean component) {
        JTextField field = compact(DialogText.edit(owner.get(key)));
        if (component) {
            field.setToolTipText("Plain text, or a JSON text component such as {\"text\":\"Hi\",\"color\":\"gold\"}");
        }
        commit(field, () -> {
            String text = field.getText();
            if (text.isEmpty() && !key.equals("title") && !key.equals("label")) {
                owner.remove(key);
            } else {
                owner.add(key, component ? DialogText.parse(text) : new JsonPrimitive(text));
            }
            publish(false);
        });
        if (!component) {
            return row(label, field);
        }
        JPanel withGlyph = new JPanel(new BorderLayout(4, 0));
        withGlyph.add(field, BorderLayout.CENTER);
        JButton glyph = small("✦", () -> {
            new GlyphPicker(SwingUtilities.getWindowAncestor(this), assets, createFont, (font, code) -> {
                String piece = "{\"text\":\"" + me.m0dii.modules.datapack.glyph.GlyphFont.escape(code) + "\",\"font\":\"" + font + "\"}";
                String current = field.getText().strip();
                // In a text array the first entry styles all the others, so a leading empty string keeps the
                // glyph's font from spreading to the words around it.
                String next;
                if (current.isEmpty()) {
                    next = piece;
                } else if (current.startsWith("[")) {
                    next = current.startsWith("[\"\"") ? "[\"\"," + piece + "," + current.substring(current.indexOf(',') + 1)
                            : "[\"\"," + piece + "," + current + "]";
                } else {
                    next = "[\"\"," + piece + "," + (current.startsWith("{") ? current
                            : "\"" + current.replace("\\", "\\\\").replace("\"", "\\\"") + "\"") + "]";
                }
                field.setText(next);
                field.postActionEvent();
            }, editFont).setVisible(true);
        });
        glyph.setToolTipText("Put a glyph from your resource pack fonts in this text (an icon, a banner...)");
        JButton builder = small("▦", () -> new GlyphRowBuilder(SwingUtilities.getWindowAncestor(this), assets, dialogAssets, owner.get(key), dialogIds,
                createFont, editFont, json -> {
                    field.setText(json);
                    field.postActionEvent();
                }).setVisible(true));
        builder.setToolTipText("Build this line from words, glyphs and gaps, instead of editing the JSON by hand");
        JPanel tools = new JPanel(new FlowLayout(FlowLayout.RIGHT, 2, 0));
        tools.add(glyph);
        tools.add(builder);
        withGlyph.add(tools, BorderLayout.EAST);
        return row(label, withGlyph);
    }

    private JComponent numberRow(JsonObject owner, String key, String label, int min, int max, int fallback) {
        int value = owner.has(key) && owner.get(key).isJsonPrimitive() ? owner.get(key).getAsInt() : fallback;
        JSpinner spinner = new JSpinner(new SpinnerNumberModel(Math.clamp(value, min, max), min, max, 1));
        spinner.addChangeListener(e -> {
            int now = (Integer) spinner.getValue();
            if (now == fallback && !owner.has(key)) {
                return;
            }
            owner.addProperty(key, now);
            publish(false);
        });
        JPanel left = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
        left.add(spinner);
        return row(label, left);
    }

    private JComponent toggleRow(JsonObject owner, String key, String label, boolean fallback) {
        boolean value = owner.has(key) && owner.get(key).isJsonPrimitive() ? owner.get(key).getAsBoolean() : fallback;
        JCheckBox box = new JCheckBox("", value);
        box.addActionListener(e -> {
            if (box.isSelected() == fallback) {
                owner.remove(key);
            } else {
                owner.addProperty(key, box.isSelected());
            }
            publish(false);
        });
        return row(label, box);
    }

    private JComponent choiceRow(JsonObject owner, String key, String label, String[] options, String fallback) {
        JComboBox<String> box = new JComboBox<>(options);
        box.setSelectedItem(owner.has(key) ? owner.get(key).getAsString() : fallback);
        box.addActionListener(e -> {
            String chosen = (String) box.getSelectedItem();
            if (fallback.equals(chosen)) {
                owner.remove(key);
            } else {
                owner.addProperty(key, chosen);
            }
            publish(false);
        });
        return row(label, box);
    }

    /** A text field that is as wide as the layout makes it, not as wide as its text, so long values scroll inside it. */
    private static JTextField compact(String text) {
        JTextField field = new JTextField(text, 16);
        field.setCaretPosition(0);
        return field;
    }

    private static void commit(JTextField field, Runnable action) {
        String[] last = {field.getText()};
        Runnable ifChanged = () -> {
            if (!field.getText().equals(last[0])) {
                last[0] = field.getText();
                action.run();
            }
        };
        field.addActionListener(e -> ifChanged.run());
        // Also while typing, a moment after the last key, so the preview follows without clicking away.
        Timer typing = new Timer(300, e -> ifChanged.run());
        typing.setRepeats(false);
        field.getDocument().addDocumentListener(new javax.swing.event.DocumentListener() {
            @Override
            public void insertUpdate(javax.swing.event.DocumentEvent e) {
                typing.restart();
            }

            @Override
            public void removeUpdate(javax.swing.event.DocumentEvent e) {
                typing.restart();
            }

            @Override
            public void changedUpdate(javax.swing.event.DocumentEvent e) {
                typing.restart();
            }
        });
        field.addFocusListener(new FocusAdapter() {
            @Override
            public void focusLost(FocusEvent e) {
                ifChanged.run();
            }
        });
    }

    // ---- editing from the picture ----

    /** The JSON object a piece id such as {@code body/2}, {@code actions/0} or {@code yes} stands for, or null. */
    private JsonObject pieceOf(String id) {
        int slash = id.indexOf('/');
        if (slash < 0) {
            return root.has(id) && root.get(id).isJsonObject() ? root.getAsJsonObject(id) : null;
        }
        String list = id.substring(0, slash);
        int index;
        try {
            index = Integer.parseInt(id.substring(slash + 1));
        } catch (NumberFormatException e) {
            return null;
        }
        if (!root.has(list) || !root.get(list).isJsonArray() || index < 0 || index >= root.getAsJsonArray(list).size()
                || !root.getAsJsonArray(list).get(index).isJsonObject()) {
            return null;
        }
        return root.getAsJsonArray(list).get(index).getAsJsonObject();
    }

    private boolean hasWidth(String id) {
        JsonObject piece = pieceOf(id);
        if (piece == null) {
            return false;
        }
        // An item picture has no width; messages, buttons and inputs do.
        return !(id.startsWith("body/") && piece.has("type") && piece.get("type").getAsString().replace("minecraft:", "").equals("item"));
    }

    private boolean movable(String id) {
        return id.startsWith("body/") || id.startsWith("inputs/") || id.startsWith("actions/");
    }

    /** Sets the width of a piece while it is dragged; the form is rebuilt when the drag ends or the next edit happens. */
    private void resizeItem(String id, int width) {
        JsonObject piece = pieceOf(id);
        if (piece == null) {
            return;
        }
        piece.addProperty("width", width);
        changed.accept(GSON.toJson(root) + "\n");
        preview.repaint();
    }

    /** Moves the piece {@code from} to where {@code to} is, within the same list. */
    private void moveItem(String from, String to) {
        int a = from.indexOf('/');
        int b = to.indexOf('/');
        if (a < 0 || b < 0 || !from.substring(0, a).equals(to.substring(0, b))) {
            return;
        }
        JsonArray array = root.getAsJsonArray(from.substring(0, a));
        int i = Integer.parseInt(from.substring(a + 1));
        int j = Integer.parseInt(to.substring(b + 1));
        if (array == null || i == j) {
            return;
        }
        move(array, i, j - i);
        mark(from.substring(0, a) + "/" + j);
    }

    /** Asks for new text for a piece: a button's label, a message's text, an input's label. */
    private void editText(String id) {
        JsonObject piece = pieceOf(id);
        if (piece == null) {
            return;
        }
        String key = piece.has("label") ? "label" : piece.has("contents") ? "contents" : piece.has("description") ? "description" : null;
        if (key == null) {
            return;
        }
        String now = DialogText.edit(piece.get(key));
        Object entered = JOptionPane.showInputDialog(this, "Text", "Edit", JOptionPane.PLAIN_MESSAGE, null, null, now);
        if (entered != null && !entered.toString().equals(now)) {
            piece.add(key, DialogText.parse(entered.toString()));
            publish(true);
        }
    }

    // ---- the picture ----

    /** The dialog as the game draws it: its own font and sprites, at a chosen window size and GUI scale. */
    private final class Preview extends JPanel {
        private final Canvas canvas = new Canvas();
        private final JComboBox<String> size = new JComboBox<>(new String[]{"854 × 480", "1280 × 720", "1920 × 1080", "640 × 360"});
        private final JSpinner guiScale = new JSpinner(new SpinnerNumberModel(2, 1, 4, 1));
        private final JCheckBox fit = new JCheckBox("Fit", true);
        private final JSpinner zoom = new JSpinner(new SpinnerNumberModel(100, 25, 400, 25));
        private volatile java.awt.image.BufferedImage image;
        private volatile List<me.m0dii.modules.datapack.DialogRenderer.Hit> hits = List.of();
        private volatile String problem = "";
        private String hovered;
        private int generation;
        /** How far a tall body is scrolled (game pixels) and how far it can be, as the last picture reported. */
        private int bodyScroll;
        private volatile int maxScroll;

        Preview() {
            super(new BorderLayout());
            JPanel bar = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 2));
            bar.add(new JLabel("Window"));
            bar.add(size);
            bar.add(new JLabel("GUI scale"));
            bar.add(guiScale);
            fit.setToolTipText("Shrink the picture to the space there is. Turn it off (or zoom with Ctrl+wheel) to drag the picture around.");
            bar.add(fit);
            bar.add(new JLabel("Zoom"));
            zoom.setToolTipText("How big the picture is when Fit is off, in percent (Ctrl+wheel)");
            zoom.setEditor(new JSpinner.NumberEditor(zoom, "0'%'"));
            zoom.addChangeListener(e -> {
                canvas.revalidate();
                canvas.repaint();
            });
            bar.add(zoom);
            JLabel panHint = new JLabel("drag a piece’s edge to resize it, drag it up or down to move it, double-click to edit its text");
            panHint.setForeground(Color.GRAY);
            bar.add(panHint);
            add(bar, BorderLayout.NORTH);
            JScrollPane scroll = new JScrollPane(canvas);
            scroll.getViewport().setBackground(new Color(0x14161A));
            add(scroll, BorderLayout.CENTER);
            size.addActionListener(e -> repaint());
            guiScale.addChangeListener(e -> repaint());
            fit.addActionListener(e -> {
                canvas.revalidate();
                canvas.repaint();
            });
            canvas.addMouseWheelListener(e -> {
                if (e.isControlDown()) {
                    // Ctrl+wheel zooms; that leaves "Fit" so the picture can be dragged around.
                    int now = ((Number) zoom.getValue()).intValue();
                    if (fit.isSelected()) {
                        now = (int) Math.round(canvas.factor() * 100 / 25.0) * 25;
                        fit.setSelected(false);
                    }
                    zoom.setValue(Math.max(25, Math.min(400, now + (e.getWheelRotation() < 0 ? 25 : -25))));
                    canvas.revalidate();
                    canvas.repaint();
                    return;
                }
                // Like the game's own scroll bar: the wheel moves a tall body, three lines a notch.
                if (maxScroll > 0) {
                    int next = Math.max(0, Math.min(maxScroll, bodyScroll + (int) Math.round(e.getPreciseWheelRotation() * 18)));
                    if (next != bodyScroll) {
                        bodyScroll = next;
                        hovered = null;
                        repaint();
                    }
                } else if (canvas.getParent() != null) {
                    // Nothing to scroll in the dialog, so the wheel goes on to the panel around it.
                    canvas.getParent().dispatchEvent(SwingUtilities.convertMouseEvent(canvas, e, canvas.getParent()));
                }
            });
            PreviewMouse mouse = new PreviewMouse();
            canvas.addMouseListener(mouse);
            canvas.addMouseMotionListener(mouse);
        }

        /** Where in the picture (image pixels) a mouse event is. */
        private Point imagePoint(MouseEvent e) {
            double factor = canvas.factor();
            return new Point((int) ((e.getX() - canvas.offsetX()) / factor), (int) ((e.getY() - canvas.offsetY()) / factor));
        }

        private me.m0dii.modules.datapack.DialogRenderer.Hit hitAt(Point at) {
            me.m0dii.modules.datapack.DialogRenderer.Hit found = null;
            for (var hit : hits) {
                if (hit.area().contains(at)) {
                    found = hit;
                }
            }
            return found;
        }

        /**
         * The mouse in the picture: click selects a piece; drag its left or right edge to change its width; drag a piece up
         * or down to move it among its neighbours; double-click to edit its text; drag the scroll bar; drag empty space (or use
         * the middle or right button) to pan a zoomed picture.
         */
        private final class PreviewMouse extends MouseAdapter {
            private static final int EDGE = 6;

            private enum Mode { NONE, PAN, RESIZE, MOVE, SCROLL }

            private Mode mode = Mode.NONE;
            private String target;
            private Point start;
            private Point origin;
            private boolean dragged;

            /** True when the point is at the left or right edge of a piece that has a width. */
            private boolean onEdge(Point at, me.m0dii.modules.datapack.DialogRenderer.Hit hit) {
                int scale = (Integer) guiScale.getValue();
                return hit != null && hasWidth(hit.id()) && (Math.abs(at.x - hit.area().x) <= EDGE * scale / 2.0 + 2
                        || Math.abs(at.x - (hit.area().x + hit.area().width)) <= EDGE * scale / 2.0 + 2);
            }

            private boolean pannable() {
                JViewport view = (JViewport) SwingUtilities.getAncestorOfClass(JViewport.class, canvas);
                if (view == null) {
                    return false;
                }
                Dimension all = canvas.getPreferredSize();
                Dimension extent = view.getExtentSize();
                return all.width > extent.width || all.height > extent.height;
            }

            @Override
            public void mouseMoved(MouseEvent e) {
                Point at = imagePoint(e);
                var hit = hitAt(at);
                String now = hit == null || hit.id().equals("scrollbar") ? null : hit.id();
                if (!java.util.Objects.equals(now, hovered)) {
                    hovered = now;
                    repaint();
                }
                canvas.setCursor(hit != null && hit.id().equals("scrollbar") ? Cursor.getPredefinedCursor(Cursor.N_RESIZE_CURSOR)
                        : onEdge(at, hit) ? Cursor.getPredefinedCursor(Cursor.E_RESIZE_CURSOR) : Cursor.getDefaultCursor());
            }

            @Override
            public void mouseExited(MouseEvent e) {
                if (hovered != null && mode == Mode.NONE) {
                    hovered = null;
                    repaint();
                }
            }

            @Override
            public void mousePressed(MouseEvent e) {
                Point at = imagePoint(e);
                var hit = hitAt(at);
                start = e.getPoint();
                dragged = false;
                mode = Mode.NONE;
                target = null;
                if (SwingUtilities.isLeftMouseButton(e) && hit != null) {
                    target = hit.id();
                    if (hit.id().equals("scrollbar")) {
                        mode = Mode.SCROLL;
                        scrollTo(at);
                    } else {
                        mark(hit.id());
                        mode = onEdge(at, hit) ? Mode.RESIZE : movable(hit.id()) ? Mode.MOVE : Mode.NONE;
                    }
                } else if (pannable()) {
                    JViewport view = (JViewport) SwingUtilities.getAncestorOfClass(JViewport.class, canvas);
                    mode = Mode.PAN;
                    origin = view.getViewPosition();
                    start = e.getLocationOnScreen();
                }
            }

            @Override
            public void mouseDragged(MouseEvent e) {
                if (mode == Mode.NONE) {
                    return;
                }
                if (mode == Mode.PAN) {
                    // The pointer only turns into a hand once it really moves, so a plain click does not flash it.
                    if (!dragged && e.getLocationOnScreen().distance(start) < 4) {
                        return;
                    }
                    dragged = true;
                    canvas.setCursor(Cursor.getPredefinedCursor(Cursor.MOVE_CURSOR));
                    JViewport view = (JViewport) SwingUtilities.getAncestorOfClass(JViewport.class, canvas);
                    Point now = e.getLocationOnScreen();
                    Dimension extent = view.getExtentSize();
                    Dimension all = canvas.getPreferredSize();
                    int x = Math.max(0, Math.min(Math.max(0, all.width - extent.width), origin.x - (now.x - start.x)));
                    int y = Math.max(0, Math.min(Math.max(0, all.height - extent.height), origin.y - (now.y - start.y)));
                    view.setViewPosition(new Point(x, y));
                    return;
                }
                if (!dragged && e.getPoint().distance(start) < 4) {
                    return;
                }
                dragged = true;
                Point at = imagePoint(e);
                switch (mode) {
                    case SCROLL -> scrollTo(at);
                    case RESIZE -> {
                        int scale = (Integer) guiScale.getValue();
                        java.awt.image.BufferedImage shown = image;
                        if (shown != null) {
                            // The pieces are centred, so the width is twice the distance from the middle to the pointer.
                            int width = (int) Math.round(2.0 * Math.abs(at.x - shown.getWidth() / 2.0) / scale);
                            resizeItem(target, Math.max(20, Math.min(1024, width)));
                        }
                    }
                    case MOVE -> {
                        canvas.setCursor(Cursor.getPredefinedCursor(Cursor.MOVE_CURSOR));
                        String over = neighbourAt(target, at);
                        if (!java.util.Objects.equals(over, hovered)) {
                            hovered = over;
                            repaint();
                        }
                    }
                    default -> {
                    }
                }
            }

            @Override
            public void mouseReleased(MouseEvent e) {
                if (mode == Mode.MOVE && dragged) {
                    String over = neighbourAt(target, imagePoint(e));
                    if (over != null && !over.equals(target)) {
                        moveItem(target, over);
                    }
                }
                if (mode == Mode.RESIZE && dragged) {
                    String id = target;
                    publish(true);
                    mark(id);
                }
                mode = Mode.NONE;
                canvas.setCursor(Cursor.getDefaultCursor());
            }

            @Override
            public void mouseClicked(MouseEvent e) {
                if (e.getClickCount() == 2 && SwingUtilities.isLeftMouseButton(e)) {
                    var hit = hitAt(imagePoint(e));
                    if (hit != null && !hit.id().equals("scrollbar")) {
                        editText(hit.id());
                    }
                }
            }

            /** The piece of the same list that the pointer is over (or the nearest above or below it). */
            private String neighbourAt(String from, Point at) {
                String group = from.contains("/") ? from.substring(0, from.indexOf('/')) : from;
                String best = null;
                int bestDistance = Integer.MAX_VALUE;
                for (var hit : hits) {
                    if (hit.id().contains("/") && hit.id().substring(0, hit.id().indexOf('/')).equals(group)) {
                        int middle = hit.area().y + hit.area().height / 2;
                        int d = Math.abs(middle - at.y);
                        if (d < bestDistance) {
                            bestDistance = d;
                            best = hit.id();
                        }
                    }
                }
                return best;
            }

            /** Moves the body's scroll to where the pointer is on the bar. */
            private void scrollTo(Point at) {
                var track = hits.stream().filter(h -> h.id().equals("scrollbar")).findFirst().orElse(null);
                if (track == null || maxScroll <= 0) {
                    return;
                }
                int scale = (Integer) guiScale.getValue();
                int room = track.area().height / scale;
                double handle = Math.max(20, room * room / (double) (room + maxScroll)) * scale;
                double free = Math.max(1, track.area().height - handle);
                double fraction = Math.max(0, Math.min(1, (at.y - track.area().y - handle / 2) / free));
                int next = (int) Math.round(fraction * maxScroll);
                if (next != bodyScroll) {
                    bodyScroll = next;
                    repaint();
                }
            }
        }

        /** Draws again soon, off the event thread, because fonts and pictures may come from the game. */
        @Override
        public void repaint() {
            super.repaint();
            if (canvas == null) {
                return;
            }
            int mine = ++generation;
            String[] parts = ((String) size.getSelectedItem()).split(" × ");
            int pixelsW = Integer.parseInt(parts[0]);
            int pixelsH = Integer.parseInt(parts[1]);
            int scale = (Integer) guiScale.getValue();
            JsonObject snapshot = root.deepCopy();
            String chosen = selected;
            String over = hovered;
            int scrolled = this.bodyScroll;
            Thread worker = new Thread(() -> {
                try {
                    var result = me.m0dii.modules.datapack.DialogRenderer.render(snapshot, dialogAssets, pixelsW / scale, pixelsH / scale, scale, chosen, over, scrolled);
                    SwingUtilities.invokeLater(() -> {
                        if (mine == generation) {
                            image = result.image();
                            hits = result.hits();
                            maxScroll = result.maxScroll();
                            if (this.bodyScroll > maxScroll) {
                                this.bodyScroll = maxScroll;
                            }
                            problem = "";
                            canvas.revalidate();
                            canvas.repaint();
                        }
                    });
                } catch (RuntimeException e) {
                    SwingUtilities.invokeLater(() -> {
                        problem = "Could not draw the preview: " + e;
                        canvas.repaint();
                    });
                }
            }, "m0-dialog-preview");
            worker.setDaemon(true);
            worker.start();
        }

        private final class Canvas extends JComponent implements Scrollable {
            /** How much the picture is shrunk to fit; 1 when "Fit" is off or there is room. */
            double factor() {
                java.awt.image.BufferedImage shown = image;
                if (shown != null && !fit.isSelected()) {
                    return ((Number) zoom.getValue()).intValue() / 100.0;
                }
                if (shown == null || getParent() == null) {
                    return 1.0;
                }
                return Math.min(1.0, Math.min(getParent().getWidth() / (double) shown.getWidth(), getParent().getHeight() / (double) shown.getHeight()));
            }

            int offsetX() {
                java.awt.image.BufferedImage shown = image;
                return shown == null ? 0 : Math.max(0, (int) ((getWidth() - shown.getWidth() * factor()) / 2));
            }

            int offsetY() {
                java.awt.image.BufferedImage shown = image;
                return shown == null ? 0 : Math.max(0, (int) ((getHeight() - shown.getHeight() * factor()) / 2));
            }

            @Override
            public Dimension getPreferredSize() {
                java.awt.image.BufferedImage shown = image;
                if (shown == null) {
                    return new Dimension(400, 300);
                }
                if (fit.isSelected() && getParent() != null) {
                    return getParent().getSize();
                }
                double f = factor();
                return new Dimension((int) Math.ceil(shown.getWidth() * f), (int) Math.ceil(shown.getHeight() * f));
            }

            @Override
            protected void paintComponent(Graphics g) {
                java.awt.image.BufferedImage shown = image;
                if (shown != null) {
                    double f = factor();
                    Graphics2D g2 = (Graphics2D) g.create();
                    g2.setRenderingHint(RenderingHints.KEY_INTERPOLATION, f < 1.0 ? RenderingHints.VALUE_INTERPOLATION_BILINEAR
                            : RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
                    g2.drawImage(shown, offsetX(), offsetY(), (int) (shown.getWidth() * f), (int) (shown.getHeight() * f), null);
                    g2.dispose();
                }
                if (!problem.isEmpty()) {
                    g.setColor(Color.ORANGE);
                    g.drawString(problem, 10, 20);
                }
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
                return 64;
            }

            @Override
            public boolean getScrollableTracksViewportWidth() {
                return fit.isSelected();
            }

            @Override
            public boolean getScrollableTracksViewportHeight() {
                return fit.isSelected();
            }
        }
    }
}
