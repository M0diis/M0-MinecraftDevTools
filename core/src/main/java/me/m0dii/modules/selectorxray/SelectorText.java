package me.m0dii.modules.selectorxray;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/** Splits a target selector such as {@code @e[type=zombie,nbt={Tags:["a,b"]}]} into its variable and options. */
public record SelectorText(char variable, List<Option> options) {

    public record Option(String name, String value) {
        @Override
        public String toString() {
            return name + "=" + value;
        }
    }

    /** A selector found inside a line of text: {@code start} inclusive, {@code end} exclusive. */
    public record Match(int start, int end, String selector) {
    }

    private static final String VARIABLES = "aeprsn";

    /** Parses a whole selector; empty when the text is not exactly one well-formed selector. */
    public static Optional<SelectorText> parse(String text) {
        String s = text == null ? "" : text.strip();
        if (s.length() < 2 || s.charAt(0) != '@' || VARIABLES.indexOf(s.charAt(1)) < 0) {
            return Optional.empty();
        }
        char variable = s.charAt(1);
        if (s.length() == 2) {
            return Optional.of(new SelectorText(variable, List.of()));
        }
        if (s.charAt(2) != '[' || closingBracket(s, 2) != s.length() - 1) {
            return Optional.empty();
        }
        List<Option> options = new ArrayList<>();
        for (String part : split(s.substring(3, s.length() - 1))) {
            if (part.isBlank()) {
                continue;
            }
            int equals = part.indexOf('=');
            if (equals <= 0) {
                return Optional.empty();
            }
            options.add(new Option(part.substring(0, equals).strip(), part.substring(equals + 1).strip()));
        }
        return Optional.of(new SelectorText(variable, List.copyOf(options)));
    }

    /** Every selector in a command line, in order. */
    public static List<Match> find(String line) {
        List<Match> matches = new ArrayList<>();
        for (int i = 0; i + 1 < line.length(); i++) {
            if (line.charAt(i) != '@' || VARIABLES.indexOf(line.charAt(i + 1)) < 0) {
                continue;
            }
            int end = i + 2;
            if (end < line.length() && line.charAt(end) == '[') {
                int close = closingBracket(line, end);
                if (close < 0) {
                    continue;
                }
                end = close + 1;
            } else if (end < line.length() && Character.isLetterOrDigit(line.charAt(end))) {
                continue;
            }
            matches.add(new Match(i, end, line.substring(i, end)));
            i = end - 1;
        }
        return matches;
    }

    /** The selector under or next to the cursor, else the first one on the line. */
    public static Optional<Match> at(String line, int column) {
        List<Match> matches = find(line);
        return matches.stream().filter(m -> column >= m.start() && column <= m.end()).findFirst()
                .or(() -> matches.stream().findFirst());
    }

    /** Index of the bracket closing the one at {@code open}, skipping quoted text; -1 when unbalanced. */
    private static int closingBracket(String s, int open) {
        int depth = 0;
        char quote = 0;
        for (int i = open; i < s.length(); i++) {
            char c = s.charAt(i);
            if (quote != 0) {
                if (c == '\\') {
                    i++;
                } else if (c == quote) {
                    quote = 0;
                }
            } else if (c == '"' || c == '\'') {
                quote = c;
            } else if (c == '[' || c == '{') {
                depth++;
            } else if (c == ']' || c == '}') {
                if (--depth == 0) {
                    return i;
                }
            }
        }
        return -1;
    }

    private static List<String> split(String body) {
        List<String> parts = new ArrayList<>();
        int depth = 0;
        int from = 0;
        char quote = 0;
        for (int i = 0; i < body.length(); i++) {
            char c = body.charAt(i);
            if (quote != 0) {
                if (c == '\\') {
                    i++;
                } else if (c == quote) {
                    quote = 0;
                }
            } else if (c == '"' || c == '\'') {
                quote = c;
            } else if (c == '[' || c == '{') {
                depth++;
            } else if (c == ']' || c == '}') {
                depth--;
            } else if (c == ',' && depth == 0) {
                parts.add(body.substring(from, i));
                from = i + 1;
            }
        }
        parts.add(body.substring(from));
        return parts;
    }
}
