package me.m0dii.neoforge;

import bettercommandblockui.main.BetterCommandBlockUI;
import me.m0dii.M0DevToolsClient;
import me.m0dii.modules.macros.gui.MacroWorkbenchScreen;
import me.m0dii.neoforge.platform.NeoForgeClientNetworkService;
import me.m0dii.neoforge.platform.NeoForgeClientService;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.gui.IConfigScreenFactory;

/** Only loaded on the physical client. */
final class M0DevToolsNeoForgeClient {
    private static boolean initialized;

    private M0DevToolsNeoForgeClient() {
    }

    static void init(IEventBus modBus, ModContainer container) {
        NeoForgeClientEvents.register();

        modBus.addListener((RegisterKeyMappingsEvent event) -> {
            initClient();
            NeoForgeClientService.onRegisterKeyMappings(event);
        });
        modBus.addListener(NeoForgeClientService::onRegisterGuiLayers);
        modBus.addListener(NeoForgeClientService::onRegisterTooltipComponents);
        modBus.addListener(NeoForgeClientNetworkService::onRegisterClientPayloadHandlers);

        container.registerExtensionPoint(IConfigScreenFactory.class,
                (mod, parent) -> MacroWorkbenchScreen.create(parent, MacroWorkbenchScreen.Tab.CONFIGURATION));
    }

    /**
     * NeoForge constructs mods before the {@code Minecraft} instance exists, while the shared client code expects it
     * (as it does at Fabric's client entrypoint). The key mapping event is the first one posted from inside the
     * {@code Minecraft} constructor, and comes before every other registration the shared code queues.
     */
    private static void initClient() {
        if (initialized) {
            return;
        }
        initialized = true;
        M0DevToolsClient.init();
        BetterCommandBlockUI.init();
    }
}
