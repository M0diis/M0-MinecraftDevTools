package me.m0dii.platform.command;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.suggestion.Suggestion;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class ClientCommandBridgeTest {

    /** Stands in for a loader's native command source. */
    private record NativeSource(List<String> messages, boolean operator) {
    }

    private record Adapter(NativeSource source) implements ClientCommandSource {
        @Override
        public void sendFeedback(Component message) {
            source.messages().add(message.getString());
        }

        @Override
        public void sendError(Component message) {
            source.messages().add("error: " + message.getString());
        }

        @Override
        public Minecraft getClient() {
            return null;
        }
    }

    private static CommandDispatcher<NativeSource> bridge(CommandDispatcher<ClientCommandSource> neutral,
                                                          CommandDispatcher<NativeSource> target) {
        ClientCommandBridge.copy(neutral, target, Adapter::new);
        return target;
    }

    private static NativeSource source(boolean operator) {
        return new NativeSource(new ArrayList<>(), operator);
    }

    @Test
    void completesSubCommandsOfACommandTheServerAlsoHas() {
        CommandDispatcher<ClientCommandSource> neutral = new CommandDispatcher<>();
        neutral.register(ClientCommands.literal("waypoint")
                .then(ClientCommands.literal("list").executes(context -> 1))
                .then(ClientCommands.literal("delete")
                        .then(ClientCommands.argument("id", StringArgumentType.word()).executes(context -> 1))));
        CommandDispatcher<NativeSource> server = new CommandDispatcher<>();
        server.register(LiteralArgumentBuilder.<NativeSource>literal("waypoint")
                .then(LiteralArgumentBuilder.literal("list"))
                .then(LiteralArgumentBuilder.literal("modify")));

        ClientCommandBridge.addMissing(neutral.getRoot(), server.getRoot(), Adapter::new);

        List<String> suggestions = server.getCompletionSuggestions(server.parse("waypoint ", source(false)))
                .join().getList().stream().map(Suggestion::getText).sorted().toList();
        assertEquals(List.of("delete", "list", "modify"), suggestions);
        assertEquals(1, server.getRoot().getChild("waypoint").getChild("delete").getChildren().size());
    }

    @Test
    void runsCommandsWithArgumentsAgainstTheAdaptedSource() throws CommandSyntaxException {
        CommandDispatcher<ClientCommandSource> neutral = new CommandDispatcher<>();
        neutral.register(ClientCommands.literal("up")
                .then(ClientCommands.argument("blocks", IntegerArgumentType.integer(1, 10))
                        .executes(context -> {
                            int blocks = IntegerArgumentType.getInteger(context, "blocks");
                            context.getSource().sendFeedback(Component.literal("up " + blocks));
                            return blocks;
                        })));
        NativeSource source = source(false);

        int result = bridge(neutral, new CommandDispatcher<>()).execute("up 7", source);

        assertEquals(7, result);
        assertEquals(List.of("up 7"), source.messages());
    }

    @Test
    void checksRequirementsAgainstTheAdaptedSource() {
        CommandDispatcher<ClientCommandSource> neutral = new CommandDispatcher<>();
        neutral.register(ClientCommands.literal("secret")
                .requires(source -> ((Adapter) source).source().operator())
                .executes(context -> 1));
        CommandDispatcher<NativeSource> target = bridge(neutral, new CommandDispatcher<>());

        assertThrows(CommandSyntaxException.class, () -> target.execute("secret", source(false)));
        assertEquals(1, target.getRoot().getChild("secret").canUse(source(true)) ? 1 : 0);
    }

    @Test
    void forwardsSuggestionRequests() {
        CommandDispatcher<ClientCommandSource> neutral = new CommandDispatcher<>();
        neutral.register(ClientCommands.literal("give")
                .then(ClientCommands.argument("count", IntegerArgumentType.integer())
                        .suggests((context, builder) -> {
                            context.getSource().sendFeedback(Component.literal("suggesting"));
                            return builder.suggest(64).suggest(1).buildFuture();
                        })
                        .executes(context -> 1)));
        CommandDispatcher<NativeSource> target = bridge(neutral, new CommandDispatcher<>());
        NativeSource source = source(false);

        List<String> suggestions = target.getCompletionSuggestions(target.parse("give ", source)).join()
                .getList().stream().map(Suggestion::getText).toList();

        assertEquals(List.of("1", "64"), suggestions);
        assertEquals(List.of("suggesting"), source.messages());
    }

    @Test
    void mergesWithCommandsAlreadyInTheNativeDispatcher() throws CommandSyntaxException {
        CommandDispatcher<NativeSource> target = new CommandDispatcher<>();
        target.register(com.mojang.brigadier.builder.LiteralArgumentBuilder.<NativeSource>literal("tool")
                .then(com.mojang.brigadier.builder.LiteralArgumentBuilder.<NativeSource>literal("other")
                        .executes(context -> 2)));
        CommandDispatcher<ClientCommandSource> neutral = new CommandDispatcher<>();
        neutral.register(ClientCommands.literal("tool")
                .then(ClientCommands.literal("ours").executes(context -> 3)));

        bridge(neutral, target);

        assertEquals(2, target.execute("tool other", source(false)));
        assertEquals(3, target.execute("tool ours", source(false)));
    }

    @Test
    void rejectsRedirectsInsteadOfSilentlyDroppingThem() {
        CommandDispatcher<ClientCommandSource> neutral = new CommandDispatcher<>();
        var original = neutral.register(ClientCommands.literal("original").executes(context -> 1));
        neutral.register(ClientCommands.literal("alias").redirect(original));

        assertThrows(IllegalStateException.class, () -> bridge(neutral, new CommandDispatcher<>()));
    }
}
