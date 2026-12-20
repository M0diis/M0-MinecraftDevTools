package me.m0dii.modules.recipes;

import com.google.gson.JsonObject;
import com.mojang.blaze3d.platform.InputConstants;
import me.m0dii.modules.Module;
import me.m0dii.modules.PersistentSettings;
import me.m0dii.platform.Platform;
import me.m0dii.utils.KeybindCatalog;
import net.minecraft.client.gui.screens.Screen;

import java.util.ArrayList;
import java.util.List;
import java.util.function.UnaryOperator;

/** The recipe screen, opened from a key, from the module browser or with R and U over an item. */
public class RecipeLookupModule extends Module implements PersistentSettings {
    public static final RecipeLookupModule INSTANCE = new RecipeLookupModule();

    private boolean hoverKeys = true;

    private RecipeLookupModule() {
        super("recipe_lookup", "Recipe Lookup", true);
    }

    @Override
    public void register() {
        registerPressedKeybind(KeybindCatalog.RECIPE_LOOKUP.translationKey(),
                InputConstants.Type.KEYBOARD,
                KeybindCatalog.RECIPE_LOOKUP.defaultKey(),
                client -> {
                    if (isEnabled()) {
                        client.gui.setScreen(new RecipeScreen(client.gui.screen()));
                    }
                });
    }

    /** R and U over an item, unless a recipe viewer that uses the same keys is installed. */
    public boolean hoverKeys() {
        return isEnabled() && hoverKeys && !Platform.isModLoaded("jei") && !Platform.isModLoaded("emi")
                && !Platform.isModLoaded("roughlyenoughitems");
    }

    @Override
    public UnaryOperator<Screen> screen() {
        return RecipeScreen::new;
    }

    @Override
    public List<String> getSettingsDisplay() {
        List<String> settings = new ArrayList<>(super.getSettingsDisplay());
        settings.add("R / U over an item in containers: " + (hoverKeys ? "ON" : "OFF"));
        return settings;
    }

    @Override
    public void onSettingSelected(int settingIndex) {
        if (settingIndex == 2) {
            hoverKeys = !hoverKeys;
        } else {
            super.onSettingSelected(settingIndex);
        }
    }

    @Override
    public JsonObject saveSettings() {
        JsonObject json = new JsonObject();
        json.addProperty("hoverKeys", hoverKeys);
        return json;
    }

    @Override
    public void loadSettings(JsonObject settings) {
        hoverKeys = PersistentSettings.readBoolean(settings, "hoverKeys", true);
    }
}
