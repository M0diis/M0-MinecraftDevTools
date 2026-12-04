package me.m0dii.platform.command;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.builder.ArgumentBuilder;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import com.mojang.brigadier.tree.ArgumentCommandNode;
import com.mojang.brigadier.tree.CommandNode;
import net.minecraft.commands.CommandBuildContext;

import java.util.function.Function;
import java.util.function.Predicate;

/**
 * Copies the loader-neutral client command tree into a loader's native dispatcher, adapting the command source on
 * every execution, requirement check and suggestion request.
 */
public final class ClientCommandBridge {
    /** The tree built by the last {@link #register}, for {@link #addSuggestions}. */
    private static volatile CommandDispatcher<ClientCommandSource> registered;

    private ClientCommandBridge() {
    }

    public static <S> void register(CommandDispatcher<S> target, CommandBuildContext registryAccess,
                                    Function<S, ClientCommandSource> adapter) {
        CommandDispatcher<ClientCommandSource> neutral = new CommandDispatcher<>();
        for (ClientCommandRegistrationCallback callback : ClientCommandRegistrationCallback.EVENT.listeners()) {
            callback.register(neutral, registryAccess);
        }
        registered = neutral;
        copy(neutral, target, adapter);
    }

    /**
     * Makes sure every client command can be tab completed in the dispatcher built from the server's command tree.
     * The loaders add client commands to it, but drop all sub commands of a command whose name the server also uses
     * (vanilla's {@code /waypoint}), because the new node is merged away before its children are attached.
     */
    public static <S> void addSuggestions(CommandDispatcher<S> serverTree) {
        CommandDispatcher<ClientCommandSource> tree = registered;
        if (tree != null) {
            addMissing(tree.getRoot(), serverTree.getRoot(), source -> LocalCommandSource.INSTANCE);
        }
    }

    static <S> void addMissing(CommandNode<ClientCommandSource> from, CommandNode<S> to,
                               Function<S, ClientCommandSource> adapter) {
        for (CommandNode<ClientCommandSource> child : from.getChildren()) {
            CommandNode<S> existing = to.getChild(child.getName());
            if (existing == null) {
                to.addChild(copyNode(child, adapter));
            } else {
                addMissing(child, existing, adapter);
            }
        }
    }

    static <S> void copy(CommandDispatcher<ClientCommandSource> from, CommandDispatcher<S> to,
                         Function<S, ClientCommandSource> adapter) {
        for (CommandNode<ClientCommandSource> child : from.getRoot().getChildren()) {
            // addChild merges with a node of the same name that is already registered.
            to.getRoot().addChild(copyNode(child, adapter));
        }
    }

    private static <S> CommandNode<S> copyNode(CommandNode<ClientCommandSource> node,
                                               Function<S, ClientCommandSource> adapter) {
        if (node.getRedirect() != null) {
            throw new IllegalStateException("Redirecting client commands are not supported: " + node.getName());
        }

        ArgumentBuilder<S, ?> builder = createBuilder(node, adapter);

        Predicate<ClientCommandSource> requirement = node.getRequirement();
        builder.requires(source -> requirement.test(adapter.apply(source)));

        Command<ClientCommandSource> command = node.getCommand();
        if (command != null) {
            builder.executes(context -> command.run(adapt(context, adapter)));
        }

        CommandNode<S> copy = builder.build();
        for (CommandNode<ClientCommandSource> child : node.getChildren()) {
            copy.addChild(copyNode(child, adapter));
        }
        return copy;
    }

    @SuppressWarnings("unchecked")
    private static <S> ArgumentBuilder<S, ?> createBuilder(CommandNode<ClientCommandSource> node,
                                                           Function<S, ClientCommandSource> adapter) {
        if (!(node instanceof ArgumentCommandNode<?, ?>)) {
            return LiteralArgumentBuilder.literal(node.getName());
        }

        ArgumentCommandNode<ClientCommandSource, Object> argument =
                (ArgumentCommandNode<ClientCommandSource, Object>) node;
        RequiredArgumentBuilder<S, Object> builder = RequiredArgumentBuilder.argument(argument.getName(), argument.getType());
        SuggestionProvider<ClientCommandSource> suggestions = argument.getCustomSuggestions();
        if (suggestions != null) {
            builder.suggests((context, suggestionsBuilder) ->
                    suggestions.getSuggestions(adapt(context, adapter), suggestionsBuilder));
        }
        return builder;
    }

    /**
     * Rebuilds the context around the neutral source. Brigadier's {@code copyFor} keeps the parsed arguments but is
     * typed to a single source type; generics are erased, so the raw call is safe.
     */
    @SuppressWarnings({"unchecked", "rawtypes"})
    private static <S> CommandContext<ClientCommandSource> adapt(CommandContext<S> context,
                                                                Function<S, ClientCommandSource> adapter) {
        return ((CommandContext) context).copyFor(adapter.apply(context.getSource()));
    }
}
