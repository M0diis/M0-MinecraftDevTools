package me.m0dii.modules.screenshots;

import com.mojang.blaze3d.platform.InputConstants;
import me.m0dii.modules.Module;
import me.m0dii.utils.KeybindCatalog;
import net.minecraft.client.gui.screens.Screen;

import java.util.function.UnaryOperator;

/** A key and a module browser entry for the screenshot gallery. */
public class ScreenshotsModule extends Module {
    public static final ScreenshotsModule INSTANCE = new ScreenshotsModule();

    private ScreenshotsModule() {
        super("screenshots", "Screenshot Gallery", true);
    }

    @Override
    public void register() {
        registerPressedKeybind(KeybindCatalog.SCREENSHOTS.translationKey(),
                InputConstants.Type.KEYBOARD,
                KeybindCatalog.SCREENSHOTS.defaultKey(),
                client -> {
                    if (isEnabled()) {
                        client.gui.setScreen(new ScreenshotsScreen(client.gui.screen()));
                    }
                });
    }

    @Override
    public UnaryOperator<Screen> screen() {
        return ScreenshotsScreen::new;
    }
}
