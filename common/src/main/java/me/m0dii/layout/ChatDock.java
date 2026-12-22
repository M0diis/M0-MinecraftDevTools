package me.m0dii.layout;

import me.m0dii.gui.theme.Notices;
import me.m0dii.gui.theme.Theme;
import me.m0dii.mixin.ChatComponentAccessor;
import me.m0dii.utils.ModConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.ConfirmLinkScreen;
import net.minecraft.client.multiplayer.chat.GuiMessage;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.util.FormattedCharSequence;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * The chat, moved out of the game view into the bottom margin. It reads the game's own message list, so colours,
 * highlights, deletions and clears all follow vanilla.
 */
public final class ChatDock {
    /** The lowest bottom margin that still fits two lines; below it the chat stays in the game view. */
    private static final int MIN_HEIGHT = 24;
    private static final int PAD = 3;

    /** A wrapped line and the message it came from. */
    private record Line(FormattedCharSequence text, Component message) {
    }

    /** Lines scrolled up from the newest. */
    private static int scrolled;
    /** What was last drawn, newest first, for clicks to find their message. */
    private static final List<Line> SHOWN = new ArrayList<>();
    private static int left;
    private static int right;
    private static int top;
    private static int baseline;
    private static float lineHeight = 9;

    private ChatDock() {
    }

    public static boolean active() {
        return ModConfig.viewportChatDock && ModConfig.viewportMarginBottom >= MIN_HEIGHT && ClientDock.visible();
    }

    static void draw(GuiGraphicsExtractor g, int x, int y, int width, int height) {
        SHOWN.clear();
        if (!active() || width < 40) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        Font font = mc.font;
        float scale = Math.clamp(ModConfig.dockFontPercent, 50, 300) / 100f;
        lineHeight = font.lineHeight * scale;
        int room = Math.max(1, (int) ((height - PAD * 2) / lineHeight));
        int wrap = Math.max(20, (int) ((width - PAD * 2) / scale));

        // Only as much is wrapped as the scroll position needs.
        List<Line> lines = new ArrayList<>();
        for (GuiMessage message : ((ChatComponentAccessor) mc.gui.hud.getChat()).m0dev$allMessages()) {
            List<FormattedCharSequence> parts = font.split(message.content(), wrap);
            for (int i = parts.size() - 1; i >= 0; i--) {
                lines.add(new Line(parts.get(i), message.content()));
            }
            if (lines.size() >= scrolled + room) {
                break;
            }
        }
        scrolled = Math.clamp(scrolled, 0, Math.max(0, lines.size() - room));

        left = x;
        right = x + width;
        top = y;
        baseline = y + height - PAD;
        g.pose().pushMatrix();
        g.pose().translate(x + PAD, baseline);
        g.pose().scale(scale, scale);
        for (int i = scrolled; i < lines.size() && i < scrolled + room; i++) {
            SHOWN.add(lines.get(i));
            g.text(font, lines.get(i).text(), 0, -(i - scrolled + 1) * font.lineHeight, Theme.TEXT);
        }
        g.pose().popMatrix();
    }

    static boolean contains(double mouseX, double mouseY) {
        return active() && mouseX >= left && mouseX < right && mouseY >= top && mouseY < baseline + PAD;
    }

    static boolean scroll(double mouseX, double mouseY, double amount) {
        if (!contains(mouseX, mouseY)) {
            return false;
        }
        scrolled = Math.max(0, scrolled + (int) Math.signum(amount) * (Minecraft.getInstance().hasShiftDown() ? 1 : 3));
        return true;
    }

    /**
     * A click on a line: a link asks before opening, a command is put in the chat box without running it, and anything
     * else is copied.
     */
    static boolean click(double mouseX, double mouseY, DockPanel.ChatSink chat) {
        if (!contains(mouseX, mouseY)) {
            return false;
        }
        int index = (int) Math.floor((baseline - mouseY) / lineHeight);
        if (index < 0 || index >= SHOWN.size()) {
            return true;
        }
        Component message = SHOWN.get(index).message();
        Optional<ClickEvent> event = message.visit((style, text) -> Optional.ofNullable(style.getClickEvent()), Style.EMPTY);
        Minecraft mc = Minecraft.getInstance();
        ClickEvent action = event.orElse(null);
        if (action instanceof ClickEvent.OpenUrl url) {
            ConfirmLinkScreen.confirmLinkNow(mc.gui.screen(), url.uri());
        } else if (action instanceof ClickEvent.SuggestCommand suggested) {
            chat.accept(suggested.command());
        } else if (action instanceof ClickEvent.RunCommand run) {
            chat.accept(run.command());
        } else {
            Notices.copy(message.getString());
        }
        return true;
    }
}
