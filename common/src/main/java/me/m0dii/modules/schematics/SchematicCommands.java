package me.m0dii.modules.schematics;

import me.m0dii.utils.ModText;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import me.m0dii.platform.command.ClientCommandRegistrationCallback;
import me.m0dii.platform.command.ClientCommandSource;
import me.m0dii.platform.command.ClientCommands;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;

import java.util.List;
import java.util.function.Supplier;

/** {@code //litematic}: the schematic actions as client commands. Not {@code //schem}, which is WorldEdit's. */
final class SchematicCommands {
    private static final int SHOWN_MATERIALS = 20;

    private SchematicCommands() {
    }

    static void register() {
        ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) -> {
            LiteralArgumentBuilder<ClientCommandSource> root = ClientCommands.literal("/litematic")
                    .requires(source -> SchematicModule.INSTANCE.isEnabled());
            root.then(ClientCommands.literal("list").executes(context -> {
                List<String> names = SchematicFiles.list();
                return say(context.getSource(), names.isEmpty() ? "No schematics in " + SchematicFiles.folder()
                        : "Schematics: " + String.join(", ", names));
            }));
            root.then(ClientCommands.literal("load")
                    .then(ClientCommands.argument("name", StringArgumentType.greedyString())
                            .suggests((context, builder) -> {
                                String typed = builder.getRemaining();
                                SchematicFiles.list().stream()
                                        .filter(name -> name.regionMatches(true, 0, typed, 0, typed.length()))
                                        .forEach(builder::suggest);
                                return builder.buildFuture();
                            })
                            .executes(context -> say(context.getSource(),
                                    SchematicSession.load(StringArgumentType.getString(context, "name"))))));
            // "save" refuses to replace a file; "overwrite" is the explicit way to do that.
            for (boolean overwrite : new boolean[]{false, true}) {
                root.then(ClientCommands.literal(overwrite ? "overwrite" : "save")
                        .then(ClientCommands.argument("name", StringArgumentType.greedyString()).executes(context -> {
                            ClientCommandSource source = context.getSource();
                            SchematicSession.saveSelection(StringArgumentType.getString(context, "name"), overwrite,
                                    message -> say(source, message));
                            return 1;
                        })));
            }
            root.then(simple("adjust", SchematicModule.INSTANCE::requestAdjustScreen));
            root.then(simple("here", SchematicSession::moveToPlayer));
            root.then(simple("rotate", SchematicSession::rotate));
            root.then(simple("mirror", SchematicSession::mirror));
            root.then(simple("unload", SchematicSession::unload));
            LiteralArgumentBuilder<ClientCommandSource> move = ClientCommands.literal("move");
            for (Direction direction : Direction.values()) {
                move.then(ClientCommands.literal(direction.getName())
                        .executes(context -> say(context.getSource(), SchematicSession.move(direction, 1)))
                        .then(ClientCommands.argument("blocks", IntegerArgumentType.integer(1, 10_000))
                                .executes(context -> say(context.getSource(), SchematicSession.move(direction,
                                        IntegerArgumentType.getInteger(context, "blocks"))))));
            }
            root.then(move);
            root.then(ClientCommands.literal("layer")
                    .then(simple("all", () -> SchematicSession.setLayer(-1)))
                    .then(simple("up", () -> SchematicSession.stepLayer(1)))
                    .then(simple("down", () -> SchematicSession.stepLayer(-1)))
                    .then(ClientCommands.argument("number", IntegerArgumentType.integer(1))
                            .executes(context -> say(context.getSource(), SchematicSession.setLayer(
                                    IntegerArgumentType.getInteger(context, "number") - 1)))));
            // Plain paste leaves existing blocks where the schematic has air.
            root.then(simple("paste", () -> SchematicSession.paste(false))
                    .then(simple("air", () -> SchematicSession.paste(true))));
            root.then(ClientCommands.literal("materials").executes(context -> {
                List<SchematicSession.Material> materials = SchematicSession.materials();
                if (materials.isEmpty()) {
                    return say(context.getSource(), "Load a schematic first.");
                }
                say(context.getSource(), "Materials (needed / placed / in inventory):");
                materials.stream().limit(SHOWN_MATERIALS).forEach(material -> say(context.getSource(),
                        "  " + material.item().getDefaultInstance().getHoverName().getString() + ": "
                                + material.required() + " / " + material.placed() + " / " + material.inInventory()));
                if (materials.size() > SHOWN_MATERIALS) {
                    say(context.getSource(), "  … and " + (materials.size() - SHOWN_MATERIALS)
                            + " more; the Schematics tab lists all.");
                }
                return 1;
            }));
            dispatcher.register(root);
        });
    }

    private static LiteralArgumentBuilder<ClientCommandSource> simple(String name, Supplier<String> action) {
        return ClientCommands.literal(name).executes(context -> say(context.getSource(), action.get()));
    }

    private static int say(ClientCommandSource source, String message) {
        source.sendFeedback(ModText.line("Schematic", message));
        return 1;
    }
}
