package me.m0dii.modules.macros.hud;

import me.m0dii.utils.StringUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;

import java.util.Locale;

/** Draws the entity model of a HUD element, both on the live HUD and in the editor preview. */
public final class HudEntityModelRenderer {
    /** Furthest the mouse-following API can turn a model, in degrees. */
    private static final float MAX_TURN = 30.0f;

    private HudEntityModelRenderer() {
    }

    public static void draw(GuiGraphicsExtractor context,
                            Minecraft client,
                            MacroHudDataHandler.HudElement element,
                            int x,
                            int y,
                            int w,
                            int h) {
        if (client == null || element == null || !(resolveTarget(client, element) instanceof LivingEntity target)) {
            return;
        }
        int safeW = Math.max(1, w);
        int safeH = Math.max(1, h);
        int innerPad = element.drawBorder ? 2 : 1;
        int boxW = Math.max(1, safeW - (innerPad * 2));
        int boxH = Math.max(1, safeH - (innerPad * 2));
        int baseSize = element.modelAutoFit
                ? Math.max(8, Math.round(Math.min(boxW, boxH) * 0.48f))
                : Math.max(8, Math.min(safeW, safeH) - 4);
        int size = Math.max(8, Math.round(baseSize * Math.clamp(element.modelZoom, 0.2f, 2.5f)));
        int left = x + innerPad + element.modelOffsetX;
        int top = y + innerPad + element.modelOffsetY;
        int right = Math.max(left + 1, x + safeW - innerPad + element.modelOffsetX);
        int bottom = Math.max(top + 1, y + safeH - innerPad + element.modelOffsetY);

        float baseYaw = element.modelFollowLook ? target.getYHeadRot() : 0.0f;
        float basePitch = element.modelFollowLook ? target.getXRot() : 0.0f;
        float yaw = Math.clamp(Mth.wrapDegrees(baseYaw + element.modelYaw), -MAX_TURN, MAX_TURN);
        float pitch = Math.clamp(basePitch + element.modelPitch, -MAX_TURN, MAX_TURN);

        // The game turns the model towards a mouse position, so the wanted angles are expressed as one.
        float mouseX = (left + right) / 2.0f - 40.0f * (float) Math.tan(yaw / 20.0f);
        float mouseY = (top + bottom) / 2.0f + 40.0f * (float) Math.tan(pitch / 20.0f);
        try {
            InventoryScreen.extractEntityInInventoryFollowsMouse(context, left, top, right, bottom, size, 0.0625f,
                    mouseX, mouseY, target);
        } catch (RuntimeException ignored) {
            // A model that cannot be drawn leaves its box empty instead of taking the HUD down.
        }
    }

    /** The named player if one is nearby, otherwise the local player, otherwise the camera entity. */
    private static Entity resolveTarget(Minecraft client, MacroHudDataHandler.HudElement element) {
        String id = StringUtils.safe(element.iconId).toLowerCase(Locale.ROOT);
        if (client.level != null && !id.isBlank() && !"player".equals(id) && !id.contains(":")) {
            for (var player : client.level.players()) {
                if (player != null && player.getName().getString().equalsIgnoreCase(id)) {
                    return player;
                }
            }
        }
        return client.player != null ? client.player : client.getCameraEntity();
    }
}
