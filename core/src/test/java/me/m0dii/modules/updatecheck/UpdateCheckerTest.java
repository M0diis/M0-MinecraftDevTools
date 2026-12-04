package me.m0dii.modules.updatecheck;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class UpdateCheckerTest {
    private static final String LIST = """
            [{"version_number":"j25-mc26.3-2.4.0-BETA","name":"M0-DevTools 2.4.0"},
             {"version_number":"j25-mc26.3-2.10.0-BETA","name":"M0-DevTools 2.10.0"},
             {"version_number":"j25-mc26.3-2.3.0-BETA","name":"M0-DevTools 2.3.0"}]""";

    @Test
    void parsesReleaseAfterMinecraftPart() {
        assertArrayEquals(new int[]{2, 4, 0}, UpdateChecker.parse("j25-mc26.3-2.4.0-BETA"));
        assertArrayEquals(new int[]{1, 2}, UpdateChecker.parse("j21-mc1.21.11-1.2.0-BETA".replace("1.2.0", "1.2")));
        assertNull(UpdateChecker.parse("unknown"));
    }

    @Test
    void picksHighestNumericallyNotFirstListed() {
        UpdateChecker.Release release = UpdateChecker.newest(LIST, "j25-mc26.3-2.4.0-BETA");
        assertNotNull(release);
        assertEquals("j25-mc26.3-2.10.0-BETA", release.versionNumber());
        assertEquals("https://modrinth.com/mod/m0-devtools/version/j25-mc26.3-2.10.0-BETA", release.url());
    }

    @Test
    void nothingWhenCurrentOrUnparsable() {
        assertNull(UpdateChecker.newest(LIST, "j25-mc26.3-2.10.0-BETA"));
        assertNull(UpdateChecker.newest(LIST, "unknown"));
    }
}
