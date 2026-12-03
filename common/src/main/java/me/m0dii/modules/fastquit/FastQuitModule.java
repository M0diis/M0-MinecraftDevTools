package me.m0dii.modules.fastquit;

import com.google.gson.JsonObject;
import lombok.Getter;
import lombok.Setter;
import me.m0dii.modules.Module;
import me.m0dii.modules.PersistentSettings;

import java.util.ArrayList;
import java.util.List;

/**
 * Leaves a singleplayer world at once: you are back at the title screen while the world finishes saving in the
 * background. Reopening a world that is still saving, or quitting the game, waits for the save. The idea comes from
 * the FastQuit mod by contaria (MIT); this is a separate implementation.
 */
public class FastQuitModule extends Module implements PersistentSettings {
    public static final FastQuitModule INSTANCE = new FastQuitModule();

    /** Tell you when a world has finished saving. */
    @Getter
    @Setter
    private boolean toasts = true;
    /** Let the saving thread yield to the game, so a new world loads smoothly. */
    @Getter
    @Setter
    private boolean lowPriority = true;
    /** Allow loading another world while one is still saving; otherwise every save is waited for first. */
    @Getter
    @Setter
    private boolean allowMultiple = true;

    private FastQuitModule() {
        super("fast_quit", "Fast Quit", true);
    }

    @Override
    public boolean hasSettings() {
        return true;
    }

    @Override
    public List<String> getSettingsDisplay() {
        List<String> settings = new ArrayList<>();
        settings.add("Saving toast: " + (toasts ? "ON" : "OFF"));
        settings.add("Save at low priority: " + (lowPriority ? "ON" : "OFF"));
        settings.add("Load other worlds while saving: " + (allowMultiple ? "ON" : "OFF"));
        return settings;
    }

    @Override
    public void onSettingSelected(int settingIndex) {
        switch (settingIndex) {
            case 0 -> toasts = !toasts;
            case 1 -> lowPriority = !lowPriority;
            case 2 -> allowMultiple = !allowMultiple;
            default -> {
                // nothing
            }
        }
    }

    @Override
    public JsonObject saveSettings() {
        JsonObject json = new JsonObject();
        json.addProperty("toasts", toasts);
        json.addProperty("lowPriority", lowPriority);
        json.addProperty("allowMultiple", allowMultiple);
        return json;
    }

    @Override
    public void loadSettings(JsonObject json) {
        toasts = PersistentSettings.readBoolean(json, "toasts", toasts);
        lowPriority = PersistentSettings.readBoolean(json, "lowPriority", lowPriority);
        allowMultiple = PersistentSettings.readBoolean(json, "allowMultiple", allowMultiple);
    }
}
