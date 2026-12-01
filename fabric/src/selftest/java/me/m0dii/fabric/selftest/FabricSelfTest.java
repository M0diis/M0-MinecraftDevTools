package me.m0dii.fabric.selftest;

import me.m0dii.selftest.DebugMap;
import me.m0dii.selftest.SelfTest;
import net.fabricmc.api.ClientModInitializer;

public final class FabricSelfTest implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        if (Boolean.getBoolean("m0dev.debugmap")) {
            DebugMap.start();
        } else {
            SelfTest.start();
        }
    }
}
