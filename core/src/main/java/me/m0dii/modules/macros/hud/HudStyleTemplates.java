package me.m0dii.modules.macros.hud;

import me.m0dii.modules.macros.hud.MacroHudDataHandler.HudElement;

/** Copies the look of one element onto another, for saved style templates. */
public final class HudStyleTemplates {
    private HudStyleTemplates() {
    }

    /** Copies colours, box, text and spacing options. Position, size, content and behaviour stay as they are. */
    public static void copyStyle(HudElement from, HudElement to) {
        to.style = from.style;
        to.cornerRadius = from.cornerRadius;
        to.margin = from.margin;
        to.paddingX = from.paddingX;
        to.paddingY = from.paddingY;
        to.drawBackground = from.drawBackground;
        to.backgroundColor = from.backgroundColor;
        to.backgroundAlpha = from.backgroundAlpha;
        to.backgroundOpaque = from.backgroundOpaque;
        to.drawBorder = from.drawBorder;
        to.borderColor = from.borderColor;
        to.borderMode = from.borderMode;
        to.textColor = from.textColor;
        to.fontScale = from.fontScale;
        to.lineHeight = from.lineHeight;
        to.horizontalAlign = from.horizontalAlign;
        to.verticalAlign = from.verticalAlign;
        to.textShadow = from.textShadow;
        to.textOutline = from.textOutline;
        to.textOutlineColor = from.textOutlineColor;
        to.textUppercase = from.textUppercase;
        to.animType = from.animType;
        to.animTrigger = from.animTrigger;
        to.animCondition = from.animCondition;
        to.animPeriodMs = from.animPeriodMs;
        to.animAmount = from.animAmount;
    }
}
