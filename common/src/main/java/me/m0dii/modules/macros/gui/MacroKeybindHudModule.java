package me.m0dii.modules.macros.gui;

import me.m0dii.modules.Module;
import me.m0dii.utils.ModConfig;

import java.util.ArrayList;
import java.util.List;

/** The switch for the Macro Keybinds elements of the canvas; the lines themselves are drawn by those elements. */
public class MacroKeybindHudModule extends Module {

    public static final MacroKeybindHudModule INSTANCE = new MacroKeybindHudModule();

    private MacroKeybindHudModule() {
        super("macro_keybind_hud", "Macro Keybind HUD", true);
    }

    @Override
    public void register() {
        // Nothing to draw here: add a Macro Keybinds element on the canvas.
    }

    @Override
    public List<String> getSettingsDisplay() {
        List<String> settings = new ArrayList<>();
        settings.add("Visible: " + (ModConfig.showMacroKeybindOverlay ? "ON" : "OFF"));
        settings.add("Toggle: " + (isEnabled() ? "ON" : "OFF"));
        return settings;
    }

    @Override
    public void onSettingSelected(int settingIndex) {
        if (settingIndex == 0) {
            ModConfig.updateAndSave(() -> ModConfig.showMacroKeybindOverlay = !ModConfig.showMacroKeybindOverlay);
            return;
        }

        super.onSettingSelected(settingIndex);
    }
}
