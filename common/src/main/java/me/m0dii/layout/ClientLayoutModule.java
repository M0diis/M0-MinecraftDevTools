package me.m0dii.layout;

import com.mojang.blaze3d.platform.InputConstants;
import me.m0dii.modules.Module;
import me.m0dii.utils.KeybindCatalog;
import me.m0dii.utils.ModConfig;

/**
 * Key binding that turns the client layout on and off. The dock itself is used from the chat screen; the layout
 * (margins, on/off) lives in {@link ModConfig}.
 */
public final class ClientLayoutModule extends Module {
    public static final ClientLayoutModule INSTANCE = new ClientLayoutModule();

    private ClientLayoutModule() {
        super("client_layout", "Client Layout", false);
    }

    @Override
    public void register() {
        registerPressedKeybind(
                KeybindCatalog.CLIENT_LAYOUT.translationKey(),
                InputConstants.Type.KEYBOARD,
                KeybindCatalog.CLIENT_LAYOUT.defaultKey(),
                client -> ModConfig.updateAndSave(() -> ModConfig.viewportEnabled = !ModConfig.viewportEnabled)
        );
    }
}
