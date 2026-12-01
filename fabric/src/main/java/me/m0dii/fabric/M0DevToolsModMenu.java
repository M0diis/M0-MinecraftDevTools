package me.m0dii.fabric;

import com.terraformersmc.modmenu.api.ConfigScreenFactory;
import com.terraformersmc.modmenu.api.ModMenuApi;
import me.m0dii.modules.macros.gui.MacroWorkbenchScreen;

/** Opens the settings page from Mod Menu's config button. Only loaded when Mod Menu is installed. */
public final class M0DevToolsModMenu implements ModMenuApi {
    @Override
    public ConfigScreenFactory<?> getModConfigScreenFactory() {
        return parent -> MacroWorkbenchScreen.create(parent, MacroWorkbenchScreen.Tab.CONFIGURATION);
    }
}
