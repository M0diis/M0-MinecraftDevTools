package me.m0dii.modules.updatecheck;

import me.m0dii.modules.Module;
import me.m0dii.platform.Platform;
import me.m0dii.platform.event.ClientPlayConnectionEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.SharedConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;

import java.net.URI;
import java.util.concurrent.CompletableFuture;

/**
 * Tells you in chat when Modrinth has a newer release of this mod for your loader and Minecraft version. It asks
 * once per game session, in the background, the first time you join a world; nothing is sent besides that request.
 */
public class UpdateNotifierModule extends Module {
    public static final UpdateNotifierModule INSTANCE = new UpdateNotifierModule();

    private boolean started;
    private volatile UpdateChecker.Release found;
    private boolean announced;

    private UpdateNotifierModule() {
        super("update_notifier", "Update Notifier", true);
    }

    @Override
    public void register() {
        ClientPlayConnectionEvents.JOIN.register((handler, client) -> onJoin(client));
    }

    private void onJoin(Minecraft client) {
        if (!isEnabled()) {
            return;
        }
        if (!started) {
            started = true;
            String installed = Platform.modVersion();
            String loader = Platform.loaderName().toLowerCase(java.util.Locale.ROOT);
            String minecraft = SharedConstants.getCurrentVersion().name();
            CompletableFuture.supplyAsync(() -> UpdateChecker.fetchNewer(installed, loader, minecraft))
                    .thenAccept(release -> {
                        found = release;
                        client.execute(() -> announce(client));
                    });
        } else {
            announce(client);
        }
    }

    private void announce(Minecraft client) {
        UpdateChecker.Release release = found;
        if (release == null || announced || client.player == null || !isEnabled()) {
            return;
        }
        announced = true;
        client.player.sendSystemMessage(message(release));
    }

    static Component message(UpdateChecker.Release release) {
        return Component.literal("[M0-Dev-Tools] ").withStyle(ChatFormatting.YELLOW)
                .append(Component.literal("Update available: " + release.versionNumber() + " ")
                        .withStyle(ChatFormatting.GREEN))
                .append(Component.literal("[Open on Modrinth]").withStyle(style -> style
                        .withColor(ChatFormatting.AQUA)
                        .withUnderlined(true)
                        .withClickEvent(new ClickEvent.OpenUrl(URI.create(release.url())))
                        .withHoverEvent(new HoverEvent.ShowText(Component.literal(release.url())))));
    }
}
