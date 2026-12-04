package me.m0dii.modules.macros.hud;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class HudShapeInfoTest {
    @Test
    void knowsWhichSettingsEachShapeHas() {
        assertTrue(HudShapeInfo.usesRadius("rounded_rect"));
        assertTrue(HudShapeInfo.usesRadius(null));
        assertFalse(HudShapeInfo.usesRadius("circle"));
        assertTrue(HudShapeInfo.usesPoints("STAR"));
        assertTrue(HudShapeInfo.usesPoints("polygon"));
        assertFalse(HudShapeInfo.usesPoints("triangle"));
        assertTrue(HudShapeInfo.usesRotation("heart"));
        assertFalse(HudShapeInfo.usesRotation("rect"));
    }

    @Test
    void everyListedShapeIsKnown() {
        for (String type : HudShapeInfo.TYPES) {
            assertEquals(type, HudShapeInfo.normalize(type));
        }
    }

    @Test
    void lerpBlendsEveryChannelAndClampsTheFraction() {
        assertEquals(0xFF808080, HudShapeInfo.lerp(0xFF000000 | 0x000000, 0xFFFFFFFF, 0.5f) | 0xFF000000);
        assertEquals(0xFF0000FF, HudShapeInfo.lerp(0xFF0000FF, 0xFFFF0000, -1f));
        assertEquals(0xFFFF0000, HudShapeInfo.lerp(0xFF0000FF, 0xFFFF0000, 2f));
        assertEquals(0x80000000, HudShapeInfo.lerp(0xFF000000, 0x00000000, 0.5f));
    }

    @Test
    void roundedInsetIsZeroInTheMiddleAndGrowsTowardTheCorner() {
        assertEquals(0, HudShapeInfo.roundedInset(10, 40, 0));
        assertEquals(0, HudShapeInfo.roundedInset(20, 40, 6));
        int corner = HudShapeInfo.roundedInset(0, 40, 6);
        int next = HudShapeInfo.roundedInset(2, 40, 6);
        assertTrue(corner > next && next >= 0, corner + " vs " + next);
        assertEquals(corner, HudShapeInfo.roundedInset(39, 40, 6));
    }
}
