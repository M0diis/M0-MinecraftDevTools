package me.m0dii.modules.worldedit;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;

import java.util.ArrayList;
import java.util.List;
import java.util.random.RandomGenerator;

/**
 * WorldEdit patterns: a single block ({@code stone}), or a weighted random mix
 * ({@code 50%stone,30%dirt,gravel}). Entries without a weight count as 1.
 * Block syntax (states, NBT) is delegated to a resolver so this class stays free of registries.
 */
final class WorldEditPatterns {
    private WorldEditPatterns() {
    }

    /** Turns one block spec such as {@code oak_stairs[facing=north]} into a target. */
    @FunctionalInterface
    interface BlockResolver {
        WorldEditBlockTarget resolve(String spec) throws CommandSyntaxException;
    }

    static WorldEditBlockTarget parse(String spec, BlockResolver resolver, RandomGenerator random) throws CommandSyntaxException {
        if (spec == null || spec.isBlank()) {
            throw new IllegalArgumentException("Empty pattern.");
        }
        List<String> parts = splitTopLevel(spec.trim(), ',');
        if (parts.size() == 1 && parseWeight(parts.get(0)) == null) {
            return resolver.resolve(parts.get(0));
        }
        List<WorldEditBlockTarget> targets = new ArrayList<>();
        List<Double> weights = new ArrayList<>();
        double total = 0;
        for (String part : parts) {
            double weight = 1;
            String block = part;
            double[] parsed = parseWeight(part);
            if (parsed != null) {
                weight = parsed[0];
                block = part.substring((int) parsed[1]);
            }
            if (weight <= 0) {
                throw new IllegalArgumentException("Pattern weights must be positive: " + part);
            }
            targets.add(resolver.resolve(block));
            weights.add(weight);
            total += weight;
        }
        return new Weighted(targets, weights, total, random);
    }

    /** Returns {weight, indexOfBlockStart} for a {@code 25%block} entry, or null when there is no prefix. */
    private static double[] parseWeight(String part) {
        int pct = part.indexOf('%');
        if (pct <= 0) {
            return null;
        }
        try {
            return new double[]{Double.parseDouble(part.substring(0, pct)), pct + 1};
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /** Splits on a separator that is not inside {@code []} or {@code {}} (block states and NBT). */
    static List<String> splitTopLevel(String text, char separator) {
        List<String> parts = new ArrayList<>();
        int depth = 0;
        int start = 0;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == '[' || c == '{' || c == '(') {
                depth++;
            } else if (c == ']' || c == '}' || c == ')') {
                depth--;
            } else if (c == separator && depth == 0) {
                parts.add(text.substring(start, i).trim());
                start = i + 1;
            }
        }
        parts.add(text.substring(start).trim());
        parts.removeIf(String::isEmpty);
        if (parts.isEmpty()) {
            throw new IllegalArgumentException("Empty pattern.");
        }
        return parts;
    }

    private record Weighted(List<WorldEditBlockTarget> targets, List<Double> weights, double total,
                            RandomGenerator random) implements WorldEditBlockTarget {
        WorldEditBlockTarget pick() {
            double roll = random.nextDouble() * total;
            for (int i = 0; i < targets.size(); i++) {
                roll -= weights.get(i);
                if (roll < 0) {
                    return targets.get(i);
                }
            }
            return targets.get(targets.size() - 1);
        }

        @Override
        public boolean apply(ServerLevel world, BlockPos pos) {
            return pick().apply(world, pos);
        }
    }
}
