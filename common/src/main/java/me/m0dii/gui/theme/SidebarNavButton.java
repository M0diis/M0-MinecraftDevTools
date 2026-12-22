package me.m0dii.gui.theme;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.narration.NarratedElementType;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.input.InputWithModifiers;
import net.minecraft.network.chat.Component;

import java.util.function.BooleanSupplier;

/**
 * Left-aligned navigation entry: icon glyph + label, with an accent bar when selected.
 */
public class SidebarNavButton extends AbstractButton {
    private final String icon;
    private final BooleanSupplier selected;
    private final Runnable onPress;

    public SidebarNavButton(int x, int y, int width, int height, String icon, String label,
                            BooleanSupplier selected, Runnable onPress) {
        super(x, y, width, height, Component.literal(label));
        this.icon = icon;
        this.selected = selected;
        this.onPress = onPress;
    }

    @Override
    public void onPress(InputWithModifiers input) {
        this.onPress.run();
    }

    @Override
    protected void extractContents(GuiGraphicsExtractor g, int mouseX, int mouseY, float a) {
        Font font = Minecraft.getInstance().font;
        boolean isSelected = this.selected.getAsBoolean();
        boolean hovered = this.active && this.isHoveredOrFocused();
        int x = getX();
        int y = getY();
        int w = getWidth();
        int h = getHeight();

        if (isSelected) {
            // The highlight slides over from the entry that was selected before; the content changes at once.
            Object screen = Minecraft.getInstance().gui.screen();
            int at = screen == null ? y : Math.round(Motion.to(screen, "nav", y, Motion.FAST));
            ThemeDraw.box(g, x, at, w, h, Theme.ACCENT_SOFT);
            g.fill(x, at + 3, x + 2, at + h - 3, Theme.ACCENT);
        } else if (hovered) {
            ThemeDraw.box(g, x, y, w, h, Theme.SURFACE_HOVER);
        }

        int textY = y + (h - 8) / 2;
        int iconColor = isSelected ? Theme.ACCENT_TEXT : hovered ? Theme.TEXT : Theme.TEXT_DIM;
        int iconY = y + (h - NavIcons.SIZE) / 2;
        if (w < 48 && this.icon != null && !this.icon.isEmpty()) {
            // A narrow rail: the icon alone, centred; the name appears on hover.
            NavIcons.draw(g, this.icon, x + (w - NavIcons.SIZE) / 2, iconY, iconColor);
            if (this.isHovered()) {
                g.setTooltipForNextFrame(font, getMessage(), mouseX, mouseY);
            }
            return;
        }
        int labelX = x + 8;
        if (this.icon != null && !this.icon.isEmpty()) {
            NavIcons.draw(g, this.icon, labelX, iconY, iconColor);
            labelX += NavIcons.SIZE + 5;
        }
        int labelColor = isSelected ? Theme.TEXT : hovered ? Theme.TEXT : Theme.TEXT_MUTED;
        g.text(font, ThemeDraw.fit(font, getMessage().getString(), x + w - labelX - 4), labelX, textY, labelColor, false);
    }

    @Override
    protected void updateWidgetNarration(NarrationElementOutput output) {
        output.add(NarratedElementType.TITLE, getMessage());
    }
}
