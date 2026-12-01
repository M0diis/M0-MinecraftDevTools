package me.m0dii.modules.diagnostics;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** The text behind {@code /m0info}: what a bug report needs, and why a server-side feature may be unavailable. */
public final class DiagnosticsReport {
    private DiagnosticsReport() {
    }

    /**
     * @param versions       label to version, in display order
     * @param scriptEngines  language to whether its engine is present
     * @param serverFeatures feature to whether the current server offers it; empty when not in a world
     */
    public static List<String> lines(Map<String, String> versions,
                                     Map<String, Boolean> scriptEngines,
                                     Map<String, Boolean> serverFeatures) {
        List<String> lines = new ArrayList<>();
        lines.add("M0-Dev-Tools diagnostics");
        versions.forEach((label, version) -> lines.add(label + ": " + version));
        lines.add("Script engines: " + describe(scriptEngines, "missing"));
        lines.add("Server features: " + (serverFeatures.isEmpty()
                ? "join a world to check"
                : describe(serverFeatures, "unavailable")));
        return lines;
    }

    private static String describe(Map<String, Boolean> entries, String negative) {
        return String.join(", ", entries.entrySet().stream()
                .map(entry -> entry.getKey() + (entry.getValue() ? " ok" : " " + negative))
                .toList());
    }
}
