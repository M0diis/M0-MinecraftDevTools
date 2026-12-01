package me.m0dii.modules.diagnostics;

import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

class DiagnosticsReportTest {

    private static <V> Map<String, V> ordered(String first, V firstValue, String second, V secondValue) {
        Map<String, V> map = new LinkedHashMap<>();
        map.put(first, firstValue);
        map.put(second, secondValue);
        return map;
    }

    @Test
    void listsVersionsEnginesAndServerFeatures() {
        List<String> lines = DiagnosticsReport.lines(
                ordered("Mod", "2.2.0", "NeoForge", "26.3.0.118"),
                ordered("Groovy", true, "Kotlin", false),
                ordered("WorldEdit", true, "X-Ray", false));

        assertEquals(List.of(
                "M0-Dev-Tools diagnostics",
                "Mod: 2.2.0",
                "NeoForge: 26.3.0.118",
                "Script engines: Groovy ok, Kotlin missing",
                "Server features: WorldEdit ok, X-Ray unavailable"), lines);
    }

    @Test
    void saysWhenThereIsNoServerToCheck() {
        List<String> lines = DiagnosticsReport.lines(Map.of(), ordered("Groovy", true, "Kotlin", true), Map.of());

        assertEquals("Server features: join a world to check", lines.getLast());
    }
}
