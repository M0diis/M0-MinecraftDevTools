package me.m0dii.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/** Text floating at a place in the world, facing the camera and readable through blocks. */
public final class WorldText {
    private static final int BACKDROP = 0x90101318;
    private static final int FULL_BRIGHT = 0x00F000F0;
    private static final int LINE_HEIGHT = 10;

    public record Line(String text, int color) {
    }

    private WorldText() {
    }

    /** Draws the lines centred on {@code at}; they keep about the same size on screen up close and far away. */
    public static void draw(OverlayBufferSource consumers, Camera camera, Vec3 at, List<Line> lines) {
        Vec3 from = camera.position();
        double distance = at.distanceTo(from);
        float scale = (float) Math.clamp(distance * 0.0033, 0.018, 1.5);
        PoseStack pose = new PoseStack();
        pose.translate(at.x - from.x, at.y - from.y, at.z - from.z);
        pose.rotate(Axis.YP.rotationDegrees(-camera.yRot()));
        pose.rotate(Axis.XP.rotationDegrees(camera.xRot()));
        pose.scale(-scale, -scale, scale);

        Font font = Minecraft.getInstance().font;
        float y = -lines.size() * LINE_HEIGHT / 2.0f;
        for (Line line : lines) {
            OverlayBufferSource.drawText(font, line.text(), -font.width(line.text()) / 2.0f, y,
                    0xFF000000 | line.color(), false, pose.last().pose(), consumers, Font.DisplayMode.SEE_THROUGH,
                    BACKDROP, FULL_BRIGHT);
            y += LINE_HEIGHT;
        }
    }
}
