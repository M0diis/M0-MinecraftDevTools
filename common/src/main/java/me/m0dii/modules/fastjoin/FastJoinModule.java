package me.m0dii.modules.fastjoin;

import com.google.gson.JsonObject;
import lombok.Getter;
import lombok.Setter;
import me.m0dii.modules.Module;
import me.m0dii.modules.PersistentSettings;
import me.m0dii.platform.event.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.LevelLoadTracker;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * Drops you into the world as soon as the connection is up instead of holding you on the "Loading terrain" screen.
 * The player stands still, as if paused, until the game says the ground around them is ready, then control returns.
 *
 * <p>The singleplayer server still prepares its spawn area before anyone can join; that wait is the server's and
 * stays. What goes away is the second wait, for the client to receive and draw the chunks around you.
 */
public class FastJoinModule extends Module implements PersistentSettings {
    public static final FastJoinModule INSTANCE = new FastJoinModule();

    /** Safety net: control always comes back after this many ticks, whatever the loading says. */
    private static final int MAX_TICKS = 20 * 20;

    /** Show a short "Loading terrain" line while you wait. */
    @Getter
    @Setter
    private boolean message = true;

    private LevelLoadTracker tracker;
    private ClientLevel level;
    private int ticks;

    private FastJoinModule() {
        super("fast_join", "Fast Join", true);
    }

    @Override
    public void register() {
        ClientTickEvents.END_CLIENT_TICK.register(this::tick);
    }

    @Override
    public boolean hasSettings() {
        return true;
    }

    @Override
    protected void onDisable() {
        release();
    }

    /** Whether the player is held in place while the world around them loads. */
    public boolean frozen() {
        return tracker != null;
    }

    /**
     * Called instead of showing the loading screen. Returns false when the module is off, so the game shows it.
     */
    public boolean begin(LevelLoadTracker loadTracker, LocalPlayer player, ClientLevel newLevel) {
        if (!isEnabled() || loadTracker == null) {
            return false;
        }
        loadTracker.startClientLoad(player, newLevel);
        this.tracker = loadTracker;
        this.level = newLevel;
        this.ticks = 0;
        return true;
    }

    private void release() {
        tracker = null;
        level = null;
        ticks = 0;
    }

    private void tick(Minecraft client) {
        if (tracker == null) {
            return;
        }
        if (client.player == null || client.level != level) {
            release();
            return;
        }
        tracker.tickClientLoad();
        if (tracker.isLevelReady() || ++ticks > MAX_TICKS) {
            release();
            return;
        }
        if (message && ticks % 10 == 1) {
            client.player.sendOverlayMessage(Component.literal("Loading terrain..."));
        }
    }

    @Override
    public List<String> getSettingsDisplay() {
        List<String> settings = new ArrayList<>();
        settings.add("Loading message: " + (message ? "ON" : "OFF"));
        return settings;
    }

    @Override
    public void onSettingSelected(int settingIndex) {
        if (settingIndex == 0) {
            message = !message;
        }
    }

    @Override
    public JsonObject saveSettings() {
        JsonObject json = new JsonObject();
        json.addProperty("message", message);
        return json;
    }

    @Override
    public void loadSettings(JsonObject json) {
        message = PersistentSettings.readBoolean(json, "message", message);
    }
}
