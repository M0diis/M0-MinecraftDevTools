package me.m0dii.modules.bridging;

import com.mojang.blaze3d.vertex.VertexConsumer;
import me.m0dii.render.OverlayBufferSource;
import me.m0dii.render.OverlayRenderEvents;
import me.m0dii.render.OverlayRenderEvents.OverlayRenderContext;
import me.m0dii.utils.CustomRenderLayers;
import me.m0dii.utils.DrawUtil;
import me.m0dii.utils.ModConfig;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;

import java.util.List;

final class BridgingTweaksRenderer {
    private static final int[] OUTLINE_COLORS = new int[]{
            0x66000000,
            0x6699E2FF,
            0x66FFCC33,
            0x66FF6B6B,
            0x66FFFFFF,
            0x6691FF8A
    };

    private boolean registered;

    void register() {
        if (this.registered) {
            return;
        }
        this.registered = true;
        OverlayRenderEvents.AFTER_ENTITIES.register(this::onAfterEntities);
    }

    void onHudRender(GuiGraphicsExtractor context, DeltaTracker tickCounter) {
        Minecraft client = Minecraft.getInstance();
        if (client == null || client.player == null || client.gui.hud.isHidden()) {
            return;
        }
        if (!BridgingTweaksModule.INSTANCE.isEnabled() || !BridgingTweaksModule.INSTANCE.showCrosshair()) {
            return;
        }
        if (BridgingTweaksModule.INSTANCE.onlyBridgeWhenCrouched() && !client.player.isShiftKeyDown()) {
            return;
        }

        BridgingTarget target = BridgingTweaksState.getLastAssistTarget();
        if (target == null) {
            return;
        }

        int centerX = client.getWindow().getGuiScaledWidth() / 2;
        int centerY = client.getWindow().getGuiScaledHeight() / 2;
        int color = 0xFFE6F0FF;
        drawCrosshairIndicator(context, centerX, centerY, target.supportDirection(), color);
    }

    private void onAfterEntities(OverlayRenderContext context) {
        Minecraft client = Minecraft.getInstance();
        if (client == null || client.player == null || client.level == null) {
            return;
        }

        boolean debugHud = isDebugHudVisible(client);
        boolean bridgingActive = BridgingTweaksModule.INSTANCE.isEnabled()
                && (!BridgingTweaksModule.INSTANCE.onlyBridgeWhenCrouched() || client.player.isShiftKeyDown());
        boolean renderBridgeOutline = bridgingActive && (debugHud ? BridgingTweaksModule.INSTANCE.debugHighlight() : BridgingTweaksModule.INSTANCE.showOutline());
        boolean renderNonBridgeOutline = (debugHud ? BridgingTweaksModule.INSTANCE.debugNonBridgingHighlight() : BridgingTweaksModule.INSTANCE.showOutlineWhenNotBridging())
                && (bridgingActive || !BridgingTweaksModule.INSTANCE.nonBridgeOutlineRespectsCrouchRules());
        boolean renderTrace = debugHud && BridgingTweaksModule.INSTANCE.debugTrace();

        boolean renderPreview = bridgingActive && BridgingTweaksModule.INSTANCE.showPlacementPreview();

        if (!renderBridgeOutline && !renderNonBridgeOutline && !renderTrace && !renderPreview) {
            return;
        }

        OverlayBufferSource consumers = context.consumers();
        if (consumers == null) {
            consumers = OverlayBufferSource.current();
        }

        VertexConsumer visible = consumers.getBuffer(RenderTypes.LINES);
        VertexConsumer occluded = consumers.getBuffer(CustomRenderLayers.LINES_NO_DEPTH);
        Vec3 cameraPos = context.gameRenderer().mainCamera().position();

        if (renderTrace) {
            List<BlockPos> path = BridgingTweaksLogic.getViewBlockPath(client, client.player, BridgingPerspective.resolve(client, client.player));
            for (BlockPos pos : path) {
                drawBox(visible, pos, cameraPos, 0.20f, 0.20f, 0.20f, 0.16f);
            }
        }

        if (renderBridgeOutline) {
            BridgingTarget target = BridgingTweaksState.getLastAssistTarget();
            if (target != null) {
                drawOutline(visible, occluded, target.placePos(), cameraPos);
            }
        }

        if (renderPreview) {
            BridgingTarget target = BridgingTweaksState.getLastAssistTarget();
            if (target != null) {
                drawPreview(visible, occluded, target, cameraPos);
            }
        }

        if (renderNonBridgeOutline) {
            BlockPos nonBridgeTarget = BridgingTweaksLogic.findNonBridgingOutlineTarget(client);
            if (nonBridgeTarget != null) {
                drawOutline(visible, occluded, nonBridgeTarget, cameraPos);
            }
        }
    }

    static int nextOutlineColor(int current, boolean forward) {
        int index = 0;
        for (int i = 0; i < OUTLINE_COLORS.length; i++) {
            if (OUTLINE_COLORS[i] == current) {
                index = i;
                break;
            }
        }
        int next = forward ? index + 1 : index - 1;
        if (next < 0) {
            next = OUTLINE_COLORS.length - 1;
        }
        if (next >= OUTLINE_COLORS.length) {
            next = 0;
        }
        return OUTLINE_COLORS[next];
    }

    private static boolean isDebugHudVisible(Minecraft client) {
        try {
            return client.getDebugOverlay().showDebugScreen();
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static void drawOutline(VertexConsumer visible, VertexConsumer occluded, BlockPos pos, Vec3 cameraPos) {
        int argb = ModConfig.bridgingOutlineColor;
        float a = ((argb >>> 24) & 0xFF) / 255.0f;
        float r = ((argb >>> 16) & 0xFF) / 255.0f;
        float g = ((argb >>> 8) & 0xFF) / 255.0f;
        float b = (argb & 0xFF) / 255.0f;

        drawBox(visible, pos, cameraPos, r, g, b, Math.max(a, 0.55f));
        drawBox(occluded, pos, cameraPos, r, g, b, Math.max(a * 0.6f, 0.22f));
    }

    /** Ghost block: an inset box plus an X on the face that touches the support block. */
    private static void drawPreview(VertexConsumer visible, VertexConsumer occluded, BridgingTarget target, Vec3 cameraPos) {
        int argb = ModConfig.bridgingOutlineColor;
        float r = ((argb >>> 16) & 0xFF) / 255.0f;
        float g = ((argb >>> 8) & 0xFF) / 255.0f;
        float b = (argb & 0xFF) / 255.0f;
        BlockPos pos = target.placePos();
        double x = pos.getX() - cameraPos.x;
        double y = pos.getY() - cameraPos.y;
        double z = pos.getZ() - cameraPos.z;
        double in = 0.06D;
        for (int pass = 0; pass < 2; pass++) {
            VertexConsumer buf = pass == 0 ? visible : occluded;
            float a = pass == 0 ? 0.7f : 0.3f;
            DrawUtil.drawOutlinedBoxSafe(buf, x + in, y + in, z + in, x + 1 - in, y + 1 - in, z + 1 - in, r, g, b, a, 1.0f);
            Direction side = target.supportDirection();
            double fx = x + (side == Direction.EAST ? 1.0D : 0.0D);
            double fy = y + (side == Direction.UP ? 1.0D : 0.0D);
            double fz = z + (side == Direction.SOUTH ? 1.0D : 0.0D);
            switch (side.getAxis()) {
                case X -> {
                    DrawUtil.drawLineSafe(buf, fx, y, z, fx, y + 1, z + 1, r, g, b, a, 1.0f);
                    DrawUtil.drawLineSafe(buf, fx, y, z + 1, fx, y + 1, z, r, g, b, a, 1.0f);
                }
                case Y -> {
                    DrawUtil.drawLineSafe(buf, x, fy, z, x + 1, fy, z + 1, r, g, b, a, 1.0f);
                    DrawUtil.drawLineSafe(buf, x, fy, z + 1, x + 1, fy, z, r, g, b, a, 1.0f);
                }
                default -> {
                    DrawUtil.drawLineSafe(buf, x, y, fz, x + 1, y + 1, fz, r, g, b, a, 1.0f);
                    DrawUtil.drawLineSafe(buf, x, y + 1, fz, x + 1, y, fz, r, g, b, a, 1.0f);
                }
            }
        }
    }

    private static void drawBox(VertexConsumer buffer, BlockPos pos, Vec3 cameraPos, float r, float g, float b, float a) {
        double minX = pos.getX() - cameraPos.x;
        double minY = pos.getY() - cameraPos.y;
        double minZ = pos.getZ() - cameraPos.z;
        DrawUtil.drawOutlinedBoxSafe(buffer, minX, minY, minZ, minX + 1.0D, minY + 1.0D, minZ + 1.0D, r, g, b, a, 1.4f);
    }

    private static void drawCrosshairIndicator(GuiGraphicsExtractor context, int x, int y, Direction supportDirection, int color) {
        switch (supportDirection) {
            case DOWN -> drawUpMarker(context, x, y, color);
            case UP -> drawDownMarker(context, x, y, color);
            default -> drawHorizontalMarker(context, x, y, color);
        }
    }

    private static void drawUpMarker(GuiGraphicsExtractor context, int x, int y, int color) {
        context.fill(x - 1, y - 10, x + 1, y - 4, color);
        context.fill(x - 4, y - 7, x + 4, y - 5, color);
    }

    private static void drawDownMarker(GuiGraphicsExtractor context, int x, int y, int color) {
        context.fill(x - 1, y + 4, x + 1, y + 10, color);
        context.fill(x - 4, y + 5, x + 4, y + 7, color);
    }

    private static void drawHorizontalMarker(GuiGraphicsExtractor context, int x, int y, int color) {
        context.fill(x - 10, y - 1, x - 4, y + 1, color);
        context.fill(x + 4, y - 1, x + 10, y + 1, color);
    }
}
