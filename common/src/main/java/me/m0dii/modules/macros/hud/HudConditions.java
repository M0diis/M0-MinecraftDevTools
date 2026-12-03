package me.m0dii.modules.macros.hud;

import me.m0dii.modules.macros.MacroPlaceholders;
import net.minecraft.client.Minecraft;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Evaluates the short rules used for visibility and animations, for example
 * {@code {client.fps} < 30 && {hand.id} contains pickaxe}. {@code &&} binds tighter than {@code ||}; a clause is
 * {@code left op right} with ==, !=, &lt;, &lt;=, &gt;, &gt;=, contains or !contains, or just a value that must be
 * non-empty and not false/0/none. Placeholders are expanded on each side separately.
 */
public final class HudConditions {
    private static final String[] OPERATORS = {"!contains", "contains", "==", "!=", "<=", ">=", "<", ">"};

    private HudConditions() {
    }

    /** An empty rule always holds. */
    public static boolean holds(String rule) {
        if (rule == null || rule.isBlank()) {
            return true;
        }
        Minecraft client = Minecraft.getInstance();
        for (String orPart : split(rule, "||")) {
            boolean all = true;
            for (String clause : split(orPart, "&&")) {
                if (!clause(client, clause.trim())) {
                    all = false;
                    break;
                }
            }
            if (all) {
                return true;
            }
        }
        return false;
    }

    private static boolean clause(Minecraft client, String text) {
        if (text.isEmpty()) {
            return true;
        }
        boolean negate = false;
        if (text.startsWith("!") && !text.startsWith("!=")) {
            negate = true;
            text = text.substring(1).trim();
        }
        boolean result = evaluate(client, text);
        return negate != result;
    }

    private static boolean evaluate(Minecraft client, String text) {
        int[] found = findOperator(text);
        if (found == null) {
            String value = expand(client, text).toLowerCase(Locale.ROOT);
            return !(value.isEmpty() || value.equals("false") || value.equals("0") || value.equals("none")
                    || value.equals("(none)"));
        }
        String op = OPERATORS[found[0]];
        String left = expand(client, text.substring(0, found[1]));
        String right = expand(client, text.substring(found[1] + op.length()));
        switch (op) {
            case "contains":
                return left.toLowerCase(Locale.ROOT).contains(right.toLowerCase(Locale.ROOT));
            case "!contains":
                return !left.toLowerCase(Locale.ROOT).contains(right.toLowerCase(Locale.ROOT));
            default:
                break;
        }
        Double a = number(left);
        Double b = number(right);
        if (a != null && b != null) {
            return switch (op) {
                case "==" -> Math.abs(a - b) < 1e-9;
                case "!=" -> Math.abs(a - b) >= 1e-9;
                case "<" -> a < b;
                case "<=" -> a <= b;
                case ">" -> a > b;
                default -> a >= b;
            };
        }
        int cmp = left.compareToIgnoreCase(right);
        return switch (op) {
            case "==" -> cmp == 0;
            case "!=" -> cmp != 0;
            case "<" -> cmp < 0;
            case "<=" -> cmp <= 0;
            case ">" -> cmp > 0;
            default -> cmp >= 0;
        };
    }

    private static String expand(Minecraft client, String raw) {
        String text = raw.trim();
        if (text.length() >= 2 && (text.startsWith("\"") && text.endsWith("\"")
                || text.startsWith("'") && text.endsWith("'"))) {
            text = text.substring(1, text.length() - 1);
        }
        String out = MacroPlaceholders.expand(client, text);
        return out == null ? "" : out.trim();
    }

    private static Double number(String text) {
        try {
            return Double.parseDouble(text.trim().replace(',', '.'));
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /** Index into OPERATORS and the position of the first operator outside braces, or null. */
    private static int[] findOperator(String text) {
        int depth = 0;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == '{') {
                depth++;
            } else if (c == '}') {
                depth = Math.max(0, depth - 1);
            } else if (depth == 0) {
                for (int k = 0; k < OPERATORS.length; k++) {
                    String op = OPERATORS[k];
                    if (!text.regionMatches(true, i, op, 0, op.length())) {
                        continue;
                    }
                    boolean word = Character.isLetter(op.charAt(op.length() - 1));
                    if (word && (i == 0 || !Character.isWhitespace(text.charAt(i - 1))
                            || i + op.length() >= text.length()
                            || !Character.isWhitespace(text.charAt(i + op.length())))) {
                        continue;
                    }
                    return new int[]{k, i};
                }
            }
        }
        return null;
    }

    private static List<String> split(String text, String separator) {
        List<String> parts = new ArrayList<>();
        int depth = 0;
        int start = 0;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == '{') {
                depth++;
            } else if (c == '}') {
                depth = Math.max(0, depth - 1);
            } else if (depth == 0 && text.startsWith(separator, i)) {
                parts.add(text.substring(start, i));
                start = i + separator.length();
                i += separator.length() - 1;
            }
        }
        parts.add(text.substring(start));
        return parts;
    }
}
