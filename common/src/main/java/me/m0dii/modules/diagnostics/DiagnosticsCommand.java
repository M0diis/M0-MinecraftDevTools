package me.m0dii.modules.diagnostics;

import me.m0dii.modules.getdata.GetDataSyncPayloads;
import me.m0dii.modules.itemdata.ItemDataPayloads;
import me.m0dii.modules.optin.RestrictedModuleOptInNetworking;
import me.m0dii.modules.scripting.KotlinAddon;
import me.m0dii.modules.worldedit.WorldEditSyncPayloads;
import me.m0dii.modules.xray.network.XrayOptInNetworking;
import me.m0dii.platform.Platform;
import me.m0dii.platform.command.ClientCommandRegistrationCallback;
import me.m0dii.platform.command.ClientCommandSource;
import me.m0dii.platform.command.ClientCommands;
import me.m0dii.platform.network.ClientPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.SharedConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** {@code /m0info}: prints versions, script engine and server feature availability, with a copy button. */
public final class DiagnosticsCommand {
    private DiagnosticsCommand() {
    }

    public static void register() {
        ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) ->
                dispatcher.register(ClientCommands.literal("m0info").executes(context -> show(context.getSource()))));
    }

    private static int show(ClientCommandSource source) {
        List<String> lines = DiagnosticsReport.lines(versions(), scriptEngines(), serverFeatures(source.getClient()));
        lines.forEach(line -> source.sendFeedback(Component.literal(line)));
        String report = String.join("\n", lines);
        source.sendFeedback(Component.literal("[Copy report]").withStyle(style -> style
                .withColor(ChatFormatting.AQUA)
                .withClickEvent(new ClickEvent.CopyToClipboard(report))
                .withHoverEvent(new HoverEvent.ShowText(Component.literal("Copy to clipboard")))));
        return 1;
    }

    private static Map<String, String> versions() {
        Map<String, String> versions = new LinkedHashMap<>();
        versions.put("Mod", Platform.modVersion());
        versions.put("Minecraft", SharedConstants.getCurrentVersion().name());
        versions.put(Platform.loaderName(), Platform.loaderVersion());
        versions.put("Java", System.getProperty("java.version", "unknown"));
        versions.put("OS", System.getProperty("os.name", "unknown"));
        return versions;
    }

    private static Map<String, Boolean> scriptEngines() {
        Map<String, Boolean> engines = new LinkedHashMap<>();
        engines.put("Groovy", isPresent("groovy.lang.GroovyShell"));
        engines.put("JavaScript", isPresent("org.mozilla.javascript.Context"));
        engines.put("Kotlin", KotlinAddon.isInstalled());
        return engines;
    }

    private static boolean isPresent(String className) {
        try {
            Class.forName(className, false, DiagnosticsCommand.class.getClassLoader());
            return true;
        } catch (ClassNotFoundException | LinkageError e) {
            return false;
        }
    }

    private static Map<String, Boolean> serverFeatures(Minecraft client) {
        Map<String, Boolean> features = new LinkedHashMap<>();
        if (client.getConnection() == null) {
            return features;
        }
        put(features, "block data", GetDataSyncPayloads.BlockNbtRequestPayload.ID);
        put(features, "item data", ItemDataPayloads.ItemStackRequestPayload.ID);
        put(features, "WorldEdit", WorldEditSyncPayloads.EditRequestPayload.ID);
        put(features, "X-Ray", XrayOptInNetworking.XrayOptInProbePayload.ID);
        put(features, "reach", RestrictedModuleOptInNetworking.ReachOptInProbePayload.ID);
        put(features, "instant break", RestrictedModuleOptInNetworking.InstantBreakOptInProbePayload.ID);
        put(features, "freecam", RestrictedModuleOptInNetworking.FreecamOptInProbePayload.ID);
        put(features, "entity radar", RestrictedModuleOptInNetworking.EntityRadarOptInProbePayload.ID);
        return features;
    }

    private static void put(Map<String, Boolean> features, String name, CustomPacketPayload.Type<?> channel) {
        features.put(name, ClientPlayNetworking.canSend(channel));
    }
}
