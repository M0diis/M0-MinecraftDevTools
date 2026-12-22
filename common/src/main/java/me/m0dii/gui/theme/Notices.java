package me.m0dii.gui.theme;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Iterator;

/** Short confirmations such as "Copied" that slide in at the bottom of an open screen and leave on their own. */
public final class Notices {
    private static final long SHOWN_MS = 1800;
    private static final long SLIDE_MS = 160;
    private static final int MAX = 3;

    private record Notice(String text, long at) {
    }

    private static final Deque<Notice> SHOWN = new ArrayDeque<>();

    private Notices() {
    }

    public static void show(String text) {
        SHOWN.removeIf(notice -> notice.text().equals(text));
        SHOWN.addFirst(new Notice(text, System.currentTimeMillis()));
        while (SHOWN.size() > MAX) {
            SHOWN.removeLast();
        }
    }

    /** Puts the text on the clipboard and says so. */
    public static void copy(String text) {
        Minecraft.getInstance().keyboardHandler.setClipboard(text);
        show("Copied to clipboard");
    }

    public static void draw(GuiGraphicsExtractor g, int width, int height) {
        if (SHOWN.isEmpty()) {
            return;
        }
        long now = System.currentTimeMillis();
        for (Iterator<Notice> each = SHOWN.iterator(); each.hasNext(); ) {
            if (now - each.next().at() > SHOWN_MS) {
                each.remove();
            }
        }
        Font font = Minecraft.getInstance().font;
        g.nextStratum();
        int y = height - 22;
        for (Notice notice : SHOWN) {
            long age = now - notice.at();
            float in = Math.clamp(Math.min(age, SHOWN_MS - age) / (float) SLIDE_MS, 0, 1);
            if (!me.m0dii.utils.ModConfig.uiAnimations) {
                in = 1;
            }
            int w = font.width(notice.text()) + 18;
            int x = width - Math.round((w + 6) * in);
            ThemeDraw.frame(g, x, y, w, 16, Theme.SURFACE_RAISED, Theme.BORDER_STRONG);
            g.fill(x, y, x + 2, y + 16, Theme.ACCENT);
            g.text(font, notice.text(), x + 10, y + 4, Theme.TEXT, false);
            y -= 19;
        }
    }
}
