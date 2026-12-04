package me.m0dii.render;

import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import org.joml.Matrix4f;

/**
 * 1.21.11 draws world overlays immediately into the game's own buffers; 26.x records them on the game thread and
 * replays them on the render thread. Callers see the same methods either way.
 */
public final class OverlayBufferSource {
    static final ThreadLocal<OverlayBufferSource> CURRENT = new ThreadLocal<>();
    private final MultiBufferSource consumers;

    OverlayBufferSource(MultiBufferSource consumers) {
        this.consumers = consumers;
    }

    public static OverlayBufferSource current() {
        return java.util.Objects.requireNonNull(CURRENT.get(), "Outside overlay rendering");
    }

    public VertexConsumer getBuffer(RenderType type) {
        return consumers.getBuffer(type);
    }

    public static void drawText(Font font, String text, float x, float y, int color, boolean shadow,
                                Matrix4f matrix, OverlayBufferSource source, Font.DisplayMode mode, int background, int light) {
        drawText(font, Component.literal(text).getVisualOrderText(), x, y, color, shadow, matrix, source, mode,
                background, light);
    }

    public static void drawText(Font font, FormattedCharSequence text, float x, float y, int color, boolean shadow,
                                Matrix4f matrix, OverlayBufferSource source, Font.DisplayMode mode, int background, int light) {
        font.drawInBatch(text, x, y, color, shadow, matrix, source.consumers, mode, background, light);
    }
}
