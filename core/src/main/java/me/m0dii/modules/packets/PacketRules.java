package me.m0dii.modules.packets;

import me.m0dii.utils.ConfigFileSafety;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Supplier;

/**
 * Rules that act on packets as they pass: drop them, or trip a breakpoint that stops recording so the packets
 * leading up to it are kept. Matching runs on the network thread, so it is cheap and never throws.
 */
public final class PacketRules {
    public enum Action {
        /** The packet is not sent (outgoing) or not handled (incoming). */
        DROP,
        /** Recording stops at the packet, keeping what came before it, and the inspector jumps to it. */
        BREAK
    }

    public enum Side {
        IN, OUT, BOTH;

        boolean covers(PacketLog.Direction direction) {
            return this == BOTH || (this == IN) == (direction == PacketLog.Direction.IN);
        }
    }

    public static final class Rule {
        public String packet = "";
        public Side side = Side.BOTH;
        public Action action = Action.DROP;
        /** Optional words that must also appear in the packet's text, such as {@code slot=5}. */
        public String text = "";
        public boolean enabled = true;
        /** How often the rule matched since it was loaded; not saved. */
        public transient int hits;

        public String describe() {
            return action + " " + side.name().toLowerCase(Locale.ROOT) + " " + packet + (text.isBlank() ? "" : " [" + text + "]");
        }
    }

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private final List<Rule> rules = new CopyOnWriteArrayList<>();

    public boolean isEmpty() {
        return rules.isEmpty();
    }

    public List<Rule> all() {
        return List.copyOf(rules);
    }

    public Rule add(Action action, Side side, String packet, String text) {
        Rule rule = new Rule();
        rule.action = action;
        rule.side = side;
        rule.packet = packet == null ? "" : packet.trim();
        rule.text = text == null ? "" : text.trim();
        rules.add(rule);
        return rule;
    }

    public boolean remove(int index) {
        if (index < 0 || index >= rules.size()) {
            return false;
        }
        rules.remove(index);
        return true;
    }

    public void clear() {
        rules.clear();
    }

    /**
     * The first enabled rule matching the packet. {@code details} is only asked for when a rule has text to check,
     * so the packet is not turned into a string for every packet that passes.
     */
    public Rule match(PacketLog.Direction direction, String name, Supplier<String> details) {
        for (Rule rule : rules) {
            if (!rule.enabled || !rule.side.covers(direction)
                    || !name.toLowerCase(Locale.ROOT).contains(rule.packet.toLowerCase(Locale.ROOT))) {
                continue;
            }
            if (!rule.text.isBlank()) {
                String haystack = details.get().toLowerCase(Locale.ROOT);
                boolean all = true;
                for (String word : rule.text.toLowerCase(Locale.ROOT).split("\\s+")) {
                    all &= haystack.contains(word);
                }
                if (!all) {
                    continue;
                }
            }
            rule.hits++;
            return rule;
        }
        return null;
    }

    public void save(Path file) throws IOException {
        Files.createDirectories(file.getParent());
        ConfigFileSafety.writeAtomically(file, GSON.toJson(rules));
    }

    /** Replaces the rules with the ones in the file; a missing or broken file leaves them empty. */
    public void load(Path file) {
        rules.clear();
        if (!Files.isRegularFile(file)) {
            return;
        }
        try {
            List<Rule> loaded = GSON.fromJson(Files.readString(file), new TypeToken<List<Rule>>() {
            }.getType());
            if (loaded != null) {
                for (Rule rule : loaded) {
                    if (rule != null && rule.packet != null && rule.side != null && rule.action != null) {
                        if (rule.text == null) {
                            rule.text = "";
                        }
                        rules.add(rule);
                    }
                }
            }
        } catch (IOException | RuntimeException ignored) {
            rules.clear();
        }
    }
}
