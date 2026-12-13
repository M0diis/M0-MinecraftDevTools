package me.m0dii.modules.datapack;

import java.util.ArrayList;
import java.util.List;

/** The line structure of a {@code .mcfunction} file: comments, macro lines and backslash continuations. */
public final class Mcfunction {

    /**
     * One command, possibly spread over several physical lines. {@code offsets} holds, for each physical line, the
     * position in {@code text} where it starts, and its indentation.
     */
    public record Command(int line, String text, boolean macro, List<int[]> offsets) {
        /** Maps a position in {@code text} back to {line, column} in the file. */
        public int[] position(int index) {
            int row = 0;
            while (row + 1 < offsets.size() && offsets.get(row + 1)[0] <= index) {
                row++;
            }
            return new int[]{line + row, offsets.get(row)[1] + Math.max(0, index - offsets.get(row)[0])};
        }

        /** Maps a file position to a position in {@code text}, or -1 when it is outside this command. */
        public int index(int fileLine, int column) {
            int row = fileLine - line;
            if (row < 0 || row >= offsets.size()) {
                return -1;
            }
            int end = row + 1 < offsets.size() ? offsets.get(row + 1)[0] : text.length();
            return Math.clamp(offsets.get(row)[0] + column - offsets.get(row)[1], offsets.get(row)[0], end);
        }
    }

    private Mcfunction() {
    }

    public static List<Command> commands(String source) {
        String[] lines = source.split("\n", -1);
        List<Command> commands = new ArrayList<>();
        for (int i = 0; i < lines.length; i++) {
            String trimmed = lines[i].strip();
            if (trimmed.isEmpty() || trimmed.startsWith("#")) {
                continue;
            }
            int first = i;
            StringBuilder text = new StringBuilder();
            List<int[]> offsets = new ArrayList<>();
            offsets.add(new int[]{0, indent(lines[i])});
            while (trimmed.endsWith("\\") && i + 1 < lines.length) {
                text.append(trimmed, 0, trimmed.length() - 1);
                i++;
                trimmed = lines[i].strip();
                offsets.add(new int[]{text.length(), indent(lines[i])});
            }
            text.append(trimmed);
            boolean macro = text.charAt(0) == '$';
            commands.add(new Command(first, text.toString(), macro, offsets));
        }
        return commands;
    }

    /** Checks that need no game: a leading slash, and macro lines without a variable. */
    public static List<Problem> lint(List<Command> commands) {
        List<Problem> problems = new ArrayList<>();
        for (Command command : commands) {
            String message = null;
            if (command.text().startsWith("/")) {
                message = "Commands in functions must not start with a slash.";
            } else if (command.macro() && !command.text().matches(".*\\$\\([A-Za-z0-9_]+\\).*")) {
                message = "A macro line ($) needs at least one $(variable).";
            }
            if (message != null) {
                int[] at = command.position(0);
                problems.add(Problem.error(at[0], at[1], message));
            }
        }
        return problems;
    }

    private static int indent(String line) {
        int i = 0;
        while (i < line.length() && Character.isWhitespace(line.charAt(i))) {
            i++;
        }
        return i;
    }
}
