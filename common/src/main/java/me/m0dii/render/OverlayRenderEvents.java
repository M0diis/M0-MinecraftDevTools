package me.m0dii.render;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.GameRenderer;
import java.util.ArrayList;
import java.util.List;

/** Extracts overlays on the game thread and submits their snapshots on the render thread. */
public final class OverlayRenderEvents {
    public static final Listeners AFTER_ENTITIES = new Listeners();

    private OverlayRenderEvents() {}

    /**
     * Called by each loader once per frame at the end of level extraction. The loader attaches the returned snapshot
     * to its level render state and later calls {@link OverlayBufferSource#submit} on it.
     */
    public static OverlayBufferSource extract(GameRenderer gameRenderer) {
        OverlayBufferSource buffers = new OverlayBufferSource();
        OverlayRenderContext overlay = new OverlayRenderContext(new PoseStack(), buffers, gameRenderer);
        OverlayBufferSource.CURRENT.set(buffers);
        try {
            for (AfterEntities listener : AFTER_ENTITIES.listeners) listener.afterEntities(overlay);
            buffers.freeze();
            return buffers;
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
