package me.m0dii.modules.datapack;

import com.mojang.blaze3d.platform.InputConstants;
import me.m0dii.ModInfo;
import me.m0dii.modules.datapack.remote.RemoteLink;
import me.m0dii.modules.datapack.ui.IdeWindow;
import me.m0dii.platform.command.ClientCommandRegistrationCallback;
import me.m0dii.platform.command.ClientCommands;
import me.m0dii.platform.event.ClientLifecycleEvents;
import me.m0dii.utils.KeybindCatalog;
import me.m0dii.utils.KeybindManager;
import me.m0dii.utils.ModText;
import net.minecraft.client.Minecraft;
import net.minecraft.client.server.IntegratedServer;

import javax.swing.SwingUtilities;
import java.awt.GraphicsEnvironment;
import java.util.Locale;

/**
 * {@code /packide}: opens the datapack editor in its own window beside the game. In singleplayer and for the LAN
 * host it works on the world's folder directly; on a server that has the mod and allows it, it works on a copy of the
 * server's datapacks that is kept in step.
 */
public final class DatapackIde {
    private DatapackIde() {
    }

    public static void register() {
        // The game starts AWT headless. This only has an effect if nothing has asked AWT about it yet, so it is
        // done at start-up. Not on macOS, where AWT cannot share the main thread with the game.
        if (!mac()) {
            System.setProperty("java.awt.headless", "false");
        }
        RemoteLink.register();
        // The window's threads would otherwise keep Java running after the game has closed.
        ClientLifecycleEvents.CLIENT_STOPPING.register(client -> IdeWindow.shutdown());
        ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) ->
                dispatcher.register(ClientCommands.literal("packide").executes(ctx -> {
                    open();
                    return 1;
                })));
        KeybindManager.registerPressedKeybind(KeybindCatalog.DATAPACK_IDE.translationKey(), InputConstants.Type.KEYBOARD,
                KeybindCatalog.DATAPACK_IDE.defaultKey(), client -> open());
    }

    private static void open() {
        Minecraft client = Minecraft.getInstance();
        // Commands run while the chat screen is still closing; open on the next pass of the client loop.
        client.schedule(() -> {
            IntegratedServer server = client.getSingleplayerServer();
            if (mac()) {
                say("The editor window is not supported on macOS: AWT cannot share the game's main thread.");
                return;
            }
            if (GraphicsEnvironment.isHeadless()) {
                say("Java is running headless. Add -Djava.awt.headless=false to the JVM arguments and restart.");
                return;
            }
            if (client.options.fullscreen().get()) {
                say("The editor opens as a separate window; leave fullscreen (F11) to see it.");
            }
            if (server != null && !Boolean.getBoolean("m0dev.datapack.forceRemote")) {
                show(new IntegratedDatapackGame(server));
                return;
            }
            if (client.player == null || !RemoteLink.INSTANCE.hasChannel()) {
                say(client.player == null ? "Join a world first."
                        : "This server does not have M0 Dev Tools, so there is nothing to edit remotely. "
                        + "The editor works in singleplayer, for the LAN host, and on servers that have the mod.");
                return;
            }
            say("Asking the server for permission and copying its datapacks…");
            RemoteDatapackGame.connect().whenComplete((game, failure) -> client.execute(() -> {
                if (failure != null) {
                    Throwable cause = failure.getCause() != null ? failure.getCause() : failure;
                    say("Could not open the editor on this server: " + cause.getMessage());
                } else {
                    show(game);
                }
            }));
        });
    }

    private static void show(DatapackGame game) {
        Minecraft client = Minecraft.getInstance();
        SwingUtilities.invokeLater(() -> {
            try {
                IdeWindow.show(game);
            } catch (RuntimeException | LinkageError e) {
                ModInfo.LOGGER.error("Could not open the datapack editor", e);
                client.execute(() -> say("Could not open the editor window: " + e));
            }
        });
    }

    private static boolean mac() {
        return System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("mac");
    }

    private static void say(String message) {
        Minecraft client = Minecraft.getInstance();
        if (client.player != null) {
            client.player.sendSystemMessage(ModText.line("PackIDE", message));
        }
    }
}
