package me.m0dii.modules.datapack.nbt;

import java.util.Iterator;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

/** Writes tags as SNBT, the text form commands and data files use. */
public final class Snbt {
    private static final Pattern PLAIN_KEY = Pattern.compile("[A-Za-z0-9._+-]+");

    private Snbt() {
    }

    public static String format(Tag tag, boolean pretty) {
        StringBuilder out = new StringBuilder();
        write(out, tag, pretty, 0);
        return out.toString();
    }

    public static String quote(String text) {
        StringBuilder out = new StringBuilder("\"");
        for (char c : text.toCharArray()) {
            if (c == '"' || c == '\\') {
                out.append('\\');
            }
            out.append(c);
        }
        return out.append('"').toString();
    }

    private static void write(StringBuilder out, Tag tag, boolean pretty, int depth) {
        switch (tag.type) {
            case BYTE -> out.append(tag.value).append('b');
            case SHORT -> out.append(tag.value).append('s');
            case INT -> out.append(tag.value);
            case LONG -> out.append(tag.value).append('L');
            case FLOAT -> out.append(number((Float) tag.value)).append('f');
            case DOUBLE -> out.append(number((Double) tag.value)).append('d');
            case STRING -> out.append(quote((String) tag.value));
            case BYTE_ARRAY -> {
                out.append("[B;");
                byte[] values = (byte[]) tag.value;
                for (int i = 0; i < values.length; i++) {
                    out.append(i == 0 ? "" : ",").append(values[i]).append('b');
                }
                out.append(']');
            }
            case INT_ARRAY -> {
                out.append("[I;");
                int[] values = (int[]) tag.value;
                for (int i = 0; i < values.length; i++) {
                    out.append(i == 0 ? "" : ",").append(values[i]);
                }
                out.append(']');
            }
            case LONG_ARRAY -> {
                out.append("[L;");
                long[] values = (long[]) tag.value;
                for (int i = 0; i < values.length; i++) {
                    out.append(i == 0 ? "" : ",").append(values[i]).append('L');
                }
                out.append(']');
            }
            case LIST -> {
                if (tag.items().isEmpty()) {
                    out.append("[]");
                    return;
                }
                out.append('[');
                Iterator<Tag> items = tag.items().iterator();
                while (items.hasNext()) {
                    newline(out, pretty, depth + 1);
                    write(out, items.next(), pretty, depth + 1);
                    if (items.hasNext()) {
                        out.append(',');
                    }
                }
                newline(out, pretty, depth);
                out.append(']');
            }
            case COMPOUND -> {
                if (tag.map().isEmpty()) {
                    out.append("{}");
                    return;
                }
                out.append('{');
                Iterator<Map.Entry<String, Tag>> entries = tag.map().entrySet().iterator();
                while (entries.hasNext()) {
                    Map.Entry<String, Tag> entry = entries.next();
                    newline(out, pretty, depth + 1);
                    out.append(PLAIN_KEY.matcher(entry.getKey()).matches() ? entry.getKey() : quote(entry.getKey()))
                            .append(pretty ? ": " : ":");
                    write(out, entry.getValue(), pretty, depth + 1);
                    if (entries.hasNext()) {
                        out.append(',');
                    }
                }
                newline(out, pretty, depth);
                out.append('}');
            }
            case END -> out.append("<end>");
        }
    }

    private static String number(double value) {
        if (value == Math.rint(value) && Math.abs(value) < 1e15) {
            return String.format(Locale.ROOT, "%.1f", value);
        }
        return String.valueOf(value);
    }

    private static void newline(StringBuilder out, boolean pretty, int depth) {
        if (pretty) {
            out.append('\n').append("  ".repeat(depth));
        }
    }
}
