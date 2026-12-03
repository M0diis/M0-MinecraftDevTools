package me.m0dii.modules.worldedit;

import me.m0dii.modules.schematics.SchematicPayloads;
import me.m0dii.modules.debugdraw.DebugDrawScreen;
import me.m0dii.modules.debugdraw.RegionSelection;
import me.m0dii.utils.ModText;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.suggestion.Suggestions;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;
import com.mojang.brigadier.tree.RootCommandNode;
import me.m0dii.modules.debugdraw.DebugDrawManager;
import me.m0dii.platform.command.ClientCommandRegistrationCallback;
import me.m0dii.platform.command.ClientCommands;
import me.m0dii.platform.command.ClientCommandSource;
import me.m0dii.platform.network.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ServerboundSetCreativeModeSlotPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;

import java.util.List;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;

public final class WorldEditClientCommands {
    // Both loaders merge client commands into the server's command tree, so the signature has to include commands this
    // mod does not provide (//copy, //paste). Otherwise it finds its own //set and //pos1 and switches itself off.
    private static final List<List<String>> WORLD_EDIT_SERVER_SIGNATURES = List.of(
            List.of("/set", "set"),
            List.of("/pos1", "pos1"),
            List.of("/copy", "copy"),
            List.of("/paste", "paste"),
            // The mod has all of the above and //cut itself, so one command it lacks is needed to tell WorldEdit apart.
            List.of("/schem", "schem", "/schematic", "schematic")
    );
    private static final List<String> WORLD_EDIT_SERVER_ROOT_ALIASES = List.of("worldedit", "we");

    private WorldEditClientCommands() {
    }

    public static void register() {
        ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) -> {
            dispatcher.register(ClientCommands.literal("/expand")
                    .requires(WorldEditClientCommands::canUseLocalSelectionCommands)
                    .executes(WorldEditClientCommands::showExpandUsage)
                    .then(ClientCommands.argument("args", StringArgumentType.greedyString())
                            .suggests(WorldEditClientCommands::suggestExpandArgs)
                            .executes(ctx -> handleExpand(ctx, StringArgumentType.getString(ctx, "args")))));

            dispatcher.register(ClientCommands.literal("/contract")
                    .requires(WorldEditClientCommands::canUseLocalSelectionCommands)
                    .executes(WorldEditClientCommands::showContractUsage)
                    .then(ClientCommands.argument("args", StringArgumentType.greedyString())
                            .suggests(WorldEditClientCommands::suggestContractArgs)
                            .executes(ctx -> handleContract(ctx, StringArgumentType.getString(ctx, "args")))));

            dispatcher.register(ClientCommands.literal("/shift")
                    .requires(WorldEditClientCommands::canUseLocalSelectionCommands)
                    .executes(WorldEditClientCommands::showShiftUsage)
                    .then(ClientCommands.argument("args", StringArgumentType.greedyString())
                            .suggests(WorldEditClientCommands::suggestShiftArgs)
                            .executes(ctx -> handleShift(ctx, StringArgumentType.getString(ctx, "args")))));

            dispatcher.register(ClientCommands.literal("/outset")
                    .requires(WorldEditClientCommands::canUseLocalSelectionCommands)
                    .executes(WorldEditClientCommands::showOutsetUsage)
                    .then(ClientCommands.argument("args", StringArgumentType.greedyString())
                            .suggests(WorldEditClientCommands::suggestOutsetArgs)
                            .executes(ctx -> handleOutset(ctx, StringArgumentType.getString(ctx, "args")))));

            dispatcher.register(ClientCommands.literal("/inset")
                    .requires(WorldEditClientCommands::canUseLocalSelectionCommands)
                    .executes(WorldEditClientCommands::showInsetUsage)
                    .then(ClientCommands.argument("args", StringArgumentType.greedyString())
                            .suggests(WorldEditClientCommands::suggestInsetArgs)
                            .executes(ctx -> handleInset(ctx, StringArgumentType.getString(ctx, "args")))));

            dispatcher.register(ClientCommands.literal("/set")
                    .requires(WorldEditClientCommands::canUseEditCommands)
                    .executes(WorldEditClientCommands::showSetUsage)
                    .then(ClientCommands.argument("args", StringArgumentType.greedyString())
                            .suggests(WorldEditClientCommands::suggestSetArgs)
                            .executes(ctx -> handleSet(ctx, StringArgumentType.getString(ctx, "args")))));

            dispatcher.register(ClientCommands.literal("/replace")
                    .requires(WorldEditClientCommands::canUseEditCommands)
                    .executes(WorldEditClientCommands::showReplaceUsage)
                    .then(ClientCommands.argument("args", StringArgumentType.greedyString())
                            .suggests(WorldEditClientCommands::suggestReplaceArgs)
                            .executes(ctx -> handleReplace(ctx, StringArgumentType.getString(ctx, "args")))));

            dispatcher.register(ClientCommands.literal("/walls")
                    .requires(WorldEditClientCommands::canUseEditCommands)
                    .executes(WorldEditClientCommands::showWallsUsage)
                    .then(ClientCommands.argument("args", StringArgumentType.greedyString())
                            .suggests(WorldEditClientCommands::suggestSetArgs)
                            .executes(ctx -> handleSurfaceFill(ctx, StringArgumentType.getString(ctx, "args"),
                                    "//walls", WorldEditSyncPayloads.Operation.WALLS))));

            dispatcher.register(ClientCommands.literal("/floor")
                    .requires(WorldEditClientCommands::canUseEditCommands)
                    .executes(WorldEditClientCommands::showFloorUsage)
                    .then(ClientCommands.argument("args", StringArgumentType.greedyString())
                            .suggests(WorldEditClientCommands::suggestSetArgs)
                            .executes(ctx -> handleSurfaceFill(ctx, StringArgumentType.getString(ctx, "args"),
                                    "//floor", WorldEditSyncPayloads.Operation.FLOOR))));

            dispatcher.register(ClientCommands.literal("/roof")
                    .requires(WorldEditClientCommands::canUseEditCommands)
                    .executes(WorldEditClientCommands::showRoofUsage)
                    .then(ClientCommands.argument("args", StringArgumentType.greedyString())
                            .suggests(WorldEditClientCommands::suggestSetArgs)
                            .executes(ctx -> handleSurfaceFill(ctx, StringArgumentType.getString(ctx, "args"),
                                    "//roof", WorldEditSyncPayloads.Operation.ROOF))));

            dispatcher.register(ClientCommands.literal("/enclose")
                    .requires(WorldEditClientCommands::canUseEditCommands)
                    .executes(WorldEditClientCommands::showEncloseUsage)
                    .then(ClientCommands.argument("args", StringArgumentType.greedyString())
                            .suggests(WorldEditClientCommands::suggestSetArgs)
                            .executes(ctx -> handleSurfaceFill(ctx, StringArgumentType.getString(ctx, "args"),
                                    "//enclose", WorldEditSyncPayloads.Operation.ENCLOSE))));

            dispatcher.register(ClientCommands.literal("/faces")
                    .requires(WorldEditClientCommands::canUseEditCommands)
                    .executes(WorldEditClientCommands::showEncloseUsage)
                    .then(ClientCommands.argument("args", StringArgumentType.greedyString())
                            .suggests(WorldEditClientCommands::suggestSetArgs)
                            .executes(ctx -> handleSurfaceFill(ctx, StringArgumentType.getString(ctx, "args"),
                                    "//faces", WorldEditSyncPayloads.Operation.ENCLOSE))));

            dispatcher.register(ClientCommands.literal("/outline")
                    .requires(WorldEditClientCommands::canUseEditCommands)
                    .executes(WorldEditClientCommands::showEncloseUsage)
                    .then(ClientCommands.argument("args", StringArgumentType.greedyString())
                            .suggests(WorldEditClientCommands::suggestSetArgs)
                            .executes(ctx -> handleSurfaceFill(ctx, StringArgumentType.getString(ctx, "args"),
                                    "//outline", WorldEditSyncPayloads.Operation.ENCLOSE))));

            dispatcher.register(ClientCommands.literal("/stack")
                    .requires(WorldEditClientCommands::canUseEditCommands)
                    .executes(WorldEditClientCommands::showStackUsage)
                    .then(ClientCommands.argument("args", StringArgumentType.greedyString())
                            .suggests(WorldEditClientCommands::suggestStackArgs)
                            .executes(ctx -> handleStack(ctx, StringArgumentType.getString(ctx, "args")))));

            dispatcher.register(ClientCommands.literal("/move")
                    .requires(WorldEditClientCommands::canUseEditCommands)
                    .executes(WorldEditClientCommands::showMoveUsage)
                    .then(ClientCommands.argument("args", StringArgumentType.greedyString())
                            .suggests(WorldEditClientCommands::suggestMoveArgs)
                            .executes(ctx -> handleMove(ctx, StringArgumentType.getString(ctx, "args")))));

            dispatcher.register(ClientCommands.literal("/undo")
                    .requires(WorldEditClientCommands::canUseEditCommands)
                    .executes(WorldEditClientCommands::handleUndo));

            dispatcher.register(ClientCommands.literal("/redo")
                    .requires(WorldEditClientCommands::canUseEditCommands)
                    .executes(WorldEditClientCommands::handleRedo));

            dispatcher.register(ClientCommands.literal("/cyl")
                    .requires(WorldEditClientCommands::canUseEditCommands)
                    .executes(WorldEditClientCommands::showCylUsage)
                    .then(ClientCommands.argument("args", StringArgumentType.greedyString())
                            .suggests(WorldEditClientCommands::suggestCylArgs)
                            .executes(ctx -> handleCylinder(ctx, StringArgumentType.getString(ctx, "args"), false))));

            dispatcher.register(ClientCommands.literal("/hcyl")
                    .requires(WorldEditClientCommands::canUseEditCommands)
                    .executes(WorldEditClientCommands::showHCylUsage)
                    .then(ClientCommands.argument("args", StringArgumentType.greedyString())
                            .suggests(WorldEditClientCommands::suggestCylArgs)
                            .executes(ctx -> handleCylinder(ctx, StringArgumentType.getString(ctx, "args"), true))));

            dispatcher.register(ClientCommands.literal("/sphere")
                    .requires(WorldEditClientCommands::canUseEditCommands)
                    .executes(WorldEditClientCommands::showSphereUsage)
                    .then(ClientCommands.argument("args", StringArgumentType.greedyString())
                            .suggests(WorldEditClientCommands::suggestSphereArgs)
                            .executes(ctx -> handleSphere(ctx, StringArgumentType.getString(ctx, "args"), false))));

            dispatcher.register(ClientCommands.literal("/hsphere")
                    .requires(WorldEditClientCommands::canUseEditCommands)
                    .executes(WorldEditClientCommands::showHSphereUsage)
                    .then(ClientCommands.argument("args", StringArgumentType.greedyString())
                            .suggests(WorldEditClientCommands::suggestSphereArgs)
                            .executes(ctx -> handleSphere(ctx, StringArgumentType.getString(ctx, "args"), true))));

            dispatcher.register(ClientCommands.literal("/wand")
                    .requires(WorldEditClientCommands::canUseLocalSelectionCommands)
                    .executes(ctx -> handleWand(ctx, "default"))
                    .then(ClientCommands.argument("args", StringArgumentType.greedyString())
                            .suggests(WorldEditClientCommands::suggestWandArgs)
                            .executes(ctx -> handleWand(ctx, StringArgumentType.getString(ctx, "args")))));

            dispatcher.register(ClientCommands.literal("/pos1")
                    .requires(WorldEditClientCommands::canUseLocalSelectionCommands)
                    .executes(ctx -> handlePos(ctx, false, "look"))
                    .then(ClientCommands.argument("args", StringArgumentType.greedyString())
                            .suggests(WorldEditClientCommands::suggestPosArgs)
                            .executes(ctx -> handlePos(ctx, false, StringArgumentType.getString(ctx, "args")))));

            dispatcher.register(ClientCommands.literal("/pos2")
                    .requires(WorldEditClientCommands::canUseLocalSelectionCommands)
                    .executes(ctx -> handlePos(ctx, true, "look"))
                    .then(ClientCommands.argument("args", StringArgumentType.greedyString())
                            .suggests(WorldEditClientCommands::suggestPosArgs)
                            .executes(ctx -> handlePos(ctx, true, StringArgumentType.getString(ctx, "args")))));

            dispatcher.register(ClientCommands.literal("/desel")
                    .requires(WorldEditClientCommands::canUseLocalSelectionCommands)
                    .executes(WorldEditClientCommands::clearSelection));

            dispatcher.register(ClientCommands.literal("/deselect")
                    .requires(WorldEditClientCommands::canUseLocalSelectionCommands)
                    .executes(WorldEditClientCommands::clearSelection));

            dispatcher.register(ClientCommands.literal("/size")
                    .requires(WorldEditClientCommands::canUseLocalSelectionCommands)
                    .executes(WorldEditClientCommands::showSelectionSize));

            var sel = ClientCommands.literal("/sel")
                    .requires(WorldEditClientCommands::canUseLocalSelectionCommands)
                    .executes(WorldEditClientCommands::showSelectionSize);
            for (RegionSelection.Mode mode : RegionSelection.Mode.values()) {
                sel.then(ClientCommands.literal(mode.id()).executes(context -> selectType(context, mode)));
            }
            dispatcher.register(sel);

            dispatcher.register(ClientCommands.literal("/cui")
                    .requires(WorldEditClientCommands::canUseLocalSelectionCommands)
                    .executes(WorldEditClientCommands::openSelectionStyle));
        });
    }

    private static int showSetUsage(CommandContext<ClientCommandSource> context) {
        context.getSource().sendFeedback(ModText.line("WE", "Usage: //set <block>"));
        return 1;
    }

    private static int showExpandUsage(CommandContext<ClientCommandSource> context) {
        context.getSource().sendFeedback(ModText.line("WE", "Usage: //expand <amount|vert> [reverseAmount] [direction]"));
        context.getSource().sendFeedback(ModText.line("WE", "Directions: north south east west up down forward back left right"));
        return 1;
    }

    private static int showContractUsage(CommandContext<ClientCommandSource> context) {
        context.getSource().sendFeedback(ModText.line("WE", "Usage: //contract <amount> [reverseAmount] [direction]"));
        context.getSource().sendFeedback(ModText.line("WE", "Directions: north south east west up down forward back left right"));
        return 1;
    }

    private static int showShiftUsage(CommandContext<ClientCommandSource> context) {
        context.getSource().sendFeedback(ModText.line("WE", "Usage: //shift <amount> [direction]"));
        context.getSource().sendFeedback(ModText.line("WE", "Directions: north south east west up down forward back left right"));
        return 1;
    }

    private static int showOutsetUsage(CommandContext<ClientCommandSource> context) {
        context.getSource().sendFeedback(ModText.line("WE", "Usage: //outset <amount> [-h] [-v]"));
        return 1;
    }

    private static int showInsetUsage(CommandContext<ClientCommandSource> context) {
        context.getSource().sendFeedback(ModText.line("WE", "Usage: //inset <amount> [-h] [-v]"));
        return 1;
    }

    private static int showReplaceUsage(CommandContext<ClientCommandSource> context) {
        context.getSource().sendFeedback(ModText.line("WE", "Usage: //replace <from> <to>"));
        return 1;
    }

    private static int showWallsUsage(CommandContext<ClientCommandSource> context) {
        context.getSource().sendFeedback(ModText.line("WE", "Usage: //walls <block>"));
        return 1;
    }

    private static int showFloorUsage(CommandContext<ClientCommandSource> context) {
        context.getSource().sendFeedback(ModText.line("WE", "Usage: //floor <block>"));
        return 1;
    }

    private static int showRoofUsage(CommandContext<ClientCommandSource> context) {
        context.getSource().sendFeedback(ModText.line("WE", "Usage: //roof <block>"));
        return 1;
    }

    private static int showEncloseUsage(CommandContext<ClientCommandSource> context) {
        context.getSource().sendFeedback(ModText.line("WE", "Usage: //enclose <block>"));
        return 1;
    }

    private static int showStackUsage(CommandContext<ClientCommandSource> context) {
        context.getSource().sendFeedback(ModText.line("WE", "Usage: //stack <count> [direction] [-a]"));
        context.getSource().sendFeedback(ModText.line("WE", "Directions: north south east west up down forward back left right"));
        return 1;
    }

    private static int showMoveUsage(CommandContext<ClientCommandSource> context) {
        context.getSource().sendFeedback(ModText.line("WE", "Usage: //move <distance> [direction] [-a]"));
        context.getSource().sendFeedback(ModText.line("WE", "Directions: north south east west up down forward back left right"));
        return 1;
    }

    private static int showCylUsage(CommandContext<ClientCommandSource> context) {
        context.getSource().sendFeedback(ModText.line("WE", "Usage: //cyl <block> <radius> [height]"));
        context.getSource().sendFeedback(ModText.line("WE", "       //cyl <block> <radiusX> <radiusZ> <height>"));
        return 1;
    }

    private static int showHCylUsage(CommandContext<ClientCommandSource> context) {
        context.getSource().sendFeedback(ModText.line("WE", "Usage: //hcyl <block> <radius> [height]"));
        context.getSource().sendFeedback(ModText.line("WE", "       //hcyl <block> <radiusX> <radiusZ> <height>"));
        return 1;
    }

    private static int showSphereUsage(CommandContext<ClientCommandSource> context) {
        context.getSource().sendFeedback(ModText.line("WE", "Usage: //sphere <block> <radius> [-r]"));
        context.getSource().sendFeedback(ModText.line("WE", "       //sphere <block> <radiusX> <radiusY> <radiusZ> [-r]"));
        return 1;
    }

    private static int showHSphereUsage(CommandContext<ClientCommandSource> context) {
        context.getSource().sendFeedback(ModText.line("WE", "Usage: //hsphere <block> <radius> [-r]"));
        context.getSource().sendFeedback(ModText.line("WE", "       //hsphere <block> <radiusX> <radiusY> <radiusZ> [-r]"));
        return 1;
    }

    private static int handleExpand(CommandContext<ClientCommandSource> context, String rawArgs) {
        String[] tokens = tokenize(rawArgs);
        if (tokens.length < 1) {
            return showExpandUsage(context);
        }

        WorldEditSelection selection = requireSelection(context);
        if (selection == null) {
            return 0;
        }

        if ("vert".equalsIgnoreCase(tokens[0]) || "vertical".equalsIgnoreCase(tokens[0])) {
            if (tokens.length > 1) {
                return showExpandUsage(context);
            }

            Minecraft client = context.getSource().getClient();
            if (client.level == null) {
                return 0;
            }
            return applySelectionUpdate(context, "Expanded", selection.verticalColumn(
                    client.level.getMinY(),
                    client.level.getMaxY()
            ));
        }

        Integer amount = tryParseInt(tokens[0]);
        if (amount == null) {
            return showExpandUsage(context);
        }
        if (amount < 0) {
            context.getSource().sendFeedback(ModText.line("WE", "Expand amount must be >= 0."));
            return 0;
        }

        int reverseAmount = 0;
        int nextIndex = 1;
        if (tokens.length >= 2) {
            Integer parsedReverseAmount = tryParseInt(tokens[1]);
            if (parsedReverseAmount != null) {
                if (parsedReverseAmount < 0) {
                    context.getSource().sendFeedback(ModText.line("WE", "Reverse amount must be >= 0."));
                    return 0;
                }
                reverseAmount = parsedReverseAmount;
                nextIndex = 2;
            }
        }

        Direction direction = parseDirectionOrDefault(context, tokens, nextIndex);
        if (direction == null) {
            return 0;
        }
        int consumedTokens = nextIndex + (tokens.length > nextIndex ? 1 : 0);
        if (tokens.length > consumedTokens) {
            return showExpandUsage(context);
        }

        try {
            return applySelectionUpdate(context, "Expanded", selection.expand(direction, amount, reverseAmount));
        } catch (IllegalArgumentException e) {
            context.getSource().sendFeedback(ModText.line("WE", e.getMessage()));
            return 0;
        }
    }

    private static int handleContract(CommandContext<ClientCommandSource> context, String rawArgs) {
        String[] tokens = tokenize(rawArgs);
        if (tokens.length < 1) {
            return showContractUsage(context);
        }

        Integer amount = tryParseInt(tokens[0]);
        if (amount == null) {
            return showContractUsage(context);
        }
        if (amount < 0) {
            context.getSource().sendFeedback(ModText.line("WE", "Contract amount must be >= 0."));
            return 0;
        }

        int reverseAmount = 0;
        int nextIndex = 1;
        if (tokens.length >= 2) {
            Integer parsedReverseAmount = tryParseInt(tokens[1]);
            if (parsedReverseAmount != null) {
                if (parsedReverseAmount < 0) {
                    context.getSource().sendFeedback(ModText.line("WE", "Reverse amount must be >= 0."));
                    return 0;
                }
                reverseAmount = parsedReverseAmount;
                nextIndex = 2;
            }
        }

        Direction direction = parseDirectionOrDefault(context, tokens, nextIndex);
        if (direction == null) {
            return 0;
        }
        int consumedTokens = nextIndex + (tokens.length > nextIndex ? 1 : 0);
        if (tokens.length > consumedTokens) {
            return showContractUsage(context);
        }

        WorldEditSelection selection = requireSelection(context);
        if (selection == null) {
            return 0;
        }

        try {
            return applySelectionUpdate(context, "Contracted", selection.contract(direction, amount, reverseAmount));
        } catch (IllegalArgumentException e) {
            context.getSource().sendFeedback(ModText.line("WE", e.getMessage()));
            return 0;
        }
    }

    private static int handleShift(CommandContext<ClientCommandSource> context, String rawArgs) {
        String[] tokens = tokenize(rawArgs);
        if (tokens.length < 1) {
            return showShiftUsage(context);
        }

        Integer amount = tryParseInt(tokens[0]);
        if (amount == null) {
            return showShiftUsage(context);
        }

        Direction direction = parseDirectionOrDefault(context, tokens, 1);
        if (direction == null) {
            return 0;
        }
        if (tokens.length > 2) {
            return showShiftUsage(context);
        }

        WorldEditSelection selection = requireSelection(context);
        if (selection == null) {
            return 0;
        }

        return applySelectionUpdate(context, "Shifted", selection.shift(direction, amount));
    }

    private static int handleOutset(CommandContext<ClientCommandSource> context, String rawArgs) {
        String[] tokens = tokenize(rawArgs);
        if (tokens.length < 1) {
            return showOutsetUsage(context);
        }

        Integer amount = tryParseInt(tokens[0]);
        if (amount == null) {
            return showOutsetUsage(context);
        }
        if (amount < 0) {
            context.getSource().sendFeedback(ModText.line("WE", "Outset amount must be >= 0."));
            return 0;
        }

        WorldEditSelection selection = requireSelection(context);
        if (selection == null) {
            return 0;
        }

        AxisOptions options = parseAxisOptions(context, tokens, 1, "outset");
        if (options == null) {
            return 0;
        }

        try {
            return applySelectionUpdate(context, "Outset", selection.outset(amount, options.onlyHorizontal(), options.onlyVertical()));
        } catch (IllegalArgumentException e) {
            context.getSource().sendFeedback(ModText.line("WE", e.getMessage()));
            return 0;
        }
    }

    private static int handleInset(CommandContext<ClientCommandSource> context, String rawArgs) {
        String[] tokens = tokenize(rawArgs);
        if (tokens.length < 1) {
            return showInsetUsage(context);
        }

        Integer amount = tryParseInt(tokens[0]);
        if (amount == null) {
            return showInsetUsage(context);
        }
        if (amount < 0) {
            context.getSource().sendFeedback(ModText.line("WE", "Inset amount must be >= 0."));
            return 0;
        }

        WorldEditSelection selection = requireSelection(context);
        if (selection == null) {
            return 0;
        }

        AxisOptions options = parseAxisOptions(context, tokens, 1, "inset");
        if (options == null) {
            return 0;
        }

        try {
            return applySelectionUpdate(context, "Inset", selection.inset(amount, options.onlyHorizontal(), options.onlyVertical()));
        } catch (IllegalArgumentException e) {
            context.getSource().sendFeedback(ModText.line("WE", e.getMessage()));
            return 0;
        }
    }

    private static int handleSet(CommandContext<ClientCommandSource> context, String rawArgs) {
        String block = rawArgs == null ? "" : rawArgs.trim();
        if (block.isEmpty()) {
            return showSetUsage(context);
        }

        WorldEditSelection selection = requireSelection(context);
        if (selection == null) {
            return 0;
        }

        return submitEdit(context, "//set", selection, new WorldEditSyncPayloads.EditRequestPayload(
                WorldEditSyncPayloads.Operation.SET,
                selection.min(),
                selection.max(),
                currentSelectionShapeName(),
                block,
                "",
                0,
                "",
                false
        ));
    }

    private static int handleReplace(CommandContext<ClientCommandSource> context, String rawArgs) {
        String args = rawArgs == null ? "" : rawArgs.trim();
        if (args.isEmpty()) {
            return showReplaceUsage(context);
        }

        int firstWhitespace = firstWhitespace(args);
        if (firstWhitespace < 0) {
            return showReplaceUsage(context);
        }

        String from = args.substring(0, firstWhitespace).trim();
        String to = args.substring(firstWhitespace).trim();
        if (from.isEmpty() || to.isEmpty()) {
            return showReplaceUsage(context);
        }

        WorldEditSelection selection = requireSelection(context);
        if (selection == null) {
            return 0;
        }

        return submitEdit(context, "//replace", selection, new WorldEditSyncPayloads.EditRequestPayload(
                WorldEditSyncPayloads.Operation.REPLACE,
                selection.min(),
                selection.max(),
                currentSelectionShapeName(),
                from,
                to,
                0,
                "",
                false
        ));
    }

    private static int handleSurfaceFill(CommandContext<ClientCommandSource> context,
                                         String rawArgs,
                                         String label,
                                         WorldEditSyncPayloads.Operation operation) {
        String block = rawArgs == null ? "" : rawArgs.trim();
        if (block.isEmpty()) {
            return switch (operation) {
                case WALLS -> showWallsUsage(context);
                case FLOOR -> showFloorUsage(context);
                case ROOF -> showRoofUsage(context);
                case ENCLOSE -> showEncloseUsage(context);
                default -> 0;
            };
        }

        WorldEditSelection selection = requireSelection(context);
        if (selection == null) {
            return 0;
        }

        return submitEdit(context, label, selection, new WorldEditSyncPayloads.EditRequestPayload(
                operation,
                selection.min(),
                selection.max(),
                currentSelectionShapeName(),
                block,
                "",
                0,
                "",
                false
        ));
    }

    private static int handleStack(CommandContext<ClientCommandSource> context, String rawArgs) {
        String[] tokens = tokenize(rawArgs);
        if (tokens.length < 1) {
            return showStackUsage(context);
        }

        int count;
        try {
            count = Integer.parseInt(tokens[0]);
        } catch (NumberFormatException e) {
            return showStackUsage(context);
        }
        if (count < 1) {
            context.getSource().sendFeedback(ModText.line("WE", "Count must be >= 1."));
            return 0;
        }

        Minecraft client = context.getSource().getClient();
        int optionStart = 1;
        String directionToken = "forward";
        if (tokens.length >= 2 && !isMaskedFlag(tokens[1])) {
            directionToken = tokens[1];
            optionStart = 2;
        }
        Direction direction = resolveDirection(client.player, directionToken);
        if (direction == null) {
            context.getSource().sendFeedback(ModText.line("WE", "Unknown direction."));
            return 0;
        }

        boolean masked = hasMaskedFlag(tokens, optionStart);
        String invalidStackOption = firstNonMaskedFlag(tokens, optionStart);
        if (invalidStackOption != null) {
            context.getSource().sendFeedback(ModText.line("WE", "Unknown stack option: " + invalidStackOption));
            return 0;
        }

        WorldEditSelection selection = requireSelection(context);
        if (selection == null) {
            return 0;
        }

        return submitEdit(context, "//stack", selection, new WorldEditSyncPayloads.EditRequestPayload(
                WorldEditSyncPayloads.Operation.STACK,
                selection.min(),
                selection.max(),
                currentSelectionShapeName(),
                "",
                "",
                count,
                direction.getSerializedName(),
                masked
        ));
    }

    private static int handleMove(CommandContext<ClientCommandSource> context, String rawArgs) {
        String[] tokens = tokenize(rawArgs);
        if (tokens.length < 1) {
            return showMoveUsage(context);
        }

        int distance;
        try {
            distance = Integer.parseInt(tokens[0]);
        } catch (NumberFormatException e) {
            return showMoveUsage(context);
        }
        if (distance == 0) {
            context.getSource().sendFeedback(ModText.line("WE", "Distance must not be 0."));
            return 0;
        }

        Minecraft client = context.getSource().getClient();
        int optionStart = 1;
        String directionToken = "forward";
        if (tokens.length >= 2 && !isMaskedFlag(tokens[1])) {
            directionToken = tokens[1];
            optionStart = 2;
        }
        Direction direction = resolveDirection(client.player, directionToken);
        if (direction == null) {
            context.getSource().sendFeedback(ModText.line("WE", "Unknown direction."));
            return 0;
        }

        boolean masked = hasMaskedFlag(tokens, optionStart);
        String invalidMoveOption = firstNonMaskedFlag(tokens, optionStart);
        if (invalidMoveOption != null) {
            context.getSource().sendFeedback(ModText.line("WE", "Unknown move option: " + invalidMoveOption));
            return 0;
        }

        WorldEditSelection selection = requireSelection(context);
        if (selection == null) {
            return 0;
        }

        return submitEdit(context, "//move", selection, new WorldEditSyncPayloads.EditRequestPayload(
                WorldEditSyncPayloads.Operation.MOVE,
                selection.min(),
                selection.max(),
                currentSelectionShapeName(),
                "",
                "",
                distance,
                direction.getSerializedName(),
                masked
        ));
    }

    private static int handleUndo(CommandContext<ClientCommandSource> context) {
        if (!supportsServerBackedWorldEdit(context.getSource().getClient())) {
            context.getSource().sendFeedback(ModText.line("WE", "Server-side WorldEdit support is not available on this server."));
            return 0;
        }

        ClientPlayNetworking.send(new WorldEditSyncPayloads.EditRequestPayload(
                WorldEditSyncPayloads.Operation.UNDO,
                BlockPos.ZERO,
                BlockPos.ZERO,
                WorldEditRegionShape.BOX.name(),
                "",
                "",
                0,
                "",
                false
        ));
        return 1;
    }

    private static int handleRedo(CommandContext<ClientCommandSource> context) {
        if (!supportsServerBackedWorldEdit(context.getSource().getClient())) {
            context.getSource().sendFeedback(ModText.line("WE", "Server-side WorldEdit support is not available on this server."));
            return 0;
        }

        ClientPlayNetworking.send(new WorldEditSyncPayloads.EditRequestPayload(
                WorldEditSyncPayloads.Operation.REDO,
                BlockPos.ZERO,
                BlockPos.ZERO,
                WorldEditRegionShape.BOX.name(),
                "",
                "",
                0,
                "",
                false
        ));
        return 1;
    }

    private static int handleCylinder(CommandContext<ClientCommandSource> context, String rawArgs, boolean hollow) {
        String[] tokens = tokenize(rawArgs);
        if (tokens.length < 2 || tokens.length > 4) {
            return hollow ? showHCylUsage(context) : showCylUsage(context);
        }

        String radiiSpec;
        int height = 1;
        if (tokens.length == 2) {
            radiiSpec = tokens[1];
        } else if (tokens.length == 3) {
            radiiSpec = tokens[1];
            Integer parsedHeight = tryParseInt(tokens[2]);
            if (parsedHeight == null || parsedHeight < 1) {
                return hollow ? showHCylUsage(context) : showCylUsage(context);
            }
            height = parsedHeight;
        } else {
            radiiSpec = tokens[1] + "," + tokens[2];
            Integer parsedHeight = tryParseInt(tokens[3]);
            if (parsedHeight == null || parsedHeight < 1) {
                return hollow ? showHCylUsage(context) : showCylUsage(context);
            }
            height = parsedHeight;
        }

        BlockPos anchor = resolvePlacementAnchor(context.getSource().getClient());
        if (anchor == null) {
            return 0;
        }

        return submitPlacementEdit(context, hollow ? "//hcyl" : "//cyl", new WorldEditSyncPayloads.EditRequestPayload(
                hollow ? WorldEditSyncPayloads.Operation.HCYL : WorldEditSyncPayloads.Operation.CYL,
                anchor,
                anchor,
                WorldEditRegionShape.BOX.name(),
                tokens[0],
                radiiSpec,
                height,
                "",
                false
        ));
    }

    private static int handleSphere(CommandContext<ClientCommandSource> context, String rawArgs, boolean hollow) {
        String[] tokens = tokenize(rawArgs);
        if (tokens.length < 2 || tokens.length > 5) {
            return hollow ? showHSphereUsage(context) : showSphereUsage(context);
        }

        String radiiSpec;
        boolean raised = false;
        if (tokens.length == 2) {
            radiiSpec = tokens[1];
        } else if (tokens.length == 3) {
            if (isRaisedFlag(tokens[2])) {
                radiiSpec = tokens[1];
                raised = true;
            } else {
                return hollow ? showHSphereUsage(context) : showSphereUsage(context);
            }
        } else if (tokens.length == 4) {
            radiiSpec = tokens[1] + "," + tokens[2] + "," + tokens[3];
        } else {
            if (!isRaisedFlag(tokens[4])) {
                return hollow ? showHSphereUsage(context) : showSphereUsage(context);
            }
            radiiSpec = tokens[1] + "," + tokens[2] + "," + tokens[3];
            raised = true;
        }

        BlockPos anchor = resolvePlacementAnchor(context.getSource().getClient());
        if (anchor == null) {
            return 0;
        }

        return submitPlacementEdit(context, hollow ? "//hsphere" : "//sphere", new WorldEditSyncPayloads.EditRequestPayload(
                hollow ? WorldEditSyncPayloads.Operation.HSPHERE : WorldEditSyncPayloads.Operation.SPHERE,
                anchor,
                anchor,
                WorldEditRegionShape.BOX.name(),
                tokens[0],
                radiiSpec,
                0,
                "",
                raised
        ));
    }

    private static int handleWand(CommandContext<ClientCommandSource> context, String rawArgs) {
        Minecraft client = context.getSource().getClient();
        String token = rawArgs == null ? "" : rawArgs.trim();
        String wandValue = token.isEmpty() ? "default" : token;

        if ("hand".equalsIgnoreCase(wandValue)) {
            if (client.player == null || client.player.getMainHandItem().isEmpty()) {
                context.getSource().sendFeedback(ModText.line("WE", "Hold an item in your main hand first."));
                return 0;
            }
            wandValue = BuiltInRegistries.ITEM.getKey(client.player.getMainHandItem().getItem()).toString();
        }

        if (!DebugDrawManager.setSelectionWandItem(wandValue)) {
            context.getSource().sendFeedback(ModText.line("WE", "Invalid wand item: " + rawArgs));
            return 0;
        }

        DebugDrawManager.setSelectionEnabled(true);
        DebugDrawManager.setSelectionUseAnyClick(false);

        boolean given = giveSelectionWand(client);
        context.getSource().sendFeedback(ModText.line("WE", "Selection wand enabled with " + DebugDrawManager.getSelectionWandItemId() + "."));
        if (given) {
            context.getSource().sendFeedback(ModText.line("WE", "Placed the wand into your selected hotbar slot."));
        } else {
            context.getSource().sendFeedback(ModText.line("WE", "Hold " + DebugDrawManager.getSelectionWandItemId() + " to use the wand mode."));
        }
        return 1;
    }

    private static int handlePos(CommandContext<ClientCommandSource> context, boolean pos2, String rawArgs) {
        Minecraft client = context.getSource().getClient();
        if (client.player == null) {
            return 0;
        }

        String[] tokens = tokenize(rawArgs);
        if (tokens.length == 0 || "look".equalsIgnoreCase(tokens[0])) {
            boolean ok = DebugDrawManager.pickSelectionPos(pos2);
            context.getSource().sendFeedback(ModText.line("WE", ok
                    ? DebugDrawManager.lastSelectionMessage() + "."
                    : "No block under crosshair."));
            return ok ? 1 : 0;
        }

        BlockPos pos;
        if ("here".equalsIgnoreCase(tokens[0])) {
            pos = client.player.blockPosition();
        } else if (tokens.length < 3) {
            context.getSource().sendFeedback(ModText.line("WE", "Usage: //" + (pos2 ? "pos2" : "pos1") + " [look|here|<x> <y> <z>]"));
            return 0;
        } else {
            try {
                pos = new BlockPos(
                        (int) Math.floor(parseCoord(tokens[0], client.player.getX())),
                        (int) Math.floor(parseCoord(tokens[1], client.player.getY())),
                        (int) Math.floor(parseCoord(tokens[2], client.player.getZ()))
                );
            } catch (RuntimeException e) {
                context.getSource().sendFeedback(ModText.line("WE", "Invalid coordinates: " + e.getMessage()));
                return 0;
            }
        }
        DebugDrawManager.setSelectionPos(pos2, pos);
        context.getSource().sendFeedback(ModText.line("WE", DebugDrawManager.lastSelectionMessage() + "."));
        return 1;
    }

    private static int clearSelection(CommandContext<ClientCommandSource> context) {
        DebugDrawManager.clearSelectionPositions();
        context.getSource().sendFeedback(ModText.line("WE", "Selection cleared."));
        return 1;
    }

    private static int showSelectionSize(CommandContext<ClientCommandSource> context) {
        WorldEditSelection selection = WorldEditSelection.fromDebugDrawSelection();
        if (selection == null) {
            context.getSource().sendFeedback(ModText.line("WE", "Selection: " + DebugDrawManager.selectionStatus()));
            return 1;
        }

        context.getSource().sendFeedback(ModText.line("WE", "Selection: " + DebugDrawManager.selectionStatus()));
        sendSelectionSize(context.getSource(), selection);
        return 1;
    }

    private static WorldEditSelection requireSelection(CommandContext<ClientCommandSource> context) {
        WorldEditSelection selection = WorldEditSelection.fromDebugDrawSelection();
        if (selection == null) {
            context.getSource().sendFeedback(ModText.line("WE", "Set pos1 and pos2 first with //pos1 and //pos2 or /draw select."));
            return null;
        }
        return selection;
    }

    private static int applySelectionUpdate(CommandContext<ClientCommandSource> context,
                                            String action,
                                            WorldEditSelection selection) {
        if (!DebugDrawManager.setSelectionBounds(selection.min(), selection.max())) {
            context.getSource().sendFeedback(ModText.line("WE", "This selection type cannot take that size; it is a cuboid now."));
        }
        context.getSource().sendFeedback(ModText.line("WE", action + " selection to "
                + selection.min().toShortString() + " -> " + selection.max().toShortString() + "."));
        sendSelectionSize(context.getSource(), selection);
        return 1;
    }

    private static int submitEdit(CommandContext<ClientCommandSource> context,
                                  String label,
                                  WorldEditSelection selection,
                                  WorldEditSyncPayloads.EditRequestPayload payload) {
        Minecraft client = context.getSource().getClient();
        if (!supportsServerBackedWorldEdit(client)) {
            context.getSource().sendFeedback(ModText.line("WE", "Server-side WorldEdit support is not available on this server."));
            return 0;
        }

        // Older servers do not know point shapes and would edit the whole bounding box instead.
        if (payload.selectionShape().indexOf(':') >= 0
                && !ClientPlayNetworking.canSend(SchematicPayloads.PastePartPayload.ID)) {
            context.getSource().sendFeedback(ModText.line("WE",
                    "Cannot edit a poly or convex selection: the server needs M0 Dev Tools 2.3.0 or newer."));
            return 0;
        }

        WorldEditClientOps.sendSession();
        ClientPlayNetworking.send(payload);
        context.getSource().sendFeedback(ModText.line("WE", "Sent " + label + " for "
                + selection.sizeX() + "x" + selection.sizeY() + "x" + selection.sizeZ()
                + " (" + selection.volume() + " blocks)."));
        return 1;
    }

    private static int submitPlacementEdit(CommandContext<ClientCommandSource> context,
                                           String label,
                                           WorldEditSyncPayloads.EditRequestPayload payload) {
        Minecraft client = context.getSource().getClient();
        if (!supportsServerBackedWorldEdit(client)) {
            context.getSource().sendFeedback(ModText.line("WE", "Server-side WorldEdit support is not available on this server."));
            return 0;
        }

        WorldEditClientOps.sendSession();
        ClientPlayNetworking.send(payload);
        context.getSource().sendFeedback(ModText.line("WE", "Sent " + label + " at " + payload.min().toShortString() + "."));
        return 1;
    }

    private static CompletableFuture<Suggestions> suggestSetArgs(CommandContext<ClientCommandSource> context, SuggestionsBuilder builder) {
        return suggestBlockArgument(builder);
    }

    private static CompletableFuture<Suggestions> suggestCylArgs(CommandContext<ClientCommandSource> context, SuggestionsBuilder builder) {
        int tokenIndex = currentTokenIndex(builder);
        String prefix = currentTokenPrefix(builder);
        if (tokenIndex == 0) {
            return suggestBlockArgument(builder);
        }
        if (tokenIndex == 1) {
            return suggestToken(builder, prefix, List.of("3", "5", "3,5"));
        }
        if (tokenIndex == 2) {
            return suggestToken(builder, prefix, List.of("1", "3", "5", "8"));
        }
        if (tokenIndex == 3) {
            return suggestToken(builder, prefix, List.of("1", "3", "5", "8"));
        }
        return builder.buildFuture();
    }

    private static CompletableFuture<Suggestions> suggestSphereArgs(CommandContext<ClientCommandSource> context, SuggestionsBuilder builder) {
        int tokenIndex = currentTokenIndex(builder);
        String prefix = currentTokenPrefix(builder);
        if (tokenIndex == 0) {
            return suggestBlockArgument(builder);
        }
        if (tokenIndex == 1) {
            return suggestToken(builder, prefix, List.of("3", "5", "3,5,3"));
        }
        if (tokenIndex == 2) {
            return suggestToken(builder, prefix, List.of("-r", "3", "5"));
        }
        if (tokenIndex == 3 || tokenIndex == 4) {
            return suggestToken(builder, prefix, List.of("3", "5", "-r"));
        }
        return builder.buildFuture();
    }

    private static CompletableFuture<Suggestions> suggestExpandArgs(CommandContext<ClientCommandSource> context, SuggestionsBuilder builder) {
        int tokenIndex = currentTokenIndex(builder);
        String prefix = currentTokenPrefix(builder);
        String[] tokens = tokenize(builder.getRemaining());
        if (tokenIndex == 0) {
            return suggestToken(builder, prefix, expandAmountSuggestions());
        }
        if (tokens.length > 0 && "vert".equalsIgnoreCase(tokens[0])) {
            return builder.buildFuture();
        }
        if (tokenIndex == 1) {
            return suggestToken(builder, prefix, amountOrDirectionSuggestions());
        }
        if (tokenIndex == 2 && tokens.length > 1 && tryParseInt(tokens[1]) != null) {
            return suggestToken(builder, prefix, directionSuggestions());
        }
        return builder.buildFuture();
    }

    private static CompletableFuture<Suggestions> suggestContractArgs(CommandContext<ClientCommandSource> context, SuggestionsBuilder builder) {
        int tokenIndex = currentTokenIndex(builder);
        String prefix = currentTokenPrefix(builder);
        String[] tokens = tokenize(builder.getRemaining());
        if (tokenIndex == 0) {
            return suggestToken(builder, prefix, numberSuggestions());
        }
        if (tokenIndex == 1) {
            return suggestToken(builder, prefix, amountOrDirectionSuggestions());
        }
        if (tokenIndex == 2 && tokens.length > 1 && tryParseInt(tokens[1]) != null) {
            return suggestToken(builder, prefix, directionSuggestions());
        }
        return builder.buildFuture();
    }

    private static CompletableFuture<Suggestions> suggestShiftArgs(CommandContext<ClientCommandSource> context, SuggestionsBuilder builder) {
        int tokenIndex = currentTokenIndex(builder);
        String prefix = currentTokenPrefix(builder);
        if (tokenIndex == 0) {
            return suggestToken(builder, prefix, numberSuggestions());
        }
        if (tokenIndex == 1) {
            return suggestToken(builder, prefix, directionSuggestions());
        }
        return builder.buildFuture();
    }

    private static CompletableFuture<Suggestions> suggestOutsetArgs(CommandContext<ClientCommandSource> context, SuggestionsBuilder builder) {
        int tokenIndex = currentTokenIndex(builder);
        String prefix = currentTokenPrefix(builder);
        if (tokenIndex == 0) {
            return suggestToken(builder, prefix, numberSuggestions());
        }
        return suggestToken(builder, prefix, axisOptionSuggestions());
    }

    private static CompletableFuture<Suggestions> suggestInsetArgs(CommandContext<ClientCommandSource> context, SuggestionsBuilder builder) {
        return suggestOutsetArgs(context, builder);
    }

    private static CompletableFuture<Suggestions> suggestReplaceArgs(CommandContext<ClientCommandSource> context, SuggestionsBuilder builder) {
        return currentTokenIndex(builder) <= 1 ? suggestBlockArgument(builder) : builder.buildFuture();
    }

    private static CompletableFuture<Suggestions> suggestStackArgs(CommandContext<ClientCommandSource> context, SuggestionsBuilder builder) {
        int tokenIndex = currentTokenIndex(builder);
        String prefix = currentTokenPrefix(builder);
        if (tokenIndex == 0) {
            return suggestToken(builder, prefix, List.of("1", "2", "3", "4", "8"));
        } else if (tokenIndex == 1) {
            return suggestToken(builder, prefix, directionSuggestionsWithMask());
        } else {
            return suggestToken(builder, prefix, List.of("-a"));
        }
    }

    private static CompletableFuture<Suggestions> suggestMoveArgs(CommandContext<ClientCommandSource> context, SuggestionsBuilder builder) {
        int tokenIndex = currentTokenIndex(builder);
        String prefix = currentTokenPrefix(builder);
        if (tokenIndex == 0) {
            return suggestToken(builder, prefix, List.of("1", "2", "3", "4", "8"));
        } else if (tokenIndex == 1) {
            return suggestToken(builder, prefix, directionSuggestionsWithMask());
        } else {
            return suggestToken(builder, prefix, List.of("-a"));
        }
    }

    private static CompletableFuture<Suggestions> suggestWandArgs(CommandContext<ClientCommandSource> context, SuggestionsBuilder builder) {
        String prefix = currentTokenPrefix(builder);
        if (currentTokenIndex(builder) > 0) {
            return builder.buildFuture();
        }

        SuggestionsBuilder tokenBuilder = tokenBuilder(builder);
        if ("hand".startsWith(prefix)) {
            tokenBuilder.suggest("hand");
        }
        if ("default".startsWith(prefix)) {
            tokenBuilder.suggest("default");
        }
        for (Identifier id : BuiltInRegistries.ITEM.keySet()) {
            String full = id.toString();
            String path = id.getPath();
            String normalizedFull = full.toLowerCase(Locale.ROOT);
            String normalizedPath = path.toLowerCase(Locale.ROOT);
            if (prefix.contains(":")) {
                if (normalizedFull.startsWith(prefix)) {
                    tokenBuilder.suggest(full);
                }
            } else if (normalizedPath.startsWith(prefix)) {
                tokenBuilder.suggest(path);
            } else if (normalizedFull.startsWith(prefix)) {
                tokenBuilder.suggest(full);
            }
        }
        return tokenBuilder.buildFuture();
    }

    private static CompletableFuture<Suggestions> suggestPosArgs(CommandContext<ClientCommandSource> context, SuggestionsBuilder builder) {
        int tokenIndex = currentTokenIndex(builder);
        String prefix = currentTokenPrefix(builder);
        if (tokenIndex == 0) {
            return suggestToken(builder, prefix, List.of("look", "here", "~"));
        } else if (tokenIndex <= 2) {
            return suggestToken(builder, prefix, List.of("~"));
        }
        return builder.buildFuture();
    }

    static CompletableFuture<Suggestions> suggestBlockArgument(SuggestionsBuilder builder) {
        Minecraft client = Minecraft.getInstance();
        if (client.level == null) {
            return builder.buildFuture();
        }
        return BlockStateParser.fillSuggestions(
                client.level.registryAccess().lookupOrThrow(Registries.BLOCK),
                tokenBuilder(builder),
                false,
                true
        );
    }

    private static double parseCoord(String token, double base) {
        if (token.startsWith("~")) {
            if (token.length() == 1) {
                return base;
            }
            return base + Double.parseDouble(token.substring(1));
        }
        return Double.parseDouble(token);
    }

    private static void sendSelectionSize(ClientCommandSource source, WorldEditSelection selection) {
        source.sendFeedback(ModText.line("WE", "Size: " + selection.sizeX() + " x " + selection.sizeY() + " x " + selection.sizeZ()
                + " (" + selection.volume() + " blocks)"));
    }

    static String currentSelectionShapeName() {
        return DebugDrawManager.getSelectionShapeSpec();
    }

    private static int selectType(CommandContext<ClientCommandSource> context, RegionSelection.Mode mode) {
        DebugDrawManager.setSelectionMode(mode);
        context.getSource().sendFeedback(ModText.line("WE", "Selection type " + mode.id() + ". " + mode.help()));
        return 1;
    }

    private static int openSelectionStyle(CommandContext<ClientCommandSource> context) {
        Minecraft client = context.getSource().getClient();
        client.execute(() -> client.gui.setScreen(DebugDrawScreen.selection(client.gui.screen())));
        return 1;
    }

    private static BlockPos resolvePlacementAnchor(Minecraft client) {
        if (client == null || client.player == null) {
            return null;
        }
        if (client.hitResult instanceof net.minecraft.world.phys.BlockHitResult blockHit) {
            return blockHit.getBlockPos();
        }
        return client.player.blockPosition();
    }

    private static Direction resolveDirection(LocalPlayer player, String token) {
        if (player == null || token == null || token.isBlank()) {
            return null;
        }

        String value = token.trim().toLowerCase(Locale.ROOT);
        return switch (value) {
            case "north", "n" -> Direction.NORTH;
            case "south", "s" -> Direction.SOUTH;
            case "east", "e" -> Direction.EAST;
            case "west", "w" -> Direction.WEST;
            case "up", "u" -> Direction.UP;
            case "down", "d" -> Direction.DOWN;
            case "forward", "f" -> player.getDirection();
            case "back", "backward", "b" -> player.getDirection().getOpposite();
            case "left", "l" -> rotateLeft(player.getDirection());
            case "right", "r" -> rotateRight(player.getDirection());
            default -> null;
        };
    }

    private static Direction rotateLeft(Direction direction) {
        return switch (direction) {
            case NORTH -> Direction.WEST;
            case SOUTH -> Direction.EAST;
            case EAST -> Direction.NORTH;
            case WEST -> Direction.SOUTH;
            default -> Direction.NORTH;
        };
    }

    private static Direction rotateRight(Direction direction) {
        return switch (direction) {
            case NORTH -> Direction.EAST;
            case SOUTH -> Direction.WEST;
            case EAST -> Direction.SOUTH;
            case WEST -> Direction.NORTH;
            default -> Direction.SOUTH;
        };
    }

    private static String[] tokenize(String rawArgs) {
        String trimmed = rawArgs == null ? "" : rawArgs.trim();
        return trimmed.isEmpty() ? new String[0] : trimmed.split("\\s+");
    }

    private static Integer tryParseInt(String token) {
        try {
            return Integer.valueOf(token);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static int currentTokenIndex(SuggestionsBuilder builder) {
        String remaining = builder.getRemaining();
        String trimmed = remaining.trim();
        boolean trailingSpace = remaining.endsWith(" ");
        if (trimmed.isEmpty()) {
            return 0;
        }
        String[] tokens = trimmed.split("\\s+");
        return trailingSpace ? tokens.length : tokens.length - 1;
    }

    private static String currentTokenPrefix(SuggestionsBuilder builder) {
        String remaining = builder.getRemaining();
        if (remaining.isEmpty() || remaining.endsWith(" ")) {
            return "";
        }
        int lastSpace = remaining.lastIndexOf(' ');
        return (lastSpace >= 0 ? remaining.substring(lastSpace + 1) : remaining).toLowerCase(Locale.ROOT);
    }

    private static SuggestionsBuilder tokenBuilder(SuggestionsBuilder builder) {
        String remaining = builder.getRemaining();
        int lastSpace = remaining.lastIndexOf(' ');
        int offset = lastSpace < 0 ? builder.getStart() : builder.getStart() + lastSpace + 1;
        return builder.createOffset(offset);
    }

    private static CompletableFuture<Suggestions> suggestToken(SuggestionsBuilder builder, String prefix, List<String> candidates) {
        SuggestionsBuilder tokenBuilder = tokenBuilder(builder);
        for (String candidate : candidates) {
            if (candidate.toLowerCase(Locale.ROOT).startsWith(prefix)) {
                tokenBuilder.suggest(candidate);
            }
        }
        return tokenBuilder.buildFuture();
    }

    private static int firstWhitespace(String value) {
        for (int i = 0; i < value.length(); i++) {
            if (Character.isWhitespace(value.charAt(i))) {
                return i;
            }
        }
        return -1;
    }

    private static boolean hasMaskedFlag(String[] tokens, int startIndex) {
        if (tokens.length <= startIndex) {
            return false;
        }
        return firstNonMaskedFlag(tokens, startIndex) == null;
    }

    private static String firstNonMaskedFlag(String[] tokens, int startIndex) {
        for (int i = startIndex; i < tokens.length; i++) {
            if (!isMaskedFlag(tokens[i])) {
                return tokens[i];
            }
        }
        return null;
    }

    private static boolean isMaskedFlag(String token) {
        if (token == null) {
            return false;
        }
        String value = token.trim().toLowerCase(Locale.ROOT);
        return "-a".equals(value) || "masked".equals(value) || "ignoreair".equals(value);
    }

    private static boolean isRaisedFlag(String token) {
        if (token == null) {
            return false;
        }
        String value = token.trim().toLowerCase(Locale.ROOT);
        return "-r".equals(value) || "raised".equals(value);
    }

    private static Direction parseDirectionOrDefault(CommandContext<ClientCommandSource> context, String[] tokens, int tokenIndex) {
        Minecraft client = context.getSource().getClient();
        if (client.player == null) {
            return null;
        }
        if (tokens.length <= tokenIndex) {
            return resolveDirection(client.player, "forward");
        }

        Direction direction = resolveDirection(client.player, tokens[tokenIndex]);
        if (direction == null) {
            context.getSource().sendFeedback(ModText.line("WE", "Unknown direction."));
        }
        return direction;
    }

    private static AxisOptions parseAxisOptions(CommandContext<ClientCommandSource> context,
                                                String[] tokens,
                                                int startIndex,
                                                String label) {
        boolean onlyHorizontal = false;
        boolean onlyVertical = false;
        for (int i = startIndex; i < tokens.length; i++) {
            String token = tokens[i].trim().toLowerCase(Locale.ROOT);
            switch (token) {
                case "-h" -> onlyHorizontal = true;
                case "-v" -> onlyVertical = true;
                default -> {
                    context.getSource().sendFeedback(ModText.line("WE", "Unknown " + label + " option: " + tokens[i]));
                    return null;
                }
            }
        }
        return new AxisOptions(onlyHorizontal, onlyVertical);
    }

    private static List<String> expandAmountSuggestions() {
        return List.of("1", "2", "3", "4", "8", "vert");
    }

    private static List<String> numberSuggestions() {
        return List.of("1", "2", "3", "4", "8");
    }

    private static List<String> amountOrDirectionSuggestions() {
        return List.of("1", "2", "3", "4", "8", "north", "south", "east", "west", "up", "down", "forward", "back", "left", "right");
    }

    private static List<String> axisOptionSuggestions() {
        return List.of("-h", "-v");
    }

    private static List<String> directionSuggestions() {
        return List.of("north", "south", "east", "west", "up", "down", "forward", "back", "left", "right");
    }

    private static List<String> directionSuggestionsWithMask() {
        return List.of("north", "south", "east", "west", "up", "down", "forward", "back", "left", "right", "-a");
    }

    static boolean canUseEditCommands(ClientCommandSource source) {
        return isClientWorldEditActive(source.getClient());
    }

    private static boolean canUseLocalSelectionCommands(ClientCommandSource source) {
        return isClientWorldEditActive(source.getClient());
    }

    private static boolean isClientWorldEditActive(Minecraft client) {
        return WorldEditModule.INSTANCE.isEnabled() && !serverHasNativeWorldEdit(client);
    }

    static boolean supportsServerBackedWorldEdit(Minecraft client) {
        return client != null
                && (client.isLocalServer()
                || (client.getConnection() != null && ClientPlayNetworking.canSend(WorldEditSyncPayloads.EditRequestPayload.ID)));
    }

    private static boolean serverHasNativeWorldEdit(Minecraft client) {
        if (client == null || client.getConnection() == null || client.getConnection().getCommands() == null) {
            return false;
        }

        return hasNativeWorldEditCommandSignature(client.getConnection().getCommands().getRoot());
    }

    static boolean hasNativeWorldEditCommandSignature(RootCommandNode<?> root) {
        if (root == null) {
            return false;
        }

        for (String alias : WORLD_EDIT_SERVER_ROOT_ALIASES) {
            if (root.getChild(alias) != null) {
                return true;
            }
        }

        // Bukkit/Paper WorldEdit commonly exposes the double-slash aliases as "/set", "/pos1", etc.
        for (List<String> signatureAliases : WORLD_EDIT_SERVER_SIGNATURES) {
            boolean matched = false;
            for (String alias : signatureAliases) {
                if (root.getChild(alias) != null) {
                    matched = true;
                    break;
                }
            }
            if (!matched) {
                return false;
            }
        }
        return true;
    }

    private static boolean giveSelectionWand(Minecraft client) {
        if (client == null || client.player == null || client.getConnection() == null || !client.player.getAbilities().instabuild) {
            return false;
        }

        Identifier itemId = Identifier.tryParse(DebugDrawManager.getSelectionWandItemId());
        if (itemId == null || !BuiltInRegistries.ITEM.containsKey(itemId)) {
            return false;
        }

        ItemStack stack = BuiltInRegistries.ITEM.getValue(itemId).getDefaultInstance();
        if (stack.isEmpty()) {
            return false;
        }

        int selectedSlot = client.player.getInventory().getSelectedSlot();
        int creativeSlot = selectedSlot + 36;
        client.player.connection.send(new ServerboundSetCreativeModeSlotPacket(creativeSlot, stack));
        client.player.getInventory().setItem(selectedSlot, stack);
        return true;
    }

    private record AxisOptions(boolean onlyHorizontal, boolean onlyVertical) {
    }
}
