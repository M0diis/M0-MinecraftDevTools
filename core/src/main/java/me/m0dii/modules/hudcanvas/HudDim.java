package me.m0dii.modules.hudcanvas;

import java.util.function.IntSupplier;

/**
 * Dimming of canvas elements. An element has an opacity and a set of screens (chat, inventory, any screen) where it
 * is shown fully. While one element is drawn the factor is set here, and the GUI drawing calls (rectangles and text)
 * multiply their alpha by it, so every kind of element dims the same way.
 */
public final class HudDim {
    public static final int CHAT = 1;
    public static final int INVENTORY = 2;
    public static final int ANY_SCREEN = 4;

    /** Applied by the drawing calls; 1 outside of an element. Only touched on the render thread. */
    private static float factor = 1f;

    /** Which of CHAT / INVENTORY / ANY_SCREEN describe the screen that is open now; the game layer supplies it. */
    private static IntSupplier openScreenKinds = () -> 0;

    private HudDim() {
    }

    /** Runs the drawing of a module's canvas element with that element's dimming. */
    public static void run(String canvasId, java.util.function.Supplier<HudCanvasDataHandler.HudCanvasElement> defaults,
                           Runnable body) {
        HudCanvasDataHandler.HudCanvasElement element = HudCanvasDataHandler.getMutableElement(canvasId, defaults);
        float previous = begin(element.opacity, element.undimMask);
        try {
            body.run();
        } finally {
            end(previous);
        }
    }

    public static void setOpenScreenKinds(IntSupplier provider) {
        openScreenKinds = provider;
    }

    public static float factor() {
        return factor;
    }

    /** Sets the factor for what is drawn next and returns the previous one, to restore afterwards. */
    public static float begin(int opacityPercent, int undimMask) {
        float previous = factor;
        factor = previous * resolve(opacityPercent, undimMask);
        return previous;
    }

    public static void end(float previous) {
        factor = previous;
    }

    public static float resolve(int opacityPercent, int undimMask) {
        if (opacityPercent >= 100) {
            return 1f;
        }
        if (undimMask != 0 && (undimMask & openScreenKinds.getAsInt()) != 0) {
            return 1f;
        }
        return Math.clamp(opacityPercent, 0, 100) / 100f;
    }

    /** The colour with its alpha scaled by the current factor; alpha 0 on text means opaque, as in the game. */
    public static int apply(int argb, boolean text) {
        if (factor >= 0.999f) {
            return argb;
        }
        int alpha = argb >>> 24;
        if (alpha == 0 && text) {
            alpha = 255;
        }
        return (Math.round(alpha * factor) << 24) | (argb & 0x00FFFFFF);
    }
}
