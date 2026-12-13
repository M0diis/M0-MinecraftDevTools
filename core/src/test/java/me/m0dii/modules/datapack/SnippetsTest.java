package me.m0dii.modules.datapack;

import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SnippetsTest {
    private static Snippets.Snippet named(String title) {
        return Snippets.all().stream().filter(s -> s.title().startsWith(title)).findFirst().orElseThrow();
    }

    @Test
    void secondsBecomeTicks() {
        String text = named("Run every X seconds (from a tick function)")
                .expand(Map.of("seconds", "2.5", "function", "a:b", "objective", "t"));
        assertTrue(text.contains("matches 50.. run function a:b"), text);
        assertTrue(text.contains("scoreboard players add #every t 1"), text);
    }

    @Test
    void wholeSecondsKeepNoDecimal() {
        assertEquals("schedule function a:b 5s replace\n",
                named("Run once after X").expand(Map.of("seconds", "5.0", "function", "a:b")));
    }

    @Test
    void badSecondsAreRejected() {
        assertThrows(IllegalArgumentException.class, () -> named("Run once after X").expand(Map.of("seconds", "soon", "function", "a:b")));
        assertThrows(IllegalArgumentException.class, () -> named("Run once after X").expand(Map.of("seconds", "0", "function", "a:b")));
    }

    @Test
    void cooldownCommentKeepsScoreBraces() {
        String text = named("Per-player cooldown").expand(Map.of("seconds", "3", "objective", "cd"));
        assertTrue(text.contains("@a[scores={cd=1..}]"), text);
    }
}
