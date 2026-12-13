package me.m0dii.modules.datapack;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.awt.Graphics2D;
import java.awt.image.BufferedImage;

/**
 * A picture from {@code textures/gui/sprites} with the way the game stretches it: whole, or as nine slices whose
 * corners keep their size. The {@code .mcmeta} next to the picture says which.
 */
public final class GuiSprite {
    private final BufferedImage image;
    private final int left;
    private final int top;
    private final int right;
    private final int bottom;
    private final int nominalWidth;
    private final int nominalHeight;
    private final boolean nine;

    private GuiSprite(BufferedImage image, boolean nine, int left, int top, int right, int bottom, int nominalWidth, int nominalHeight) {
        this.image = image;
        this.nine = nine;
        this.left = left;
        this.top = top;
        this.right = right;
        this.bottom = bottom;
        this.nominalWidth = nominalWidth;
        this.nominalHeight = nominalHeight;
    }

    /** @param meta the text of the {@code .png.mcmeta} file, or null */
    public static GuiSprite of(BufferedImage image, String meta) {
        if (image == null) {
            return null;
        }
        if (meta != null) {
            try {
                JsonObject scaling = JsonParser.parseString(meta).getAsJsonObject().getAsJsonObject("gui").getAsJsonObject("scaling");
                if ("nine_slice".equals(scaling.get("type").getAsString())) {
                    int w = scaling.get("width").getAsInt();
                    int h = scaling.get("height").getAsInt();
                    JsonElement border = scaling.get("border");
                    if (border.isJsonObject()) {
                        JsonObject b = border.getAsJsonObject();
                        return new GuiSprite(image, true, b.get("left").getAsInt(), b.get("top").getAsInt(), b.get("right").getAsInt(),
                                b.get("bottom").getAsInt(), w, h);
                    }
                    int all = border.getAsInt();
                    return new GuiSprite(image, true, all, all, all, all, w, h);
                }
            } catch (RuntimeException e) {
                // No usable scaling: stretch the whole picture.
            }
        }
        return new GuiSprite(image, false, 0, 0, 0, 0, image.getWidth(), image.getHeight());
    }

    /** Draws the sprite filling a box; {@code scale} screen pixels per game pixel. */
    public void draw(Graphics2D g, int x, int y, int w, int h, int scale) {
        int px = x * scale;
        int py = y * scale;
        int pw = w * scale;
        int ph = h * scale;
        if (!nine) {
            g.drawImage(image, px, py, pw, ph, null);
            return;
        }
        int l = left * scale;
        int t = top * scale;
        int r = right * scale;
        int b = bottom * scale;
        int iw = nominalWidth;
        int ih = nominalHeight;
        // Corners, then edges, then the middle.
        slice(g, 0, 0, left, top, px, py, l, t);
        slice(g, iw - right, 0, right, top, px + pw - r, py, r, t);
        slice(g, 0, ih - bottom, left, bottom, px, py + ph - b, l, b);
        slice(g, iw - right, ih - bottom, right, bottom, px + pw - r, py + ph - b, r, b);
        slice(g, left, 0, iw - left - right, top, px + l, py, pw - l - r, t);
        slice(g, left, ih - bottom, iw - left - right, bottom, px + l, py + ph - b, pw - l - r, b);
        slice(g, 0, top, left, ih - top - bottom, px, py + t, l, ph - t - b);
        slice(g, iw - right, top, right, ih - top - bottom, px + pw - r, py + t, r, ph - t - b);
        slice(g, left, top, iw - left - right, ih - top - bottom, px + l, py + t, pw - l - r, ph - t - b);
    }

    private void slice(Graphics2D g, int sx, int sy, int sw, int sh, int dx, int dy, int dw, int dh) {
        if (sw <= 0 || sh <= 0 || dw <= 0 || dh <= 0) {
            return;
        }
        // The picture can be a different size than the sizes in its meta; map through the ratio.
        double rx = image.getWidth() / (double) nominalWidth;
        double ry = image.getHeight() / (double) nominalHeight;
        g.drawImage(image, dx, dy, dx + dw, dy + dh, (int) (sx * rx), (int) (sy * ry), (int) ((sx + sw) * rx), (int) ((sy + sh) * ry), null);
    }
}
