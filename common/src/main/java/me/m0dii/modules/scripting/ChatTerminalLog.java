package me.m0dii.modules.scripting;

import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;

/** Recent chat lines and what was sent from the editor's Chat tab, newest last; kept in memory only. */
public final class ChatTerminalLog {
    public enum Kind { CHAT, SENT }

    public record Line(long timeMs, String text, Kind kind) {
    }

    private static final int LIMIT = 500;
    private static final List<Line> LINES = new ArrayList<>();
    private static long version;

    private ChatTerminalLog() {
    }

    public static synchronized void add(Component message) {
        if (message != null) {
            add(message.getString(), Kind.CHAT);
        }
    }

    public static synchronized void add(String text, Kind kind) {
        if (text == null || text.isBlank()) {
            return;
        }
        LINES.add(new Line(System.currentTimeMillis(), text.strip(), kind));
        while (LINES.size() > LIMIT) {
            LINES.removeFirst();
        }
        version++;
    }

    public static synchronized List<Line> lines() {
        return List.copyOf(LINES);
    }

    public static synchronized long version() {
        return version;
    }

    public static synchronized void clear() {
        LINES.clear();
        version++;
    }

    /** Sends {@code input} as a command when it starts with '/', else as a chat message; the result is logged. */
    public static void send(net.minecraft.client.Minecraft client, String input) {
        String raw = input == null ? "" : input.strip();
        if (raw.isEmpty()) {
            return;
        }
        if (client == null || client.player == null) {
            add("Not in a world: nothing sent.", Kind.SENT);
            return;
        }
        add("> " + raw, Kind.SENT);
        if (raw.startsWith("/")) {
            client.player.connection.sendCommand(raw.substring(1));
        } else {
            client.player.connection.sendChat(raw);
        }
    }
}
