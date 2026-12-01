package me.m0dii.utils;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ModTextTest {
    @Test
    void highlightingNeverChangesTheText() {
        String message = "Usage: //set <block> [amount] or /draw, 1/2 done.";
        assertEquals("WorldEdit › " + message, ModText.line("WE", message).getString());
        assertEquals("Draw › ", ModText.line("Draw", "").getString());
    }

    @Test
    void problemsAreRecognisedByTheirStart() {
        assertTrue(ModText.isProblem("Invalid coordinates: x"));
        assertTrue(ModText.isProblem("Could not paste."));
        assertFalse(ModText.isProblem("No-clip is on."));
    }
}
