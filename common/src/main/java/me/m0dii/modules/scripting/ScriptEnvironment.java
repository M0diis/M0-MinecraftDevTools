package me.m0dii.modules.scripting;

import net.minecraft.client.Minecraft;
import org.jetbrains.annotations.NotNull;

import java.util.LinkedHashMap;
import java.util.Map;

/** What a script can reach by name: the client, the player, the world, the options and the integrated server. */
public final class ScriptEnvironment {
    private ScriptEnvironment() {
    }

    public static @NotNull Map<String, Object> defaultContext() {
        Minecraft client = Minecraft.getInstance();
        Map<String, Object> context = new LinkedHashMap<>();
        context.put("client", client);
        context.put("source", client.player);
        context.put("player", client.player);
        context.put("world", client.level);
        context.put("options", client.options);
        context.put("server", client.getSingleplayerServer());
        return context;
    }
}
