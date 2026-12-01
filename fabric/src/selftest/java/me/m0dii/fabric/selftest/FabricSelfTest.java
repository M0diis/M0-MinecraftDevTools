package me.m0dii.fabric.selftest;

import me.m0dii.selftest.SelfTest;
import net.fabricmc.api.ClientModInitializer;

public final class FabricSelfTest implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        SelfTest.start();
    }
}
