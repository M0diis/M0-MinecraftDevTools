package me.m0dii.layout;

import com.mojang.blaze3d.platform.Window;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import me.m0dii.utils.ModConfig;
import net.minecraft.client.Minecraft;

/**
 * Where the 3D game view sits inside the window when the client layout is on: the window minus the dock margins.
 *
 * <p>Margins are stored in GUI pixels so they look the same at every GUI scale; everything this class returns
 * about the render area is in framebuffer pixels with the origin at the top left.
 */
public final class ClientViewport {
    /** The smallest game view we allow, so a bad margin can never make the world unviewable. */
    private static final int MIN_SIZE = 96;

    private ClientViewport() {
    }

    /** A rectangle in framebuffer pixels, origin top left. */
    public record Rect(int x, int y, int width, int height) {
    }

    public static boolean enabled() {
        return ModConfig.viewportEnabled;
    }

    public static Rect rect(Window window) {
        int fbW = window.getWidth();
        int fbH = window.getHeight();
        int scale = Math.max(1, window.getGuiScale());
        int left = marginLeft() * scale;
        int top = Math.max(0, ModConfig.viewportMarginTop) * scale;
        int right = marginRight() * scale;
        int bottom = Math.max(0, ModConfig.viewportMarginBottom) * scale;
        // Shrink margins proportionally when they would leave less than MIN_SIZE.
        int roomW = Math.max(0, fbW - MIN_SIZE);
        int roomH = Math.max(0, fbH - MIN_SIZE);
        if (left + right > roomW && left + right > 0) {
            double k = roomW / (double) (left + right);
            left = (int) (left * k);
            right = (int) (right * k);
        }
        if (top + bottom > roomH && top + bottom > 0) {
            double k = roomH / (double) (top + bottom);
            top = (int) (top * k);
            bottom = (int) (bottom * k);
        }
        return new Rect(left, top, Math.max(1, fbW - left - right), Math.max(1, fbH - top - bottom));
    }

    /** The rectangle to use right now, or null when the game should fill the whole window. */
    public static Rect current() {
        Minecraft mc = Minecraft.getInstance();
        if (!enabled() || mc == null || mc.getWindow() == null || mc.level == null) {
            return null;
        }
        Rect rect = rect(mc.getWindow());
        Window window = mc.getWindow();
        return rect.width() == window.getWidth() && rect.height() == window.getHeight() ? null : rect;
    }

    private static Rect hudView;
    private static GpuTextureView worldTexture;

    /** The finished picture of the 3D world, drawn into the game view by the GUI; null when the layout is off. */
    public static GpuTextureView worldTexture() {
        return worldTexture;
    }

    public static void setWorldTexture(GpuTextureView texture) {
        worldTexture = texture;
    }

    /** The GUI-pixel size the window should report right now: set only while the HUD is being drawn in the game view. */
    public static Rect hudView() {
        return hudView;
    }

    /**
     * Runs a draw call in whole-window coordinates. Canvas elements are placed against the whole window, exactly as the
     * Canvas editor shows them, while the HUD is drawn offset and sized to the game view.
     */
    public static void wholeWindow(net.minecraft.client.gui.GuiGraphicsExtractor context, Runnable draw) {
        Rect view = hudView;
        float offsetX = context.pose().m20();
        float offsetY = context.pose().m21();
        if (view == null && offsetX == 0f && offsetY == 0f) {
            draw.run();
            return;
        }
        context.pose().pushMatrix();
        context.pose().translate(-offsetX, -offsetY);
        hudView = null;
        try {
            draw.run();
        } finally {
            hudView = view;
            context.pose().popMatrix();
        }
    }

    public static void setHudView(Rect view) {
        hudView = view;
    }
    /** Horizontal centre of the game view in GUI pixels, or of the screen when the layout is off. */
    public static int centerX(int screenWidth) {
        Rect view = guiRect();
        return view != null ? view.x() + view.width() / 2 : screenWidth / 2;
    }

    /** Vertical centre of the game view in GUI pixels, or of the screen when the layout is off. */
    public static int centerY(int screenHeight) {
        Rect view = guiRect();
        return view != null ? view.y() + view.height() / 2 : screenHeight / 2;
    }

    /** Left margin in GUI pixels: the left dock's width, or only its icon strip when it is collapsed. */
    public static int marginLeft() {
        int configured = Math.max(0, ModConfig.viewportMarginLeft);
        return ModConfig.dockCollapsedLeft ? Math.min(configured, ClientDock.STRIP_W) : configured;
    }

    /** Right margin in GUI pixels: the dock's width, or only its icon strip when the dock is collapsed. */
    public static int marginRight() {
        int configured = Math.max(0, ModConfig.viewportMarginRight);
        return ModConfig.dockCollapsed ? Math.min(configured, ClientDock.STRIP_W) : configured;
    }


    /** The game view in GUI pixels (origin top left), or null when the game fills the window. */
    public static Rect guiRect() {
        Rect px = current();
        if (px == null) {
            return null;
        }
        int scale = Math.max(1, Minecraft.getInstance().getWindow().getGuiScale());
        return new Rect(px.x() / scale, px.y() / scale, Math.max(1, px.width() / scale), Math.max(1, px.height() / scale));
    }
}
