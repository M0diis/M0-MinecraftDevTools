package me.m0dii.modules.macros.hud;

import me.m0dii.utils.StringUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntitySpawnRequest;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/** Draws the entity model of a HUD element, both on the live HUD and in the editor preview. */
public final class HudEntityModelRenderer {
    /** Furthest the mouse-following API can turn a model, in degrees. */
    private static final float MAX_TURN = 30.0f;

    private static final float PLAYER_HEIGHT = 1.8f;
    private static final Map<EntityType<?>, Entity> STAND_INS = new HashMap<>();
    private static Level standInLevel;
    private static int nextStandInId = -1;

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
        // The base size suits a player; other mobs are scaled so their hitbox takes up about as much room.
        float fit = element.modelAutoFit && !(target instanceof Player)
                ? PLAYER_HEIGHT / Math.max(0.1f, Math.max(target.getBbHeight(), target.getBbWidth() * 1.5f))
                : 1.0f;
        int size = Math.max(1, Math.round(baseSize * fit * Math.clamp(element.modelZoom, 0.2f, 2.5f)));
        int left = x + innerPad + element.modelOffsetX;
        int top = y + innerPad + element.modelOffsetY;
        int right = Math.max(left + 1, x + safeW - innerPad + element.modelOffsetX);
        int bottom = Math.max(top + 1, y + safeH - innerPad + element.modelOffsetY);

        // A stand-in mob never looks anywhere itself, so it follows the local player instead.
        Entity looker = target instanceof Player || client.player == null ? target : client.player;
        float baseYaw = element.modelFollowLook ? looker.getYHeadRot() : 0.0f;
        float basePitch = element.modelFollowLook ? looker.getXRot() : 0.0f;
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

    /**
     * The named nearby player or the mob of the given type. A blank id, the player type and a name nobody
     * nearby has give the local player; an unknown namespaced id gives nothing.
     */
    private static Entity resolveTarget(Minecraft client, MacroHudDataHandler.HudElement element) {
        String id = StringUtils.safe(element.iconId).trim().toLowerCase(Locale.ROOT);
        Entity self = client.player != null ? client.player : client.getCameraEntity();
        if (client.level == null || id.isBlank() || "player".equals(id) || "minecraft:player".equals(id)) {
            return self;
        }
        boolean namespaced = id.contains(":");
        if (!namespaced) {
            for (var player : client.level.players()) {
                if (player != null && player.getName().getString().equalsIgnoreCase(id)) {
                    return player;
                }
            }
        }
        Identifier typeId = Identifier.tryParse(id);
        if (typeId == null || !BuiltInRegistries.ENTITY_TYPE.containsKey(typeId)) {
            return namespaced ? null : self;
        }
        return standIn(client.level, BuiltInRegistries.ENTITY_TYPE.getValue(typeId));
    }

    /** A mob that exists only to be drawn; it is never added to the level. */
    private static Entity standIn(Level level, EntityType<?> type) {
        if (standInLevel != level) {
            STAND_INS.clear();
            standInLevel = level;
        }
        return STAND_INS.computeIfAbsent(type, key -> {
            // Checks are skipped so hostile mobs can also be shown on Peaceful.
            Entity entity = key.create(level, new EntitySpawnRequest(EntitySpawnReason.LOAD, true));
            if (entity != null) {
                // Drawing reads the id, which is only assigned on joining a level. Negative ids never clash.
                entity.setId(nextStandInId--);
            }
            return entity;
        });
    }
}
