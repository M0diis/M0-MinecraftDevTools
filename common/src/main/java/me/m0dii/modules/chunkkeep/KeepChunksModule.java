package me.m0dii.modules.chunkkeep;

import com.google.gson.JsonObject;
import lombok.Getter;
import me.m0dii.modules.Module;
import me.m0dii.modules.PersistentSettings;
import net.minecraft.client.Minecraft;
import net.minecraft.world.level.ChunkPos;

import java.util.ArrayList;
import java.util.List;

/**
 * Keeps the chunks the server has sent in view after it stops sending them, and draws as far as your own render
 * distance asks for even when the server's is smaller. What you see out there is what the server last sent: blocks
 * changed since are not updated until you get close again. The cache is resized when you join or change dimension.
 */
public class KeepChunksModule extends Module implements PersistentSettings {
    public static final KeepChunksModule INSTANCE = new KeepChunksModule();
    private static final int[] RADII = {16, 24, 32, 48, 64};

    /** How far from you (in chunks) a chunk that the server forgot is still kept. */
    @Getter
    private int keepRadius = 32;

    private KeepChunksModule() {
        super("keep_chunks", "Keep Chunks", false);
    }

    /** The radius the cache must cover, or 0 when this is off. */
    public static int radius() {
        return INSTANCE.isEnabled() ? INSTANCE.keepRadius : 0;
    }

    /** Whether the server's "forget this chunk" should be ignored for a chunk here. */
    public static boolean shouldKeep(ChunkPos chunk) {
        Minecraft client = Minecraft.getInstance();
        if (!INSTANCE.isEnabled() || client.player == null) {
            return false;
        }
        int dx = Math.abs(chunk.x() - (client.player.getBlockX() >> 4));
        int dz = Math.abs(chunk.z() - (client.player.getBlockZ() >> 4));
        return Math.max(dx, dz) <= INSTANCE.keepRadius;
    }

    @Override
    public boolean hasSettings() {
        return true;
    }

    @Override
    public List<String> getSettingsDisplay() {
        List<String> settings = new ArrayList<>();
        settings.add("Keep chunks: " + (isEnabled() ? "ON" : "OFF"));
        settings.add("Radius: " + keepRadius + " chunks (set your render distance to match)");
        settings.add("Applies when you next join or change dimension");
        return settings;
    }

    @Override
    public void onSettingSelected(int settingIndex) {
        switch (settingIndex) {
            case 0 -> toggleEnabled();
            case 1 -> {
                int next = 0;
                for (int i = 0; i < RADII.length; i++) {
                    if (RADII[i] == keepRadius) {
                        next = (i + 1) % RADII.length;
                    }
                }
                keepRadius = RADII[next];
            }
            default -> {
                // info row
            }
        }
    }

    @Override
    public JsonObject saveSettings() {
        JsonObject json = new JsonObject();
        json.addProperty("keepRadius", keepRadius);
        return json;
    }

    @Override
    public void loadSettings(JsonObject json) {
        keepRadius = PersistentSettings.readInt(json, "keepRadius", keepRadius, 8, 64);
    }
}
