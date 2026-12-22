package me.m0dii.gui.theme;

import me.m0dii.utils.ModConfig;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MotionTest {
    private long now = 1_000_000_000L;

    MotionTest() {
        Motion.clock = () -> now;
        ModConfig.uiAnimations = true;
    }

    @AfterEach
    void restore() {
        Motion.clock = System::nanoTime;
        ModConfig.uiAnimations = true;
    }

    private void wait(int millis) {
        now += millis * 1_000_000L;
    }

    @Test
    void startsAtTheTargetThenGlidesToTheNextOne() {
        Object key = new Object();
        assertEquals(0, Motion.to(key, 0, Motion.FAST));
        wait(16);
        float first = Motion.to(key, 1, Motion.FAST);
        assertTrue(first > 0 && first < 1);
        for (int i = 0; i < 40; i++) {
            wait(16);
            Motion.to(key, 1, Motion.FAST);
        }
        assertEquals(1, Motion.to(key, 1, Motion.FAST));
    }

    @Test
    void partsOfOneOwnerMoveOnTheirOwn() {
        Object owner = new Object();
        Motion.to(owner, "a", 0, Motion.FAST);
        Motion.to(owner, "b", 5, Motion.FAST);
        wait(16);
        assertTrue(Motion.to(owner, "a", 1, Motion.FAST) < 1);
        assertEquals(5, Motion.to(owner, "b", 5, Motion.FAST));
    }

    @Test
    void jumpsAfterAPauseAndWhenTurnedOff() {
        Object key = new Object();
        Motion.to(key, 0, Motion.FAST);
        wait(1000);
        assertEquals(1, Motion.to(key, 1, Motion.FAST));
        ModConfig.uiAnimations = false;
        wait(16);
        assertEquals(0, Motion.to(key, 0, Motion.FAST));
        assertEquals(1, Motion.enter(new Object(), 1));
    }

    @Test
    void somethingThatComesBackAppearsAgain() {
        Object owner = new Object();
        assertEquals(0, Motion.appear(owner, "tab", 0.2f));
        for (int i = 0; i < 20; i++) {
            wait(16);
            Motion.appear(owner, "tab", 0.2f);
        }
        assertEquals(1, Motion.appear(owner, "tab", 0.2f));
        wait(500);
        assertEquals(0, Motion.appear(owner, "tab", 0.2f));
    }

    @Test
    void anEntranceRunsOnce() {
        Object key = new Object();
        assertEquals(0, Motion.enter(key, 0.2f));
        wait(100);
        assertTrue(Motion.enter(key, 0.2f) > 0.5f);
        wait(200);
        assertEquals(1, Motion.enter(key, 0.2f));
    }
}
