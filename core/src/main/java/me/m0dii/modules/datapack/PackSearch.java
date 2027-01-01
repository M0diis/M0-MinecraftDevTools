package me.m0dii.modules.datapack;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

/**
 * Searches the text files of packs, like "Find in Files" in an IDE: plain text or a regular expression, match case, whole
 * word, and a file mask such as {@code *.json, *.mcfunction}. It can also replace in all the files that match.
 */
public final class PackSearch {
    /** One match. {@code line} and {@code column} count from 0; {@code text} is the whole line. */
    public record Hit(Path file, int line, int column, int length, String text) {
    }

    /** @param error why nothing was searched (an invalid regular expression), or null */
    public record Result(List<Hit> hits, int files, boolean truncated, String error) {
    }

    public record Options(String query, boolean matchCase, boolean wholeWord, boolean regex, String mask) {
    }

    /** What the searcher reads when no mask says otherwise: files people edit by hand. */
    private static final Set<String> TEXT = Set.of("json", "mcfunction", "mcmeta", "md", "txt", "lang", "properties", "snbt",
            "csv", "yml", "yaml", "xml", "toml", "fsh", "vsh", "glsl", "cfg", "ini");
    private static final long MAX_BYTES = 2L * 1024 * 1024;

    private PackSearch() {
    }

    /** The pattern the options describe, or null when the regular expression is not valid. */
    public static Pattern pattern(Options o) {
        try {
            String source = o.regex() ? o.query() : Pattern.quote(o.query());
            if (o.wholeWord()) {
                source = "\\b(?:" + source + ")\\b";
            }
            return Pattern.compile(source, o.matchCase() ? 0 : Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
        } catch (PatternSyntaxException e) {
            return null;
        }
    }

    /** Splits a mask like {@code *.json, data/**} into patterns; empty means the usual text files. */
    static List<Pattern> masks(String mask) {
        List<Pattern> out = new ArrayList<>();
        if (mask == null) {
            return out;
        }
        for (String part : mask.split("[,;\\s]+")) {
            if (part.isBlank()) {
                continue;
            }
            StringBuilder regex = new StringBuilder();
            for (char c : part.replace('\\', '/').toCharArray()) {
                switch (c) {
                    case '*' -> regex.append(".*");
                    case '?' -> regex.append('.');
                    default -> regex.append(Pattern.quote(String.valueOf(c)));
                }
            }
            // A bare name such as *.json matches in any folder; a mask with a slash is matched from the pack root.
            out.add(Pattern.compile(part.contains("/") ? regex.toString() : "(?:.*/)?" + regex, Pattern.CASE_INSENSITIVE));
        }
        return out;
    }

    public static Result search(List<Path> packs, Options options, int limit) {
        if (options.query() == null || options.query().isEmpty()) {
            return new Result(List.of(), 0, false, null);
        }
        Pattern pattern = pattern(options);
        if (pattern == null) {
            return new Result(List.of(), 0, false, "Not a valid regular expression.");
        }
        List<Hit> hits = new ArrayList<>();
        int[] files = {0};
        boolean[] truncated = {false};
        for (Path pack : packs) {
            for (Path file : files(pack, options.mask())) {
                if (hits.size() >= limit) {
                    truncated[0] = true;
                    break;
                }
                String text = read(file);
                if (text == null) {
                    continue;
                }
                int before = hits.size();
                scan(file, text, pattern, hits, limit);
                if (hits.size() > before) {
                    files[0]++;
                }
                if (hits.size() >= limit) {
                    truncated[0] = true;
                }
            }
        }
        return new Result(List.copyOf(hits), files[0], truncated[0], null);
    }

    private static void scan(Path file, String text, Pattern pattern, List<Hit> hits, int limit) {
        int lineNumber = 0;
        int lineStart = 0;
        while (lineStart <= text.length() && hits.size() < limit) {
            int end = text.indexOf('\n', lineStart);
            int lineEnd = end < 0 ? text.length() : end;
            String line = text.substring(lineStart, lineEnd);
            if (line.endsWith("\r")) {
                line = line.substring(0, line.length() - 1);
            }
            Matcher m = pattern.matcher(line);
            while (m.find() && hits.size() < limit) {
                if (m.end() > m.start()) {
                    hits.add(new Hit(file, lineNumber, m.start(), m.end() - m.start(), line));
                }
            }
            if (end < 0) {
                break;
            }
            lineStart = end + 1;
            lineNumber++;
        }
    }

    /** The files of a pack the mask selects, in a stable order. */
    static List<Path> files(Path pack, String mask) {
        List<Pattern> masks = masks(mask);
        List<Path> out = new ArrayList<>();
        try {
            Files.walkFileTree(pack, new SimpleFileVisitor<>() {
                @Override
                public FileVisitResult preVisitDirectory(Path dir, BasicFileAttributes attrs) {
                    String name = dir.getFileName() == null ? "" : dir.getFileName().toString();
                    return !dir.equals(pack) && name.startsWith(".") ? FileVisitResult.SKIP_SUBTREE : FileVisitResult.CONTINUE;
                }

                @Override
                public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) {
                    String relative = pack.relativize(file).toString().replace('\\', '/');
                    boolean wanted;
                    if (masks.isEmpty()) {
                        String name = file.getFileName().toString().toLowerCase(Locale.ROOT);
                        wanted = TEXT.contains(name.substring(name.lastIndexOf('.') + 1)) && !name.endsWith(".unsaved");
                    } else {
                        wanted = masks.stream().anyMatch(p -> p.matcher(relative).matches());
                    }
                    if (wanted && attrs.isRegularFile() && attrs.size() <= MAX_BYTES) {
                        out.add(file);
                    }
                    return FileVisitResult.CONTINUE;
                }
            });
        } catch (IOException e) {
            // What was found so far is used.
        }
        out.sort(null);
        return out;
    }

    private static String read(Path file) {
        try {
            byte[] bytes = Files.readAllBytes(file);
            for (byte b : bytes) {
                if (b == 0) {
                    return null;
                }
            }
            return new String(bytes, StandardCharsets.UTF_8);
        } catch (IOException e) {
            return null;
        }
    }

    /** Writes a file's new text; the window uses this so open tabs and the undo of the workspace know about it. */
    public interface Writer {
        void write(Path file, String text) throws IOException;
    }

    /**
     * Replaces every match in the files the options select.
     *
     * @return {matches replaced, files changed}
     */
    public static int[] replaceAll(List<Path> packs, Options options, String replacement, Writer writer) throws IOException {
        Pattern pattern = pattern(options);
        if (pattern == null || options.query() == null || options.query().isEmpty()) {
            return new int[]{0, 0};
        }
        String with = options.regex() ? replacement : Matcher.quoteReplacement(replacement);
        int matches = 0;
        int changed = 0;
        for (Path pack : packs) {
            for (Path file : files(pack, options.mask())) {
                String text = read(file);
                if (text == null) {
                    continue;
                }
                StringBuilder out = new StringBuilder(text.length());
                int count = replaceLines(text, pattern, with, out);
                if (count == 0) {
                    continue;
                }
                if (text.indexOf('\uFFFD') >= 0) {
                    throw new IOException(file.getFileName() + " is not valid UTF-8, so it was left alone.");
                }
                writer.write(file, out.toString());
                matches += count;
                changed++;
            }
        }
        return new int[]{matches, changed};
    }

    /** Replaces line by line, exactly the matches {@link #scan} finds; line endings are kept. */
    private static int replaceLines(String text, Pattern pattern, String with, StringBuilder out) {
        int count = 0;
        int lineStart = 0;
        while (lineStart <= text.length()) {
            int newline = text.indexOf('\n', lineStart);
            int next = newline < 0 ? text.length() : newline + 1;
            int end = newline < 0 ? text.length() : newline;
            if (end > lineStart && text.charAt(end - 1) == '\r') {
                end--;
            }
            Matcher m = pattern.matcher(text.substring(lineStart, end));
            while (m.find()) {
                if (m.end() > m.start()) {
                    m.appendReplacement(out, with);
                    count++;
                }
            }
            m.appendTail(out);
            out.append(text, end, next);
            if (newline < 0) {
                break;
            }
            lineStart = next;
        }
        return count;
    }
}
