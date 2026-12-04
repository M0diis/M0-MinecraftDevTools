package me.m0dii.modules.scripting;

import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;

import java.net.URI;

/** The chat message that points to the Kotlin add-on when a Kotlin script is run without it. */
public final class KotlinAddonPrompt {
    private KotlinAddonPrompt() {
    }

    /** Shows the download link in chat, unless it was shown a moment ago. Safe to call from any thread. */
    public static void prompt() {
        if (!KotlinAddon.claimPrompt(System.currentTimeMillis())) {
            return;
        }
        Minecraft client = Minecraft.getInstance();
        if (client == null) {
            return;
        }
        client.execute(() -> {
            if (client.player != null) {
                client.player.sendSystemMessage(promptMessage());
            }
        });
    }

    private static Component promptMessage() {
        return Component.literal("[M0-Dev-Tools] " + KotlinAddon.MISSING_MESSAGE + " ")
                .withStyle(ChatFormatting.YELLOW)
                .append(Component.literal("[Get the add-on]").withStyle(style -> style
                        .withColor(ChatFormatting.AQUA)
                        .withUnderlined(true)
                        .withClickEvent(new ClickEvent.OpenUrl(URI.create(KotlinAddon.DOWNLOAD_URL)))
                        .withHoverEvent(new HoverEvent.ShowText(Component.literal(KotlinAddon.DOWNLOAD_URL)))));
    }
}
