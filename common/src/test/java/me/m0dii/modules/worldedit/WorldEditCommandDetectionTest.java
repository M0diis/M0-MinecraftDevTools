package me.m0dii.modules.worldedit;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.tree.RootCommandNode;
import me.m0dii.platform.command.ClientCommandRegistrationCallback;
import me.m0dii.platform.command.ClientCommandSource;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class WorldEditCommandDetectionTest {
    @Test
    void detectsDoubleSlashAliasStyleCommands() {
        RootCommandNode<Object> root = new RootCommandNode<>();
        root.addChild(LiteralArgumentBuilder.literal("/set").build());
        root.addChild(LiteralArgumentBuilder.literal("/pos1").build());
        root.addChild(LiteralArgumentBuilder.literal("/copy").build());
        root.addChild(LiteralArgumentBuilder.literal("/paste").build());
        root.addChild(LiteralArgumentBuilder.literal("/schem").build());

        assertTrue(WorldEditClientCommands.hasNativeWorldEditCommandSignature(root));
    }

    @Test
    void detectsServerWorldEditRootAlias() {
        RootCommandNode<Object> root = new RootCommandNode<>();
        root.addChild(LiteralArgumentBuilder.literal("worldedit").build());

        assertTrue(WorldEditClientCommands.hasNativeWorldEditCommandSignature(root));
    }

    @Test
    void requiresCompleteSignatureWhenNoRootAliasExists() {
        RootCommandNode<Object> root = new RootCommandNode<>();
        root.addChild(LiteralArgumentBuilder.literal("/set").build());
        root.addChild(LiteralArgumentBuilder.literal("/pos1").build());
        root.addChild(LiteralArgumentBuilder.literal("/copy").build());

        assertFalse(WorldEditClientCommands.hasNativeWorldEditCommandSignature(root));
    }

    @Test
    void doesNotMistakeTheModsOwnCommandsForWorldEdit() {
        WorldEditClientCommands.register();
        WorldEditClipboardCommands.register();
        CommandDispatcher<ClientCommandSource> merged = new CommandDispatcher<>();
        ClientCommandRegistrationCallback.EVENT.listeners().forEach(listener -> listener.register(merged, null));

        assertNotNull(merged.getRoot().getChild("/set"));
        assertFalse(WorldEditClientCommands.hasNativeWorldEditCommandSignature(merged.getRoot()));
    }
}
