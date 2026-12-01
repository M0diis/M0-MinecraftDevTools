package me.m0dii.neoforge;

import me.m0dii.M0DevTools;
import me.m0dii.neoforge.platform.NeoForgeNetworkService;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.loading.FMLEnvironment;

@Mod(M0DevToolsNeoForge.MOD_ID)
public final class M0DevToolsNeoForge {
    /**
     * NeoForge mod ids cannot contain hyphens. Resource, payload and config names keep the "m0-dev-tools" namespace
     * so that assets, settings files and client/server networking are the same on every loader.
     */
    public static final String MOD_ID = "m0_dev_tools";

    public M0DevToolsNeoForge(IEventBus modBus, ModContainer container) {
        NeoForgeEvents.register();
        M0DevTools.init();
        // Kept in one entrypoint so that client initialisation always follows the common one.
        if (FMLEnvironment.getDist() == Dist.CLIENT) {
            M0DevToolsNeoForgeClient.init(modBus, container);
        }
        modBus.addListener(NeoForgeNetworkService::onRegisterPayloads);
    }
}
