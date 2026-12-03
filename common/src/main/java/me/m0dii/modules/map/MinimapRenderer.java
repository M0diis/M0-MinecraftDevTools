package me.m0dii.modules.map;

import com.mojang.blaze3d.platform.NativeImage;
import me.m0dii.M0DevToolsClient;
import me.m0dii.modules.hudcanvas.HudCanvasDataHandler;
import me.m0dii.modules.overlays.SlimeChunkOverlayModule;
import me.m0dii.modules.waypoints.WaypointHandler;
import me.m0dii.modules.waypoints.WaypointMath;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Draws the minimap widget (map, markers and info lines) into a rectangle of the HUD or the canvas editor. */
public final class MinimapRenderer {
    private static final Identifier TEXTURE = Identifier.fromNamespaceAndPath(M0DevToolsClient.MOD_ID, "map/minimap");
    private static final int MAX_RESOLUTION = 320;
    private static final long REFRESH_NANOS = 33_000_000L;
    private static final int UNEXPLORED = 0xC0181820;
    private static final int RING = 0xFF202028;
    /** Beyond this many, further mobs are dots: a crowded farm would otherwise hide the map. */
    private static final int MAX_HEADS = 100;
    private static final String[] DIRECTIONS = {"S", "SW", "W", "NW", "N", "NE", "E", "SE"};

    private static DynamicTexture texture;
    private static int textureSize;
    private static long lastCompose;

    private MinimapRenderer() {
    }

    public static void render(GuiGraphicsExtractor context, int x, int y, int width, int height,
                              HudCanvasDataHandler.HudCanvasElement style, float partialTick) {
        Minecraft client = Minecraft.getInstance();
        LocalPlayer player = client.player;
        MapStorage.Key layer = MapTracker.currentKey();
        if (player == null || client.level == null || layer == null) {
            return;
        }
        MinimapModule settings = MinimapModule.INSTANCE;
        Entity viewer = client.getCameraEntity() == null ? player : client.getCameraEntity();
        Vec3 center = viewer.getPosition(partialTick);
        float viewYaw = viewer.getViewYRot(partialTick);

        if (style.drawBackground) {
            context.fill(x, y, x + width, y + height, style.backgroundColor);
        }
        if (style.drawBorder) {
            context.outline(x, y, width, height, style.borderColor);
        }

        float textScale = Math.clamp(style.fontScale, 0.5f, 3.0f);
        int lineHeight = Math.max(8, style.lineHeight);
        int padding = style.drawBackground || style.drawBorder ? Math.max(0, style.padding) : 0;
        List<String> lines = infoLines(client, player, layer);
        int textHeight = lines.isEmpty() ? 0 : Math.round(lines.size() * lineHeight * textScale) + 2;
        int size = Math.min(width - padding * 2, height - padding * 2 - textHeight);
        if (size < 40) {
            // Too small for the text: the map gets all of it.
            lines = List.of();
            size = Math.min(width, height) - padding * 2;
        }
        if (size < 16) {
            return;
        }
        int mapX = x + (width - size) / 2;
        int mapY = y + padding;

        double mapYaw = settings.isRotate() ? viewYaw : 180.0;
        double scale = settings.pixelsPerBlock();
        compose(client, layer, center, mapYaw, scale, size, settings);
        context.blit(RenderPipelines.GUI_TEXTURED, TEXTURE, mapX, mapY, 0, 0, size, size,
                textureSize, textureSize, textureSize, textureSize);

        float centerX = mapX + size / 2.0f;
        float centerY = mapY + size / 2.0f;
        double half = size / 2.0;

        context.enableScissor(mapX, mapY, mapX + size, mapY + size);
        if (MapPermissions.entities()) {
            drawEntities(context, client, viewer, center, mapYaw, scale, centerX, centerY, half, partialTick, settings);
        }
        context.disableScissor();

        drawCompass(context, client.font, settings, mapYaw, centerX, centerY, half);
        if (settings.isWaypoints()) {
            drawWaypoints(context, client.font, layer.dimension(), center, mapYaw, scale, centerX, centerY, half,
                    settings.getShape(), client.player.position());
        }
        MapMarkers.arrow(context, centerX, centerY, viewYaw - mapYaw);

        if (!lines.isEmpty()) {
            context.pose().pushMatrix();
            // Whole pixels: text on half positions is drawn unevenly.
            context.pose().translate(mapX + size / 2, mapY + size + 3);
            context.pose().scale(textScale, textScale);
            int widest = 0;
            for (String line : lines) {
                widest = Math.max(widest, client.font.width(line));
            }
            context.fill(-widest / 2 - 4, -2, widest / 2 + 4, lines.size() * lineHeight, 0x90101018);
            context.fill(-widest / 2 - 3, -3, widest / 2 + 3, -2, 0x90101018);
            for (int i = 0; i < lines.size(); i++) {
                context.centeredText(client.font, lines.get(i), 0, i * lineHeight, style.textColor);
            }
            context.pose().popMatrix();
        }
    }

    /** Paints the terrain on the CPU: that gives rotation and a round shape without any render state tricks. */
    private static void compose(Minecraft client, MapStorage.Key layer, Vec3 center, double yaw, double scale,
                                int size, MinimapModule settings) {
        int resolution = Math.clamp((long) size * client.getWindow().getGuiScale(), 64, MAX_RESOLUTION);
        long now = System.nanoTime();
        if (texture == null || resolution != textureSize) {
            texture = new DynamicTexture(() -> "M0 minimap", resolution, resolution, true);
            client.getTextureManager().register(TEXTURE, texture);
            textureSize = resolution;
        } else if (now - lastCompose < REFRESH_NANOS) {
            return;
        }
        lastCompose = now;

        NativeImage pixels = texture.getPixels();
        double texelsPerBlock = scale * resolution / size;
        double radians = Math.toRadians(yaw);
        double sin = Math.sin(radians);
        double cos = Math.cos(radians);
        // The world border of the dimension you are in: everything outside it is tinted red.
        boolean border = false;
        double borderMinX = 0, borderMaxX = 0, borderMinZ = 0, borderMaxZ = 0;
        if (WorldMapModule.INSTANCE.isWorldBorder() && client.level != null
                && layer.dimension().equals(client.level.dimension().identifier().toString())) {
            var worldBorder = client.level.getWorldBorder();
            if (worldBorder.getSize() < 5.9E7) {
                border = true;
                borderMinX = worldBorder.getMinX();
                borderMaxX = worldBorder.getMaxX();
                borderMinZ = worldBorder.getMinZ();
                borderMaxZ = worldBorder.getMaxZ();
            }
        }
        double radius = resolution / 2.0;
        double texelsPerPixel = resolution / (double) size;
        // A frame of about 3 GUI pixels: dark outline, bevelled body, dark inner line.
        double ringStart = 1.0 - Math.max(3.0, texelsPerPixel * 3.0) / radius;
        MapShape shape = settings.getShape();
        Long seed = settings.isSlimeChunks() ? slimeSeed(client, layer) : null;
        boolean grid = settings.isChunkGrid();

        MapRegion region = null;
        for (int py = 0; py < resolution; py++) {
            for (int px = 0; px < resolution; px++) {
                double sx = px + 0.5 - radius;
                double sy = py + 0.5 - radius;
                double outwards = shape.distance(sx / radius, sy / radius);
                // Coverage of the outer edge in texels, so a round map has a smooth rim.
                double coverage = Math.clamp((1.0 - outwards) * radius, 0.0, 1.0);
                if (coverage <= 0.0) {
                    pixels.setPixel(px, py, 0);
                    continue;
                }
                if (outwards > ringStart) {
                    pixels.setPixel(px, py, ringColor((outwards - ringStart) / (1.0 - ringStart), sx, sy, radius, coverage));
                    continue;
                }
                // Same as MapMath.screenToWorld, inlined to avoid allocating per pixel.
                double right = sx / texelsPerBlock;
                double forward = -sy / texelsPerBlock;
                int blockX = (int) Math.floor(center.x - cos * right - sin * forward);
                int blockZ = (int) Math.floor(center.z - sin * right + cos * forward);

                int regionX = blockX >> MapRegion.SHIFT;
                int regionZ = blockZ >> MapRegion.SHIFT;
                if (region == null || region.regionX != regionX || region.regionZ != regionZ) {
                    region = MapTracker.STORAGE.region(layer, regionX, regionZ);
                }
                int color = region.isReady() ? region.color(blockX, blockZ) : 0;
                if (color == 0) {
                    color = UNEXPLORED;
                } else {
                    if (seed != null && SlimeChunkOverlayModule.isSlimeChunk(seed, new ChunkPos(blockX >> 4, blockZ >> 4))) {
                        color = MapMath.mix(color, 0x40FF40, 0.35);
                    }
                    if (grid && ((blockX & 15) == 0 || (blockZ & 15) == 0)) {
                        color = MapMath.shade(color, 0.7);
                    }
                }
                if (border && (blockX < borderMinX || blockX >= borderMaxX || blockZ < borderMinZ || blockZ >= borderMaxZ)) {
                    color = MapMath.mix(color, 0xFF2020, 0.5);
                }
                pixels.setPixel(px, py, color);
            }
        }
        texture.upload();
    }

    /** One pixel of the frame: t is 0 at the map and 1 at the outer edge. */
    private static int ringColor(double t, double sx, double sy, double radius, double coverage) {
        int base;
        if (t > 0.78) {
            base = 0x0B0B10;
        } else if (t < 0.22) {
            base = 0x17181E;
        } else {
            // Lit from the top left, so the frame looks raised.
            double light = Math.clamp((-sx - sy) / (2.0 * radius), -1.0, 1.0);
            int channel = (int) Math.round(0x3A + light * 0x14);
            base = channel << 16 | (channel + 2) << 8 | (channel + 10);
        }
        int alpha = (int) Math.round(255 * coverage);
        return alpha << 24 | (base & 0xFFFFFF);
    }

    /** The world seed is only known in singleplayer; slime chunks only exist in the overworld. */
    private static Long slimeSeed(Minecraft client, MapStorage.Key layer) {
        IntegratedServer server = client.getSingleplayerServer();
        if (server == null || !WaypointMath.OVERWORLD.equals(layer.dimension())) {
            return null;
        }
        return server.getWorldGenSettings().options().seed();
    }

    private static void drawEntities(GuiGraphicsExtractor context, Minecraft client, Entity viewer, Vec3 center,
                                     double yaw, double scale, float centerX, float centerY, double half,
                                     float partialTick, MinimapModule settings) {
        double heightRange = settings.getEntityHeightRange();
        int heads = 0;
        for (Entity entity : client.level.entitiesForRendering()) {
            if (entity == viewer || entity == client.player) {
                continue;
            }
            MapEntities.Kind kind = MapEntities.kind(entity);
            if (kind == null || !settings.shows(kind)) {
                continue;
            }
            Vec3 position = entity.getPosition(partialTick);
            if (Math.abs(position.y - center.y) > heightRange) {
                continue;
            }
            double[] point = MapMath.worldToScreen(position.x - center.x, position.z - center.z, yaw, scale);
            if (settings.getShape().distance(point[0], point[1]) > half - 2) {
                continue;
            }
            int px = (int) Math.round(centerX + point[0]);
            int py = (int) Math.round(centerY + point[1]);
            if (MapEntities.draw(context, entity, kind, px, py, settings.getIconSize(),
                    settings.isMobHeads() && heads < MAX_HEADS)) {
                heads++;
            }
        }
    }

    private static void drawWaypoints(GuiGraphicsExtractor context, Font font, String dimension, Vec3 center, double yaw,
                                      double scale, float centerX, float centerY, double half, MapShape shape,
                                      Vec3 player) {
        WaypointHandler.Waypoint tracked = WaypointHandler.getTracked();
        for (WaypointHandler.Waypoint waypoint : WaypointHandler.getWaypoints()) {
            Vec3 position = WaypointHandler.isCategoryShown(waypoint) ? WaypointHandler.positionIn(waypoint, dimension) : null;
            if (position == null) {
                continue;
            }
            double[] point = MapMath.worldToScreen(position.x - center.x, position.z - center.z, yaw, scale);
            double[] clamped = shape.clamp(point[0], point[1], half - 7);
            boolean outside = clamped[0] != point[0] || clamped[1] != point[1];
            int px = (int) Math.round(centerX + clamped[0]);
            int py = (int) Math.round(centerY + clamped[1]);
            boolean isTracked = tracked != null && tracked.id.equals(waypoint.id);
            MapMarkers.badge(context, font, waypoint, px, py, outside, isTracked);
            if (isTracked) {
                // The followed waypoint says how far it is.
                String label = Math.round(position.distanceTo(player)) + "m";
                int labelX = px - font.width(label) / 2;
                int labelY = py + 7;
                context.fill(labelX - 2, labelY - 1, labelX + font.width(label) + 2, labelY + 9, 0xA0101018);
                context.text(font, label, labelX, labelY, 0xFFFFFFFF, false);
            }
        }
    }

    private static void drawCompass(GuiGraphicsExtractor context, Font font, MinimapModule settings, double yaw,
                                    float centerX, float centerY, double half) {
        String[] labels = {"N", "E", "S", "W"};
        double[][] offsets = {{0, -1}, {1, 0}, {0, 1}, {-1, 0}};
        int shown = switch (settings.getCompass()) {
            case ALL -> labels.length;
            case NORTH -> 1;
            case OFF -> 0;
        };
        for (int i = 0; i < shown; i++) {
            double[] point = MapMath.worldToScreen(offsets[i][0] * 10_000, offsets[i][1] * 10_000, yaw, 1);
            double[] edge = settings.getShape().clamp(point[0], point[1], half - 1.5);
            int cx = (int) Math.round(centerX + edge[0]);
            int cy = (int) Math.round(centerY + edge[1]);
            // A small plate on the frame, with north in red.
            context.fill(cx - 4, cy - 5, cx + 5, cy + 6, 0xFF0B0B10);
            context.fill(cx - 5, cy - 4, cx + 6, cy + 5, 0xFF0B0B10);
            context.fill(cx - 4, cy - 4, cx + 5, cy + 5, i == 0 ? 0xFF8A2A2A : 0xFF2A2C36);
            context.text(font, labels[i], cx - font.width(labels[i]) / 2 + 1, cy - 3,
                    i == 0 ? 0xFFFFFFFF : 0xFFE0E0E0, false);
        }
    }

    private static List<String> infoLines(Minecraft client, LocalPlayer player, MapStorage.Key layer) {
        MinimapModule settings = MinimapModule.INSTANCE;
        List<String> lines = new ArrayList<>(5);
        BlockPos pos = player.blockPosition();
        if (settings.isShowCoordinates()) {
            lines.add(pos.getX() + ", " + pos.getY() + ", " + pos.getZ());
        }
        if (settings.isShowDirection()) {
            int index = Math.floorMod(Math.round(player.getYRot() / 45.0f), 8);
            lines.add(DIRECTIONS[index] + " · chunk " + (pos.getX() >> 4) + ", " + (pos.getZ() >> 4)
                    + (layer.cave() ? " · cave" : ""));
        }
        if (settings.isShowBiome()) {
            client.level.getBiome(pos).unwrapKey().ifPresent(key -> lines.add(
                    Component.translatable(key.identifier().toLanguageKey("biome")).getString()));
        }
        if (settings.isShowLight()) {
            lines.add("Light " + client.level.getBrightness(LightLayer.BLOCK, pos)
                    + " · sky " + client.level.getBrightness(LightLayer.SKY, pos));
        }
        if (settings.isShowTime()) {
            long time = Math.floorMod(client.level.getOverworldClockTime(), 24000L);
            lines.add(String.format(Locale.ROOT, "%02d:%02d", (time / 1000 + 6) % 24, (time % 1000) * 60 / 1000));
        }
        return lines;
    }
}
