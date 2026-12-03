package me.m0dii.modules.worldedit;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;

import java.util.List;
import java.util.random.RandomGenerator;

/**
 * WorldEdit masks. Grammar:
 * <ul>
 *   <li>{@code a,b} - any of (union); {@code a&b} - all of (intersection)</li>
 *   <li>{@code !m} - not; {@code >m} - the block below matches m; {@code <m} - the block above matches m</li>
 *   <li>{@code %25} - a random 25% of positions</li>
 *   <li>anything else is an atom (block spec, {@code #existing}, {@code #solid}, ...) resolved by the caller</li>
 * </ul>
 */
final class WorldEditMasks {
    private WorldEditMasks() {
    }

    @FunctionalInterface
    interface Mask {
        boolean test(ServerLevel world, BlockPos pos);

        default Mask negate() {
            return (world, pos) -> !test(world, pos);
        }
    }

    @FunctionalInterface
    interface AtomResolver {
        Mask resolve(String atom) throws CommandSyntaxException;
    }

    static final Mask ALL = (world, pos) -> true;

    static Mask parse(String spec, AtomResolver atoms, RandomGenerator random) throws CommandSyntaxException {
        if (spec == null || spec.isBlank()) {
            throw new IllegalArgumentException("Empty mask.");
        }
        String text = spec.trim();
        if (text.startsWith("(") && closesAtEnd(text)) {
            return parse(text.substring(1, text.length() - 1), atoms, random);
        }
        List<String> union = WorldEditPatterns.splitTopLevel(text, ',');
        if (union.size() > 1) {
            Mask[] parts = new Mask[union.size()];
            for (int i = 0; i < parts.length; i++) {
                parts[i] = parse(union.get(i), atoms, random);
            }
            return (world, pos) -> {
                for (Mask part : parts) {
                    if (part.test(world, pos)) {
                        return true;
                    }
                }
                return false;
            };
        }
        List<String> intersection = WorldEditPatterns.splitTopLevel(text, '&');
        if (intersection.size() > 1) {
            Mask[] parts = new Mask[intersection.size()];
            for (int i = 0; i < parts.length; i++) {
                parts[i] = parse(intersection.get(i), atoms, random);
            }
            return (world, pos) -> {
                for (Mask part : parts) {
                    if (!part.test(world, pos)) {
                        return false;
                    }
                }
                return true;
            };
        }
        if (text.startsWith("!")) {
            return parse(text.substring(1), atoms, random).negate();
        }
        if (text.startsWith(">")) {
            Mask inner = parse(text.substring(1), atoms, random);
            return (world, pos) -> inner.test(world, pos.below());
        }
        if (text.startsWith("<")) {
            Mask inner = parse(text.substring(1), atoms, random);
            return (world, pos) -> inner.test(world, pos.above());
        }
        if (text.startsWith("%")) {
            double percent;
            try {
                percent = Double.parseDouble(text.substring(1));
            } catch (NumberFormatException e) {
                throw new IllegalArgumentException("Bad random mask: " + text);
            }
            if (percent < 0 || percent > 100) {
                throw new IllegalArgumentException("Random mask must be 0-100: " + text);
            }
            return (world, pos) -> random.nextDouble() * 100 < percent;
        }
        return atoms.resolve(text);
    }

    /** True when the opening bracket at index 0 is closed by the last character. */
    private static boolean closesAtEnd(String text) {
        int depth = 0;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == '(') depth++;
            if (c == ')' && --depth == 0) {
                return i == text.length() - 1;
            }
        }
        return false;
    }
}
