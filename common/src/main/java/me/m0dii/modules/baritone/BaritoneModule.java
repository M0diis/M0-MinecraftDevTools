package me.m0dii.modules.baritone;

import com.mojang.blaze3d.platform.InputConstants;
import me.m0dii.modules.Module;
import me.m0dii.modules.macros.gui.MacroWorkbenchScreen;
import me.m0dii.utils.KeybindCatalog;
import net.minecraft.client.Minecraft;

import java.util.ArrayList;
import java.util.List;

/** Click GUI entry and keys for Baritone; the controls live in the Autopilot tab. */
public final class BaritoneModule extends Module {
    public static final BaritoneModule INSTANCE = new BaritoneModule();

    private BaritoneModule() {
        super("baritone", "Baritone", true);
    }

    @Override
    public void register() {
        me.m0dii.platform.event.ClientLifecycleEvents.CLIENT_STOPPING.register(client -> BaritoneBridge.shutdown());
        registerPressedKeybind(KeybindCatalog.BARITONE_CANCEL.translationKey(), InputConstants.Type.KEYBOARD,
                KeybindCatalog.BARITONE_CANCEL.defaultKey(), client -> {
                    if (isEnabled()) {
                        BaritoneBridge.cancel();
                    }
                });
    }

    @Override
    public List<String> getSettingsDisplay() {
        List<String> settings = new ArrayList<>();
        settings.add("Toggle: " + (isEnabled() ? "ON" : "OFF"));
        settings.add("Cancel everything");
        settings.add("Open panel");
        settings.add("Status: " + BaritoneBridge.status());
        return settings;
    }

    @Override
    public void onSettingSelected(int settingIndex) {
        switch (settingIndex) {
            case 0 -> toggleEnabled();
            case 1 -> BaritoneBridge.cancel();
            case 2 -> {
                Minecraft client = Minecraft.getInstance();
                client.gui.setScreen(MacroWorkbenchScreen.create(client.gui.screen(), MacroWorkbenchScreen.Tab.AUTOPILOT));
            }
            default -> {
            }
        }
    }
}
