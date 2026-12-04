package me.m0dii.modules.scripting;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class KotlinAddonTest {

    @Test
    void asksAtMostOncePerMinute() {
        long start = 1_000_000L;

        assertTrue(KotlinAddon.claimPrompt(start));
        assertFalse(KotlinAddon.claimPrompt(start + 59_999));
        assertTrue(KotlinAddon.claimPrompt(start + 60_000));
    }
}
