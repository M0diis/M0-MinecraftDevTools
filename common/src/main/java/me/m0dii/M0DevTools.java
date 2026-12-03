package me.m0dii;

import me.m0dii.modules.tweaks.CreativeNoClip;
import me.m0dii.modules.metrics.MetricsServer;
import me.m0dii.modules.metrics.MetricsPayloads;
import me.m0dii.modules.getdata.GetDataSyncPayloads;
import me.m0dii.modules.getdata.GetDataSyncServer;
import me.m0dii.modules.hungertweaks.network.HungerTweaksSyncHandler;
import me.m0dii.modules.itemdata.ItemDataPayloads;
import me.m0dii.modules.itemdata.ItemDataSyncServer;
import me.m0dii.modules.mobai.MobAiDebugCommands;
import me.m0dii.modules.mobai.MobAiDebugPayloads;
import me.m0dii.modules.mobdrops.MobDropTrackerPayloads;
import me.m0dii.modules.mobdrops.MobDropTrackerServer;
import me.m0dii.modules.optin.RestrictedModuleOptInNetworking;
import me.m0dii.modules.utilitycommands.ConvenienceServerCommands;
import me.m0dii.modules.schematics.SchematicPasteServer;
import me.m0dii.modules.schematics.SchematicPayloads;
import me.m0dii.modules.worldedit.WorldEditSyncPayloads;
import me.m0dii.modules.worldedit.WorldEditSyncServer;
import me.m0dii.modules.xray.network.XrayOptInNetworking;
import me.m0dii.utils.ModConfig;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/** Shared (client and dedicated server) initialisation, called by each loader's entrypoint. */
public final class M0DevTools {
    public static final Logger LOGGER = LogManager.getLogger(M0DevToolsClient.MOD_ID);

    private M0DevTools() {
    }

    public static void init() {
        ModConfig.load();
        GetDataSyncPayloads.registerPayloadTypes();
        ItemDataPayloads.registerPayloadTypes();
        MobAiDebugPayloads.registerPayloadTypes();
        MobDropTrackerPayloads.registerPayloadTypes();
        HungerTweaksSyncHandler.registerPayloadTypes();
        XrayOptInNetworking.registerPayloadTypes();
        RestrictedModuleOptInNetworking.registerPayloadTypes();
        WorldEditSyncPayloads.registerPayloadTypes();
        SchematicPayloads.registerPayloadTypes();
        CreativeNoClip.registerPayloadTypes();
        MetricsPayloads.registerPayloadTypes();
        me.m0dii.modules.profiler.ProfilerPayloads.registerPayloadTypes();
        me.m0dii.modules.loot.LootPayloads.registerPayloadTypes();
        GetDataSyncServer.registerReceivers();
        ItemDataSyncServer.registerReceivers();
        XrayOptInNetworking.registerReceivers();
        RestrictedModuleOptInNetworking.registerReceivers();
        WorldEditSyncServer.registerReceivers();
        SchematicPasteServer.registerReceivers();
        CreativeNoClip.registerReceivers();
        MetricsServer.registerReceivers();
        me.m0dii.modules.profiler.ProfilerServer.register();
        me.m0dii.modules.loot.LootServer.register();
        MobAiDebugCommands.register();
        MobDropTrackerServer.register();
        ConvenienceServerCommands.register();
    }
}
