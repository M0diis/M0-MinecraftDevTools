package me.m0dii.modules.profiler;

import io.netty.buffer.Unpooled;
import net.minecraft.SharedConstants;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.server.Bootstrap;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TickProfilerTest {
    private static final long MS = 1_000_000L;

    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    private static void ticks(TickProfiler profiler, int count, long tickNanos) {
        for (int i = 0; i < count; i++) {
            profiler.endTick(tickNanos);
        }
    }

    @Test
    void anEmptyProfilerReportsNothing() {
        assertEquals(0, new TickProfiler(5).report(10, 5).ticks());
    }

    @Test
    void timeIsAttributedToTheTypeThatSpentIt() {
        TickProfiler profiler = new TickProfiler(5);
        for (int tick = 0; tick < 10; tick++) {
            profiler.recordEntity("minecraft:zombie", 1, 0, 64, 0, 2 * MS);
            profiler.recordEntity("minecraft:zombie", 2, 40, 64, 40, 2 * MS);
            profiler.recordEntity("minecraft:cow", 3, 0, 64, 0, MS / 2);
            profiler.recordBlockEntity("minecraft:hopper", 5, 70, 5, MS);
            profiler.endTick(10 * MS);
        }
        TickProfiler.Report report = profiler.report(10, 5);
        assertEquals(10, report.ticks());
        assertEquals(10.0, report.avgTickMs(), 1e-9);
        assertEquals(10.0, report.worstTickMs(), 1e-9);
        assertEquals("minecraft:zombie", report.entityTypes().get(0).key());
        assertEquals(20, report.entityTypes().get(0).count());
        // Two zombies at 2 ms each, every tick.
        assertEquals(4.0, report.entityTypes().get(0).msPerTick(report.ticks()), 1e-9);
        assertEquals(0.5, report.entityTypes().get(1).msPerTick(report.ticks()), 1e-9);
        assertEquals(1.0, report.blockEntityTypes().get(0).msPerTick(report.ticks()), 1e-9);
        assertEquals(5.5, report.trackedMsPerTick(), 1e-9);
    }

    @Test
    void chunksGroupByTheChunkTheSampleIsIn() {
        TickProfiler profiler = new TickProfiler(5);
        profiler.recordEntity("minecraft:zombie", 1, 17, 64, -1, 3 * MS);
        profiler.recordEntity("minecraft:cow", 2, 31, 64, -16, MS);
        profiler.recordBlockEntity("minecraft:chest", 0, 64, 0, 2 * MS);
        profiler.endTick(MS);
        List<TickProfiler.ChunkEntry> chunks = profiler.report(10, 5).chunks();
        // Block 17 is in chunk 1, block -1 in chunk -1; block -16 is still in chunk -1.
        assertEquals(1, chunks.get(0).chunkX());
        assertEquals(-1, chunks.get(0).chunkZ());
        assertEquals(4 * MS, chunks.get(0).totalNanos());
        assertEquals(0, chunks.get(1).chunkX());
        assertEquals(0, chunks.get(1).chunkZ());
        assertEquals(2, chunks.size());
    }

    @Test
    void singleInstancesAreToldApartAndEntityIdsDoNotClashWithPositions() {
        TickProfiler profiler = new TickProfiler(5);
        // Entity id 0 and a block entity at 0,0,0 would collide if both lived in one map under the same key.
        profiler.recordEntity("minecraft:zombie", 0, 0, 0, 0, MS);
        profiler.recordBlockEntity("minecraft:chest", 0, 0, 0, 3 * MS);
        profiler.recordEntity("minecraft:zombie", 0, 0, 0, 0, MS);
        profiler.endTick(MS);
        List<TickProfiler.InstanceEntry> instances = profiler.report(10, 5).instances();
        assertEquals(2, instances.size());
        assertEquals(TickProfiler.Kind.BLOCK_ENTITY, instances.get(0).kind());
        assertEquals(3 * MS, instances.get(0).totalNanos());
        assertEquals(TickProfiler.Kind.ENTITY, instances.get(1).kind());
        assertEquals(2 * MS, instances.get(1).totalNanos());
        assertEquals(2, instances.get(1).count());
    }

    @Test
    void negativeCoordinatesGiveDistinctBlockEntityInstances() {
        TickProfiler profiler = new TickProfiler(5);
        profiler.recordBlockEntity("minecraft:chest", -5, 64, -5, MS);
        profiler.recordBlockEntity("minecraft:chest", 5, 64, 5, MS);
        profiler.recordBlockEntity("minecraft:chest", -5, 64, 5, MS);
        profiler.recordBlockEntity("minecraft:chest", 5, -60, -5, MS);
        profiler.endTick(MS);
        assertEquals(4, profiler.report(10, 5).instances().size());
    }

    @Test
    void theWindowSlidesAndOldBucketsFallOut() {
        TickProfiler profiler = new TickProfiler(3);
        // Four seconds in a three-bucket ring: the first one must be gone.
        for (int second = 0; second < 4; second++) {
            profiler.recordEntity(second == 0 ? "minecraft:old" : "minecraft:new", 1, 0, 0, 0, MS);
            ticks(profiler, TickProfiler.BUCKET_TICKS, MS);
        }
        TickProfiler.Report report = profiler.report(10, 3);
        assertTrue(report.entityTypes().stream().noneMatch(entry -> entry.key().equals("minecraft:old")));
        assertEquals(2, report.entityTypes().get(0).count());
        // The fresh bucket is empty (a bucket closes on its twentieth tick), so only three seconds count.
        assertEquals(2 * TickProfiler.BUCKET_TICKS, report.ticks());
    }

    @Test
    void aShorterWindowIgnoresOlderBuckets() {
        TickProfiler profiler = new TickProfiler(10);
        profiler.recordEntity("minecraft:old", 1, 0, 0, 0, MS);
        ticks(profiler, TickProfiler.BUCKET_TICKS, MS);
        profiler.recordEntity("minecraft:new", 2, 0, 0, 0, MS);
        ticks(profiler, TickProfiler.BUCKET_TICKS, MS);
        TickProfiler.Report recent = profiler.report(10, 2);
        // The current bucket is empty and the one before it holds "new".
        assertEquals(1, recent.entityTypes().size());
        assertEquals("minecraft:new", recent.entityTypes().get(0).key());
        assertEquals(2, profiler.report(10, 10).entityTypes().size());
    }

    @Test
    void rowsAreCutToTheRequestedCount() {
        TickProfiler profiler = new TickProfiler(5);
        for (int i = 0; i < 30; i++) {
            profiler.recordEntity("test:type" + i, i, i * 16, 0, 0, (i + 1) * MS);
        }
        profiler.endTick(MS);
        TickProfiler.Report report = profiler.report(5, 5);
        assertEquals(5, report.entityTypes().size());
        assertEquals("test:type29", report.entityTypes().get(0).key());
        assertEquals(5, report.chunks().size());
        assertEquals(5, report.instances().size());
    }

    @Test
    void closedBucketsKeepOnlyTheirHeaviestInstances() {
        TickProfiler profiler = new TickProfiler(5);
        int many = TickProfiler.KEEP_CLOSED * 3;
        for (int i = 0; i < many; i++) {
            profiler.recordEntity("minecraft:zombie", i, i, 0, 0, (i + 1) * 1000L);
        }
        ticks(profiler, TickProfiler.BUCKET_TICKS, MS);
        TickProfiler.Report report = profiler.report(1000, 5);
        assertEquals(TickProfiler.KEEP_CLOSED, report.instances().size());
        // The cheapest were dropped from the per-instance list, but the type total stays exact.
        assertEquals((long) many * (many + 1) / 2 * 1000L, report.entityTypes().get(0).totalNanos());
        assertEquals((long) many * 1000L, report.instances().get(0).totalNanos());
    }

    @Test
    void levelTimesAreReportedPerDimension() {
        TickProfiler profiler = new TickProfiler(5);
        profiler.recordLevel("minecraft:overworld", 8 * MS);
        profiler.recordLevel("minecraft:the_nether", 2 * MS);
        profiler.endTick(10 * MS);
        List<TickProfiler.Entry> levels = profiler.report(10, 5).levels();
        assertEquals("minecraft:overworld", levels.get(0).key());
        assertEquals(8.0, levels.get(0).msPerTick(1), 1e-9);
    }

    @Test
    void clearForgetsEverything() {
        TickProfiler profiler = new TickProfiler(5);
        profiler.recordEntity("minecraft:zombie", 1, 0, 0, 0, MS);
        profiler.endTick(MS);
        profiler.clear();
        assertEquals(0, profiler.report(10, 5).ticks());
    }

    @Test
    void theReportSurvivesTheNetwork() {
        TickProfiler profiler = new TickProfiler(5);
        profiler.recordEntity("minecraft:zombie", 7, -33, 12, 100, 3 * MS);
        profiler.recordBlockEntity("minecraft:hopper", 1, 2, 3, MS);
        profiler.recordLevel("minecraft:overworld", 4 * MS);
        profiler.endTick(5 * MS);
        TickProfiler.Report sent = profiler.report(10, 5);

        RegistryFriendlyByteBuf buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), RegistryAccess.EMPTY);
        ProfilerPayloads.ReportPayload.CODEC.encode(buf, new ProfilerPayloads.ReportPayload(sent));
        TickProfiler.Report received = ProfilerPayloads.ReportPayload.CODEC.decode(buf).report();

        assertEquals(sent, received);
        assertEquals(0, buf.readableBytes());
        assertNotNull(received.instances().get(0).kind());
    }

    @Test
    void theSubscribePayloadSurvivesTheNetwork() {
        RegistryFriendlyByteBuf buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), RegistryAccess.EMPTY);
        ProfilerPayloads.SubscribePayload.CODEC.encode(buf, new ProfilerPayloads.SubscribePayload(true));
        assertTrue(ProfilerPayloads.SubscribePayload.CODEC.decode(buf).subscribe());
    }

    @Test
    void textReportNamesTheHeaviestThingsFirst() {
        TickProfiler profiler = new TickProfiler(5);
        profiler.recordEntity("minecraft:zombie", 1, 16, 64, 16, 4 * MS);
        profiler.recordBlockEntity("minecraft:hopper", 1, 2, 3, MS);
        profiler.endTick(10 * MS);
        List<String> lines = ProfilerFormat.lines("Server", profiler.report(10, 5), 10);
        String text = String.join("\n", lines);
        assertTrue(text.startsWith("Server over 1 ticks: 10.00 ms/tick"), text);
        assertTrue(text.contains("zombie"), text);
        assertTrue(text.contains("hopper"), text);
        assertTrue(text.contains("chunk 1, 1 (16, 16)"), text);
        assertTrue(lines.get(1).contains("50%"), lines.get(1));
    }

    @Test
    void anEmptyReportSaysSo() {
        assertEquals(List.of("Server: no samples yet."), ProfilerFormat.lines("Server", TickProfiler.Report.EMPTY, 5));
        assertTrue(ProfilerFormat.overlay("Server", TickProfiler.Report.EMPTY, 5).isEmpty());
    }

    @Test
    void theOverlayColoursTheHeaderByLoad() {
        assertEquals(ProfilerFormat.Level.OK, ProfilerFormat.load(10));
        assertEquals(ProfilerFormat.Level.WARN, ProfilerFormat.load(35));
        assertEquals(ProfilerFormat.Level.BAD, ProfilerFormat.load(55));
        TickProfiler profiler = new TickProfiler(5);
        profiler.recordEntity("minecraft:zombie", 1, 0, 0, 0, MS);
        profiler.endTick(55 * MS);
        ProfilerFormat.OverlayLine header = ProfilerFormat.overlay("Server", profiler.report(10, 5), 3).get(0);
        assertEquals(ProfilerFormat.Level.BAD, header.level());
        assertTrue(header.text().contains("TPS"), header.text());
        // The client has no tick rate of its own to report.
        assertTrue(!ProfilerFormat.overlay("Client", profiler.report(10, 5), 3).get(0).text().contains("TPS"));
    }

    @Test
    void namespacesAreShortenedOnlyForVanilla() {
        assertEquals("zombie", TickProfiler.shortName("minecraft:zombie"));
        assertEquals("create:mixer", TickProfiler.shortName("create:mixer"));
        assertEquals("?", TickProfiler.shortName(null));
    }
}
