package me.m0dii.modules.pickup;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class PickupTextTest {
    @Test
    void wordsTheRow() {
        assertEquals("+3 Stone", PickupText.line("Stone", 3, -1, true, false));
        assertEquals("Stone x3 (40)", PickupText.line("Stone", 3, 40, true, true));
        assertEquals("+3", PickupText.line("", 3, -1, true, false));
        assertEquals("x3", PickupText.line("", 3, -1, true, true));
        assertEquals("Stone", PickupText.line("Stone", 3, -1, false, false));
    }

    @Test
    void rowsArriveAndLeave() {
        assertEquals(0.0f, PickupText.visibility(0, 0, 4000));
        assertEquals(1.0f, PickupText.visibility(1000, 1000, 4000));
        assertEquals(0.5f, PickupText.visibility(5000, 3700, 4000));
        assertEquals(0.0f, PickupText.visibility(5000, 4000, 4000));
    }
}
