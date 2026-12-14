package me.m0dii.modules.datapack;

import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import me.m0dii.modules.datapack.glyph.SpaceMath;

import javax.imageio.ImageIO;
import java.awt.AlphaComposite;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/**
 * A small kit of UI components as glyphs: buttons, tabs, a dropdown, toggles, steppers, a slider, a bar and section
 * headers, each its own character of the font {@code showcase:canvas}. A dialog builds a screen by putting them in a
 * line of text with ordinary words, so the rows are plain text: nothing is layered, nothing depends on exact centering,
 * and a component can be swapped for its other state by changing one character. Every picture is drawn here, so the
 * showcase needs no art files, and every one is far below the 256 pixel limit of the game's font textures.
 */
public final class ShowcaseGlyphs {
    static final String FONT = "showcase:canvas";
    /** Width every row is padded to, so the rows of the demo line up with each other. */
    static final int ROW = 252;
    /** A component sits this far above the line's baseline at its middle, which centres it on the letters beside it. */
    private static final int MID = 5;

    private static final Color FACE = new Color(0x2B2F3A);
    private static final Color LIGHT = new Color(0x424A5E);
    private static final Color SHADE = new Color(0x1A1D25);
    private static final Color BLACK = new Color(0x0D0F14);
    private static final Color INK = new Color(0xDDE3F0);
    private static final Color MUTED = new Color(0x8F98AB);
    private static final Color HEAD = new Color(0x20242F);
    private static final Color GREEN = new Color(0x2D6CC0);
    private static final Color GREEN_LIGHT = new Color(0x5B9CF0);
    private static final Color GREEN_DARK = new Color(0x173A73);
    private static final Color SLOT = new Color(0x3A4050);

    /** One glyph: its character, name, picture and how far it rises above the baseline. */
    record Glyph(int code, String name, BufferedImage image, int ascent) {
        int width() {
            return image.getWidth();
        }

        /** How far the game moves on after it: the width plus one pixel. */
        int advance() {
            return image.getWidth() + 1;
        }
    }

    private record Piece(String name, int w, int h, Consumer<Graphics2D> paint) {
    }

    private ShowcaseGlyphs() {
    }

    static List<Glyph> all() {
        List<Glyph> list = new ArrayList<>();
        int code = 0xE100;
        for (Piece p : pieces()) {
            BufferedImage image = new BufferedImage(p.w(), p.h(), BufferedImage.TYPE_INT_ARGB);
            Graphics2D g = pen(image);
            p.paint().accept(g);
            g.dispose();
            // A glyph's ascent may not exceed its height, so a short one gets transparent rows below it.
            int ascent = p.h() / 2 + MID;
            list.add(new Glyph(code++, p.name(), padded(image, ascent), ascent));
        }
        return list;
    }

    private static List<Piece> pieces() {
        List<Piece> p = new ArrayList<>();
        String[] tabs = {"Power", "Turrets", "Farm", "Gates", "Log"};
        for (int i = 0; i < tabs.length; i++) {
            String name = tabs[i];
            boolean on = i == 0;
            p.add(new Piece("tab_" + name.toLowerCase(java.util.Locale.ROOT) + (on ? "_on" : ""), 48, 18, g -> button(g, 0, 0, 48, 18, name, on)));
        }
        p.add(new Piece("header_defense", ROW, 18, g -> header(g, "Defense")));
        p.add(new Piece("header_farm", ROW, 18, g -> header(g, "Farm")));
        p.add(new Piece("header_power", ROW, 18, g -> header(g, "Power")));
        p.add(new Piece("dropdown_alarm", 111, 18, g -> dropdown(g, 0, 0, 111, 18, "Horn (loud)")));
        p.add(new Piece("button_wheat_on", 54, 18, g -> button(g, 0, 0, 54, 18, "Wheat", true)));
        p.add(new Piece("button_wheat", 54, 18, g -> button(g, 0, 0, 54, 18, "Wheat", false)));
        p.add(new Piece("button_carrot_on", 54, 18, g -> button(g, 0, 0, 54, 18, "Carrot", true)));
        p.add(new Piece("button_carrot", 54, 18, g -> button(g, 0, 0, 54, 18, "Carrot", false)));
        p.add(new Piece("button_beet_on", 54, 18, g -> button(g, 0, 0, 54, 18, "Beet", true)));
        p.add(new Piece("button_beet", 54, 18, g -> button(g, 0, 0, 54, 18, "Beet", false)));
        p.add(new Piece("button_harvest", 150, 18, g -> button(g, 0, 0, 150, 18, "Harvest all now", true)));
        p.add(new Piece("button_sell", 55, 18, g -> button(g, 0, 0, 55, 18, "Sell 12", false)));
        p.add(new Piece("toggle_on", 27, 14, g -> toggle(g, 0, 0, true)));
        p.add(new Piece("toggle_off", 27, 14, g -> toggle(g, 0, 0, false)));
        p.add(new Piece("stepper_left", 20, 18, g -> {
            button(g, 0, 0, 20, 18, "", false);
            arrow(g, 10, 9, true);
        }));
        p.add(new Piece("stepper_right", 20, 18, g -> {
            button(g, 0, 0, 20, 18, "", false);
            arrow(g, 10, 9, false);
        }));
        p.add(new Piece("bar_5", 51, 12, g -> bar(g, 0, 0, 5)));
        p.add(new Piece("bar_8", 51, 12, g -> bar(g, 0, 0, 8)));
        for (int step : new int[]{20, 40, 60}) {
            p.add(new Piece("slider_" + step, 72, 13, g -> slider(g, step)));
        }
        return p;
    }

    static Glyph glyph(List<Glyph> all, String name) {
        return all.stream().filter(g -> g.name().equals(name)).findFirst().orElseThrow();
    }

    /** Path below the resource pack's assets/showcase folder. */
    static String texturePath(Glyph glyph) {
        return "textures/font/canvas_" + glyph.name() + ".png";
    }

    static byte[] png(BufferedImage image) {
        try (ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            ImageIO.write(image, "png", out);
            return out.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** The font file: one bitmap provider per glyph, then the negative and positive space characters. */
    static String fontJson(List<Glyph> glyphs) {
        JsonArray providers = new JsonArray();
        for (Glyph g : glyphs) {
            JsonObject p = new JsonObject();
            p.addProperty("type", "bitmap");
            p.addProperty("file", "showcase:font/canvas_" + g.name() + ".png");
            p.addProperty("height", g.image().getHeight());
            p.addProperty("ascent", g.ascent());
            JsonArray chars = new JsonArray();
            chars.add(new String(Character.toChars(g.code())));
            p.add("chars", chars);
            providers.add(p);
        }
        JsonObject advances = new JsonObject();
        for (Map.Entry<Integer, Integer> e : new LinkedHashMap<>(SpaceMath.standard()).entrySet()) {
            advances.addProperty(new String(Character.toChars(e.getKey())), e.getValue());
        }
        JsonObject space = new JsonObject();
        space.addProperty("type", "space");
        space.add("advances", advances);
        providers.add(space);
        JsonObject root = new JsonObject();
        root.add("providers", providers);
        return escape(new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create().toJson(root) + "\n");
    }

    // ---- the demo screen: rows of words and components ----

    private sealed interface Part permits Words, Item, Gap {
    }

    private record Words(String text, String colour) implements Part {
    }

    /** A component; {@code click} is the dialog a click opens (null: not clickable) and {@code tip} what hovering says. */
    private record Item(String name, String click, String tip) implements Part {
    }

    /** What the demo remembers between clicks. Each combination is its own dialog, so a click just opens the next one. */
    record State(boolean armed, boolean generator, int crop) {
        static final State START = new State(true, false, 0);

        String code() {
            return "a" + (armed ? 1 : 0) + "g" + (generator ? 1 : 0) + "c" + crop;
        }

        /** The dialog a click opens. Never {@code canvas_demo}: that one links back to the menu, see {@link #dialogs()}. */
        String dialogId() {
            return "showcase:canvas/" + code();
        }

        String file() {
            return "canvas/" + code();
        }
    }

    /** {@code pixels} of space; -1 means "fill": the free room of the row goes here. */
    private record Gap(int pixels) implements Part {
    }

    private static Words w(String text) {
        return new Words(text, "white");
    }

    private static Words dim(String text) {
        return new Words(text, "#8F98AB");
    }

    private static Item i(String name) {
        return new Item(name, null, null);
    }

    private static Item click(String name, State next, String tip) {
        return new Item(name, next.dialogId(), tip);
    }

    private static List<List<Part>> rows(State st) {
        List<List<Part>> rows = new ArrayList<>();
        String[] crops = {"wheat", "carrot", "beet"};
        List<Part> cropRow = new ArrayList<>(List.of(w("Crop"), new Gap(-1)));
        for (int c = 0; c < crops.length; c++) {
            cropRow.add(click("button_" + crops[c] + (st.crop() == c ? "_on" : ""), new State(st.armed(), st.generator(), c), "Grow " + crops[c]));
        }
        rows.add(List.of(i("tab_power_on"), i("tab_turrets"), i("tab_farm"), i("tab_gates"), i("tab_log")));
        rows.add(List.of(i("header_defense")));
        rows.add(List.of(w("Auto turrets"), new Gap(-1), dim(st.armed() ? "Armed" : "Off"), new Gap(6),
                click(st.armed() ? "toggle_on" : "toggle_off", new State(!st.armed(), st.generator(), st.crop()), st.armed() ? "Click to disarm" : "Click to arm")));
        rows.add(List.of(w("Alarm"), new Gap(-1), i("dropdown_alarm")));
        rows.add(List.of(w("Patrol range"), new Gap(-1), w("24 m"), new Gap(6), i("stepper_left"), i("slider_40"), i("stepper_right")));
        rows.add(List.of(i("header_farm")));
        rows.add(List.of(dim("Silo"), new Gap(8), i("bar_8"), new Gap(6), w("8 / 10 crates")));
        rows.add(cropRow);
        rows.add(List.of(i("button_harvest"), new Gap(-1), i("button_sell")));
        rows.add(List.of(i("header_power")));
        rows.add(List.of(w("Generator"), new Gap(-1), dim(st.generator() ? "Running" : "Idle"), new Gap(6),
                click(st.generator() ? "toggle_on" : "toggle_off", new State(st.armed(), !st.generator(), st.crop()), st.generator() ? "Click to stop" : "Click to start")));
        rows.add(List.of(w("Output"), new Gap(-1), i("stepper_left"), new Gap(10), w("75%"), new Gap(10), i("stepper_right")));
        return rows;
    }

    /** Every dialog of the demo, by file name below {@code data/showcase/dialog/} (without {@code .json}). */
    public static Map<String, String> dialogs() {
        Map<String, String> out = new LinkedHashMap<>();
        for (boolean armed : new boolean[]{true, false}) {
            for (boolean generator : new boolean[]{false, true}) {
                for (int crop = 0; crop < 3; crop++) {
                    State st = new State(armed, generator, crop);
                    out.put(st.file(), demoDialog(st, false));
                }
            }
        }
        // The one the menu opens. It can link back to the menu because the game opens it on its own side. The states above
        // are sent by a command, and a dialog the server sends carries every dialog it links to inside the packet, so a
        // link back into the menu (which links here again) is a loop and the client runs out of stack.
        out.put("canvas_demo", demoDialog(State.START, true));
        return out;
    }

    /**
     * The dialog: one message per row, each row padded to the same width. Every row starts with an empty line because the
     * components are taller than a line of text.
     */
    static String demoDialog(State state, boolean entry) {
        List<Glyph> all = all();
        JsonArray body = new JsonArray();
        for (List<Part> row : rows(state)) {
            boolean banner = row.size() == 1;
            int used = banner ? 0 : 4;
            for (Part part : row) {
                switch (part) {
                    case Words words -> used += textWidth(words.text());
                    case Item item -> used += glyph(all, item.name()).advance();
                    case Gap gap -> used += Math.max(0, gap.pixels());
                }
            }
            int free = Math.max(0, ROW + 1 - used);
            JsonArray contents = new JsonArray();
            contents.add("");
            contents.add("\n");
            StringBuilder run = new StringBuilder(banner ? "" : SpaceMath.shift(4));
            for (Part part : row) {
                switch (part) {
                    case Words words -> {
                        flush(contents, run);
                        JsonObject t = new JsonObject();
                        t.addProperty("text", words.text());
                        t.addProperty("color", words.colour());
                        contents.add(t);
                    }
                    case Item item -> {
                        if (item.click() == null) {
                            run.appendCodePoint(glyph(all, item.name()).code());
                        } else {
                            // Its own piece of text, so the click and the hint belong to this component only.
                            flush(contents, run);
                            JsonObject c = new JsonObject();
                            c.addProperty("text", new String(Character.toChars(glyph(all, item.name()).code())));
                            c.addProperty("font", FONT);
                            JsonObject click = new JsonObject();
                            // Not show_dialog: dialogs that point at each other through text clicks are sent to the client nested inside
                            // one another, and a cycle (toggle on <-> off) overflows the stack and drops the connection.
                            click.addProperty("action", "run_command");
                            click.addProperty("command", "dialog show @s " + item.click());
                            c.add("click_event", click);
                            JsonObject hover = new JsonObject();
                            hover.addProperty("action", "show_text");
                            hover.addProperty("value", item.tip());
                            c.add("hover_event", hover);
                            contents.add(c);
                        }
                    }
                    case Gap gap -> run.append(SpaceMath.shift(gap.pixels() < 0 ? free : gap.pixels()));
                }
            }
            flush(contents, run);
            JsonObject message = new JsonObject();
            message.addProperty("type", "minecraft:plain_message");
            message.add("contents", contents);
            message.addProperty("width", ROW + 16);
            body.add(message);
        }
        JsonObject hint = new JsonObject();
        hint.addProperty("type", "minecraft:plain_message");
        hint.addProperty("contents", "A control panel built from glyphs: every tab, button, dropdown, toggle, stepper, slider and bar here is one character of the font showcase:canvas, "
                + "set in a line of ordinary text. The two toggles and the crop buttons are clickable: each state is its own small dialog, so a click opens the next one.");
        hint.addProperty("width", ROW + 16);
        body.add(hint);

        JsonObject back = new JsonObject();
        back.addProperty("label", entry ? "Back" : "Close");
        if (entry) {
            JsonObject act = new JsonObject();
            act.addProperty("type", "minecraft:show_dialog");
            act.addProperty("dialog", "showcase:main_menu");
            back.add("action", act);
        }
        JsonObject root = new JsonObject();
        root.addProperty("type", "minecraft:notice");
        root.addProperty("title", "Glyph UI demo");
        root.add("body", body);
        root.add("action", back);
        return escape(new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create().toJson(root) + "\n");
    }

    private static void flush(JsonArray contents, StringBuilder run) {
        if (run.length() > 0) {
            JsonObject art = new JsonObject();
            art.addProperty("text", run.toString());
            art.addProperty("font", FONT);
            contents.add(art);
            run.setLength(0);
        }
    }

    /** Private-use characters written as backslash-u escapes so they are visible and safe in the file. */
    private static String escape(String json) {
        StringBuilder out = new StringBuilder();
        json.codePoints().forEach(c -> out.append(c >= 0xE000 && c <= 0xF8FF ? String.format("\\u%04X", c) : new String(Character.toChars(c))));
        return out.toString();
    }

    // ---- drawing ----

    private static BufferedImage padded(BufferedImage image, int minHeight) {
        if (image.getHeight() >= minHeight) {
            return image;
        }
        BufferedImage out = new BufferedImage(image.getWidth(), minHeight, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = out.createGraphics();
        g.drawImage(image, 0, 0, null);
        g.dispose();
        return out;
    }

    private static Graphics2D pen(BufferedImage image) {
        Graphics2D g = image.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_OFF);
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_OFF);
        g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_OFF);
        g.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 8));
        return g;
    }

    private static void header(Graphics2D g, String title) {
        g.setColor(BLACK);
        g.fillRect(0, 0, ROW, 18);
        g.setColor(HEAD);
        g.fillRect(1, 1, ROW - 2, 16);
        g.setColor(SLOT);
        g.drawLine(1, 16, ROW - 2, 16);
        text(g, title, 6, 13, INK, false);
    }

    private static void slider(Graphics2D g, int knobAt) {
        track(g, 0, 3, 72, 8);
        knob(g, knobAt, 0);
    }

    /** Width of ordinary text in the default font, as far as it can be known here (exact when the game's font is available). */
    private static int textWidth(String s) {
        BufferedImage probe = new BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = pen(probe);
        int w = textWidth(g, s);
        g.dispose();
        return w;
    }

    /** The game's own font picture when it is on the class path (it is, in game); null in plain tests. */
    private static final int[] ASCII_WIDTH = new int[256];
    private static final BufferedImage ASCII = loadAscii();

    private static BufferedImage loadAscii() {
        try (java.io.InputStream in = ShowcaseGlyphs.class.getResourceAsStream("/assets/minecraft/textures/font/ascii.png")) {
            if (in == null) {
                return null;
            }
            BufferedImage image = ImageIO.read(in);
            if (image == null || image.getWidth() < 128) {
                return null;
            }
            int cell = image.getWidth() / 16;
            for (int c = 0; c < 256; c++) {
                int width = 0;
                for (int col = cell - 1; col >= 0 && width == 0; col--) {
                    for (int row = 0; row < cell; row++) {
                        if ((image.getRGB((c % 16) * cell + col, (c / 16) * cell + row) >>> 24) != 0) {
                            width = col + 1;
                            break;
                        }
                    }
                }
                ASCII_WIDTH[c] = c == ' ' ? 4 : width + 1;
            }
            return image;
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }

    private static int charAdvance(Graphics2D g, char c) {
        if (ASCII != null && c < 256) {
            return Math.max(1, ASCII_WIDTH[c]);
        }
        return Math.max(c == ' ' ? 3 : 1, g.getFontMetrics().charWidth(c));
    }

    private static int textWidth(Graphics2D g, String s) {
        int w = 0;
        for (char c : s.toCharArray()) {
            w += charAdvance(g, c);
        }
        return w;
    }

    private static void drawChars(Graphics2D g, String s, int x, int baseline, Color colour) {
        g.setColor(colour);
        int cx = x;
        for (char c : s.toCharArray()) {
            if (ASCII != null && c < 256) {
                int cell = ASCII.getWidth() / 16;
                for (int row = 0; row < cell; row++) {
                    for (int col = 0; col < cell; col++) {
                        if ((ASCII.getRGB((c % 16) * cell + col, (c / 16) * cell + row) >>> 24) != 0) {
                            g.fillRect(cx + col, baseline - 7 + row, 1, 1);
                        }
                    }
                }
            } else {
                g.drawString(String.valueOf(c), cx, baseline);
            }
            cx += charAdvance(g, c);
        }
    }

    /** Letters are placed one by one on whole pixels, so the spacing stays even without smoothing. */
    private static void text(Graphics2D g, String s, int x, int baseline, Color colour, boolean shadow) {
        if (shadow) {
            drawChars(g, s, x + 1, baseline + 1, new Color(colour.getRed() / 4, colour.getGreen() / 4, colour.getBlue() / 4));
        }
        drawChars(g, s, x, baseline, colour);
    }

    /** The window's outer frame: black line, light edge, dark edge. */
    private static void frame(Graphics2D g, int x, int y, int w, int h) {
        g.setColor(BLACK);
        g.fillRect(x, y, w, h);
        g.setColor(FACE);
        g.fillRect(x + 1, y + 1, w - 2, h - 2);
        g.setColor(LIGHT);
        g.fillRect(x + 1, y + 1, w - 3, 2);
        g.fillRect(x + 1, y + 1, 2, h - 3);
        g.setColor(SHADE);
        g.fillRect(x + 3, y + h - 3, w - 4, 2);
        g.fillRect(x + w - 3, y + 3, 2, h - 4);
        // Cut the corners the way the game's panels have.
        g.setComposite(AlphaComposite.Clear);
        g.fillRect(x, y, 1, 1);
        g.fillRect(x + w - 1, y, 1, 1);
        g.fillRect(x, y + h - 1, 1, 1);
        g.fillRect(x + w - 1, y + h - 1, 1, 1);
        g.setComposite(AlphaComposite.SrcOver);
    }

    private static void section(Graphics2D g, int x, int y, int w, int h, String title) {
        g.setColor(BLACK);
        g.fillRect(x, y, w, h);
        g.setColor(FACE);
        g.fillRect(x + 1, y + 1, w - 2, h - 2);
        g.setColor(LIGHT);
        g.drawLine(x + 1, y + 1, x + w - 3, y + 1);
        g.drawLine(x + 1, y + 1, x + 1, y + h - 3);
        g.setColor(SHADE);
        g.drawLine(x + 2, y + h - 2, x + w - 2, y + h - 2);
        g.drawLine(x + w - 2, y + 2, x + w - 2, y + h - 2);
        g.setColor(HEAD);
        g.fillRect(x + 2, y + 2, w - 4, 17);
        g.setColor(SLOT);
        g.drawLine(x + 2, y + 19, x + w - 3, y + 19);
        text(g, title, x + 5, y + 14, INK, false);
    }

    private static void button(Graphics2D g, int x, int y, int w, int h, String label, boolean selected) {
        g.setColor(BLACK);
        g.fillRect(x, y, w, h);
        g.setColor(selected ? GREEN : FACE);
        g.fillRect(x + 1, y + 1, w - 2, h - 2);
        g.setColor(selected ? GREEN_LIGHT : LIGHT);
        g.drawLine(x + 1, y + 1, x + w - 3, y + 1);
        g.drawLine(x + 1, y + 1, x + 1, y + h - 3);
        g.setColor(selected ? GREEN_DARK : SHADE);
        g.drawLine(x + 2, y + h - 2, x + w - 2, y + h - 2);
        g.drawLine(x + w - 2, y + 2, x + w - 2, y + h - 2);
        if (!label.isEmpty()) {
            int tw = textWidth(g, label) - 1;
            text(g, label, x + (w - tw) / 2, y + (h - 8) / 2 + 7, selected ? Color.WHITE : INK, selected);
        }
    }

    private static void dropdown(Graphics2D g, int x, int y, int w, int h, String label) {
        button(g, x, y, w, h, "", false);
        g.setColor(new Color(0xE8E8E8));
        g.fillRect(x + 6, y + 5, 11, 4);
        g.setColor(new Color(0x2D6CC0));
        g.fillRect(x + 6, y + 9, 11, 4);
        text(g, label, x + 22, y + (h - 8) / 2 + 7, INK, false);
        g.setColor(INK);
        int cx = x + w - 13;
        for (int i = 0; i < 3; i++) {
            g.drawLine(cx - 4 + i, y + 7 + i, cx + 4 - i, y + 7 + i);
        }
    }

    private static void arrow(Graphics2D g, int cx, int cy, boolean left) {
        g.setColor(INK);
        int d = left ? -1 : 1;
        g.drawLine(cx - 3 * d, cy, cx + 3 * d, cy);
        for (int i = 1; i <= 2; i++) {
            g.drawLine(cx + 3 * d - i * d, cy - i, cx + 3 * d - i * d, cy - i);
            g.drawLine(cx + 3 * d - i * d, cy + i, cx + 3 * d - i * d, cy + i);
        }
    }

    private static void toggle(Graphics2D g, int x, int y, boolean on) {
        g.setColor(BLACK);
        g.fillRect(x, y, 27, 14);
        g.setColor(on ? GREEN : SLOT);
        g.fillRect(x + 1, y + 1, 25, 12);
        g.setColor(on ? GREEN_LIGHT : new Color(0x6E6E6E));
        g.drawLine(x + 1, y + 1, x + 25, y + 1);
        g.setColor(FACE);
        int kx = on ? x + 13 : x + 1;
        g.fillRect(kx, y + 1, 13, 12);
        g.setColor(LIGHT);
        g.drawLine(kx, y + 1, kx + 12, y + 1);
        g.drawLine(kx, y + 1, kx, y + 11);
        g.setColor(SHADE);
        g.drawLine(kx + 1, y + 12, kx + 12, y + 12);
        g.drawLine(kx + 12, y + 2, kx + 12, y + 12);
        g.setColor(INK);
        g.drawLine(kx + 6, y + 4, kx + 6, y + 9);
    }

    private static void bar(Graphics2D g, int x, int y, int filled) {
        g.setColor(BLACK);
        g.fillRect(x, y, 51, 12);
        g.setColor(new Color(0x555555));
        g.fillRect(x + 1, y + 1, 49, 10);
        for (int i = 0; i < 10; i++) {
            g.setColor(i < filled ? GREEN_LIGHT : new Color(0x7B7B7B));
            g.fillRect(x + 2 + i * 5, y + 2, 4, 8);
        }
    }

    private static void track(Graphics2D g, int x, int y, int w, int h) {
        g.setColor(BLACK);
        g.fillRect(x, y, w, h);
        g.setColor(new Color(0x555555));
        g.fillRect(x + 1, y + 1, w - 2, h - 2);
        g.setColor(GREEN);
        g.fillRect(x + 1, y + 1, 22, h - 2);
    }

    private static void knob(Graphics2D g, int x, int y) {
        g.setColor(BLACK);
        g.fillRect(x, y, 7, 13);
        g.setColor(FACE);
        g.fillRect(x + 1, y + 1, 5, 11);
        g.setColor(LIGHT);
        g.drawLine(x + 1, y + 1, x + 5, y + 1);
        g.drawLine(x + 1, y + 1, x + 1, y + 11);
        g.setColor(SHADE);
        g.drawLine(x + 2, y + 11, x + 5, y + 11);
        g.drawLine(x + 5, y + 2, x + 5, y + 11);
    }
}
