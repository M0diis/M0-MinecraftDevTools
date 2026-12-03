package me.m0dii.modules.map;

import me.m0dii.modules.waypoints.WaypointHandler;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.Vec3;

import java.time.LocalTime;
import java.time.format.DateTimeFormatter;

/** Marks where you died, and removes the marker once you are back there. */
final class DeathWaypoints {
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm");
    private static final int KEPT = 5;
    private static final double REACHED_DISTANCE = 4.0;
    private static final long MIN_AGE_MS = 10_000L;

    private static boolean wasDead;

    private DeathWaypoints() {
    }

    static void tick(ClientLevel level, LocalPlayer player) {
        boolean dead = player.isDeadOrDying();
        boolean justDied = dead && !wasDead;
        wasDead = dead;
        if (!WorldMapModule.INSTANCE.isEnabled() || !WorldMapModule.INSTANCE.isDeathWaypoints()) {
            return;
        }
        String dimension = level.dimension().identifier().toString();
        if (justDied) {
            Vec3 position = player.position();
            WaypointHandler.addDeathWaypoint("Death " + LocalTime.now().format(TIME), position, dimension, KEPT);
            player.sendSystemMessage(Component.literal(String.format(java.util.Locale.ROOT,
                    "Death waypoint saved at %.0f, %.0f, %.0f", position.x, position.y, position.z)));
        } else if (!dead && player.tickCount % 20 == 0) {
            Vec3 here = player.position();
            long now = System.currentTimeMillis();
            long expiry = WorldMapModule.INSTANCE.getDeathExpiryMinutes() * 60_000L;
            WaypointHandler.removeWaypoints(waypoint -> waypoint.death
                    && ((expiry > 0 && now - waypoint.createdTime > expiry)
                    || (waypoint.dimension.equals(dimension)
                    && now - waypoint.createdTime > MIN_AGE_MS
                    && waypoint.position.distanceTo(here) <= REACHED_DISTANCE)));
        }
    }
}
