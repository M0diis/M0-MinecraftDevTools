package me.m0dii.modules.variables;

import me.m0dii.modules.macros.MacroPlaceholderProvider;
import me.m0dii.modules.macros.MacroPlaceholders;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.player.Player;

import java.util.ArrayList;
import java.util.List;

/** {@code {var.name}}, your own placeholders, and the placeholder functions. */
public final class UserPlaceholderProvider implements MacroPlaceholderProvider {
    private static final UserPlaceholderProvider INSTANCE = new UserPlaceholderProvider();
    private static final ThreadLocal<Integer> DEPTH = ThreadLocal.withInitial(() -> 0);

    private UserPlaceholderProvider() {
    }

    public static void register() {
        MacroPlaceholders.registerProvider(INSTANCE);
    }

    @Override
    public String getProviderId() {
        return "user";
    }

    @Override
    public List<String> getPlaceholderDocs() {
        List<String> docs = new ArrayList<>();
        docs.add("[Variables]");
        docs.add("{var.<name>} a saved value; {var.<name>|upper}. Set with /var, the Set variable action or m0.vars");
        UserVariables.all().keySet().stream().limit(12).forEach(n -> docs.add("{var." + n + "}"));
        docs.add("");
        docs.add("[Functions]");
        for (PlaceholderFunctions.Doc d : PlaceholderFunctions.DOCS) {
            docs.add("{" + d.example() + "}  " + d.text());
        }
        docs.add("");
        docs.add("[Your placeholders]  (/placeholder custom)");
        CustomPlaceholders.all().forEach((name, template) -> docs.add("{" + name + "}  =  " + template));
        return docs;
    }

    @Override
    public List<String> getKnownPlaceholderTokens() {
        List<String> tokens = new ArrayList<>();
        UserVariables.all().keySet().forEach(n -> tokens.add("var." + n));
        tokens.addAll(CustomPlaceholders.all().keySet());
        for (PlaceholderFunctions.Doc d : PlaceholderFunctions.DOCS) {
            tokens.add(d.example());
        }
        return tokens;
    }

    @Override
    public String resolvePlaceholder(String token, Minecraft client, Player player, boolean canvasMode) {
        if (token.startsWith("var.")) {
            String name = token.substring(4);
            String fallback = "";
            int colon = name.indexOf(':');
            if (colon > 0) {
                fallback = name.substring(colon + 1);
                name = name.substring(0, colon);
            }
            return UserVariables.get(name, fallback);
        }
        String custom = CustomPlaceholders.template(token);
        if (custom != null) {
            int depth = DEPTH.get();
            if (depth >= 4) {
                return "";
            }
            DEPTH.set(depth + 1);
            try {
                return MacroPlaceholders.expand(client, custom);
            } finally {
                DEPTH.set(depth);
            }
        }
        return PlaceholderFunctions.evaluate(token);
    }
}
