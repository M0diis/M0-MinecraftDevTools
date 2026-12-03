package me.m0dii.modules.waypoints;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import lombok.Getter;
import lombok.Setter;
import me.m0dii.render.OverlayBufferSource;
import me.m0dii.render.OverlayRenderEvents;
import me.m0dii.utils.DrawUtil;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

import java.util.List;

public class WaypointRenderer {

    @Getter
    @Setter
    private static boolean enabled = true;

    private static final int MAX_RENDER_DISTANCE = 1000;
    private static final double BEAM_SEGMENT = 8.0;
    private static final float BEAM_WIDTH = 5.0f;
    private static final int LABEL_BACKDROP = 0x70000000;

    /** Vertical beam at each waypoint so it can be found from far away. */
    @Getter
    @Setter
    private static boolean beams = true;

    /** Show overworld waypoints in the nether (coordinates ÷8) and the other way round (×8). */
    @Getter
    @Setter
    private static boolean showOtherDimension = true;

    private WaypointRenderer() {
        // Utility class
    }

    public static void register() {
        OverlayRenderEvents.AFTER_ENTITIES.register(context -> {
            if (!enabled) {
                return;
            }

            Minecraft client = Minecraft.getInstance();
            if (client.player == null || client.level == null) {
                return;
            }

            PoseStack matrices = context.matrices();
            if (matrices == null) {
                return;
            }

            OverlayBufferSource vertexConsumers = context.consumers();
            if (vertexConsumers == null) {
                vertexConsumers = OverlayBufferSource.current();
            }

            Camera camera = context.gameRenderer().mainCamera();
            Vec3 cameraPos = camera.position();
            String currentDimension = client.level.dimension().identifier().toString();

            List<WaypointHandler.Waypoint> waypoints = WaypointHandler.getWaypoints();
            Font textRenderer = client.font;

            for (WaypointHandler.Waypoint waypoint : waypoints) {
                if (!WaypointHandler.isCategoryShown(waypoint)) {
                    continue;
                }
                boolean sameDimension = waypoint.dimension.equals(currentDimension);
                if (!sameDimension && !showOtherDimension) {
                    continue;
                }
                Vec3 waypointPos = WaypointHandler.positionIn(waypoint, currentDimension);
                if (waypointPos == null) {
                    continue;
                }

                double distance = cameraPos.distanceTo(waypointPos);

                if (distance > MAX_RENDER_DISTANCE) {
                    continue;
                }

                if (beams) {
                    drawBeam(vertexConsumers, client, cameraPos, waypointPos, WaypointMath.colorFor(waypoint.id), sameDimension);
                }

                matrices.pushPose();

                // Centred on the block, like the beam.
                matrices.translate(
                        Math.floor(waypointPos.x) + 0.5 - cameraPos.x,
                        waypointPos.y - cameraPos.y + 2.0,
                        Math.floor(waypointPos.z) + 0.5 - cameraPos.z
                );

                // Billboard effect - rotate to face camera
                matrices.rotate(Axis.YP.rotationDegrees(-camera.yRot()));
                matrices.rotate(Axis.XP.rotationDegrees(camera.xRot()));

                // Grows with the distance, so that the label stays about the same size on screen.
                float scale = (float) Math.clamp(distance * 0.0022, 0.025, 2.5);
                matrices.scale(-scale, -scale, scale);

                Matrix4f matrix = matrices.last().pose();
                int fullBright = 0x00F000F0; // Always visible

                String nameText = sameDimension ? waypoint.name
                        : waypoint.name + (WaypointMath.NETHER.equals(currentDimension) ? " (nether ÷8)" : " (overworld ×8)");
                int nameWidth = textRenderer.width(nameText);
                int nameColor = 0xFF000000 | WaypointMath.colorFor(waypoint.id);

                OverlayBufferSource.drawText(textRenderer, 
                        nameText,
                        -nameWidth / 2f,
                        -20, // Move up from center
                        nameColor,
                        false,
                        matrix,
                        vertexConsumers,
                        Font.DisplayMode.SEE_THROUGH,
                        LABEL_BACKDROP,
                        fullBright
                );

                String distText = String.format("%.0fm", distance);
                int distWidth = textRenderer.width(distText);

                int distColor;
                if (distance < 100) {
                    distColor = 0xFF00FF00; // Green
                } else if (distance < 200) {
                    distColor = 0xFFFFFF00; // Yellow
                } else {
                    distColor = 0xFFFF5555; // Red
                }

                OverlayBufferSource.drawText(textRenderer, 
                        distText,
                        -distWidth / 2f,
                        -10, // Just below name
                        distColor,
                        false, // no shadow for SEE_THROUGH
                        matrix,
                        vertexConsumers,
                        Font.DisplayMode.SEE_THROUGH,
                        LABEL_BACKDROP,
                        fullBright
                );

                // Render coordinates below distance (smaller text)
                matrices.pushPose();
                matrices.scale(0.7f, 0.7f, 0.7f);
                Matrix4f coordMatrix = matrices.last().pose();

                String coordText = String.format("%.0f, %.0f, %.0f", waypointPos.x, waypointPos.y, waypointPos.z);
                int coordWidth = textRenderer.width(coordText);
                int coordColor = 0xFFAAAAAA;

                OverlayBufferSource.drawText(textRenderer, 
                        coordText,
                        -coordWidth / 2f,
                        0,
                        coordColor,
                        false,
                        coordMatrix,
                        vertexConsumers,
                        Font.DisplayMode.SEE_THROUGH,
                        LABEL_BACKDROP,
                        fullBright
                );

                matrices.popPose();
                matrices.popPose();
            }
        });
    }

    private static void drawBeam(OverlayBufferSource consumers, Minecraft client, Vec3 cameraPos, Vec3 pos, int rgb, boolean solid) {
        if (consumers == null) {
            return;
        }
        VertexConsumer lines = consumers.getBuffer(RenderTypes.LINES);
        float r = ((rgb >> 16) & 0xFF) / 255.0f;
        float g = ((rgb >> 8) & 0xFF) / 255.0f;
        float b = (rgb & 0xFF) / 255.0f;
        float a = solid ? 0.9f : 0.45f;
        double blockX = Math.floor(pos.x);
        double blockZ = Math.floor(pos.z);
        double x = blockX + 0.5 - cameraPos.x;
        double z = blockZ + 0.5 - cameraPos.z;
        // Short pieces: a line with one end behind the camera is drawn wrongly by the line shader.
        double maxY = client.level.getMaxY();
        for (double y = client.level.getMinY(); y < maxY; y += BEAM_SEGMENT) {
            DrawUtil.drawLineSafe(lines, x, y - cameraPos.y, z,
                    x, Math.min(maxY, y + BEAM_SEGMENT) - cameraPos.y, z, r, g, b, a, BEAM_WIDTH);
        }
        // Ground marker so the exact spot is visible up close; raised a little so the block's top does not hide it.
        double ground = Math.floor(pos.y + 0.01) + 0.02;
        DrawUtil.drawOutlinedBoxSafe(lines,
                blockX - cameraPos.x, ground - cameraPos.y, blockZ - cameraPos.z,
                blockX + 1 - cameraPos.x, ground + 0.03 - cameraPos.y, blockZ + 1 - cameraPos.z,
                r, g, b, a, 2.0f);
    }
}
