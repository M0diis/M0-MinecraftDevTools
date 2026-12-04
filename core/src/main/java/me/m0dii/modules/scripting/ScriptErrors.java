package me.m0dii.modules.scripting;

import org.jetbrains.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** The last script failures with the script name and, when the engine reports it, the line number. */
public final class ScriptErrors {
    public record Entry(long timeMs, String script, int line, String message) {
        public String describe() {
            return script + (line > 0 ? ":" + line : "") + "  " + message;
        }
    }

    private static final int CAPACITY = 50;
    private static final Deque<Entry> ENTRIES = new ArrayDeque<>();
    private static final Pattern LINE_IN_TEXT = Pattern.compile("(?:line[ :]+|@ line |:)(\\d{1,6})(?!\\d)");

    private ScriptErrors() {
    }

    public static void record(String script, @Nullable Throwable error, String message) {
        int line = lineOf(error, message);
        ScriptConsole.add(ScriptConsole.Level.ERROR, "✘ " + script + (line > 0 ? " (line " + line + ")" : "") + ": " + message);
        synchronized (ScriptErrors.class) {
            ENTRIES.addFirst(new Entry(System.currentTimeMillis(), script, line, message));
            while (ENTRIES.size() > CAPACITY) {
                ENTRIES.removeLast();
            }
        }
    }

    public static synchronized List<Entry> all() {
        return new ArrayList<>(ENTRIES);
    }

    public static synchronized void clear() {
        ENTRIES.clear();
    }

    private static int lineOf(@Nullable Throwable error, String message) {
        for (Throwable t = error; t != null; t = t.getCause() == t ? null : t.getCause()) {
            // Rhino and similar engines expose the line directly.
            try {
                Object value = t.getClass().getMethod("lineNumber").invoke(t);
                if (value instanceof Integer i && i > 0) {
                    return i;
                }
            } catch (ReflectiveOperationException ignored) {
                // not that kind of exception
            }
            for (StackTraceElement frame : t.getStackTrace()) {
                String file = frame.getFileName();
                if (file != null && frame.getLineNumber() > 0
                        && (file.endsWith(".groovy") || file.endsWith(".kts") || file.endsWith(".kt") || file.endsWith(".js") || file.startsWith("Script"))) {
                    return frame.getLineNumber();
                }
            }
        }
        Matcher m = LINE_IN_TEXT.matcher(message == null ? "" : message);
        return m.find() ? Integer.parseInt(m.group(1)) : 0;
    }
}
