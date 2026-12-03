package me.m0dii.modules.macros;

import me.m0dii.modules.Module;
import me.m0dii.modules.clickgui.ModuleRegistry;
import me.m0dii.modules.entityradar.EntityRadarModule;
import me.m0dii.modules.map.MinimapModule;
import me.m0dii.modules.schematics.SchematicSession;
import me.m0dii.modules.waypoints.WaypointHandler;
import me.m0dii.modules.xray.XrayManager;
import me.m0dii.modules.xray.XrayModule;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import java.util.List;
import java.util.Locale;

/** Placeholders for the mod's own modules and a few more player and world values. */
public final class ModulePlaceholderProvider implements MacroPlaceholderProvider {
    private static final ModulePlaceholderProvider INSTANCE = new ModulePlaceholderProvider();

    private ModulePlaceholderProvider() {
    }

    public static void register() {
        MacroPlaceholders.registerProvider(INSTANCE);
    }

    @Override
    public String getProviderId() {
        return "modules";
    }

    @Override
    public List<String> getPlaceholderDocs() {
        return List.of(
                "[Player and world]",
                "{player.speed} {player.armor} {player.air} {player.fall_distance}",
                "{player.ping} {player.effects} {player.xp.progress}",
                "{world.weather} {world.moon_phase} {world.day}",
                "",
                "[Modules]",
                "{module.<id>} ON or OFF, for example {module.xray} {module.minimap} {module.freecam}",
                "{xray.enabled} {xray.range} {xray.blocks}",
                "{minimap.enabled} {minimap.zoom}",
                "{radar.count} {radar.hostile} {radar.passive}",
                "{macro.count} {macro.pending}",
                "{cave.count} {cave.nearest.distance} {cave.nearest.dir} {cave.nearest.xyz}",
                "{baritone.status} {recorder.state} {recorder.frames}",
                "",
                "[Waypoints]",
                "{waypoint.count} {waypoint.tracked.name} {waypoint.tracked.distance} {waypoint.tracked.xyz}",
                "{waypoint.nearest.name} {waypoint.nearest.distance}",
                "",
                "[Schematic]",
                "{schematic.loaded} {schematic.name} {schematic.size}");
    }

    @Override
    public List<String> getKnownPlaceholderTokens() {
        return List.of("player.speed", "player.armor", "player.air", "player.fall_distance", "player.ping",
                "player.effects", "player.xp.progress", "world.weather", "world.moon_phase", "world.day",
                "module.xray", "module.minimap", "module.freecam", "xray.enabled", "xray.range", "xray.blocks",
                "minimap.enabled", "minimap.zoom", "radar.count", "radar.hostile", "radar.passive",
                "macro.count", "macro.pending", "cave.count", "cave.nearest.distance", "cave.nearest.dir",
                "cave.nearest.xyz", "baritone.status", "recorder.state", "recorder.frames", "waypoint.count", "waypoint.tracked.name",
                "waypoint.tracked.distance", "waypoint.tracked.xyz", "waypoint.nearest.name",
                "waypoint.nearest.distance", "schematic.loaded", "schematic.name", "schematic.size");
    }

    private static String onOff(boolean value) {
        return value ? "ON" : "OFF";
    }

    @Override
    public String resolvePlaceholder(String token, Minecraft client, Player player, boolean canvasMode) {
        if (token == null) {
            return null;
        }
        if (token.startsWith("module.")) {
            String id = token.substring(7);
            if (id.endsWith(".enabled")) {
                id = id.substring(0, id.length() - 8);
            }
            Module module = ModuleRegistry.findModuleById(id);
            return module == null ? null : onOff(module.isEnabled());
        }
        return switch (token) {
            case "player.speed" -> String.format(Locale.ROOT, "%.1f",
                    Math.hypot(player.getX() - player.xo, player.getZ() - player.zo) * 20.0);
            case "player.armor" -> Integer.toString(player.getArmorValue());
            case "player.air" -> Integer.toString(Math.round(player.getAirSupply() * 100f / Math.max(1, player.getMaxAirSupply())));
            case "player.fall_distance" -> String.format(Locale.ROOT, "%.1f", player.fallDistance);
            case "player.ping" -> {
                PlayerInfo info = client.getConnection() == null ? null : client.getConnection().getPlayerInfo(player.getUUID());
                yield info == null ? "0" : Integer.toString(info.getLatency());
            }
            case "player.effects" -> Integer.toString(player.getActiveEffects().size());
            case "player.xp.progress" -> Integer.toString(Math.round(player.experienceProgress * 100f));
            case "world.weather" -> {
                Level level = client.level;
                yield level == null ? "" : level.isThundering() ? "thunder" : level.isRaining() ? "rain" : "clear";
            }
            case "world.moon_phase" -> Long.toString(Math.floorMod(Math.floorDiv(player.level().getOverworldClockTime(), 24000L), 8L));
            case "world.day" -> Long.toString(Math.floorDiv(player.level().getOverworldClockTime(), 24000L));
            case "xray.enabled" -> onOff(XrayModule.INSTANCE.isEnabled());
            case "xray.range" -> Integer.toString(XrayManager.getDisplayRange());
            case "xray.blocks" -> Integer.toString(XrayManager.getBlockIds().size());
            case "minimap.enabled" -> onOff(MinimapModule.INSTANCE.isEnabled());
            case "minimap.zoom" -> Integer.toString(MinimapModule.INSTANCE.getZoom());
            case "radar.count" -> Integer.toString(EntityRadarModule.INSTANCE.getEntities().size());
            case "radar.hostile" -> Integer.toString(EntityRadarModule.INSTANCE.getHostileCount());
            case "radar.passive" -> Integer.toString(EntityRadarModule.INSTANCE.getPassiveCount());
            case "macro.count" -> Integer.toString(MacroDataHandler.getAllMacros().size());
            case "macro.pending" -> Integer.toString(CommandMacros.pendingRunsByName().values().stream().mapToInt(List::size).sum());
            case "baritone.status" -> me.m0dii.modules.baritone.BaritoneBridge.status();
            case "recorder.state" -> me.m0dii.modules.recorder.RecorderModule.INSTANCE.describe();
            case "recorder.frames" -> Integer.toString(me.m0dii.modules.recorder.RecorderModule.INSTANCE.frameCount());
            case "cave.count" -> Integer.toString(me.m0dii.modules.cavefinder.CaveFinderModule.INSTANCE.caveCount());
            case "cave.nearest.distance" -> {
                int distance = me.m0dii.modules.cavefinder.CaveFinderModule.INSTANCE.nearestDistance();
                yield distance < 0 ? "" : Integer.toString(distance);
            }
            case "cave.nearest.dir" -> me.m0dii.modules.cavefinder.CaveFinderModule.INSTANCE.nearestDirection();
            case "cave.nearest.xyz" -> {
                var at = me.m0dii.modules.cavefinder.CaveFinderModule.INSTANCE.nearestPos();
                yield at == null ? "" : at.getX() + " " + at.getY() + " " + at.getZ();
            }
            case "waypoint.count" -> Integer.toString(WaypointHandler.getWaypoints().size());
            case "waypoint.tracked.name", "waypoint.tracked.distance", "waypoint.tracked.xyz" -> {
                WaypointHandler.Waypoint tracked = WaypointHandler.getTracked();
                yield tracked == null ? "" : waypointValue(tracked, token.substring("waypoint.tracked.".length()), client);
            }
            case "waypoint.nearest.name", "waypoint.nearest.distance" -> {
                WaypointHandler.Waypoint nearest = nearest(client);
                yield nearest == null ? "" : waypointValue(nearest, token.substring("waypoint.nearest.".length()), client);
            }
            case "schematic.loaded" -> onOff(SchematicSession.placement() != null);
            case "schematic.name" -> {
                SchematicSession.Placement placement = SchematicSession.placement();
                yield placement == null ? "" : placement.file();
            }
            case "schematic.size" -> {
                SchematicSession.Placement placement = SchematicSession.placement();
                yield placement == null ? "" : placement.schematic().sizeX() + "x" + placement.schematic().sizeY()
                        + "x" + placement.schematic().sizeZ();
            }
            default -> null;
        };
    }

    private static String waypointValue(WaypointHandler.Waypoint waypoint, String what, Minecraft client) {
        Vec3 at = client.level == null ? waypoint.position
                : WaypointHandler.positionIn(waypoint, client.level.dimension().identifier().toString());
        Vec3 where = at == null ? waypoint.position : at;
        return switch (what) {
            case "name" -> waypoint.name;
            case "distance" -> client.player == null ? "" : Long.toString(Math.round(where.distanceTo(client.player.position())));
            case "xyz" -> Math.round(where.x) + " " + Math.round(where.y) + " " + Math.round(where.z);
            default -> "";
        };
    }

    private static WaypointHandler.Waypoint nearest(Minecraft client) {
        if (client.player == null || client.level == null) {
            return null;
        }
        String dimension = client.level.dimension().identifier().toString();
        WaypointHandler.Waypoint best = null;
        double bestDistance = Double.MAX_VALUE;
        for (WaypointHandler.Waypoint waypoint : WaypointHandler.getWaypoints()) {
            Vec3 at = WaypointHandler.positionIn(waypoint, dimension);
            if (at == null) {
                continue;
            }
            double distance = at.distanceToSqr(client.player.position());
            if (distance < bestDistance) {
                bestDistance = distance;
                best = waypoint;
            }
        }
        return best;
    }
}
