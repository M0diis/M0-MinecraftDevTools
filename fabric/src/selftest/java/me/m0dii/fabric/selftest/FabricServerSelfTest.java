package me.m0dii.fabric.selftest;

import me.m0dii.selftest.ServerSelfTest;
import net.fabricmc.api.DedicatedServerModInitializer;

public final class FabricServerSelfTest implements DedicatedServerModInitializer {
    @Override
    public void onInitializeServer() {
        ServerSelfTest.start();
    }
}
