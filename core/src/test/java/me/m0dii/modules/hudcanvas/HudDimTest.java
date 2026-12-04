package me.m0dii.modules.hudcanvas;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class HudDimTest {
    @AfterEach
    void reset() {
        HudDim.setOpenScreenKinds(() -> 0);
    }

    @Test
    void fullOpacityNeverDims() {
        HudDim.setOpenScreenKinds(() -> 0);
        assertEquals(1f, HudDim.resolve(100, 0));
    }

    @Test
    void dimsWhenNoMatchingScreenIsOpen() {
        HudDim.setOpenScreenKinds(() -> 0);
        assertEquals(0.5f, HudDim.resolve(50, HudDim.CHAT));
        HudDim.setOpenScreenKinds(() -> HudDim.ANY_SCREEN | HudDim.INVENTORY);
        assertEquals(0.5f, HudDim.resolve(50, HudDim.CHAT));
    }

    @Test
    void staysFullWhenAnUndimmedScreenIsOpen() {
        HudDim.setOpenScreenKinds(() -> HudDim.ANY_SCREEN | HudDim.CHAT);
        assertEquals(1f, HudDim.resolve(50, HudDim.CHAT));
        assertEquals(1f, HudDim.resolve(50, HudDim.ANY_SCREEN));
        assertEquals(0.5f, HudDim.resolve(50, HudDim.INVENTORY));
        assertEquals(0.5f, HudDim.resolve(50, 0));
    }

    @Test
    void opacityIsClamped() {
        assertEquals(0f, HudDim.resolve(-20, 0));
    }

    @Test
    void scopesNestAndRestore() {
        float outer = HudDim.begin(50, 0);
        assertEquals(0.5f, HudDim.factor());
        float inner = HudDim.begin(50, 0);
        assertEquals(0.25f, HudDim.factor(), 1e-6f);
        HudDim.end(inner);
        assertEquals(0.5f, HudDim.factor());
        HudDim.end(outer);
        assertEquals(1f, HudDim.factor());
    }

    @Test
    void appliesTheFactorToAlphaAndTreatsZeroAlphaTextAsOpaque() {
        float previous = HudDim.begin(50, 0);
        try {
            assertEquals(0x80FF0000, HudDim.apply(0xFFFF0000, false));
            assertEquals(0x80FF0000, HudDim.apply(0x00FF0000, true));
            assertEquals(0x00FF0000, HudDim.apply(0x00FF0000, false));
        } finally {
            HudDim.end(previous);
        }
        assertEquals(0xFFFF0000, HudDim.apply(0xFFFF0000, false));
    }
}
