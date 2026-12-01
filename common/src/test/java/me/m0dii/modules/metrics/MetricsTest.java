package me.m0dii.modules.metrics;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MetricsTest {
    private static final List<MetricsPayloads.MobCap> CAPS = List.of(
            new MetricsPayloads.MobCap("monster", 23, 70),
            new MetricsPayloads.MobCap("creature", 4, 10),
            new MetricsPayloads.MobCap("ambient", 0, 0));

    @Test
    void mobCapTokens() {
        assertEquals("monster 23/70, creature 4/10", Metrics.mobCap("", CAPS));
        assertEquals("23/70", Metrics.mobCap(".monster", CAPS));
        assertEquals("4", Metrics.mobCap(".creature.count", CAPS));
        assertEquals("10", Metrics.mobCap(".creature.max", CAPS));
        assertEquals("?", Metrics.mobCap(".nothing", CAPS));
        assertEquals("?", Metrics.mobCap(".monster", null));
        assertNull(Metrics.mobCap("s", CAPS));
    }

    @Test
    void tickRateFollowsGameTime() {
        TickRateEstimate estimate = new TickRateEstimate();
        assertTrue(estimate.ticksPerSecond() < 0);
        estimate.add(100, 1000);
        estimate.add(120, 3000);
        assertEquals(10.0, estimate.ticksPerSecond());
        // Another world starts over.
        estimate.add(5, 4000);
        assertTrue(estimate.ticksPerSecond() < 0);
    }
}
