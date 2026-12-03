package me.m0dii.utils;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import me.m0dii.platform.command.ClientCommandRegistrationCallback;
import me.m0dii.platform.command.ClientCommandSource;
import me.m0dii.platform.command.ClientCommands;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * {@code /keybind}: finds keys that trigger more than one action, frees them, and manages extra keys for an action
 * (the key of the Controls screen stays, any number of others do the same thing).
 */
public final class KeybindCommands {
    private static final List<String> COMMON_KEYS = new ArrayList<>();

    static {
        for (char c = 'a'; c <= 'z'; c++) {
            COMMON_KEYS.add("key.keyboard." + c);
        }
        for (int i = 0; i <= 9; i++) {
            COMMON_KEYS.add("key.keyboard." + i);
            COMMON_KEYS.add("key.keyboard.keypad." + i);
        }
        for (int i = 1; i <= 12; i++) {
            COMMON_KEYS.add("key.keyboard.f" + i);
        }
        for (int i = 1; i <= 5; i++) {
            COMMON_KEYS.add("key.mouse." + i);
        }
        COMMON_KEYS.addAll(List.of("key.keyboard.space", "key.keyboard.tab", "key.keyboard.left.shift",
                "key.keyboard.left.control", "key.keyboard.left.alt", "key.keyboard.caps.lock", "key.keyboard.grave.accent",
                "key.keyboard.up", "key.keyboard.down", "key.keyboard.left", "key.keyboard.right"));
    }

    private KeybindCommands() {
    }

    public static void register() {
        ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) -> dispatcher.register(command()));
    }

    private static LiteralArgumentBuilder<ClientCommandSource> command() {
        LiteralArgumentBuilder<ClientCommandSource> root = ClientCommands.literal("keybind");
        root.then(ClientCommands.literal("conflicts").executes(c -> say(c.getSource(), conflicts())));
        root.then(ClientCommands.literal("unbind")
                .then(ClientCommands.argument("action", StringArgumentType.word()).suggests(actions())
                        .executes(c -> say(c.getSource(), unbind(StringArgumentType.getString(c, "action"))))));
        LiteralArgumentBuilder<ClientCommandSource> extra = ClientCommands.literal("extra");
        extra.then(ClientCommands.literal("list").executes(c -> say(c.getSource(), listExtras())));
        extra.then(ClientCommands.literal("add")
                .then(ClientCommands.argument("action", StringArgumentType.word()).suggests(actions())
                        .then(ClientCommands.argument("key", StringArgumentType.word()).suggests(keys())
                                .executes(c -> say(c.getSource(), addExtra(StringArgumentType.getString(c, "action"),
                                        StringArgumentType.getString(c, "key")))))));
        extra.then(ClientCommands.literal("remove")
                .then(ClientCommands.argument("action", StringArgumentType.word()).suggests(actions())
                        .then(ClientCommands.argument("key", StringArgumentType.word()).suggests(keys())
                                .executes(c -> say(c.getSource(), removeExtra(StringArgumentType.getString(c, "action"),
                                        StringArgumentType.getString(c, "key")))))));
        root.then(extra);
        return root;
    }

    private static int say(ClientCommandSource source, Component message) {
        source.sendFeedback(message);
        return 1;
    }

    private static SuggestionProvider<ClientCommandSource> actions() {
        return (context, builder) -> {
            String typed = builder.getRemaining().toLowerCase(Locale.ROOT);
            Minecraft client = Minecraft.getInstance();
            for (KeyMapping mapping : client.options.keyMappings) {
                if (mapping.getName().toLowerCase(Locale.ROOT).contains(typed)) {
                    builder.suggest(mapping.getName(), Component.translatable(mapping.getName()));
                }
            }
            return builder.buildFuture();
        };
    }

    private static SuggestionProvider<ClientCommandSource> keys() {
        return (context, builder) -> {
            String typed = builder.getRemaining().toLowerCase(Locale.ROOT);
            for (String key : COMMON_KEYS) {
                if (key.startsWith(typed) || key.contains(typed)) {
                    builder.suggest(key);
                }
            }
            return builder.buildFuture();
        };
    }

    // ---- what is bound where -------------------------------------------------------------------------------------

    /** One action on a key: its own key, or an extra one. */
    public record Bind(KeyMapping mapping, boolean extra) {
        public String label() {
            return Component.translatable(mapping.getName()).getString() + (extra ? " (extra key)" : "");
        }
    }

    /** Every game action on every key, own and extra. */
    public static Map<InputConstants.Key, List<Bind>> binds() {
        Map<InputConstants.Key, List<Bind>> result = new LinkedHashMap<>();
        for (KeyMapping mapping : Minecraft.getInstance().options.keyMappings) {
            InputConstants.Key key = InputConstants.getKey(mapping.saveString());
            if (key != null && !key.equals(InputConstants.UNKNOWN)) {
                result.computeIfAbsent(key, k -> new ArrayList<>()).add(new Bind(mapping, false));
            }
        }
        KeybindExtras.all().forEach((mapping, keys) -> keys.forEach(
                key -> result.computeIfAbsent(key, k -> new ArrayList<>()).add(new Bind(mapping, true))));
        return result;
    }

    private static Component conflicts() {
        MutableComponent message = Component.empty().append(ModText.heading("Keybinds", "keys that do several things"));
        int found = 0;
        for (Map.Entry<InputConstants.Key, List<Bind>> entry : binds().entrySet()) {
            if (entry.getValue().size() < 2) {
                continue;
            }
            found++;
            message.append("\n").append(ModText.colored(entry.getKey().getDisplayName().getString() + "  ", ModText.ACCENT));
            for (Bind bind : entry.getValue()) {
                message.append("\n   ").append(ModText.colored(bind.label() + " ", ModText.TEXT));
                message.append(ModText.button(bind.extra() ? "remove" : "unbind", ModText.DANGER,
                        new ClickEvent.RunCommand(bind.extra()
                                ? "/keybind extra remove " + bind.mapping().getName() + " " + entry.getKey().getName()
                                : "/keybind unbind " + bind.mapping().getName()),
                        "Free this key for the other actions"));
            }
        }
        if (found == 0) {
            return ModText.line("Keybinds", "No key does more than one thing.");
        }
        return message;
    }

    private static Component unbind(String action) {
        KeyMapping mapping = KeyMapping.get(action);
        if (mapping == null) {
            return ModText.line("Keybinds", "No such action: " + action);
        }
        KeybindExtras.unbind(mapping);
        return ModText.line("Keybinds", Component.translatable(mapping.getName()).getString() + " is unbound now.");
    }

    private static Component listExtras() {
        Map<KeyMapping, List<InputConstants.Key>> all = KeybindExtras.all();
        if (all.isEmpty()) {
            return ModText.line("Keybinds", "No extra keys. /keybind extra add <action> <key>");
        }
        MutableComponent message = Component.empty().append(ModText.heading("Keybinds", "extra keys"));
        all.forEach((mapping, keys) -> message.append("\n").append(ModText.colored(
                Component.translatable(mapping.getName()).getString() + ": "
                        + String.join(", ", keys.stream().map(k -> k.getDisplayName().getString()).toList()), ModText.TEXT)));
        return message;
    }

    private static Component addExtra(String action, String keyName) {
        KeyMapping mapping = KeyMapping.get(action);
        if (mapping == null) {
            return ModText.line("Keybinds", "No such action: " + action);
        }
        InputConstants.Key key;
        try {
            key = InputConstants.getKey(keyName);
        } catch (RuntimeException e) {
            key = null;
        }
        String error = KeybindExtras.add(mapping, key);
        return ModText.line("Keybinds", error != null ? error : Component.translatable(mapping.getName()).getString()
                + " now also works on " + key.getDisplayName().getString() + ".");
    }

    private static Component removeExtra(String action, String keyName) {
        KeyMapping mapping = KeyMapping.get(action);
        if (mapping == null) {
            return ModText.line("Keybinds", "No such action: " + action);
        }
        InputConstants.Key key;
        try {
            key = InputConstants.getKey(keyName);
        } catch (RuntimeException e) {
            key = null;
        }
        boolean removed = key != null && KeybindExtras.remove(mapping, key);
        return ModText.line("Keybinds", removed ? "Removed." : "That action has no such extra key.");
    }
}
