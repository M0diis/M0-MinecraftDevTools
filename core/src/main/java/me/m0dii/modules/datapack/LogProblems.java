package me.m0dii.modules.datapack;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Ties the game's reload log messages back to the files that caused them. */
public final class LogProblems {
    private static final Pattern LINE = Pattern.compile("on line (\\d+)");
    private static final Pattern ELEMENT = Pattern.compile(">> Errors in element ([^\\s]+):");
    private static final Pattern CAUSE = Pattern.compile("Caused by: (?:[\\w.$]+(?:Exception|Error): )?([^\\n]*)");

    private LogProblems() {
    }

    /**
     * Cuts a logged message down to what an author needs: the game's registry report becomes one line per broken
     * element with its deepest cause, and stack frames are dropped from everything else.
     */
    public static List<String> tidy(String message) {
        List<String> result = new ArrayList<>();
        Matcher element = ELEMENT.matcher(message);
        List<int[]> starts = new ArrayList<>();
        List<String> ids = new ArrayList<>();
        while (element.find()) {
            starts.add(new int[]{element.start(), element.end()});
            ids.add(element.group(1));
        }
        for (int i = 0; i < ids.size(); i++) {
            String block = message.substring(starts.get(i)[1], i + 1 < ids.size() ? starts.get(i + 1)[0] : message.length());
            String reason = "";
            Matcher cause = CAUSE.matcher(block);
            while (cause.find()) {
                reason = cause.group(1).strip();
            }
            result.add(ids.get(i) + ": " + (reason.isEmpty() ? firstLine(block) : reason));
        }
        if (result.isEmpty()) {
            StringBuilder kept = new StringBuilder();
            message.lines().map(String::strip)
                    .filter(line -> !line.isEmpty() && !line.startsWith("at ") && !line.startsWith("... "))
                    .forEach(line -> kept.append(kept.isEmpty() ? "" : " ").append(line));
            result.add(kept.toString());
        }
        return result;
    }

    private static String firstLine(String block) {
        return block.strip().lines().findFirst().orElse("could not be loaded");
    }

    /**
     * @param messages warnings and errors logged while reloading
     * @param files    resource id to file path, for every file of the editable packs
     */
    public static List<Problem> match(List<String> messages, Map<String, List<Path>> files) {
        List<Problem> problems = new ArrayList<>();
        for (String message : messages) {
            String file = null;
            int best = 0;
            for (Map.Entry<String, List<Path>> entry : files.entrySet()) {
                String id = entry.getKey();
                if (id.length() > best && mentions(message, id)) {
                    best = id.length();
                    file = entry.getValue().getFirst().toString();
                }
            }
            Matcher matcher = LINE.matcher(message);
            int line = matcher.find() ? Math.max(0, Integer.parseInt(matcher.group(1)) - 1) : 0;
            problems.add(new Problem(file, line, 0, message, false));
        }
        return problems;
    }

    /** Whether the id appears as a whole word, so that {@code a:foo} does not match {@code a:foo/bar}. */
    static boolean mentions(String message, String id) {
        for (int at = message.indexOf(id); at >= 0; at = message.indexOf(id, at + 1)) {
            boolean startOk = at == 0 || !isIdChar(message.charAt(at - 1));
            int end = at + id.length();
            boolean endOk = end >= message.length() || !isIdChar(message.charAt(end))
                    || message.startsWith(".json", end) || message.startsWith(".mcfunction", end);
            if (startOk && endOk) {
                return true;
            }
        }
        return false;
    }

    private static boolean isIdChar(char c) {
        return Character.isLetterOrDigit(c) || c == '_' || c == '/' || c == '.' || c == '-';
    }
}
