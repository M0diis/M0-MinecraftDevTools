package me.m0dii.modules.map;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.PlayerFaceExtractor;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import org.jetbrains.annotations.Nullable;

/** Entities on the maps: what counts as what, and their icons. */
final class MapEntities {
    enum Kind {
        PLAYER(0xFFFFFFFF), HOSTILE(0xFFFF4444), PASSIVE(0xFF55FF55), ITEM(0xFF55DDFF);

        final int color;

        Kind(int color) {
            this.color = color;
        }
    }

    private MapEntities() {
    }

    /** {@code null} for entities the maps never show: invisible ones, spectators, projectiles and the like. */
    static @Nullable Kind kind(Entity entity) {
        if (entity.isInvisible() || entity.isSpectator()) {
            return null;
        }
        if (entity instanceof Player) {
            return Kind.PLAYER;
        }
        if (entity instanceof Enemy) {
            return Kind.HOSTILE;
        }
        if (entity instanceof LivingEntity) {
            return Kind.PASSIVE;
        }
        return entity instanceof ItemEntity ? Kind.ITEM : null;
    }

    /**
     * Draws an entity centred on a point: players as faces, and with {@code heads} mobs as their heads and dropped
     * items as their icons; otherwise a dot.
     *
     * @return whether a mob head was drawn
     */
    static boolean draw(GuiGraphicsExtractor context, Entity entity, Kind kind, int x, int y, int size,
                        boolean heads) {
        if (entity instanceof AbstractClientPlayer player) {
            int corner = size / 2;
            context.fill(x - corner - 1, y - corner - 1, x - corner + size + 1, y - corner + size + 1, 0xFF000000);
            PlayerFaceExtractor.extractRenderState(context, player.getSkin(), x - corner, y - corner, size);
            return false;
        }
        if (heads && entity instanceof LivingEntity living && MobIcons.draw(context, living, x, y, size,
                kind == Kind.HOSTILE ? 0xC0FF4444 : 0)) {
            return true;
        }
        if (heads && entity instanceof ItemEntity item) {
            context.pose().pushMatrix();
            context.pose().translate(x - size / 2.0f, y - size / 2.0f);
            context.pose().scale(size / 16.0f, size / 16.0f);
            context.item(item.getItem(), 0, 0);
            context.pose().popMatrix();
            return false;
        }
        MapMarkers.dot(context, x, y, kind.color);
        return false;
    }
}
