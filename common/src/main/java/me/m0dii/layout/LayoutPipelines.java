package me.m0dii.layout;

import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.resources.Identifier;

import java.lang.reflect.Field;

/** Pipelines for drawing the game view into the client layout. */
public final class LayoutPipelines {
    private static RenderPipeline worldView;

    private LayoutPipelines() {
    }

    /** A textured GUI pipeline without blending that also forces the output opaque. */
    public static RenderPipeline worldView() {
        if (worldView == null) {
            try {
                Field field = RenderPipelines.class.getDeclaredField("GUI_TEXTURED_SNIPPET");
                field.setAccessible(true);
                RenderPipeline.Snippet snippet = (RenderPipeline.Snippet) field.get(null);
                worldView = RenderPipelines.register(RenderPipeline.builder(snippet)
                        .withLocation("m0-dev-tools-layout_view")
                        .withFragmentShader(Identifier.fromNamespaceAndPath("m0-dev-tools", "core/layout_view"))
                        .withColorTargetState(RenderPipelines.GUI_OPAQUE_TEXTURED_BACKGROUND.getColorTargetStates().get(0))
                        .build());
            } catch (ReflectiveOperationException e) {
                throw new IllegalStateException("Could not build the client layout pipeline", e);
            }
        }
        return worldView;
    }
}
