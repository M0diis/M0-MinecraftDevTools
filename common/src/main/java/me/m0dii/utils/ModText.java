package me.m0dii.utils;

import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;

import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The one look of everything the mod writes to chat: a coloured source badge, commands and arguments picked out in
 * messages, and compact help and list layouts. Safe on a dedicated server.
 */
public final class ModText {
    public static final int TEXT = 0xE7EAF0;
    public static final int MUTED = 0x98A1B3;
    public static final int DIM = 0x5F6879;
    public static final int ACCENT = 0x7FB0FF;
    public static final int COMMAND = 0x6FE3D6;
    public static final int ARGUMENT = 0xF2CC60;
    public static final int SUCCESS = 0x62D26F;
    public static final int DANGER = 0xFF7B72;

    /** A command ({@code //set}, {@code /draw}), a {@code <required>} argument or an {@code [optional]} one. */
    private static final Pattern PARTS = Pattern.compile(
            "(?<![\\w/])(?<command>//?[a-zA-Z][\\w-]*)|(?<required><[^<>]{1,40}>)|(?<optional>\\[[^\\[\\]]{1,60}])");
    private static final List<String> PROBLEMS = List.of("invalid", "could not", "cannot", "unknown", "failed",
            "not a ", "too large", "expected:", "error");

    /** One line of a help listing. {@code syntax} starts with the command. */
    public record Command(String syntax, String description) {
    }

    private ModText() {
    }

    /** {@code Source › message}. */
    public static MutableComponent line(String source, String message) {
        String text = message == null ? "" : message;
        int body = isProblem(text) ? DANGER : TEXT;
        return Component.empty().append(badge(source)).append(highlight(text, body));
    }

    private static MutableComponent badge(String source) {
        return Component.empty()
                .append(colored(name(source), colorOf(source)))
                .append(colored(" › ", DIM));
    }

    /** The name shown for a message source. */
    static String name(String source) {
        return switch (source) {
            case "WE" -> "WorldEdit";
            case "ScanBlocks" -> "Scan";
            case "FarmRate" -> "Farm rate";
            default -> source;
        };
    }

    private static int colorOf(String source) {
        return switch (source) {
            case "WE" -> 0xFF9E64;
            case "Draw" -> 0xC49BFF;
            case "Schematic" -> COMMAND;
            default -> ACCENT;
        };
    }

    static boolean isProblem(String message) {
        String lower = message.toLowerCase(Locale.ROOT);
        return PROBLEMS.stream().anyMatch(lower::startsWith);
    }

    private static MutableComponent highlight(String text, int body) {
        MutableComponent out = Component.empty();
        Matcher matcher = PARTS.matcher(text);
        int from = 0;
        while (matcher.find()) {
            if (matcher.start() > from) {
                out.append(colored(text.substring(from, matcher.start()), body));
            }
            int color = matcher.group("command") != null ? COMMAND : matcher.group("required") != null ? ARGUMENT : MUTED;
            out.append(colored(matcher.group(), color));
            from = matcher.end();
        }
        if (from < text.length()) {
            out.append(colored(text.substring(from), body));
        }
        return out;
    }

    public static MutableComponent colored(String text, int rgb) {
        return Component.literal(text).withStyle(Style.EMPTY.withColor(rgb));
    }

    /** A section title with a rule on each side. */
    public static MutableComponent heading(String title, String detail) {
        MutableComponent out = Component.empty()
                .append(colored("── ", DIM))
                .append(Component.literal(title).withStyle(Style.EMPTY.withColor(ACCENT).withBold(true)));
        if (!detail.isEmpty()) {
            out.append(colored("  " + detail, MUTED));
        }
        return out.append(colored(" ──", DIM));
    }

    /** A clickable chip such as {@code [Delete]}. */
    public static MutableComponent button(String label, int rgb, ClickEvent click, String hover) {
        return Component.empty()
                .append(colored("[", DIM))
                .append(colored(label, rgb))
                .append(colored("]", DIM))
                .withStyle(style -> style.withClickEvent(click)
                        .withHoverEvent(new HoverEvent.ShowText(Component.literal(hover))));
    }

    /**
     * A command with its arguments, one per line: hover explains it, clicking puts the part before the first argument
     * into the chat box.
     */
    public static MutableComponent command(Command command) {
        String syntax = command.syntax();
        int argument = firstArgument(syntax);
        String typed = argument < 0 ? syntax : syntax.substring(0, argument);
        MutableComponent hover = Component.empty().append(highlight(syntax, TEXT));
        if (!command.description().isEmpty()) {
            hover.append(colored("\n" + command.description(), MUTED));
        }
        hover.append(colored("\nClick to type it", DIM));
        return Component.empty()
                .append(highlight(syntax, MUTED))
                .withStyle(style -> style.withClickEvent(new ClickEvent.SuggestCommand(typed))
                        .withHoverEvent(new HoverEvent.ShowText(hover)));
    }

    private static int firstArgument(String syntax) {
        for (int i = 0; i < syntax.length(); i++) {
            char c = syntax.charAt(i);
            if (c == '<' || c == '[') {
                return i;
            }
        }
        return -1;
    }
}
