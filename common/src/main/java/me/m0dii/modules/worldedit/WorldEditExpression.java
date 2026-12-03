package me.m0dii.modules.worldedit;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;

/**
 * A small WorldEdit-style expression language for {@code //generate}, {@code //deform} and {@code //calc}.
 * Statements are separated by {@code ;} and the value of the last one is the result. Supports
 * {@code + - * / % ^}, comparisons, {@code && || !}, {@code ?:}, assignment ({@code = += -= *= /=}),
 * constants ({@code pi e true false}) and the usual math functions.
 */
public final class WorldEditExpression {
    private interface Node {
        double eval(double[] vars);
    }

    private final Node root;
    private final Map<String, Integer> slots;
    private final double[] vars;

    private WorldEditExpression(Node root, Map<String, Integer> slots) {
        this.root = root;
        this.slots = slots;
        this.vars = new double[slots.size()];
    }

    /** Compiles {@code text}; {@code variables} are the names the caller will set (in this order). */
    public static WorldEditExpression compile(String text, List<String> variables) {
        Parser parser = new Parser(text, variables);
        return new WorldEditExpression(parser.parseProgram(), parser.slots);
    }

    public static double evaluate(String text) {
        return compile(text, List.of()).eval();
    }

    public void set(String name, double value) {
        Integer slot = slots.get(name);
        if (slot != null) {
            vars[slot] = value;
        }
    }

    public double get(String name) {
        Integer slot = slots.get(name);
        return slot == null ? 0 : vars[slot];
    }

    public double eval() {
        return root.eval(vars);
    }

    private static final class Parser {
        private final String text;
        private final Map<String, Integer> slots = new HashMap<>();
        private final Random random = new Random();
        private int pos;

        Parser(String text, List<String> variables) {
            this.text = text == null ? "" : text;
            for (String variable : variables) {
                slots.put(variable, slots.size());
            }
        }

        Node parseProgram() {
            List<Node> statements = new ArrayList<>();
            do {
                skip();
                if (pos < text.length() && text.charAt(pos) != ';') {
                    statements.add(parseStatement());
                }
                skip();
            } while (accept(';'));
            skip();
            if (pos < text.length()) {
                throw error("Unexpected '" + text.charAt(pos) + "'");
            }
            if (statements.isEmpty()) {
                throw error("Empty expression");
            }
            return vars -> {
                double result = 0;
                for (Node statement : statements) {
                    result = statement.eval(vars);
                }
                return result;
            };
        }

        private Node parseStatement() {
            int start = pos;
            String ident = readIdent();
            if (ident != null) {
                skip();
                for (String op : new String[]{"+=", "-=", "*=", "/="}) {
                    if (text.startsWith(op, pos)) {
                        pos += 2;
                        return assign(ident, op.charAt(0), parseExpr());
                    }
                }
                if (pos < text.length() && text.charAt(pos) == '=' && !text.startsWith("==", pos)) {
                    pos++;
                    return assign(ident, '=', parseExpr());
                }
            }
            pos = start;
            return parseExpr();
        }

        private Node assign(String name, char op, Node value) {
            int slot = slots.computeIfAbsent(name, key -> slots.size());
            return vars -> {
                double rhs = value.eval(vars);
                double current = vars[slot];
                double result = switch (op) {
                    case '+' -> current + rhs;
                    case '-' -> current - rhs;
                    case '*' -> current * rhs;
                    case '/' -> current / rhs;
                    default -> rhs;
                };
                vars[slot] = result;
                return result;
            };
        }

        private Node parseExpr() {
            Node condition = parseOr();
            skip();
            if (accept('?')) {
                Node yes = parseExpr();
                skip();
                expect(':');
                Node no = parseExpr();
                return vars -> condition.eval(vars) != 0 ? yes.eval(vars) : no.eval(vars);
            }
            return condition;
        }

        private Node parseOr() {
            Node left = parseAnd();
            while (true) {
                skip();
                if (text.startsWith("||", pos)) {
                    pos += 2;
                    Node a = left;
                    Node b = parseAnd();
                    left = vars -> a.eval(vars) != 0 || b.eval(vars) != 0 ? 1 : 0;
                } else {
                    return left;
                }
            }
        }

        private Node parseAnd() {
            Node left = parseCompare();
            while (true) {
                skip();
                if (text.startsWith("&&", pos)) {
                    pos += 2;
                    Node a = left;
                    Node b = parseCompare();
                    left = vars -> a.eval(vars) != 0 && b.eval(vars) != 0 ? 1 : 0;
                } else {
                    return left;
                }
            }
        }

        private Node parseCompare() {
            Node left = parseAdd();
            skip();
            for (String op : new String[]{"<=", ">=", "==", "!=", "<", ">"}) {
                if (text.startsWith(op, pos)) {
                    pos += op.length();
                    Node a = left;
                    Node b = parseAdd();
                    return vars -> {
                        double x = a.eval(vars);
                        double y = b.eval(vars);
                        boolean result = switch (op) {
                            case "<=" -> x <= y;
                            case ">=" -> x >= y;
                            case "==" -> x == y;
                            case "!=" -> x != y;
                            case "<" -> x < y;
                            default -> x > y;
                        };
                        return result ? 1 : 0;
                    };
                }
            }
            return left;
        }

        private Node parseAdd() {
            Node left = parseMul();
            while (true) {
                skip();
                char c = peek();
                if (c == '+' || c == '-') {
                    if (text.startsWith("+=", pos) || text.startsWith("-=", pos)) {
                        return left;
                    }
                    pos++;
                    Node a = left;
                    Node b = parseMul();
                    left = c == '+' ? vars -> a.eval(vars) + b.eval(vars) : vars -> a.eval(vars) - b.eval(vars);
                } else {
                    return left;
                }
            }
        }

        private Node parseMul() {
            Node left = parseUnary();
            while (true) {
                skip();
                char c = peek();
                if ((c == '*' || c == '/' || c == '%') && !text.startsWith("*=", pos) && !text.startsWith("/=", pos)) {
                    pos++;
                    Node a = left;
                    Node b = parseUnary();
                    left = switch (c) {
                        case '*' -> vars -> a.eval(vars) * b.eval(vars);
                        case '/' -> vars -> a.eval(vars) / b.eval(vars);
                        default -> vars -> a.eval(vars) % b.eval(vars);
                    };
                } else {
                    return left;
                }
            }
        }

        private Node parseUnary() {
            skip();
            char c = peek();
            if (c == '-') {
                pos++;
                Node inner = parseUnary();
                return vars -> -inner.eval(vars);
            }
            if (c == '+') {
                pos++;
                return parseUnary();
            }
            if (c == '!' && !text.startsWith("!=", pos)) {
                pos++;
                Node inner = parseUnary();
                return vars -> inner.eval(vars) == 0 ? 1 : 0;
            }
            return parsePower();
        }

        private Node parsePower() {
            Node base = parseAtom();
            skip();
            if (accept('^')) {
                Node exponent = parseUnary();
                return vars -> Math.pow(base.eval(vars), exponent.eval(vars));
            }
            return base;
        }

        private Node parseAtom() {
            skip();
            char c = peek();
            if (c == '(') {
                pos++;
                Node inner = parseExpr();
                skip();
                expect(')');
                return inner;
            }
            if (Character.isDigit(c) || c == '.') {
                int start = pos;
                while (pos < text.length() && (Character.isDigit(text.charAt(pos)) || text.charAt(pos) == '.')) {
                    pos++;
                }
                double value;
                try {
                    value = Double.parseDouble(text.substring(start, pos));
                } catch (NumberFormatException e) {
                    throw error("Bad number '" + text.substring(start, pos) + "'");
                }
                return vars -> value;
            }
            String ident = readIdent();
            if (ident == null) {
                throw error(pos >= text.length() ? "Unexpected end" : "Unexpected '" + c + "'");
            }
            skip();
            if (peek() == '(') {
                pos++;
                List<Node> args = new ArrayList<>();
                skip();
                if (!accept(')')) {
                    do {
                        args.add(parseExpr());
                        skip();
                    } while (accept(','));
                    expect(')');
                }
                return function(ident.toLowerCase(Locale.ROOT), args);
            }
            switch (ident.toLowerCase(Locale.ROOT)) {
                case "pi" -> {
                    return vars -> Math.PI;
                }
                case "e" -> {
                    if (!slots.containsKey(ident)) {
                        return vars -> Math.E;
                    }
                }
                case "true" -> {
                    return vars -> 1;
                }
                case "false" -> {
                    return vars -> 0;
                }
                default -> {
                }
            }
            Integer slot = slots.get(ident);
            if (slot == null) {
                throw error("Unknown variable '" + ident + "'");
            }
            return vars -> vars[slot];
        }

        private Node function(String name, List<Node> args) {
            int n = args.size();
            Node a = n > 0 ? args.get(0) : vars -> 0;
            Node b = n > 1 ? args.get(1) : vars -> 0;
            Node c = n > 2 ? args.get(2) : vars -> 0;
            return switch (name) {
                case "sin" -> need(n, 1, vars -> Math.sin(a.eval(vars)));
                case "cos" -> need(n, 1, vars -> Math.cos(a.eval(vars)));
                case "tan" -> need(n, 1, vars -> Math.tan(a.eval(vars)));
                case "asin" -> need(n, 1, vars -> Math.asin(a.eval(vars)));
                case "acos" -> need(n, 1, vars -> Math.acos(a.eval(vars)));
                case "atan" -> need(n, 1, vars -> Math.atan(a.eval(vars)));
                case "atan2" -> need(n, 2, vars -> Math.atan2(a.eval(vars), b.eval(vars)));
                case "sinh" -> need(n, 1, vars -> Math.sinh(a.eval(vars)));
                case "cosh" -> need(n, 1, vars -> Math.cosh(a.eval(vars)));
                case "tanh" -> need(n, 1, vars -> Math.tanh(a.eval(vars)));
                case "abs" -> need(n, 1, vars -> Math.abs(a.eval(vars)));
                case "sqrt" -> need(n, 1, vars -> Math.sqrt(a.eval(vars)));
                case "cbrt" -> need(n, 1, vars -> Math.cbrt(a.eval(vars)));
                case "exp" -> need(n, 1, vars -> Math.exp(a.eval(vars)));
                case "ln", "log" -> need(n, 1, vars -> Math.log(a.eval(vars)));
                case "log10" -> need(n, 1, vars -> Math.log10(a.eval(vars)));
                case "floor" -> need(n, 1, vars -> Math.floor(a.eval(vars)));
                case "ceil" -> need(n, 1, vars -> Math.ceil(a.eval(vars)));
                case "round" -> need(n, 1, vars -> Math.round(a.eval(vars)));
                case "sign" -> need(n, 1, vars -> Math.signum(a.eval(vars)));
                case "rad" -> need(n, 1, vars -> Math.toRadians(a.eval(vars)));
                case "deg" -> need(n, 1, vars -> Math.toDegrees(a.eval(vars)));
                case "pow" -> need(n, 2, vars -> Math.pow(a.eval(vars), b.eval(vars)));
                case "min" -> need(n, 2, vars -> Math.min(a.eval(vars), b.eval(vars)));
                case "max" -> need(n, 2, vars -> Math.max(a.eval(vars), b.eval(vars)));
                case "hypot" -> need(n, 2, vars -> Math.hypot(a.eval(vars), b.eval(vars)));
                case "clamp" -> need(n, 3, vars -> Math.max(b.eval(vars), Math.min(c.eval(vars), a.eval(vars))));
                case "lerp" -> need(n, 3, vars -> a.eval(vars) + (b.eval(vars) - a.eval(vars)) * c.eval(vars));
                case "rand", "random" -> vars -> random.nextDouble();
                default -> throw error("Unknown function '" + name + "'");
            };
        }

        private Node need(int actual, int expected, Node node) {
            if (actual != expected) {
                throw error("Expected " + expected + " argument(s), got " + actual);
            }
            return node;
        }

        private String readIdent() {
            skip();
            if (pos >= text.length() || !(Character.isLetter(text.charAt(pos)) || text.charAt(pos) == '_')) {
                return null;
            }
            int start = pos;
            while (pos < text.length() && (Character.isLetterOrDigit(text.charAt(pos)) || text.charAt(pos) == '_')) {
                pos++;
            }
            return text.substring(start, pos);
        }

        private char peek() {
            return pos < text.length() ? text.charAt(pos) : '\0';
        }

        private boolean accept(char c) {
            skip();
            if (peek() == c) {
                pos++;
                return true;
            }
            return false;
        }

        private void expect(char c) {
            if (!accept(c)) {
                throw error("Expected '" + c + "'");
            }
        }

        private void skip() {
            while (pos < text.length() && Character.isWhitespace(text.charAt(pos))) {
                pos++;
            }
        }

        private IllegalArgumentException error(String message) {
            return new IllegalArgumentException(message + " at " + pos + " in '" + text + "'");
        }
    }
}
