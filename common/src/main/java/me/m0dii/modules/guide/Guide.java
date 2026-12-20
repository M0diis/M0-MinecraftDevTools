package me.m0dii.modules.guide;

import com.mojang.blaze3d.platform.InputConstants;
import me.m0dii.modules.clickgui.ModuleBrowserScreen;
import me.m0dii.platform.command.ClientCommandRegistrationCallback;
import me.m0dii.platform.command.ClientCommands;
import me.m0dii.utils.KeybindCatalog;
import me.m0dii.utils.KeybindManager;
import me.m0dii.utils.ModText;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;

import java.util.function.Function;

/** The ways into the guide and the module browser: a key, commands and the welcome message. */
public final class Guide {
    private Guide() {
    }

    public static void register() {
        KeybindManager.registerPressedKeybind(KeybindCatalog.GUIDE.translationKey(),
                InputConstants.Type.KEYBOARD, KeybindCatalog.GUIDE.defaultKey(),
                client -> client.gui.setScreen(new GuideScreen(client.gui.screen())));
        ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) -> {
            dispatcher.register(ClientCommands.literal("m0guide")
                    .executes(context -> open(context.getSource().getClient(), GuideScreen::new)));
            dispatcher.register(ClientCommands.literal("m0modules")
                    .executes(context -> open(context.getSource().getClient(), ModuleBrowserScreen::new)));
        });
    }

    private static int open(Minecraft client, Function<Screen, Screen> screen) {
        // Later, because the chat screen that sent the command closes itself after this returns.
        client.schedule(() -> client.gui.setScreen(screen.apply(null)));
        return 1;
    }

    /** The first-run hint, with something to click. */
    public static Component welcome() {
        return ModText.line("M0 Dev Tools", "Press ")
                .append(Component.literal(ModuleBrowserScreen.openKeyName()).withColor(ModText.ARGUMENT))
                .append(Component.literal(" to browse the modules.\n  ").withColor(ModText.TEXT))
                .append(ModText.button("Open modules", ModText.SUCCESS, new ClickEvent.RunCommand("/m0modules"),
                        "Browse, switch and set up modules"))
                .append(" ")
                .append(ModText.button("Guide", ModText.ACCENT, new ClickEvent.RunCommand("/m0guide"),
                        "A short tour of everything the mod does"));
    }
}
