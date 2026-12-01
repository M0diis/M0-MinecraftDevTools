package me.m0dii.modules.worldedit;

import me.m0dii.utils.ModText;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import me.m0dii.platform.command.ClientCommandRegistrationCallback;
import me.m0dii.platform.command.ClientCommandSource;
import me.m0dii.platform.command.ClientCommands;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;

import java.util.function.Supplier;

/** {@code //copy}, {@code //paste}, {@code //rotate}, {@code //flip}, {@code //preview} and {@code //clearclipboard}. */
final class WorldEditClipboardCommands {
    private WorldEditClipboardCommands() {
    }

    static void register() {
        ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) -> {
            dispatcher.register(command("/copy").executes(context -> {
                ClientCommandSource source = context.getSource();
                WorldEditClipboard.copy(message -> say(source, message));
                return 1;
            }));
            // As in WorldEdit, -a leaves out the air of the clipboard.
            dispatcher.register(command("/paste")
                    .executes(context -> say(context.getSource(), WorldEditClipboard.paste(false)))
                    .then(ClientCommands.literal("-a")
                            .executes(context -> say(context.getSource(), WorldEditClipboard.paste(true)))));
            dispatcher.register(command("/rotate")
                    .executes(context -> say(context.getSource(), WorldEditClipboard.rotate(90)))
                    .then(ClientCommands.argument("degrees", IntegerArgumentType.integer(-360, 360))
                            .suggests((context, builder) -> builder.suggest(90).suggest(180).suggest(270).buildFuture())
                            .executes(context -> say(context.getSource(),
                                    WorldEditClipboard.rotate(IntegerArgumentType.getInteger(context, "degrees"))))));
            // Without a direction, the clipboard is flipped the way the player looks.
            LiteralArgumentBuilder<ClientCommandSource> flip = command("/flip").executes(context -> {
                var player = context.getSource().getClient().player;
                if (player == null) {
                    return 0;
                }
                Direction looking = player.getXRot() > 60 ? Direction.DOWN
                        : player.getXRot() < -60 ? Direction.UP : player.getDirection();
                return say(context.getSource(), WorldEditClipboard.flip(looking));
            });
            for (Direction direction : Direction.values()) {
                flip.then(ClientCommands.literal(direction.getName())
                        .executes(context -> say(context.getSource(), WorldEditClipboard.flip(direction))));
            }
            dispatcher.register(flip);
            dispatcher.register(simple("/preview", WorldEditClipboard::togglePreview));
            dispatcher.register(simple("/clearclipboard", WorldEditClipboard::clear));
        });
    }

    private static LiteralArgumentBuilder<ClientCommandSource> command(String name) {
        return ClientCommands.literal(name).requires(WorldEditClientCommands::canUseEditCommands);
    }

    private static LiteralArgumentBuilder<ClientCommandSource> simple(String name, Supplier<String> action) {
        return command(name).executes(context -> say(context.getSource(), action.get()));
    }

    private static int say(ClientCommandSource source, String message) {
        source.sendFeedback(ModText.line("WE", message));
        return 1;
    }
}
