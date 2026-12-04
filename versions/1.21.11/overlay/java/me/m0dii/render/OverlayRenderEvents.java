package me.m0dii.render;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.MultiBufferSource;

import java.util.ArrayList;
import java.util.List;

/** Runs the overlay listeners while the level is rendered (1.21.11 draws immediately). */
public final class OverlayRenderEvents {
    public static final Listeners AFTER_ENTITIES = new Listeners();

    private OverlayRenderEvents() {}

    /** Called by the loader once per frame after the entities were drawn. */
    public static void fire(MultiBufferSource consumers, GameRenderer gameRenderer) {
        OverlayBufferSource buffers = new OverlayBufferSource(consumers);
        OverlayRenderContext overlay = new OverlayRenderContext(new PoseStack(), buffers, gameRenderer);
        OverlayBufferSource.CURRENT.set(buffers);
        try {
            for (AfterEntities listener : AFTER_ENTITIES.listeners) listener.afterEntities(overlay);
        } finally {
            OverlayBufferSource.CURRENT.remove();
        }
    }

    public record OverlayRenderContext(PoseStack matrices, OverlayBufferSource consumers, GameRenderer gameRenderer) {}

    @FunctionalInterface
    public interface AfterEntities {
        void afterEntities(OverlayRenderContext context);
    }

    public static final class Listeners {
        private final List<AfterEntities> listeners = new ArrayList<>();
        public void register(AfterEntities listener) { listeners.add(listener); }
    }
}
