package me.m0dii.modules.macros;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Style;
import net.minecraft.util.FormattedCharSequence;

import java.util.ArrayList;
import java.util.List;

/** Colours the placeholders typed into an edit box, suggests them after "{" and previews what they resolve to. */
public final class PlaceholderAssist {
    private static final int KNOWN = 0xFF55FFFF;
    private static final int UNKNOWN = 0xFFFF7777;

    private final EditBox box;
    private int selected;

    private final java.util.function.Supplier<int[]> gameList;

    public PlaceholderAssist(EditBox box) {
        this(box, () -> null);
    }

    /** @param gameList a region (x, y, width, height) to keep clear of, or null; ours then sits beside it */
    public PlaceholderAssist(EditBox box, java.util.function.Supplier<int[]> gameList) {
        this.box = box;
        this.gameList = gameList;
        box.addFormatter(this::format);
    }

    private FormattedCharSequence format(String text, int offset) {
        if (text.indexOf('{') < 0) {
            return FormattedCharSequence.forward(text, Style.EMPTY);
        }
        List<FormattedCharSequence> parts = new ArrayList<>();
        int cursor = 0;
        for (int[] span : ChatPlaceholders.spans(this.box.getValue(), false)) {
            int s = Math.max(span[0] - offset, 0);
            int e = Math.min(span[1] - offset, text.length());
            if (e <= s || s < cursor) {
                continue;
            }
            parts.add(FormattedCharSequence.forward(text.substring(cursor, s), Style.EMPTY));
            parts.add(FormattedCharSequence.forward(text.substring(s, e), Style.EMPTY.withColor(span[2] == 1 ? KNOWN : UNKNOWN)));
            cursor = e;
        }
        parts.add(FormattedCharSequence.forward(text.substring(cursor), Style.EMPTY));
        return FormattedCharSequence.composite(parts);
    }

    public List<String> suggestions() {
        String value = this.box.getValue();
        String before = value.substring(0, Math.min(this.box.getCursorPosition(), value.length()));
        String fragment = ChatPlaceholders.openFragment(before);
        return fragment == null ? List.of() : ChatPlaceholders.suggest(fragment, 6);
    }

    private void accept(String token) {
        String value = this.box.getValue();
        int cursor = Math.min(this.box.getCursorPosition(), value.length());
        int open = value.lastIndexOf('{', cursor - 1);
        if (open < 0) {
            return;
        }
        int close = cursor < value.length() && value.charAt(cursor) == '}' ? cursor + 1 : cursor;
        this.box.setValue(value.substring(0, open) + "{" + token + "}" + value.substring(close));
        this.box.moveCursorTo(open + token.length() + 2, false);
        this.selected = 0;
    }

    /** Tab completes, Up and Down move through the suggestions; returns whether the key was used. */
    public boolean keyPressed(int key) {
        List<String> suggestions = suggestions();
        if (suggestions.isEmpty()) {
            return false;
        }
        // While the game shows its own list the plain keys belong to it; ours then answer to Ctrl.
        if (this.gameList.get() != null && !Minecraft.getInstance().hasControlDown()) {
            return false;
        }
        this.selected = Math.clamp(this.selected, 0, suggestions.size() - 1);
        if (key == InputConstants.KEY_TAB) {
            accept(suggestions.get(this.selected));
        } else if (key == InputConstants.KEY_DOWN) {
            this.selected = (this.selected + 1) % suggestions.size();
        } else if (key == InputConstants.KEY_UP) {
            this.selected = (this.selected + suggestions.size() - 1) % suggestions.size();
        } else {
            return false;
        }
        return true;
    }

    /** What the text resolves to, or null when it holds no placeholder. */
    public String preview() {
        String value = this.box.getValue();
        if (!ChatPlaceholders.containsPlaceholder(value)) {
            return null;
        }
        String resolved = ChatPlaceholders.expand(Minecraft.getInstance(), value);
        return resolved.equals(value) ? null : resolved;
    }

    /** Draws the suggestion list on the side of the box with more room, and returns nothing else; callers draw {@link #preview()}. */
    public void renderSuggestions(GuiGraphicsExtractor context, Font font, boolean above) {
        List<String> suggestions = suggestions();
        if (suggestions.isEmpty()) {
            return;
        }
        this.selected = Math.clamp(this.selected, 0, suggestions.size() - 1);
        String value = this.box.getValue();
        int width = 0;
        for (String s : suggestions) {
            width = Math.max(width, font.width("{" + s + "}"));
        }
        int before = Math.min(this.box.getCursorPosition(), value.length());
        int open = Math.max(value.lastIndexOf('{', Math.max(before - 1, 0)), 0);
        int x = this.box.getX() + 4 + font.width(value.substring(0, open));
        int rowH = 12;
        int total = rowH * suggestions.size();
        int top = above ? this.box.getY() - total - 4 : this.box.getY() + this.box.getHeight() + 2;
        int[] game = this.gameList.get();
        if (game != null) {
            int fullWidth = width + 98;
            int screenWidth = Minecraft.getInstance().gui.screen() != null ? Minecraft.getInstance().gui.screen().width : Integer.MAX_VALUE;
            x = game[0] + game[2] + 6;
            if (x + fullWidth > screenWidth) {
                x = Math.max(2, game[0] - fullWidth - 2);
            }
            top = game[1] + game[3] - total;
        }
        context.fill(x - 2, top - 2, x + width + 96, top + total + 1, 0xF0101018);
        for (int i = 0; i < suggestions.size(); i++) {
            int y = top + i * rowH;
            boolean on = i == this.selected;
            if (on) {
                context.fill(x - 2, y - 1, x + width + 96, y + rowH - 1, 0xFF2B4A7A);
            }
            context.text(font, "{" + suggestions.get(i) + "}", x + 1, y + 1, on ? 0xFFFFFFFF : 0xFF9FD8FF, false);
        }
        context.text(font, game != null ? "Ctrl+Tab" : "Tab: complete", x + width + 14, top + 1, 0xFF808080, false);
    }
}
