package me.m0dii.modules.worldedit;

import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Map;
import java.util.Random;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class WorldEditPatternMaskTest {
    @Test
    void singleBlockResolvesDirectly() throws Exception {
        WorldEditBlockTarget stone = (w, p) -> true;
        assertSame(stone, WorldEditPatterns.parse("stone", s -> stone, new Random(1)));
    }

    @Test
    void weightedPatternFollowsWeights() throws Exception {
        Map<String, Integer> hits = new HashMap<>();
        WorldEditBlockTarget target = WorldEditPatterns.parse("75%a[x=1,y=2],25%b", s -> (w, p) -> {
            hits.merge(s, 1, Integer::sum);
            return true;
        }, new Random(7));
        for (int i = 0; i < 4000; i++) {
            target.apply(null, BlockPos.ZERO);
        }
        assertEquals(Set.of("a[x=1,y=2]", "b"), hits.keySet());
        assertTrue(hits.get("a[x=1,y=2]") > 2800 && hits.get("a[x=1,y=2]") < 3200);
    }

    @Test
    void badWeightIsRejected() {
        assertThrows(IllegalArgumentException.class, () -> WorldEditPatterns.parse("0%a,b", s -> (w, p) -> true, new Random()));
    }

    private static WorldEditMasks.AtomResolver atoms() {
        // "x" matches positions with even x, "y" matches y >= 0.
        return a -> switch (a) {
            case "x" -> (w, p) -> p.getX() % 2 == 0;
            case "y" -> (w, p) -> p.getY() >= 0;
            default -> throw new IllegalArgumentException(a);
        };
    }

    @Test
    void unionIntersectionAndNegation() throws Exception {
        BlockPos p = new BlockPos(2, -1, 0);
        assertTrue(WorldEditMasks.parse("x,y", atoms(), new Random()).test(null, p));
        assertFalse(WorldEditMasks.parse("x&y", atoms(), new Random()).test(null, p));
        assertTrue(WorldEditMasks.parse("!y", atoms(), new Random()).test(null, p));
    }

    @Test
    void aboveAndBelowLookAtNeighbours() throws Exception {
        // ">x": the block below must match x.
        assertTrue(WorldEditMasks.parse(">y", atoms(), new Random()).test(null, new BlockPos(0, 1, 0)));
        assertFalse(WorldEditMasks.parse("<!y", atoms(), new Random()).test(null, new BlockPos(0, 5, 0)));
    }

    @Test
    void randomMaskExtremes() throws Exception {
        assertFalse(WorldEditMasks.parse("%0", atoms(), new Random()).test(null, BlockPos.ZERO));
        assertTrue(WorldEditMasks.parse("%100", atoms(), new Random()).test(null, BlockPos.ZERO));
        assertThrows(IllegalArgumentException.class, () -> WorldEditMasks.parse("%101", atoms(), new Random()));
    }
}
