package me.m0dii.modules.selectorxray;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.StringJoiner;

/**
 * Turns one selector into a set of smaller selectors, one per condition. The game evaluates each of them, so the
 * explanation always agrees with vanilla (and with modded selector options): an entity fails a condition when the
 * probe for it does not find that entity.
 */
public final class SelectorProbes {

    /** {@code label} is what the player wrote; {@code selector} is what finds every entity passing it. */
    public record Probe(String label, String selector) {
    }

    private static final List<String> ORIGIN = List.of("x", "y", "z");
    private static final List<String> VOLUME = List.of("dx", "dy", "dz");
    private static final List<String> ORDERING = List.of("limit", "sort");

    private SelectorProbes() {
    }

    public static List<Probe> probes(SelectorText selector) {
        List<SelectorText.Option> origin = selector.options().stream().filter(o -> ORIGIN.contains(o.name())).toList();
        List<SelectorText.Option> volume = selector.options().stream().filter(o -> VOLUME.contains(o.name())).toList();
        List<Probe> probes = new ArrayList<>();
        switch (selector.variable()) {
            case 'a', 'p', 'r' -> {
                // @p and @r accept an explicit type, which then replaces "players only".
                if (selector.options().stream().noneMatch(o -> o.name().equals("type"))) {
                    probes.add(new Probe("is a player", build(origin, List.of(new SelectorText.Option("type", "minecraft:player")))));
                }
            }
            case 's' -> probes.add(new Probe("is the executor", "@s"));
            case 'n' -> {
                if (selector.options().stream().noneMatch(o -> o.name().equals("type"))) {
                    probes.add(new Probe("is the nearest entity", "@n"));
                }
            }
            default -> {
            }
        }
        if (!volume.isEmpty()) {
            probes.add(new Probe(join(volume), build(origin, volume)));
        }
        for (SelectorText.Option option : selector.options()) {
            if (ORIGIN.contains(option.name()) || VOLUME.contains(option.name()) || ORDERING.contains(option.name())) {
                continue;
            }
            probes.add(new Probe(option.toString(), build(origin, List.of(option))));
        }
        return probes;
    }

    /** For each candidate id, the labels of the probes that did not find it (empty when it passes all of them). */
    public static <K> Map<K, List<String>> failures(List<K> candidates, List<Probe> probes, List<? extends java.util.Set<K>> found) {
        Map<K, List<String>> result = new LinkedHashMap<>();
        for (K candidate : candidates) {
            List<String> failed = new ArrayList<>();
            for (int i = 0; i < probes.size(); i++) {
                if (!found.get(i).contains(candidate)) {
                    failed.add(probes.get(i).label());
                }
            }
            result.put(candidate, failed);
        }
        return result;
    }

    private static String build(List<SelectorText.Option> origin, List<SelectorText.Option> options) {
        StringJoiner joiner = new StringJoiner(",", "@e[", "]");
        origin.forEach(o -> joiner.add(o.toString()));
        options.forEach(o -> joiner.add(o.toString()));
        return joiner.toString();
    }

    private static String join(List<SelectorText.Option> options) {
        StringJoiner joiner = new StringJoiner(",");
        options.forEach(o -> joiner.add(o.toString()));
        return joiner.toString();
    }
}
