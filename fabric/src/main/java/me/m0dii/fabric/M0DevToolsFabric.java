package me.m0dii.fabric;

import me.m0dii.M0DevTools;
import net.fabricmc.api.ModInitializer;

public final class M0DevToolsFabric implements ModInitializer {
    @Override
    public void onInitialize() {
        FabricEvents.register();
        M0DevTools.init();
    }
}
