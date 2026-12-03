package me.m0dii.mixin;

import me.m0dii.modules.hudcanvas.HudDim;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/** Dims canvas elements: rectangles and text pick up the factor set while an element is drawn. */
@Mixin(GuiGraphicsExtractor.class)
public abstract class GuiGraphicsDimMixin {
    @ModifyVariable(method = "innerFill", at = @At("HEAD"), argsOnly = true, ordinal = 4)
    private int m0dev$dimFill(int color) {
        return HudDim.apply(color, false);
    }

    @ModifyVariable(method = "innerFill", at = @At("HEAD"), argsOnly = true, ordinal = 0)
    private Integer m0dev$dimFillEnd(Integer color) {
        return color == null ? null : HudDim.apply(color, false);
    }

    @ModifyVariable(method = "text(Lnet/minecraft/client/gui/Font;Lnet/minecraft/util/FormattedCharSequence;IIIZ)V",
            at = @At("HEAD"), argsOnly = true, ordinal = 2)
    private int m0dev$dimText(int color) {
        return HudDim.apply(color, true);
    }

    /** Textures (the minimap, sprites, pictures): both overloads end with the colour after four coordinates. */
    @ModifyVariable(method = "innerBlit", at = @At("HEAD"), argsOnly = true, ordinal = 4)
    private int m0dev$dimBlit(int color) {
        return HudDim.apply(color, false);
    }

    @ModifyVariable(method = "innerTiledBlit", at = @At("HEAD"), argsOnly = true, ordinal = 6)
    private int m0dev$dimTiledBlit(int color) {
        return HudDim.apply(color, false);
    }
}
