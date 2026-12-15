package me.m0dii.mixin;

import com.mojang.blaze3d.pipeline.MainTarget;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.commands.CommandEncoder;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.commands.RenderPassDescriptor;
import com.mojang.renderpearl.api.textures.FilterMode;
import me.m0dii.layout.ClientViewport;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.state.GameRenderState;
import net.minecraft.client.renderer.state.WindowRenderState;
import org.joml.Vector4f;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Renders the 3D world into a smaller rectangle of the window (the client layout's game view).
 *
 * <p>The world phase of {@code GameRenderer.render} (level, hand, entity outline, post effects) is bracketed: its
 * render target is swapped for one the size of the game view, so everything inside sees a smaller "window" and
 * nothing has to be patched pass by pass. After the phase the result is drawn into the game view's rectangle of the
 * real target, and the GUI then draws over the whole window as usual.
 */
@Mixin(GameRenderer.class)
public abstract class GameRendererViewportMixin {
    @Shadow
    @Final
    @Mutable
    private RenderTarget mainRenderTarget;

    @Shadow
    @Final
    private RenderTarget hud3DTarget;

    @Shadow
    @Final
    private GameRenderState gameRenderState;

    @Shadow
    @Final
    private Minecraft minecraft;

    @Shadow
    public abstract void resize(int width, int height);

    @Unique
    private RenderTarget m0dev$viewTarget;
    @Unique
    private RenderTarget m0dev$realTarget;
    @Unique
    private ClientViewport.Rect m0dev$rect;
    @Unique
    private boolean m0dev$levelResized;
    @Unique
    private int m0dev$savedWindowW;
    @Unique
    private int m0dev$savedWindowH;
    @Unique
    private Boolean m0dev$lastDocked;

    @Inject(method = "render", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/GameRenderer;renderLevel()V"))
    private void m0dev$beginWorldPhase(CallbackInfo ci) {
        ClientViewport.Rect rect = ClientViewport.current();
        boolean docked = rect != null;
        if (this.m0dev$lastDocked != null && this.m0dev$lastDocked != docked) {
            // The sky renderer keeps the render target it was created with; rebuild it for the target now in use.
            ((LevelRendererAccessor) this.minecraft.levelRenderer).m0dev$levelRenderState().shouldResetSkyRenderer = true;
        }
        this.m0dev$lastDocked = docked;
        if (rect == null) {
            ClientViewport.setWorldTexture(null);
            if (this.m0dev$levelResized) {
                // The layout was switched off: put the level targets back to the window size.
                this.m0dev$levelResized = false;
                this.resize(this.mainRenderTarget.width, this.mainRenderTarget.height);
            }
            return;
        }

        if (this.m0dev$viewTarget == null) {
            this.m0dev$viewTarget = new MainTarget(rect.width(), rect.height());
        }
        if (this.m0dev$viewTarget.width != rect.width() || this.m0dev$viewTarget.height != rect.height()) {
            this.m0dev$viewTarget.resize(rect.width(), rect.height());
        }
        if (!this.m0dev$levelResized || this.hud3DTarget.width != rect.width() || this.hud3DTarget.height != rect.height()) {
            this.hud3DTarget.resize(rect.width(), rect.height());
            this.minecraft.levelRenderer.resize(rect.width(), rect.height());
            this.m0dev$levelResized = true;
        }

        CommandEncoder encoder = RenderSystem.getDevice().createCommandEncoder();
        encoder.clearColorAndDepthTextures(this.m0dev$viewTarget.getColorTexture(), this.gameRenderState.guiRenderState.clearColorOverride,
                this.m0dev$viewTarget.getDepthTexture(), 0.0);

        WindowRenderState window = this.gameRenderState.windowRenderState;
        this.m0dev$savedWindowW = window.width;
        this.m0dev$savedWindowH = window.height;
        window.width = rect.width();
        window.height = rect.height();

        this.m0dev$rect = rect;
        this.m0dev$realTarget = this.mainRenderTarget;
        this.mainRenderTarget = this.m0dev$viewTarget;
    }

    @Inject(method = "render", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/GameRenderer;applyPostEffects()V", shift = At.Shift.AFTER))
    private void m0dev$endWorldPhase(CallbackInfo ci) {
        if (this.m0dev$rect == null || this.m0dev$realTarget == null) {
            return;
        }
        ClientViewport.Rect rect = this.m0dev$rect;
        RenderTarget real = this.m0dev$realTarget;
        this.mainRenderTarget = real;
        this.m0dev$realTarget = null;
        this.m0dev$rect = null;

        WindowRenderState window = this.gameRenderState.windowRenderState;
        window.width = this.m0dev$savedWindowW;
        window.height = this.m0dev$savedWindowH;

        // Not drawn here: a render pass always uses the whole target as its viewport, so the picture could not be
        // placed. The GUI draws it into the game view's rectangle instead (see HudViewportMixin).
        ClientViewport.setWorldTexture(this.m0dev$viewTarget.getColorTextureView());
    }
}
