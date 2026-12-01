package me.m0dii.modules.overlays;

import com.google.gson.JsonObject;
import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.vertex.VertexConsumer;
import me.m0dii.modules.Module;
import me.m0dii.modules.PersistentSettings;
import me.m0dii.render.OverlayRenderEvents;
import me.m0dii.render.OverlayRenderEvents.OverlayRenderContext;
import me.m0dii.utils.DrawUtil;
import me.m0dii.utils.KeybindCatalog;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.util.Mth;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

public class BiomeBorderOverlayModule extends Module implements PersistentSettings {
    public static final BiomeBorderOverlayModule INSTANCE = new BiomeBorderOverlayModule();

    private int radius = 48;
    private static final double WALL_THICKNESS = 0.075;
    private int wallHalfHeight = 64;
    private int cellSize = 4;

    private BiomeBorderOverlayModule() {
        super("biome_border_overlay", "Biome Border Overlay", false);
    }

    @Override
    public void register() {
        OverlayRenderEvents.AFTER_ENTITIES.register(this::renderBiomeBorders);
        registerPressedKeybind(
                KeybindCatalog.BIOME_BORDER_OVERLAY_TOGGLE.translationKey(),
                InputConstants.Type.KEYBOARD,
                KeybindCatalog.BIOME_BORDER_OVERLAY_TOGGLE.defaultKey(),
                client -> toggleEnabled()
        );
    }

    private void renderBiomeBorders(OverlayRenderContext context) {
        if (!isEnabled() || isClientNull() || context.matrices() == null || context.consumers() == null || context.gameRenderer() == null || context.gameRenderer().mainCamera() == null) {
            return;
        }

        if (getClient().level == null) {
            return;
        }

        VertexConsumer lines = context.consumers().getBuffer(RenderTypes.LINES);
        Vec3 cameraPos = context.gameRenderer().mainCamera().position();

        BlockPos center = getClient().player.blockPosition();
        int step = Math.max(1, cellSize);
        // Everything snaps to a fixed grid; a grid that starts at the player would slide along as they walk.
        // Biomes are stored in 4 block cells, so the sampled height only changes every 4 blocks too.
        int sampleY = Mth.clamp(Math.floorDiv(center.getY(), 4) * 4, getClient().level.getMinY(), getClient().level.getMaxY());
        int minY = Math.max(getClient().level.getMinY(), Math.floorDiv(center.getY() - wallHalfHeight, step) * step);
        int maxY = Math.min(getClient().level.getMaxY() + 1, minY + wallHalfHeight * 2 + step);
        int startX = Math.floorDiv(center.getX() - radius, step) * step;
        int startZ = Math.floorDiv(center.getZ() - radius, step) * step;

        BlockPos.MutableBlockPos a = new BlockPos.MutableBlockPos();
        BlockPos.MutableBlockPos b = new BlockPos.MutableBlockPos();

        for (int x = startX; x <= center.getX() + radius; x += step) {
            for (int z = startZ; z <= center.getZ() + radius; z += step) {
                a.set(x, sampleY, z);

                b.set(x + step, sampleY, z);
                Holder<Biome> biomeA = getClient().level.getBiome(a);
                Holder<Biome> biomeB = getClient().level.getBiome(b);
                if (!sameBiome(biomeA, biomeB)) {
                    float[] color = blendColors(colorForBiome(biomeA), colorForBiome(biomeB));
                    drawVerticalWall(lines, cameraPos, x + step, z, minY, maxY, step, color[0], color[1], color[2]);
                }

                b.set(x, sampleY, z + step);
                biomeB = getClient().level.getBiome(b);
                if (!sameBiome(biomeA, biomeB)) {
                    float[] color = blendColors(colorForBiome(biomeA), colorForBiome(biomeB));
                    drawHorizontalWall(lines, cameraPos, x, z + step, minY, maxY, step, color[0], color[1], color[2]);
                }
            }
        }
    }

    private static boolean sameBiome(Holder<Biome> a, Holder<Biome> b) {
        if (a == b) {
            return true;
        }
        if (a.unwrapKey().isPresent() && b.unwrapKey().isPresent()) {
            return a.unwrapKey().get().equals(b.unwrapKey().get());
        }
        return a.value() == b.value();
    }

    private static void drawVerticalWall(VertexConsumer lines,
                                         Vec3 cameraPos,
                                         int worldX,
                                         int worldZ,
                                         int minY,
                                         int maxY,
                                         int cell,
                                         float r,
                                         float g,
                                         float b) {
        double minX = worldX - (WALL_THICKNESS / 2.0);
        double maxX = worldX + (WALL_THICKNESS / 2.0);
        for (int y = minY; y < maxY; y += cell) {
            double drawMinX = minX - cameraPos.x;
            double drawMaxX = maxX - cameraPos.x;
            double drawMinZ = worldZ - cameraPos.z;
            double drawMaxZ = worldZ + cell - cameraPos.z;
            double drawMinY = y - cameraPos.y;
            double drawMaxY = Math.min(maxY, y + cell) - cameraPos.y;
            DrawUtil.drawOutlinedBox(lines, drawMinX, drawMinY, drawMinZ, drawMaxX, drawMaxY, drawMaxZ, r, g, b, 0.9f, 1.0f);
        }
    }

    private static void drawHorizontalWall(VertexConsumer lines,
                                           Vec3 cameraPos,
                                           int worldX,
                                           int worldZ,
                                           int minY,
                                           int maxY,
                                           int cell,
                                           float r,
                                           float g,
                                           float b) {
        double minZ = worldZ - (WALL_THICKNESS / 2.0);
        double maxZ = worldZ + (WALL_THICKNESS / 2.0);
        for (int y = minY; y < maxY; y += cell) {
            double drawMinX = worldX - cameraPos.x;
            double drawMaxX = worldX + cell - cameraPos.x;
            double drawMinZ = minZ - cameraPos.z;
            double drawMaxZ = maxZ - cameraPos.z;
            double drawMinY = y - cameraPos.y;
            double drawMaxY = Math.min(maxY, y + cell) - cameraPos.y;
            DrawUtil.drawOutlinedBox(lines, drawMinX, drawMinY, drawMinZ, drawMaxX, drawMaxY, drawMaxZ, r, g, b, 0.9f, 1.0f);
        }
    }

    private static float[] colorForBiome(Holder<Biome> biome) {
        int hash = biome.unwrapKey().map(key -> key.identifier().hashCode()).orElse(System.identityHashCode(biome.value()));
        int rgb = 0x404040 | (hash & 0xBFBFBF);
        float r = ((rgb >> 16) & 0xFF) / 255.0f;
        float g = ((rgb >> 8) & 0xFF) / 255.0f;
        float b = (rgb & 0xFF) / 255.0f;
        return new float[]{r, g, b};
    }

    private static float[] blendColors(float[] a, float[] b) {
        return new float[]{
                (a[0] + b[0]) * 0.5f,
                (a[1] + b[1]) * 0.5f,
                (a[2] + b[2]) * 0.5f
        };
    }

    @Override
    public List<String> getSettingsDisplay() {
        List<String> settings = new ArrayList<>();
        settings.add("Toggle: " + (isEnabled() ? "ON" : "OFF"));
        settings.add("Radius: " + radius);
        settings.add("Wall Height: " + (wallHalfHeight * 2 + 1));
        settings.add("Cell Size: " + cellSize);
        settings.add("Radius +16");
        settings.add("Radius -16");
        settings.add("Height +8");
        settings.add("Height -8");
        settings.add("Cell +1");
        settings.add("Cell -1");
        return settings;
    }

    @Override
    public void onSettingSelected(int settingIndex) {
        switch (settingIndex) {
            case 0 -> toggleEnabled();
            case 1, 4 -> radius = Math.min(160, radius + 16);
            case 5 -> radius = Math.max(16, radius - 16);
            case 2, 6 -> wallHalfHeight = Math.min(96, wallHalfHeight + 8);
            case 7 -> wallHalfHeight = Math.max(4, wallHalfHeight - 8);
            case 3, 8 -> cellSize = Math.min(16, cellSize + 1);
            case 9 -> cellSize = Math.max(1, cellSize - 1);
            default -> {
                // no-op
            }
        }
    }

    @Override
    public JsonObject saveSettings() {
        JsonObject json = new JsonObject();
        json.addProperty("radius", radius);
        json.addProperty("wallHalfHeight", wallHalfHeight);
        json.addProperty("cellSize", cellSize);
        return json;
    }

    @Override
    public void loadSettings(JsonObject settings) {
        radius = PersistentSettings.readInt(settings, "radius", radius, 16, 160);
        wallHalfHeight = PersistentSettings.readInt(settings, "wallHalfHeight", wallHalfHeight, 4, 96);
        cellSize = PersistentSettings.readInt(settings, "cellSize", cellSize, 1, 16);
    }
}
