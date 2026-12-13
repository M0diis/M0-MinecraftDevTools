package me.m0dii.modules.datapack.ui;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import javax.swing.*;
import java.awt.*;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Function;

/** A recipe file's form: a picture of the recipe above the generic JSON form. */
final class RecipeFormPanel extends JPanel implements FormView {
    private final JsonFormPanel form;
    private final JPanel preview = new JPanel(new BorderLayout());

    RecipeFormPanel(Function<String, List<String>> suggestions, Function<String, Icon> icons, Consumer<String> changed) {
        this.icons = icons;
        super(new BorderLayout());
        form = new JsonFormPanel(suggestions, changed);
        JScrollPane formScroll = new JScrollPane(form);
        formScroll.setBorder(null);
        preview.setBorder(BorderFactory.createEmptyBorder(8, 8, 4, 8));
        add(preview, BorderLayout.NORTH);
        add(formScroll, BorderLayout.CENTER);
    }

    @Override
    public boolean load(String text) {
        boolean valid = form.load(text);
        preview.removeAll();
        if (valid && JsonParser.parseString(text).isJsonObject()) {
            preview.add(draw(JsonParser.parseString(text).getAsJsonObject()), BorderLayout.CENTER);
        }
        preview.revalidate();
        preview.repaint();
        return valid;
    }

    private JComponent draw(JsonObject recipe) {
        String type = recipe.has("type") && recipe.get("type").isJsonPrimitive() ? recipe.get("type").getAsString() : "?";
        String kind = type.contains(":") ? type.substring(type.indexOf(':') + 1) : type;
        JPanel box = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        if (kind.equals("crafting_shaped") && recipe.has("pattern") && recipe.get("pattern").isJsonArray()) {
            box.add(grid(recipe));
        } else if (recipe.has("ingredients") && recipe.get("ingredients").isJsonArray()) {
            JsonArray ingredients = recipe.getAsJsonArray("ingredients");
            JPanel list = new JPanel(new GridLayout(0, 1, 0, 2));
            for (JsonElement ingredient : ingredients) {
                list.add(cell(describe(ingredient)));
            }
            box.add(list);
        } else if (recipe.has("ingredient")) {
            box.add(cell(describe(recipe.get("ingredient"))));
        } else {
            return new JLabel(kind);
        }
        box.add(new JLabel("→"));
        box.add(cell(result(recipe)));
        box.add(new JLabel(kind));
        return box;
    }

    private JComponent grid(JsonObject recipe) {
        JsonArray pattern = recipe.getAsJsonArray("pattern");
        JsonObject key = recipe.has("key") && recipe.get("key").isJsonObject() ? recipe.getAsJsonObject("key") : new JsonObject();
        int width = 1;
        for (JsonElement row : pattern) {
            width = Math.max(width, row.getAsString().length());
        }
        JPanel grid = new JPanel(new GridLayout(pattern.size(), width, 2, 2));
        for (JsonElement rowElement : pattern) {
            String row = rowElement.getAsString();
            for (int x = 0; x < width; x++) {
                String symbol = x < row.length() ? String.valueOf(row.charAt(x)) : " ";
                String text = symbol.isBlank() ? "" : key.has(symbol) ? describe(key.get(symbol)) : symbol + " (undefined)";
                grid.add(cell(text));
            }
        }
        return grid;
    }

    private static String result(JsonObject recipe) {
        JsonElement result = recipe.get("result");
        if (result == null) {
            return "";
        }
        if (result.isJsonPrimitive()) {
            return describe(result);
        }
        if (result.isJsonObject()) {
            JsonObject object = result.getAsJsonObject();
            String id = describe(object.has("id") ? object.get("id") : object.get("item"));
            return object.has("count") ? object.get("count").getAsString() + " × " + id : id;
        }
        return "";
    }

    /** An ingredient as short text: an id, {@code #tag}, or the first of several alternatives. */
    static String describe(JsonElement ingredient) {
        if (ingredient == null || ingredient.isJsonNull()) {
            return "";
        }
        if (ingredient.isJsonPrimitive()) {
            return ingredient.getAsString();
        }
        if (ingredient.isJsonArray()) {
            JsonArray array = ingredient.getAsJsonArray();
            return array.isEmpty() ? "" : describe(array.get(0)) + (array.size() > 1 ? " +" + (array.size() - 1) : "");
        }
        JsonObject object = ingredient.getAsJsonObject();
        if (object.has("item")) {
            return describe(object.get("item"));
        }
        if (object.has("tag")) {
            return "#" + describe(object.get("tag"));
        }
        return "?";
    }

    private final Function<String, Icon> icons;

    private JComponent cell(String text) {
        String shown = text.startsWith("minecraft:") ? text.substring("minecraft:".length()) : text;
        JLabel label = new JLabel(shown.isEmpty() ? " " : shown, SwingConstants.CENTER);
        label.setToolTipText(text.isEmpty() ? null : text);
        label.setIcon(text.isEmpty() ? null : icons.apply(text));
        label.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(UIManager.getColor("Component.borderColor") != null
                        ? UIManager.getColor("Component.borderColor") : Color.GRAY),
                BorderFactory.createEmptyBorder(6, 4, 6, 4)));
        label.setPreferredSize(new Dimension(118, 38));
        return label;
    }
}
