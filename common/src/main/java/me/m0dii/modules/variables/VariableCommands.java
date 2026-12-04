package me.m0dii.modules.variables;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.DoubleArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import me.m0dii.platform.command.ClientCommandSource;
import me.m0dii.utils.ModText;

import java.util.Map;

import static me.m0dii.platform.command.ClientCommands.argument;
import static me.m0dii.platform.command.ClientCommands.literal;

/** {@code /var}: look at, change and define variables and your own placeholders. */
public final class VariableCommands {
    private VariableCommands() {
    }

    public static void register(CommandDispatcher<ClientCommandSource> dispatcher) {
        dispatcher.register(literal("var")
                .then(literal("list").executes(VariableCommands::list))
                .then(literal("get").then(argument("name", StringArgumentType.word())
                        .suggests((ctx, b) -> {
                            UserVariables.all().keySet().forEach(b::suggest);
                            return b.buildFuture();
                        })
                        .executes(ctx -> get(ctx, StringArgumentType.getString(ctx, "name")))))
                .then(literal("set").then(argument("name", StringArgumentType.word())
                        .suggests((ctx, b) -> {
                            UserVariables.all().keySet().forEach(b::suggest);
                            return b.buildFuture();
                        })
                        .then(argument("value", StringArgumentType.greedyString()).executes(VariableCommands::set))))
                .then(literal("add").then(argument("name", StringArgumentType.word())
                        .suggests((ctx, b) -> {
                            UserVariables.all().keySet().forEach(b::suggest);
                            return b.buildFuture();
                        })
                        .then(argument("amount", DoubleArgumentType.doubleArg()).executes(VariableCommands::add))))
                .then(literal("toggle").then(argument("name", StringArgumentType.word())
                        .suggests((ctx, b) -> {
                            UserVariables.all().keySet().forEach(b::suggest);
                            return b.buildFuture();
                        })
                        .executes(VariableCommands::toggle)))
                .then(literal("remove").then(argument("name", StringArgumentType.word())
                        .suggests((ctx, b) -> {
                            UserVariables.all().keySet().forEach(b::suggest);
                            return b.buildFuture();
                        })
                        .executes(VariableCommands::remove)))
                .then(literal("clear").executes(ctx -> {
                    int n = UserVariables.clear();
                    ctx.getSource().sendFeedback(ModText.line("var", "removed " + n + " variable(s)"));
                    return n;
                }))
                .then(literal("define").then(argument("name", StringArgumentType.word())
                        .then(argument("template", StringArgumentType.greedyString()).executes(VariableCommands::define))))
                .then(literal("undefine").then(argument("name", StringArgumentType.word())
                        .suggests((ctx, b) -> {
                            CustomPlaceholders.all().keySet().forEach(b::suggest);
                            return b.buildFuture();
                        })
                        .executes(VariableCommands::undefine)))
                .then(literal("defined").executes(VariableCommands::defined)));
    }

    private static int list(CommandContext<ClientCommandSource> ctx) {
        Map<String, String> all = UserVariables.all();
        if (all.isEmpty()) {
            ctx.getSource().sendFeedback(ModText.line("var", "no variables yet; /var set <name> <value>"));
            return 0;
        }
        all.forEach((k, v) -> ctx.getSource().sendFeedback(ModText.line("var", k + " = " + v)));
        return all.size();
    }

    private static int get(CommandContext<ClientCommandSource> ctx, String name) {
        String value = UserVariables.get(name);
        ctx.getSource().sendFeedback(ModText.line("var", value == null ? name + " is not set" : name + " = " + value));
        return value == null ? 0 : 1;
    }

    private static int set(CommandContext<ClientCommandSource> ctx) {
        String name = StringArgumentType.getString(ctx, "name");
        boolean ok = UserVariables.set(name, StringArgumentType.getString(ctx, "value"));
        ctx.getSource().sendFeedback(ModText.line("var", ok ? name + " = " + UserVariables.get(name, "")
                : "invalid name (letters, digits, _ . -) or too many variables"));
        return ok ? 1 : 0;
    }

    private static int add(CommandContext<ClientCommandSource> ctx) {
        String name = StringArgumentType.getString(ctx, "name");
        if (!UserVariables.validName(name)) {
            ctx.getSource().sendFeedback(ModText.line("var", "invalid name"));
            return 0;
        }
        double next = UserVariables.add(name, DoubleArgumentType.getDouble(ctx, "amount"));
        ctx.getSource().sendFeedback(ModText.line("var", name + " = " + UserVariables.format(next)));
        return 1;
    }

    private static int toggle(CommandContext<ClientCommandSource> ctx) {
        String name = StringArgumentType.getString(ctx, "name");
        if (!UserVariables.validName(name)) {
            ctx.getSource().sendFeedback(ModText.line("var", "invalid name"));
            return 0;
        }
        ctx.getSource().sendFeedback(ModText.line("var", name + " = " + UserVariables.toggle(name)));
        return 1;
    }

    private static int remove(CommandContext<ClientCommandSource> ctx) {
        String name = StringArgumentType.getString(ctx, "name");
        boolean removed = UserVariables.remove(name);
        ctx.getSource().sendFeedback(ModText.line("var", removed ? "removed " + name : name + " is not set"));
        return removed ? 1 : 0;
    }

    private static int define(CommandContext<ClientCommandSource> ctx) {
        String name = StringArgumentType.getString(ctx, "name");
        boolean ok = CustomPlaceholders.define(name, StringArgumentType.getString(ctx, "template"));
        ctx.getSource().sendFeedback(ModText.line("var", ok ? "{" + name + "} defined" : "invalid name (start with a letter; not var.*) or too many"));
        return ok ? 1 : 0;
    }

    private static int undefine(CommandContext<ClientCommandSource> ctx) {
        String name = StringArgumentType.getString(ctx, "name");
        boolean removed = CustomPlaceholders.remove(name);
        ctx.getSource().sendFeedback(ModText.line("var", removed ? "removed {" + name + "}" : "{" + name + "} is not defined"));
        return removed ? 1 : 0;
    }

    private static int defined(CommandContext<ClientCommandSource> ctx) {
        Map<String, String> all = CustomPlaceholders.all();
        if (all.isEmpty()) {
            ctx.getSource().sendFeedback(ModText.line("var", "no custom placeholders; /var define <name> <template>"));
            return 0;
        }
        all.forEach((k, v) -> ctx.getSource().sendFeedback(ModText.line("var", "{" + k + "} = " + v)));
        return all.size();
    }
}
