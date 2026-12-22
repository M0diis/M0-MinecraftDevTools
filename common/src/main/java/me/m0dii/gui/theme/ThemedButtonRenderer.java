package me.m0dii.gui.theme;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractButton;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Flat rendering for vanilla buttons inside {@link ThemedScreen}s. Buttons whose label ends in ": ON"/": OFF" (or YES/NO)
 * are drawn as a label with a switch, which is how this mod expresses toggles.
 */
public final class ThemedButtonRenderer {
    private static final Pattern TOGGLE = Pattern.compile("^(.*?):\\s*(ON|OFF|YES|NO)$");
    private static final int SWITCH_W = 16;
    private static final int SWITCH_H = 9;

    private ThemedButtonRenderer() {
    }

    public static void render(AbstractButton button, GuiGraphicsExtractor g) {
        Font font = Minecraft.getInstance().font;
        int x = button.getX();
        int y = button.getY();
        int w = button.getWidth();
        int h = button.getHeight();
        boolean active = button.active;
        boolean hovered = active && button.isHoveredOrFocused();
        ThemedWidgets.Variant variant = ThemedWidgets.of(button);
        String message = button.getMessage().getString();

        String icon = ThemedWidgets.iconOf(button);
        Matcher toggle = TOGGLE.matcher(icon == null ? message : "");
        if (toggle.matches() && variant != ThemedWidgets.Variant.PRIMARY) {
            renderToggle(button, g, font, x, y, w, h, toggle.group(1).trim(), "ON".equals(toggle.group(2)) || "YES".equals(toggle.group(2)), active, hovered);
            return;
        }

        float ease = ThemeDraw.ease(button, hovered);
        int bg;
        int border;
        int text;
        switch (variant) {
            case PRIMARY -> {
                bg = !active ? Theme.ACCENT_SOFT : ThemeDraw.mix(Theme.ACCENT, Theme.ACCENT_HOVER, ease);
                border = !active ? Theme.ACCENT_SOFT : Theme.ACCENT_HOVER;
                text = active ? Theme.ON_ACCENT : Theme.TEXT_DIM;
            }
            case DANGER -> {
                bg = !active ? Theme.SURFACE : ThemeDraw.mix(Theme.SURFACE_RAISED, Theme.DANGER, 0.22f * ease);
                border = ThemeDraw.mix(Theme.BORDER, Theme.DANGER, ease);
                text = active ? Theme.DANGER : Theme.TEXT_DIM;
            }
            case GHOST -> {
                bg = ease > 0 ? ThemeDraw.mix(Theme.SURFACE_HOVER & 0xFFFFFF, Theme.SURFACE_HOVER, ease) : 0;
                border = 0;
                text = !active ? Theme.TEXT_DIM : hovered ? Theme.TEXT : Theme.TEXT_MUTED;
            }
            case SELECTED -> {
                bg = Theme.ACCENT;
                border = Theme.ACCENT_HOVER;
                text = Theme.ON_ACCENT;
            }
            default -> {
                bg = !active ? Theme.SURFACE : ThemeDraw.mix(Theme.SURFACE_RAISED, Theme.SURFACE_HOVER, ease);
                border = ThemeDraw.mix(Theme.BORDER, Theme.BORDER_STRONG, ease);
                text = active ? Theme.TEXT : Theme.TEXT_DIM;
            }
        }
        if (bg != 0 && border != 0) {
            ThemeDraw.buttonFace(g, x, y, w, h, bg, border);
        } else if (bg != 0) {
            ThemeDraw.box(g, x, y, w, h, bg);
        } else if (border != 0) {
            ThemeDraw.outline(g, x, y, w, h, border);
        }
        if (icon != null) {
            int tint = active ? ThemedWidgets.iconTintOf(button) : 0;
            renderWithIcon(g, font, button, icon, message, x, y, w, h, tint != 0 ? tint : text, hovered);
            return;
        }
        ThemeDraw.textCentered(g, font, message, x, y, w, h, text);
    }

    /** Icon alone when the button is narrow (the label becomes a tooltip), icon and label when it is wide. */
    private static void renderWithIcon(GuiGraphicsExtractor g, Font font, AbstractButton button, String icon,
                                       String message, int x, int y, int w, int h, int color, boolean hovered) {
        int iconY = y + (h - NavIcons.SIZE) / 2;
        if (w >= 52) {
            int labelW = font.width(message);
            int total = NavIcons.SIZE + 5 + labelW;
            int left = x + Math.max(4, (w - total) / 2);
            NavIcons.draw(g, icon, left, iconY, color);
            g.text(font, ThemeDraw.fit(font, message, x + w - left - NavIcons.SIZE - 9), left + NavIcons.SIZE + 5,
                    y + (h - 8) / 2, color, false);
            return;
        }
        NavIcons.drawCentered(g, icon, x, y, w, h, color);
        if (hovered && button.isHovered()) {
            // isHovered, not hovered: a clicked button keeps keyboard focus, which would pin the tooltip on screen.
            Minecraft mc = Minecraft.getInstance();
            int mx = (int) (mc.mouseHandler.xpos() * mc.getWindow().getGuiScaledWidth() / Math.max(1, mc.getWindow().getScreenWidth()));
            int my = (int) (mc.mouseHandler.ypos() * mc.getWindow().getGuiScaledHeight() / Math.max(1, mc.getWindow().getScreenHeight()));
            g.setTooltipForNextFrame(font, button.getMessage(), mx, my);
        }
    }

    private static void renderToggle(AbstractButton button, GuiGraphicsExtractor g, Font font, int x, int y, int w, int h,
                                     String label, boolean on, boolean active, boolean hovered) {
        float ease = ThemeDraw.ease(button, hovered);
        ThemeDraw.buttonFace(g, x, y, w, h,
                !active ? Theme.SURFACE : ThemeDraw.mix(Theme.SURFACE_RAISED, Theme.SURFACE_HOVER, ease),
                ThemeDraw.mix(Theme.BORDER, Theme.BORDER_STRONG, ease));

        int padding = 6;
        int labelColor = active ? Theme.TEXT : Theme.TEXT_DIM;
        if (w < SWITCH_W + padding * 3 + 12) {
            // Too narrow for label + switch: show the label tinted by state.
            ThemeDraw.textCentered(g, font, label, x, y, w, h, !active ? Theme.TEXT_DIM : on ? Theme.ACCENT_TEXT : Theme.TEXT_MUTED);
            return;
        }
        int switchX = x + w - padding - SWITCH_W;
        ThemeDraw.textLeft(g, font, label, x + padding, y, switchX - x - padding * 2, h, labelColor);
        ThemeDraw.toggle(g, switchX, y + (h - SWITCH_H) / 2, SWITCH_W, SWITCH_H, on, active, button, "switch");
    }
}
