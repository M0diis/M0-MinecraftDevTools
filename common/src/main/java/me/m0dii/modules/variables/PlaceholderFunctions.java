package me.m0dii.modules.variables;

import me.m0dii.modules.macros.ChatPlaceholders;
import me.m0dii.modules.macros.MacroPlaceholders;
import net.minecraft.client.Minecraft;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Random;

/**
 * Functions usable inside a placeholder, written like {@code {round(player.x,1)}}. An argument that names a
 * placeholder ({@code player.x}) is replaced by its value; anything else is used as written.
 */
public final class PlaceholderFunctions {
    private static final Random RANDOM = new Random();

    /** Name, example and what it does; drives the docs and the suggestions. */
    public record Doc(String name, String example, String text) {
    }

    public static final List<Doc> DOCS = List.of(
            new Doc("round", "round(player.x,1)", "round to N decimals"),
            new Doc("floor", "floor(player.y)", "round down"),
            new Doc("ceil", "ceil(player.y)", "round up"),
            new Doc("abs", "abs(player.vy)", "absolute value"),
            new Doc("min", "min(hp,10)", "smaller number"),
            new Doc("max", "max(hp,10)", "larger number"),
            new Doc("calc", "calc(hp/max_hp*100)", "arithmetic with + - * / % and parentheses; names are placeholders"),
            new Doc("pad", "pad(var.count,3,0)", "pad on the left to a length with a character"),
            new Doc("len", "len(player.name)", "text length"),
            new Doc("substr", "substr(player.name,0,3)", "part of a text: start, length"),
            new Doc("replace", "replace(world.dimension,minecraft:,)", "replace text: from, to"),
            new Doc("default", "default(var.x,none)", "the value, or the fallback when it is empty"),
            new Doc("if", "if(hp<10,LOW,ok)", "condition ==, !=, <, <=, >, >=, contains; then; else"),
            new Doc("time", "time(HH:mm:ss)", "real-world time in a pattern (yyyy MM dd HH mm ss)"),
            new Doc("pick", "pick(a,b,c)", "a random one of the values"),
            new Doc("join", "join(-,a,b,c)", "join the values with a separator"));

    private PlaceholderFunctions() {
    }

    public static boolean isFunction(@NotNull String name) {
        for (Doc d : DOCS) {
            if (d.name().equals(name)) {
                return true;
            }
        }
        return false;
    }

    /** Evaluates {@code name(args)}; null when {@code token} is not a function call. */
    public static @Nullable String evaluate(@NotNull String token) {
        int open = token.indexOf('(');
        if (open <= 0 || !token.endsWith(")")) {
            return null;
        }
        String name = token.substring(0, open).trim().toLowerCase(Locale.ROOT);
        if (!isFunction(name)) {
            return null;
        }
        String inside = token.substring(open + 1, token.length() - 1);
        List<String> raw = split(inside);
        try {
            return switch (name) {
                case "round" -> {
                    double v = num(raw, 0);
                    int digits = (int) Math.clamp((long) num(raw, 1, 0.0), 0L, 10L);
                    double scale = Math.pow(10, digits);
                    yield UserVariables.format(Math.round(v * scale) / scale);
                }
                case "floor" -> UserVariables.format(Math.floor(num(raw, 0)));
                case "ceil" -> UserVariables.format(Math.ceil(num(raw, 0)));
                case "abs" -> UserVariables.format(Math.abs(num(raw, 0)));
                case "min" -> UserVariables.format(Math.min(num(raw, 0), num(raw, 1)));
                case "max" -> UserVariables.format(Math.max(num(raw, 0), num(raw, 1)));
                case "calc" -> UserVariables.format(calc(inside));
                case "pad" -> pad(operand(raw, 0), (int) num(raw, 1, 0.0), raw.size() > 2 && !raw.get(2).isEmpty() ? raw.get(2).charAt(0) : ' ');
                case "len" -> Integer.toString(operand(raw, 0).length());
                case "substr" -> {
                    String text = operand(raw, 0);
                    int start = (int) Math.clamp((long) num(raw, 1, 0.0), 0L, text.length());
                    int len = raw.size() > 2 ? (int) Math.clamp((long) num(raw, 2, text.length()), 0L, text.length() - start) : text.length() - start;
                    yield text.substring(start, start + len);
                }
                case "replace" -> operand(raw, 0).replace(literal(raw, 1), literal(raw, 2));
                case "default" -> {
                    String v = operand(raw, 0);
                    yield v.isBlank() ? literal(raw, 1) : v;
                }
                case "if" -> condition(raw.isEmpty() ? "" : raw.get(0)) ? operand(raw, 1) : operand(raw, 2);
                case "time" -> ZonedDateTime.now().format(DateTimeFormatter.ofPattern(inside.isBlank() ? "HH:mm:ss" : inside.trim(), Locale.ENGLISH));
                case "pick" -> raw.isEmpty() ? "" : operand(raw, RANDOM.nextInt(raw.size()));
                case "join" -> {
                    String sep = literal(raw, 0);
                    List<String> parts = new ArrayList<>();
                    for (int i = 1; i < raw.size(); i++) {
                        parts.add(operand(raw, i));
                    }
                    yield String.join(sep, parts);
                }
                default -> null;
            };
        } catch (RuntimeException e) {
            return "";
        }
    }

    // ---- helpers ----------------------------------------------------------------------------------------------

    private static List<String> split(String inside) {
        List<String> out = new ArrayList<>();
        int depth = 0;
        StringBuilder current = new StringBuilder();
        for (char c : inside.toCharArray()) {
            if (c == '(') {
                depth++;
            } else if (c == ')') {
                depth--;
            }
            if (c == ',' && depth == 0) {
                out.add(current.toString().trim());
                current.setLength(0);
            } else {
                current.append(c);
            }
        }
        out.add(current.toString().trim());
        return out;
    }

    private static String literal(List<String> args, int i) {
        return i < args.size() ? args.get(i) : "";
    }

    /** A placeholder name becomes its value; other text is used as written. */
    private static String operand(List<String> args, int i) {
        return resolve(literal(args, i));
    }

    static String resolve(String text) {
        String t = text.trim();
        if (t.isEmpty()) {
            return "";
        }
        Minecraft client = Minecraft.getInstance();
        String value = MacroPlaceholders.resolve(client, t);
        if (value != null) {
            return value;
        }
        // A real placeholder without a value right now is empty; anything else is literal text.
        return client != null && client.player != null && ChatPlaceholders.isKnown(t) ? "" : t;
    }

    private static double num(List<String> args, int i) {
        return Double.parseDouble(operand(args, i).trim());
    }

    private static double num(List<String> args, int i, double fallback) {
        if (i >= args.size()) {
            return fallback;
        }
        try {
            return Double.parseDouble(operand(args, i).trim());
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    private static String pad(String text, int length, char with) {
        StringBuilder sb = new StringBuilder();
        for (int i = text.length(); i < length; i++) {
            sb.append(with);
        }
        return sb.append(text).toString();
    }

    private static boolean condition(String expr) {
        for (String op : new String[]{"==", "!=", "<=", ">=", "<", ">", " contains "}) {
            int at = expr.indexOf(op);
            if (at > 0) {
                String left = resolve(expr.substring(0, at));
                String right = resolve(expr.substring(at + op.length()));
                if (op.equals(" contains ")) {
                    return left.toLowerCase(Locale.ROOT).contains(right.toLowerCase(Locale.ROOT));
                }
                Double a = parse(left);
                Double b = parse(right);
                if (a != null && b != null) {
                    return switch (op) {
                        case "==" -> a.equals(b);
                        case "!=" -> !a.equals(b);
                        case "<=" -> a <= b;
                        case ">=" -> a >= b;
                        case "<" -> a < b;
                        default -> a > b;
                    };
                }
                return switch (op) {
                    case "==" -> left.equalsIgnoreCase(right);
                    case "!=" -> !left.equalsIgnoreCase(right);
                    default -> false;
                };
            }
        }
        return UserVariables.truthy(resolve(expr));
    }

    private static Double parse(String s) {
        try {
            return Double.parseDouble(s.trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    // ---- calc: recursive descent over numbers, names and + - * / % ( ) ------------------------------------

    private static double calc(String expr) {
        return new Object() {
            int pos;

            double eval() {
                double v = sum();
                skip();
                if (pos < expr.length()) {
                    throw new IllegalArgumentException("unexpected " + expr.charAt(pos));
                }
                return v;
            }

            void skip() {
                while (pos < expr.length() && expr.charAt(pos) == ' ') {
                    pos++;
                }
            }

            double sum() {
                double v = product();
                while (true) {
                    skip();
                    if (pos < expr.length() && (expr.charAt(pos) == '+' || expr.charAt(pos) == '-')) {
                        char op = expr.charAt(pos++);
                        double r = product();
                        v = op == '+' ? v + r : v - r;
                    } else {
                        return v;
                    }
                }
            }

            double product() {
                double v = unary();
                while (true) {
                    skip();
                    if (pos < expr.length() && "*/%".indexOf(expr.charAt(pos)) >= 0) {
                        char op = expr.charAt(pos++);
                        double r = unary();
                        v = op == '*' ? v * r : op == '/' ? (r == 0 ? 0 : v / r) : (r == 0 ? 0 : v % r);
                    } else {
                        return v;
                    }
                }
            }

            double unary() {
                skip();
                if (pos < expr.length() && expr.charAt(pos) == '-') {
                    pos++;
                    return -unary();
                }
                if (pos < expr.length() && expr.charAt(pos) == '(') {
                    pos++;
                    double v = sum();
                    skip();
                    if (pos < expr.length() && expr.charAt(pos) == ')') {
                        pos++;
                    }
                    return v;
                }
                int start = pos;
                while (pos < expr.length() && "+-*/%() ".indexOf(expr.charAt(pos)) < 0) {
                    pos++;
                }
                String atom = expr.substring(start, pos);
                Double direct = parse(atom);
                if (direct != null) {
                    return direct;
                }
                Double resolved = parse(resolve(atom));
                return resolved == null ? 0.0D : resolved;
            }
        }.eval();
    }

}
