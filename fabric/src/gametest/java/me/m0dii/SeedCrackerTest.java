package me.m0dii;

import me.m0dii.modules.map.SeedScanProbe;
import me.m0dii.modules.seed.SeedExtractorModule;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;

import java.util.Comparator;
import java.util.List;

/**
 * The passive seed cracker against a real world: visits the structures that depend on the seed, and checks that the
 * search finds the seed from what the client was sent.
 */
public final class SeedCrackerTest implements FabricClientGameTest {
    @Override
    public void runTest(ClientGameTestContext context) {
        if (System.getenv("M0DEV_GAMETESTS") == null || !GameTestFilter.enabled("seedcracker")) {
            return;
        }
        try (TestSingleplayerContext singleplayer = context.worldBuilder()
                .setUseConsistentSettings(false)
                .adjustSettings(settings -> {
                    settings.setSeed("20261209");
                    settings.setGenerateStructures(true);
                    settings.setAllowCommands(true);
                })
                .create()) {
            singleplayer.getConnection().waitForChunksRender();
            long seed = context.computeOnClient(client -> client.getSingleplayerServer().overworld().getSeed());
            context.runOnClient(client -> SeedScanProbe.start());
            int ticks = 0;
            while (!context.computeOnClient(client -> SeedScanProbe.step(260)) && ticks++ < 1200) {
                context.waitTick();
            }
            List<SeedScanProbe.Spot> spots = context.computeOnClient(client -> SeedScanProbe.spots());
            spots = spots.stream()
                    .sorted(Comparator.comparingDouble(spot -> Math.hypot(spot.x(), spot.z())))
                    .limit(9)
                    .toList();
            System.out.println("[Cracker] seed " + seed + ", structures to visit: " + spots);
            singleplayer.getServer().runCommand("gamemode spectator @p");
            context.runOnClient(client -> SeedExtractorModule.INSTANCE.setEnabled(true));
            for (SeedScanProbe.Spot spot : spots) {
                singleplayer.getServer().runCommand("tp @p " + spot.x() + " 110 " + spot.z());
                context.waitTicks(100);
                System.out.println("[Cracker] at " + spot + ": "
                        + context.computeOnClient(client -> SeedExtractorModule.INSTANCE.passiveStatus()));
            }
            // The search runs in the background; give it time.
            for (int i = 0; i < 120; i++) {
                context.waitTicks(20);
                SeedExtractorModule.Result result = context.computeOnClient(client -> SeedExtractorModule.INSTANCE.lastResult());
                if (result != null) {
                    System.out.println("[Cracker] found " + result);
                    if (result.seed() != seed) {
                        throw new AssertionError("The cracker found " + result.seed() + " instead of " + seed);
                    }
                    return;
                }
                if (i % 10 == 0) {
                    System.out.println("[Cracker] waiting: " + context.computeOnClient(client -> SeedExtractorModule.INSTANCE.passiveStatus()));
                }
            }
            throw new AssertionError("The cracker did not find the seed " + seed + ": "
                    + context.computeOnClient(client -> SeedExtractorModule.INSTANCE.passiveStatus()));
        }
    }
}
