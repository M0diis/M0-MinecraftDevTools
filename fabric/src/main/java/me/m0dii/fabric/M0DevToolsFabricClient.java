package me.m0dii.fabric;

import bettercommandblockui.main.BetterCommandBlockUI;
import me.m0dii.M0DevToolsClient;
import net.fabricmc.api.ClientModInitializer;

public final class M0DevToolsFabricClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        FabricClientEvents.register();
        M0DevToolsClient.init();
        BetterCommandBlockUI.init();
    }
}
