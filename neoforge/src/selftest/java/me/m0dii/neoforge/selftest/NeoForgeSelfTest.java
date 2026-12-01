package me.m0dii.neoforge.selftest;

import me.m0dii.selftest.DebugMap;
import me.m0dii.selftest.SelfTest;
import me.m0dii.selftest.ServerSelfTest;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.loading.FMLEnvironment;

@Mod("m0dev_selftest")
public final class NeoForgeSelfTest {
    public NeoForgeSelfTest() {
        if (FMLEnvironment.getDist() == Dist.CLIENT && Boolean.getBoolean("m0dev.debugmap")) {
            DebugMap.start();
        } else if (FMLEnvironment.getDist() == Dist.CLIENT) {
            SelfTest.start();
        } else {
            ServerSelfTest.start();
        }
    }
}
