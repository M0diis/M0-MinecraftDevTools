package me.m0dii.modules.scripting;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Lets Rhino scripts use {@code import} and {@code export} lines, which it does not know.
 * <p>
 * {@code export function f()} / {@code export const x} become plain declarations whose names are added to
 * {@code exports} at the end of the source; {@code import {a, b as c} from "mod"} becomes variables read from
 * {@code require("mod")}. Every line is rewritten in place, so error line numbers stay right.
 */
public final class JsModuleSyntax {
    private static final Pattern IMPORT = Pattern.compile(
            "^(\\s*)import\\s+(?:(.+?)\\s+from\\s+)?[\"']([^\"']+)[\"']\\s*;?(\\s*(?://.*)?)$");
    private static final Pattern EXPORT_DECL = Pattern.compile(
            "^(\\s*)export\\s+((?:async\\s+)?(?:function\\*?|class|const|let|var))\\s+(\\w+)(.*)$");
    private static final Pattern EXPORT_DEFAULT_NAMED = Pattern.compile(
            "^(\\s*)export\\s+default\\s+((?:async\\s+)?(?:function\\*?|class))\\s+(\\w+)(.*)$");
    private static final Pattern EXPORT_DEFAULT = Pattern.compile("^(\\s*)export\\s+default\\s+(.*)$");
    private static final Pattern EXPORT_LIST = Pattern.compile("^(\\s*)export\\s*\\{([^}]*)}\\s*;?(\\s*(?://.*)?)$");

    private JsModuleSyntax() {
    }

    public static boolean usesModules(String source) {
        return source != null && (source.contains("import") || source.contains("export"));
    }

    /** The source with import/export lines rewritten; unchanged when it has none. */
    public static String transform(String source) {
        if (!usesModules(source)) {
            return source;
        }
        String[] lines = source.split("\n", -1);
        List<String> exports = new ArrayList<>();
        int temp = 0;
        for (int i = 0; i < lines.length; i++) {
            String raw = lines[i];
            boolean cr = raw.endsWith("\r");
            String line = cr ? raw.substring(0, raw.length() - 1) : raw;
            String out = line;
            Matcher m;
            if ((m = IMPORT.matcher(line)).matches()) {
                out = m.group(1) + importCode(m.group(2), m.group(3), temp++) + m.group(4);
            } else if ((m = EXPORT_DEFAULT_NAMED.matcher(line)).matches()) {
                out = m.group(1) + m.group(2) + " " + m.group(3) + m.group(4);
                exports.add("exports[\"default\"] = " + m.group(3));
            } else if ((m = EXPORT_DECL.matcher(line)).matches()) {
                out = m.group(1) + m.group(2) + " " + m.group(3) + m.group(4);
                exports.add("exports." + m.group(3) + " = " + m.group(3));
            } else if ((m = EXPORT_DEFAULT.matcher(line)).matches()) {
                out = m.group(1) + "exports[\"default\"] = " + m.group(2);
            } else if ((m = EXPORT_LIST.matcher(line)).matches()) {
                for (String part : m.group(2).split(",")) {
                    String[] names = part.strip().split("\\s+as\\s+");
                    if (!names[0].isBlank()) {
                        String exported = names.length > 1 ? names[1] : names[0];
                        exports.add("exports[\"" + exported + "\"] = " + names[0]);
                    }
                }
                out = m.group(1) + m.group(3);
            }
            lines[i] = cr ? out + "\r" : out;
        }
        String result = String.join("\n", lines);
        if (!exports.isEmpty()) {
            result += "\n;" + String.join("; ", exports) + ";";
        }
        return result;
    }

    private static String importCode(String clause, String module, int temp) {
        String require = "require(" + quote(module) + ")";
        if (clause == null || clause.isBlank()) {
            return require + ";";
        }
        String var = "__m0import" + temp;
        StringBuilder code = new StringBuilder("var " + var + " = " + require + ";");
        String rest = clause.strip();
        int brace = rest.indexOf('{');
        String head = brace >= 0 ? rest.substring(0, brace).strip() : rest;
        if (head.endsWith(",")) {
            head = head.substring(0, head.length() - 1).strip();
        }
        if (head.startsWith("* as ")) {
            code.append(" var ").append(head.substring(5).strip()).append(" = ").append(var).append(";");
        } else if (!head.isEmpty()) {
            code.append(" var ").append(head).append(" = ").append(var).append("[\"default\"];");
        }
        if (brace >= 0) {
            int close = rest.indexOf('}', brace);
            String inner = rest.substring(brace + 1, close < 0 ? rest.length() : close);
            for (String part : inner.split(",")) {
                String[] names = part.strip().split("\\s+as\\s+");
                if (!names[0].isBlank()) {
                    String local = names.length > 1 ? names[1] : names[0];
                    code.append(" var ").append(local).append(" = ").append(var).append(".").append(names[0]).append(";");
                }
            }
        }
        return code.toString();
    }

    private static String quote(String text) {
        return "\"" + text.replace("\\", "\\\\").replace("\"", "\\\"") + "\"";
    }
}
