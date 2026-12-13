package me.m0dii;

import me.m0dii.modules.seed.SeedExtractorModule;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;

/** The seed extractor against a world whose seed is known: the hashed seed has to confirm exactly that seed. */
public final class SeedExtractorTest implements FabricClientGameTest {
    @Override
    public void runTest(ClientGameTestContext context) {
        if (System.getenv("M0DEV_GAMETESTS") == null || !GameTestFilter.enabled("seedextractor")) {
            return;
        }
        try (TestSingleplayerContext singleplayer = context.worldBuilder()
                .setUseConsistentSettings(false)
                .adjustSettings(settings -> settings.setSeed("1234567890123"))
                .create()) {
            singleplayer.getConnection().waitForChunksRender();
            long seed = context.computeOnClient(client -> client.getSingleplayerServer().overworld().getSeed());
            SeedExtractorModule module = SeedExtractorModule.INSTANCE;
            context.runOnClient(client -> module.setEnabled(true));
            boolean hashed = context.computeOnClient(client -> SeedExtractorModule.hashedSeed().isPresent());
            String own = context.computeOnClient(client -> module.get());
            String structure = context.computeOnClient(client -> module.completeStructureSeed(seed & ((1L << 48) - 1)));
            String right = context.computeOnClient(client -> module.tryCandidate(Long.toString(seed)));
            String wrong = context.computeOnClient(client -> module.tryCandidate("42"));
            long t0 = System.nanoTime();
            long sink = 0;
            for (long i = 0; i < 2_000_000L; i++) {
                sink ^= net.minecraft.world.level.biome.BiomeManager.obfuscateSeed(i);
            }
            System.out.println("[SeedExtractor] hash rate " + (long) (2_000_000L / ((System.nanoTime() - t0) / 1e9)) + "/s per thread " + (sink == 1 ? "" : ""));
            System.out.println("[SeedExtractor] seed=" + seed + " hashed=" + hashed);
            System.out.println("[SeedExtractor] get: " + own);
            System.out.println("[SeedExtractor] structure: " + structure);
            System.out.println("[SeedExtractor] right: " + right);
            System.out.println("[SeedExtractor] wrong: " + wrong);
            boolean commands = context.computeOnClient(client -> {
                var root = client.getConnection().getCommands().getRoot();
                var node = root.getChild("seedextractor");
                return node != null && node.getChild("passive") != null && node.getChild("structure") != null;
            });
            System.out.println("[SeedExtractor] commands registered: " + commands);
            if (!commands) {
                throw new AssertionError("/seedextractor is not registered");
            }
            if (!hashed || !structure.contains(Long.toString(seed)) || !right.contains("confirmed") || !wrong.contains("does not match")) {
                throw new AssertionError("The seed extractor did not confirm the seed correctly");
            }
        }
    }
}
