package me.m0dii.modules.macros;

import net.minecraft.client.Minecraft;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Placeholders typed in the chat box: only tokens we know are expanded, so ordinary braces survive. */
public final class ChatPlaceholders {
    private static final Pattern TOKEN = Pattern.compile("\\{([^{}]+)}");
    private static final Pattern OPEN_TOKEN = Pattern.compile("\\{([^{}]*)$");
    private static Set<String> known = Set.of();
    private static long knownAt;

    private ChatPlaceholders() {
    }

    /** A token's name is whatever precedes the first transform separator. */
    private static String baseOf(String token) {
        int cut = token.length();
        for (char c : new char[]{'|', ':', '(', ',', ' '}) {
            int at = token.indexOf(c);
            if (at >= 0) {
                cut = Math.min(cut, at);
            }
        }
        return token.substring(0, cut).trim();
    }

    private static synchronized Set<String> knownTokens() {
        long now = System.currentTimeMillis();
        if (now - knownAt > 2000 || known.isEmpty()) {
            known = new HashSet<>(MacroPlaceholders.getKnownPlaceholderTokens());
            knownAt = now;
        }
        return known;
    }

    public static boolean isKnown(String token) {
        Set<String> tokens = knownTokens();
        return tokens.contains(token.trim()) || tokens.contains(baseOf(token));
    }

    public static boolean containsPlaceholder(String text) {
        if (text == null || text.indexOf('{') < 0) {
            return false;
        }
        Matcher m = TOKEN.matcher(text);
        while (m.find()) {
            if (isKnown(m.group(1))) {
                return true;
            }
        }
        return false;
    }

    /** Expands every known placeholder in the text and leaves the rest alone. */
    public static String expand(Minecraft client, String text) {
        if (text == null || client == null || client.player == null || text.indexOf('{') < 0) {
            return text;
        }
        Matcher m = TOKEN.matcher(text);
        StringBuilder out = new StringBuilder();
        while (m.find()) {
            String replacement = m.group(0);
            if (isKnown(m.group(1))) {
                replacement = MacroPlaceholders.expand(client, m.group(0));
            }
            m.appendReplacement(out, Matcher.quoteReplacement(replacement));
        }
        m.appendTail(out);
        return out.toString();
    }

    /** The unfinished token being typed at the end of the text, or null. */
    public static String openFragment(String textBeforeCursor) {
        Matcher m = OPEN_TOKEN.matcher(textBeforeCursor);
        return m.find() ? m.group(1) : null;
    }

    public static List<String> suggest(String fragment, int limit) {
        String lower = fragment.toLowerCase(Locale.ROOT);
        List<String> starts = new ArrayList<>();
        List<String> contains = new ArrayList<>();
        for (String token : MacroPlaceholders.getKnownPlaceholderTokens()) {
            String l = token.toLowerCase(Locale.ROOT);
            if (l.equals(lower)) {
                continue;
            }
            if (l.startsWith(lower)) {
                starts.add(token);
            } else if (l.contains(lower)) {
                contains.add(token);
            }
        }
        starts.sort(String::compareTo);
        contains.sort(String::compareTo);
        starts.addAll(contains);
        return starts.size() > limit ? starts.subList(0, limit) : starts;
    }

    /** Character ranges [start, end) of the known placeholders in the text. */
    public static List<int[]> spans(String text, boolean knownOnly) {
        List<int[]> spans = new ArrayList<>();
        Matcher m = TOKEN.matcher(text);
        while (m.find()) {
            if (!knownOnly || isKnown(m.group(1))) {
                spans.add(new int[]{m.start(), m.end(), isKnown(m.group(1)) ? 1 : 0});
            }
        }
        return spans;
    }
}
