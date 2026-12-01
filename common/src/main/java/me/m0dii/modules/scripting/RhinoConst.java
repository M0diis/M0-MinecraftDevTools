package me.m0dii.modules.scripting;

/**
 * Turns {@code const} declarations into {@code let} before Rhino sees them.
 * <p>
 * Rhino mishandles {@code const} in two ways that ordinary scripts run into: a {@code const} inside a loop silently
 * keeps its first value, and {@code for (const item of items)} is a syntax error. Rhino's {@code let} does both
 * correctly. The only thing lost is protection against reassignment, which Rhino did not report anyway.
 * <p>
 * Only real declarations are touched, never the word inside strings, template text, comments, regular expressions or
 * property names. The replacement has the same length, so error positions stay accurate.
 */
final class RhinoConst {
    private static final String KEYWORD = "const";
    private static final String REPLACEMENT = "let  ";

    /** After these words a slash starts a regular expression rather than a division. */
    private static final java.util.Set<String> BEFORE_EXPRESSION = java.util.Set.of(
            "return", "typeof", "instanceof", "in", "of", "new", "delete", "void", "throw", "case", "do", "else",
            "yield");

    private final String source;
    private final StringBuilder result;
    private int position;

    private RhinoConst(String source) {
        this.source = source;
        this.result = new StringBuilder(source);
    }

    static String toLet(String source) {
        if (source == null || !source.contains(KEYWORD)) {
            return source;
        }
        RhinoConst rewriter = new RhinoConst(source);
        rewriter.code(false);
        return rewriter.result.toString();
    }

    /** Scans code; inside a template substitution it returns at the brace that closes the substitution. */
    private void code(boolean inSubstitution) {
        int braces = 0;
        boolean slashStartsRegex = true;
        char previous = 0;
        while (position < source.length()) {
            char current = source.charAt(position);
            if (Character.isWhitespace(current)) {
                position++;
                continue;
            }
            if (skipComment()) {
                continue;
            }
            if (current == '"' || current == '\'') {
                quoted(current);
                slashStartsRegex = false;
            } else if (current == '`') {
                template();
                slashStartsRegex = false;
            } else if (current == '/' && slashStartsRegex) {
                regex();
                slashStartsRegex = false;
            } else if (Character.isJavaIdentifierStart(current)) {
                int start = position;
                while (position < source.length() && Character.isJavaIdentifierPart(source.charAt(position))) {
                    position++;
                }
                String word = source.substring(start, position);
                if (word.equals(KEYWORD) && previous != '.' && startsBinding(position)) {
                    result.replace(start, position, REPLACEMENT);
                }
                slashStartsRegex = BEFORE_EXPRESSION.contains(word);
            } else if (Character.isDigit(current)) {
                while (position < source.length()
                        && (Character.isLetterOrDigit(source.charAt(position)) || source.charAt(position) == '.')) {
                    position++;
                }
                slashStartsRegex = false;
            } else {
                if (current == '{') {
                    braces++;
                } else if (current == '}') {
                    if (inSubstitution && braces == 0) {
                        position++;
                        return;
                    }
                    braces--;
                }
                position++;
                slashStartsRegex = current != ')' && current != ']';
            }
            previous = current;
        }
    }

    private boolean skipComment() {
        if (source.startsWith("//", position)) {
            int end = source.indexOf('\n', position);
            position = end < 0 ? source.length() : end;
            return true;
        }
        if (source.startsWith("/*", position)) {
            int end = source.indexOf("*/", position + 2);
            position = end < 0 ? source.length() : end + 2;
            return true;
        }
        return false;
    }

    /** A declaration is followed by a name or a destructuring pattern; a property called const is not. */
    private boolean startsBinding(int from) {
        int saved = position;
        position = from;
        while (position < source.length()
                && (Character.isWhitespace(source.charAt(position)) || skipComment())) {
            if (position < source.length() && Character.isWhitespace(source.charAt(position))) {
                position++;
            }
        }
        boolean binding = false;
        if (position < source.length()) {
            char next = source.charAt(position);
            binding = next == '{' || next == '[' || Character.isJavaIdentifierStart(next);
        }
        position = saved;
        return binding;
    }

    private void quoted(char quote) {
        position++;
        while (position < source.length()) {
            char current = source.charAt(position++);
            if (current == '\\') {
                position++;
            } else if (current == quote || current == '\n') {
                return;
            }
        }
    }

    private void template() {
        position++;
        while (position < source.length()) {
            if (source.startsWith("${", position)) {
                position += 2;
                code(true);
                continue;
            }
            char current = source.charAt(position++);
            if (current == '\\') {
                position++;
            } else if (current == '`') {
                return;
            }
        }
    }

    private void regex() {
        position++;
        boolean inClass = false;
        while (position < source.length()) {
            char current = source.charAt(position++);
            if (current == '\\') {
                position++;
            } else if (current == '\n' || (current == '/' && !inClass)) {
                return;
            } else if (current == '[') {
                inClass = true;
            } else if (current == ']') {
                inClass = false;
            }
        }
    }
}
