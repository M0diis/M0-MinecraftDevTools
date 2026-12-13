package me.m0dii.modules.datapack;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import me.m0dii.modules.datapack.glyph.McFont;
import me.m0dii.modules.datapack.glyph.McText;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.GradientPaint;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Draws a dialog the way the game does: its font, its widget sprites, its item pictures and its layout (a title with
 * the warning button on top, the body and inputs stacked with ten pixels between them, the buttons in a grid with two,
 * and the confirm buttons at the bottom). Numbers come from the game's own dialog screen.
 */
public final class DialogRenderer {
    /** Where the pictures, fonts and items come from: the game and the resource packs being edited. */
    public interface Assets {
        BufferedImage texture(String id);

        String meta(String textureId);

        /** The font with this id (such as {@code my:icons}), or the default font for null; null when unknown. */
        McFont font(String id);

        BufferedImage item(String id);
    }

    public record Hit(Rectangle area, String id) {
    }

    /** {@code maxScroll} is how far (in game pixels) a tall body can be scrolled; 0 when it all fits. */
    public record Result(BufferedImage image, List<Hit> hits, int maxScroll) {
        public Result(BufferedImage image, List<Hit> hits) {
            this(image, hits, 0);
        }
    }

    private static final int HEADER = 33;
    private static final int FOOTER = 33;
    private static final int CONTENT_TOP_MARGIN = 30;
    private static final int SPACING = 10;
    private static final int BUTTON_HEIGHT = 20;

    private interface Painter {
        void paint(int x, int y);
    }

    /** Something laid out: a size, and how to draw it at a place. */
    private record Piece(int w, int h, String id, Painter painter) {
    }

    private final Graphics2D g;
    private final String hovered;
    private final Assets assets;
    private final int scale;
    private final McFont font;
    private final List<Hit> hits = new ArrayList<>();
    private final Map<String, GuiSprite> sprites = new HashMap<>();
    private int scrollWanted;
    private int maxScroll;

    private DialogRenderer(Graphics2D g, Assets assets, int scale, String hovered) {
        this.g = g;
        this.hovered = hovered;
        this.assets = assets;
        this.scale = scale;
        this.font = assets.font(null);
    }

    /**
     * @param logicalW window width in game pixels (the screen width divided by the GUI scale), likewise height
     * @param scale    screen pixels per game pixel (the GUI scale)
     * @param selected id of a piece to outline: {@code body/0}, {@code inputs/1}, {@code actions/2}, {@code yes}, ...
     */
    public static Result render(JsonObject root, Assets assets, int logicalW, int logicalH, int scale, String selected) {
        return render(root, assets, logicalW, logicalH, scale, selected, null);
    }

    /** As above, and {@code hovered} is the piece under the mouse, drawn the way the game draws one that is under the mouse. */
    public static Result render(JsonObject root, Assets assets, int logicalW, int logicalH, int scale, String selected, String hovered) {
        return render(root, assets, logicalW, logicalH, scale, selected, hovered, 0);
    }

    /** As above, scrolled {@code scroll} game pixels down when the body is taller than the room (the game gives it a scroll bar). */
    public static Result render(JsonObject root, Assets assets, int logicalW, int logicalH, int scale, String selected, String hovered, int scroll) {
        BufferedImage image = new BufferedImage(logicalW * scale, logicalH * scale, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = image.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_OFF);
        // The world behind a dialog is blurred and dimmed; a soft dark gradient stands in for it.
        int horizon = image.getHeight() * 52 / 100;
        g.setPaint(new GradientPaint(0, 0, new Color(0x7FA8E6), 0, horizon, new Color(0xC4D6EE)));
        g.fillRect(0, 0, image.getWidth(), horizon);
        g.setPaint(new GradientPaint(0, horizon, new Color(0xB8A778), 0, image.getHeight(), new Color(0x7E6C45)));
        g.fillRect(0, horizon, image.getWidth(), image.getHeight() - horizon);
        g.setColor(new Color(0, 0, 0, 45));
        g.fillRect(0, 0, image.getWidth(), image.getHeight());
        DialogRenderer r = new DialogRenderer(g, assets, scale, hovered);
        r.scrollWanted = Math.max(0, scroll);
        r.draw(root, logicalW, logicalH);
        if (selected != null) {
            g.setColor(new Color(0x4FB66A));
            g.setStroke(new java.awt.BasicStroke(2f));
            for (Hit hit : r.hits) {
                if (hit.id().equals(selected)) {
                    g.drawRect(hit.area().x - 3, hit.area().y - 3, hit.area().width + 5, hit.area().height + 5);
                }
            }
        }
        g.dispose();
        return new Result(image, List.copyOf(r.hits), r.maxScroll);
    }

    // ---- layout ----

    private static String type(JsonObject root) {
        return root.has("type") ? root.get("type").getAsString().replace("minecraft:", "") : "notice";
    }

    private static int number(JsonObject o, String key, int fallback) {
        return o.has(key) && o.get(key).isJsonPrimitive() ? o.get(key).getAsInt() : fallback;
    }

    private void draw(JsonObject root, int w, int h) {
        String type = type(root);
        // Header: the title and the warning button side by side.
        List<McText.Run> title = McText.runs(root.get("title"), 0xFFFFFF);
        int titleWidth = (int) Math.ceil(font.widthRuns(title, assets::font));
        int rowWidth = titleWidth + SPACING + BUTTON_HEIGHT;
        int rowX = (w - rowWidth) / 2;
        int rowTop = (HEADER - BUTTON_HEIGHT) / 2;
        text(title, rowX, rowTop + (BUTTON_HEIGHT - 8) / 2 + 1, true);
        sprite("dialog/warning_button").draw(g, rowX + titleWidth + SPACING, rowTop, BUTTON_HEIGHT, BUTTON_HEIGHT, scale);

        // Contents: body, inputs, then (for lists of buttons) the button grid.
        List<Piece> stack = new ArrayList<>();
        JsonArray body = array(root, "body");
        for (int i = 0; i < body.size(); i++) {
            if (body.get(i).isJsonObject()) {
                stack.add(bodyPiece(body.get(i).getAsJsonObject(), "body/" + i));
            }
        }
        JsonArray inputs = array(root, "inputs");
        for (int i = 0; i < inputs.size(); i++) {
            if (inputs.get(i).isJsonObject()) {
                stack.add(inputPiece(inputs.get(i).getAsJsonObject(), "inputs/" + i));
            }
        }
        List<Piece> footer = new ArrayList<>();
        int columns = Math.max(1, number(root, "columns", 1));
        switch (type) {
            case "multi_action" -> {
                JsonArray actions = array(root, "actions");
                List<Piece> buttons = new ArrayList<>();
                for (int i = 0; i < actions.size(); i++) {
                    if (actions.get(i).isJsonObject()) {
                        buttons.add(button(actions.get(i).getAsJsonObject(), "actions/" + i, 150));
                    }
                }
                if (!buttons.isEmpty()) {
                    stack.add(grid(buttons, columns));
                }
                exit(root, footer);
            }
            case "dialog_list" -> {
                JsonArray dialogs = array(root, "dialogs");
                List<Piece> buttons = new ArrayList<>();
                int width = number(root, "button_width", 150);
                for (JsonElement d : dialogs) {
                    JsonObject label = new JsonObject();
                    label.addProperty("label", d.isJsonPrimitive() ? d.getAsString() : "?");
                    label.addProperty("width", width);
                    buttons.add(button(label, "", width));
                }
                if (!buttons.isEmpty()) {
                    stack.add(grid(buttons, columns));
                }
                exit(root, footer);
            }
            case "server_links" -> {
                int width = number(root, "button_width", 150);
                List<Piece> buttons = new ArrayList<>();
                for (String name : new String[]{"Website", "Support", "Rules"}) {
                    JsonObject label = new JsonObject();
                    label.addProperty("label", name);
                    label.addProperty("width", width);
                    buttons.add(button(label, "", width));
                }
                stack.add(grid(buttons, columns));
                exit(root, footer);
            }
            case "confirmation" -> {
                List<Piece> both = new ArrayList<>();
                for (String key : new String[]{"yes", "no"}) {
                    if (root.has(key) && root.get(key).isJsonObject()) {
                        both.add(button(root.getAsJsonObject(key), key, 150));
                    }
                }
                footer.add(row(both, 8));
            }
            default -> {
                JsonObject action = root.has("action") && root.get("action").isJsonObject() ? root.getAsJsonObject("action") : null;
                if (action == null) {
                    action = new JsonObject();
                    action.addProperty("label", "Ok");
                }
                footer.add(button(action, "action", 150));
            }
        }

        // The contents start 30 below the header. A body that is taller than the room scrolls, as in the game: it starts at
        // the top and a bar on the right shows where you are.
        int contentHeight = SPACING * Math.max(0, stack.size() - 1);
        int widest = 0;
        for (Piece piece : stack) {
            contentHeight += piece.h();
            widest = Math.max(widest, piece.w());
        }
        int bottom = h - FOOTER;
        int room = bottom - HEADER;
        boolean scrolls = contentHeight > room - 4;
        maxScroll = scrolls ? contentHeight - room + 8 : 0;
        int scroll = Math.min(scrollWanted, maxScroll);
        int y = scrolls ? HEADER + 4 - scroll : Math.max(HEADER, Math.min(HEADER + CONTENT_TOP_MARGIN, bottom - contentHeight));
        g.setClip(0, HEADER * scale, w * scale, room * scale);
        for (Piece piece : stack) {
            int x = (w - piece.w()) / 2;
            piece.painter().paint(x, y);
            if (!piece.id().isEmpty()) {
                hits.add(new Hit(new Rectangle(x * scale, y * scale, piece.w() * scale, piece.h() * scale), piece.id()));
            }
            y += piece.h() + SPACING;
        }
        if (scrolls) {
            int barX = (w + widest) / 2 + 6;
            int handle = Math.max(20, room * room / (room + maxScroll));
            int handleY = HEADER + (room - handle) * scroll / Math.max(1, maxScroll);
            g.setColor(Color.BLACK);
            g.fillRect(barX * scale, HEADER * scale, 6 * scale, room * scale);
            g.setColor(new Color(0xC0C0C0));
            g.fillRect(barX * scale, handleY * scale, 6 * scale, handle * scale);
            hits.add(new Hit(new Rectangle(barX * scale, HEADER * scale, 6 * scale, room * scale), "scrollbar"));
        }
        g.setClip(null);
        // The footer is centred in its strip.
        for (Piece piece : footer) {
            int x = (w - piece.w()) / 2;
            int top = h - FOOTER + (FOOTER - piece.h()) / 2;
            piece.painter().paint(x, top);
        }
    }

    private void exit(JsonObject root, List<Piece> footer) {
        if (root.has("exit_action") && root.get("exit_action").isJsonObject()) {
            footer.add(button(root.getAsJsonObject("exit_action"), "exit_action", 200));
        }
    }

    private static JsonArray array(JsonObject o, String key) {
        return o.has(key) && o.get(key).isJsonArray() ? o.getAsJsonArray(key) : new JsonArray();
    }

    // ---- pieces ----

    private Piece row(List<Piece> pieces, int spacing) {
        int width = pieces.stream().mapToInt(Piece::w).sum() + spacing * Math.max(0, pieces.size() - 1);
        int height = pieces.stream().mapToInt(Piece::h).max().orElse(0);
        return new Piece(width, height, "", (x, y) -> {
            int at = x;
            for (Piece piece : pieces) {
                piece.painter().paint(at, y + (height - piece.h()) / 2);
                if (!piece.id().isEmpty()) {
                    hits.add(new Hit(new Rectangle(at * scale, y * scale, piece.w() * scale, piece.h() * scale), piece.id()));
                }
                at += piece.w() + spacing;
            }
        });
    }

    /** The buttons in columns with two pixels between; a short last row is centred. */
    private Piece grid(List<Piece> buttons, int columns) {
        int[] columnWidth = new int[columns];
        int full = buttons.size() / columns * columns;
        for (int i = 0; i < full; i++) {
            columnWidth[i % columns] = Math.max(columnWidth[i % columns], buttons.get(i).w());
        }
        List<Piece> rest = buttons.subList(full, buttons.size());
        int gridWidth = 2 * Math.max(0, columns - 1);
        for (int c : columnWidth) {
            gridWidth += c;
        }
        if (full == 0) {
            gridWidth = rest.stream().mapToInt(Piece::w).sum() + 2 * Math.max(0, rest.size() - 1);
        }
        int width = gridWidth;
        int rows = full / columns;
        int height = rows * BUTTON_HEIGHT + 2 * Math.max(0, rows - 1) + (rest.isEmpty() ? 0 : (rows > 0 ? 2 : 0) + BUTTON_HEIGHT);
        int total = Math.max(width, rest.stream().mapToInt(Piece::w).sum() + 2 * Math.max(0, rest.size() - 1));
        return new Piece(total, height, "", (x, y) -> {
            int offset = (total - width) / 2;
            for (int i = 0; i < full; i++) {
                int col = i % columns;
                int row = i / columns;
                int cx = x + offset;
                for (int c = 0; c < col; c++) {
                    cx += columnWidth[c] + 2;
                }
                Piece b = buttons.get(i);
                int bx = cx + (columnWidth[col] - b.w()) / 2;
                int by = y + row * (BUTTON_HEIGHT + 2);
                b.painter().paint(bx, by);
                if (!b.id().isEmpty()) {
                    hits.add(new Hit(new Rectangle(bx * scale, by * scale, b.w() * scale, b.h() * scale), b.id()));
                }
            }
            if (!rest.isEmpty()) {
                int ry = y + rows * (BUTTON_HEIGHT + 2);
                int restWidth = rest.stream().mapToInt(Piece::w).sum() + 2 * (rest.size() - 1);
                int at = x + (total - restWidth) / 2;
                for (Piece b : rest) {
                    b.painter().paint(at, ry);
                    if (!b.id().isEmpty()) {
                        hits.add(new Hit(new Rectangle(at * scale, ry * scale, b.w() * scale, b.h() * scale), b.id()));
                    }
                    at += b.w() + 2;
                }
            }
        });
    }

    private Piece button(JsonObject data, String id, int defaultWidth) {
        int width = number(data, "width", defaultWidth);
        List<McText.Run> label = McText.runs(data.get("label"), 0xFFFFFF);
        return new Piece(width, BUTTON_HEIGHT, id, (x, y) -> {
            sprite(hot(id) ? "widget/button_highlighted" : "widget/button").draw(g, x, y, width, BUTTON_HEIGHT, scale);
            int textWidth = (int) Math.round(font.widthRuns(label, assets::font));
            text(label, x + (width - textWidth) / 2, y + (BUTTON_HEIGHT - 8) / 2, true);
        });
    }

    private Piece bodyPiece(JsonObject item, String id) {
        String type = item.has("type") ? item.get("type").getAsString().replace("minecraft:", "") : "plain_message";
        if (type.equals("item")) {
            int w = number(item, "width", 16);
            int h = number(item, "height", 16);
            String name = item.has("item") && item.get("item").isJsonObject() && item.getAsJsonObject("item").has("id")
                    ? item.getAsJsonObject("item").get("id").getAsString() : "minecraft:air";
            int count = item.has("item") && item.get("item").isJsonObject() ? number(item.getAsJsonObject("item"), "count", 1) : 1;
            List<McText.Run> description = McText.runs(item.get("description"), 0xFFFFFF);
            int textWidth = description.isEmpty() ? 0 : (int) Math.ceil(font.widthRuns(description, assets::font));
            int total = w + (textWidth > 0 ? SPACING + textWidth : 0);
            return new Piece(total, Math.max(h, textWidth > 0 ? 9 : 0), id, (x, y) -> {
                BufferedImage icon = assets.item(name);
                if (icon != null) {
                    g.drawImage(icon, x * scale, y * scale, w * scale, h * scale, null);
                } else {
                    g.setColor(new Color(0x55FFFF));
                    g.drawRect(x * scale, y * scale, w * scale - 1, h * scale - 1);
                }
                if (count > 1 && (!item.has("show_decorations") || item.get("show_decorations").getAsBoolean())) {
                    String c = String.valueOf(count);
                    font.draw(g, c, (x + w) * scale - (int) font.width(c, false) * scale, (y + h - 8) * scale, 0xFFFFFF, true, scale, false, false);
                }
                if (textWidth > 0) {
                    text(description, x + w + SPACING, y + (h - 8) / 2, true);
                }
            });
        }
        int width = number(item, "width", 200);
        List<McText.Run> runs = McText.runs(item.get("contents"), 0xFFFFFF);
        List<List<McText.Run>> lines = wrap(runs, width);
        // The game pads message text by four pixels on every side.
        int height = Math.max(1, lines.size()) * 9 + 8;
        int used = 0;
        for (List<McText.Run> line : lines) {
            used = Math.max(used, (int) Math.ceil(font.widthRuns(line, assets::font)));
        }
        int pieceWidth = Math.min(width, Math.max(used, 1)) + 8;
        return new Piece(pieceWidth, height, id, (x, y) -> {
            for (int i = 0; i < lines.size(); i++) {
                int lineWidth = (int) Math.round(font.widthRuns(lines.get(i), assets::font));
                text(lines.get(i), x + (pieceWidth - lineWidth) / 2, y + 4 + i * 9, true);
            }
        });
    }

    private Piece inputPiece(JsonObject input, String id) {
        String type = input.has("type") ? input.get("type").getAsString().replace("minecraft:", "") : "text";
        int width = number(input, "width", 200);
        List<McText.Run> label = McText.runs(input.get("label"), 0xFFFFFF);
        switch (type) {
            case "boolean" -> {
                int labelWidth = (int) Math.ceil(font.widthRuns(label, assets::font));
                return new Piece(17 + 4 + labelWidth, 17, id, (x, y) -> {
                    boolean on = input.has("initial") && input.get("initial").getAsBoolean();
                    sprite((on ? "widget/checkbox_selected" : "widget/checkbox") + (hot(id) ? "_highlighted" : "")).draw(g, x, y, 17, 17, scale);
                    text(label, x + 17 + 4, y + 5, true);
                });
            }
            case "number_range" -> {
                return new Piece(width, BUTTON_HEIGHT, id, (x, y) -> {
                    double start = input.has("start") ? input.get("start").getAsDouble() : 0;
                    double end = input.has("end") ? input.get("end").getAsDouble() : 10;
                    double initial = input.has("initial") ? input.get("initial").getAsDouble() : (start + end) / 2;
                    sprite("widget/slider").draw(g, x, y, width, BUTTON_HEIGHT, scale);
                    int handle = x + (int) ((width - 8) * (end == start ? 0 : (initial - start) / (end - start)));
                    sprite(hot(id) ? "widget/slider_handle_highlighted" : "widget/slider_handle").draw(g, handle, y, 8, BUTTON_HEIGHT, scale);
                    String value = initial == Math.rint(initial) ? String.valueOf((long) initial) : String.valueOf(initial);
                    List<McText.Run> shown = new ArrayList<>(label);
                    shown.add(new McText.Run(": " + value, 0xFFFFFF, false, false, false, false, null));
                    int textWidth = (int) Math.round(font.widthRuns(shown, assets::font));
                    text(shown, x + (width - textWidth) / 2, y + (BUTTON_HEIGHT - 8) / 2, true);
                });
            }
            case "single_option" -> {
                return new Piece(width, BUTTON_HEIGHT, id, (x, y) -> {
                    String current = "";
                    if (input.has("options") && input.get("options").isJsonArray()) {
                        for (JsonElement o : input.getAsJsonArray("options")) {
                            JsonObject option = o.getAsJsonObject();
                            if (current.isEmpty() || option.has("initial") && option.get("initial").getAsBoolean()) {
                                String display = DialogText.plain(option.get("display"));
                                current = display.isEmpty() ? option.has("id") ? option.get("id").getAsString() : "" : display;
                            }
                        }
                    }
                    sprite(hot(id) ? "widget/button_highlighted" : "widget/button").draw(g, x, y, width, BUTTON_HEIGHT, scale);
                    List<McText.Run> shown = new ArrayList<>(label);
                    shown.add(new McText.Run(": " + current, 0xFFFFFF, false, false, false, false, null));
                    int textWidth = (int) Math.round(font.widthRuns(shown, assets::font));
                    text(shown, x + (width - textWidth) / 2, y + (BUTTON_HEIGHT - 8) / 2, true);
                });
            }
            default -> {
                boolean showLabel = !input.has("label_visible") || input.get("label_visible").getAsBoolean();
                int labelHeight = showLabel ? 9 + 3 : 0;
                int boxHeight = input.has("multiline") ? Math.max(BUTTON_HEIGHT, number(input.has("multiline") && input.get("multiline").isJsonObject()
                        ? input.getAsJsonObject("multiline") : new JsonObject(), "height", 9 * number(input.has("multiline") && input.get("multiline").isJsonObject()
                        ? input.getAsJsonObject("multiline") : new JsonObject(), "max_lines", 4) + 8)) : BUTTON_HEIGHT;
                return new Piece(width, labelHeight + boxHeight, id, (x, y) -> {
                    if (showLabel) {
                        text(label, x, y, true);
                    }
                    int top = y + labelHeight;
                    sprite(hot(id) ? "widget/text_field_highlighted" : "widget/text_field").draw(g, x, top, width, boxHeight, scale);
                    String initial = input.has("initial") ? input.get("initial").getAsString() : "";
                    font.draw(g, initial, (x + 4) * scale, (top + (BUTTON_HEIGHT - 8) / 2) * scale, 0xE0E0E0, true, scale, false, false);
                });
            }
        }
    }

    // ---- drawing helpers ----

    private void text(List<McText.Run> runs, int x, int y, boolean shadow) {
        font.drawRuns(g, runs, x * scale, y * scale, shadow, scale, assets::font);
    }

    private List<List<McText.Run>> wrap(List<McText.Run> runs, int maxWidth) {
        List<List<McText.Run>> lines = new ArrayList<>();
        List<McText.Run> line = new ArrayList<>();
        double used = 0;
        for (McText.Run run : runs) {
            String[] paragraphs = run.text().split("\n", -1);
            for (int p = 0; p < paragraphs.length; p++) {
                if (p > 0) {
                    lines.add(line);
                    line = new ArrayList<>();
                    used = 0;
                }
                String[] words = paragraphs[p].split("(?<= )");
                for (String word : words) {
                    McFont f = run.font() == null ? font : assets.font(run.font());
                    double width = (f == null ? font : f).width(word, run.bold());
                    if (used + width > maxWidth && used > 0 && !word.isBlank()) {
                        lines.add(line);
                        line = new ArrayList<>();
                        used = 0;
                    }
                    line.add(new McText.Run(word, run.color(), run.bold(), run.italic(), run.underlined(), run.strikethrough(), run.font()));
                    used += width;
                }
            }
        }
        lines.add(line);
        // A space left at the end of a line would push the line off centre.
        for (List<McText.Run> done : lines) {
            if (!done.isEmpty()) {
                McText.Run last = done.getLast();
                done.set(done.size() - 1, new McText.Run(last.text().stripTrailing(), last.color(), last.bold(), last.italic(),
                        last.underlined(), last.strikethrough(), last.font()));
            }
        }
        return lines;
    }

    private boolean hot(String id) {
        return !id.isEmpty() && id.equals(hovered);
    }

    private GuiSprite sprite(String name) {
        return sprites.computeIfAbsent(name, key -> {
            String id = "minecraft:gui/sprites/" + key;
            GuiSprite found = GuiSprite.of(assets.texture(id), assets.meta(id));
            if (found != null) {
                return found;
            }
            BufferedImage plain = new BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB);
            plain.setRGB(0, 0, 0xFF6C6C6C);
            return GuiSprite.of(plain, null);
        });
    }
}
