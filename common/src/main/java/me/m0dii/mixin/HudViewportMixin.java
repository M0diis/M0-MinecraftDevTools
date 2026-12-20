package me.m0dii.mixin;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import net.minecraft.client.renderer.RenderPipelines;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import me.m0dii.layout.ClientDock;
import me.m0dii.layout.ClientViewport;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.Hud;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.Screen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import me.m0dii.layout.ScreenDraw;
import java.util.Stack;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Lays the in-game HUD out inside the client layout's game view: it is drawn with a graphics context whose size is
 * the game view's, offset by the margins, so centred elements (crosshair, hotbar) centre on the visible world and
 * left or top anchored ones stay in view. Then the frame around the view (margins and dock) is drawn over the window.
 */
@Mixin(Gui.class)
public abstract class HudViewportMixin {
    @Inject(
            method = "extractRenderState",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/state/gui/GuiRenderState;reset()V", shift = At.Shift.AFTER)
    )
    private void m0dev$drawWorld(DeltaTracker delta, boolean a, boolean b, CallbackInfo ci) {
        ClientViewport.Rect view = ClientViewport.guiRect();
        GpuTextureView world = ClientViewport.worldTexture();
        if (view == null || world == null) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        GuiGraphicsExtractor full = new GuiGraphicsExtractor(mc, mc.gameRenderer.gameRenderState().guiRenderState,
                mc.getWindow().getGuiScaledWidth(), mc.getWindow().getGuiScaledHeight());
        // The world was drawn into its own target; render targets are stored bottom-up, hence the flipped v range.
        ((GuiGraphicsExtractorAccessor) full).m0dev$innerBlit(me.m0dii.layout.LayoutPipelines.worldView(), world,
                RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST),
                view.x(), view.y(), view.x() + view.width(), view.y() + view.height(), 0f, 1f, 1f, 0f, -1);
    }

    @WrapOperation(
            method = "extractRenderState",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/Hud;extractRenderState(Lnet/minecraft/client/gui/GuiGraphicsExtractor;Lnet/minecraft/client/DeltaTracker;)V")
    )
    private void m0dev$layoutHud(Hud hud, GuiGraphicsExtractor graphics, DeltaTracker delta, Operation<Void> original) {
        ClientViewport.Rect view = ClientViewport.guiRect();
        if (view == null) {
            original.call(hud, graphics, delta);
            return;
        }
        // The frame goes first so HUD elements placed on a margin or the dock are drawn over it.
        // With chat open the cursor is free, so the dock can show hover states.
        Minecraft mc = Minecraft.getInstance();
        boolean chatOpen = mc.gui.screen() instanceof ChatScreen;
        ClientDock.draw(graphics,
                chatOpen ? (int) mc.mouseHandler.getScaledXPos(mc.getWindow()) : -1,
                chatOpen ? (int) mc.mouseHandler.getScaledYPos(mc.getWindow()) : -1);
        GuiGraphicsExtractor inView = new GuiGraphicsExtractor(mc, mc.gameRenderer.gameRenderState().guiRenderState,
                view.width(), view.height());
        inView.pose().translate(view.x(), view.y());
        ClientViewport.setHudView(view);
        try {
            original.call(hud, inView, delta);
        } finally {
            ClientViewport.setHudView(null);
        }
    }

    /**
     * The chat screen draws inside the game view too (its input line sits at the view's bottom). Vanilla and NeoForge
     * draw the screen through different calls, so each of these two wraps applies on one loader only.
     */
    @WrapOperation(
            method = "extractRenderState",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/screens/Screen;extractRenderStateWithTooltipAndSubtitles(Lnet/minecraft/client/gui/GuiGraphicsExtractor;IIF)V"),
            require = 0
    )
    private void m0dev$layoutChat(Screen screen, GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta,
                                  Operation<Void> original) {
        m0dev$drawInView(screen, graphics, mouseX, mouseY,
                (target, x, y) -> original.call(screen, target, x, y, delta));
    }

    @WrapOperation(
            method = "extractRenderState",
            at = @At(value = "INVOKE", target = "Lnet/neoforged/neoforge/client/ClientHooks;extractScreen(Lnet/minecraft/client/gui/screens/Screen;Ljava/util/Stack;Lnet/minecraft/client/gui/GuiGraphicsExtractor;IIF)V"),
            require = 0
    )
    private void m0dev$layoutChatNeoForge(Screen screen, Stack<Screen> layers, GuiGraphicsExtractor graphics,
                                          int mouseX, int mouseY, float delta, Operation<Void> original) {
        m0dev$drawInView(screen, graphics, mouseX, mouseY,
                (target, x, y) -> original.call(screen, layers, target, x, y, delta));
    }

    @Unique
    private static void m0dev$drawInView(Screen screen, GuiGraphicsExtractor graphics, int mouseX, int mouseY,
                                         ScreenDraw draw) {
        ClientViewport.Rect view = screen instanceof ChatScreen ? ClientViewport.guiRect() : null;
        if (view == null) {
            draw.at(graphics, mouseX, mouseY);
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        GuiGraphicsExtractor inView = new GuiGraphicsExtractor(mc, mc.gameRenderer.gameRenderState().guiRenderState,
                view.width(), view.height());
        inView.pose().translate(view.x(), view.y());
        ClientViewport.setHudView(view);
        try {
            draw.at(inView, mouseX - view.x(), mouseY - view.y());
        } finally {
            ClientViewport.setHudView(null);
        }
    }
}
