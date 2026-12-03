package me.m0dii.modules.schematics;

import com.mojang.brigadier.arguments.BoolArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import me.m0dii.modules.schematics.materials.MaterialList;
import me.m0dii.modules.schematics.verify.BlockEquivalence;
import me.m0dii.modules.schematics.verify.SchematicVerifier;
import me.m0dii.platform.command.ClientCommandSource;
import me.m0dii.platform.command.ClientCommands;
import me.m0dii.utils.ModConfig;
import me.m0dii.utils.ModText;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.IdentifierArgument;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.properties.Property;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/**
 * The schematic tools as client commands: undo and redo, swapping blocks, tilting, pasting layers, checking the build,
 * the material list and the rules for blocks that count as the same. They add to the {@code //litematic} command.
 */
final class SchematicToolsCommands {
    private static final int SHOWN = 15;

    private SchematicToolsCommands() {
    }

    static void addTo(LiteralArgumentBuilder<ClientCommandSource> root) {
        root.then(simple("undo", SchematicSession::undo));
        root.then(simple("redo", SchematicSession::redo));
        root.then(ClientCommands.literal("swap")
                .then(blockArgument("from").then(blockArgument("to").executes(context -> {
                    Block from = block(context, "from");
                    Block to = block(context, "to");
                    return say(context.getSource(), from == null || to == null ? "Unknown block."
                            : SchematicSession.swapBlock(from, to));
                }))));
        root.then(ClientCommands.literal("tilt")
                .then(tilt("x", Direction.Axis.X))
                .then(tilt("z", Direction.Axis.Z)));
        root.then(ClientCommands.literal("verify")
                .executes(context -> say(context.getSource(), SchematicSession.startVerify()))
                .then(simple("live", () -> SchematicSession.setVerifyLive(true)))
                .then(simple("stop", () -> SchematicSession.setVerifyLive(false)))
                .then(ClientCommands.literal("report").executes(context -> report(context.getSource(), SHOWN))
                        .then(ClientCommands.argument("rows", IntegerArgumentType.integer(1, 200))
                                .executes(context -> report(context.getSource(),
                                        IntegerArgumentType.getInteger(context, "rows"))))));
        root.then(simple("tracker", () -> {
            ModConfig.updateAndSave(() -> ModConfig.schematicShowTracker = !ModConfig.schematicShowTracker);
            return "Build tracker " + (ModConfig.schematicShowTracker ? "on." : "off.");
        }));
        root.then(simple("tools", () -> {
            SchematicModule.INSTANCE.requestToolsScreen();
            return "Opening the schematic tools.";
        }));
        root.then(equivalence());
    }

    /** {@code materials}, with the edits as subcommands. */
    static LiteralArgumentBuilder<ClientCommandSource> materials() {
        LiteralArgumentBuilder<ClientCommandSource> materials = ClientCommands.literal("materials")
                .executes(context -> listMaterials(context.getSource(), false, false));
        materials.then(ClientCommands.literal("missing")
                .executes(context -> listMaterials(context.getSource(), true, false)));
        materials.then(ClientCommands.literal("raw")
                .executes(context -> listMaterials(context.getSource(), false, true))
                .then(ClientCommands.literal("missing")
                        .executes(context -> listMaterials(context.getSource(), true, true))));
        materials.then(ClientCommands.literal("set")
                .then(itemArgument("item").then(ClientCommands.argument("amount", IntegerArgumentType.integer(0))
                        .executes(context -> say(context.getSource(), SchematicSession.setMaterialAmount(
                                context.getArgument("item", Identifier.class).toString(),
                                IntegerArgumentType.getInteger(context, "amount")))))));
        materials.then(ClientCommands.literal("ignore")
                .then(itemArgument("item").executes(context -> say(context.getSource(),
                        SchematicSession.ignoreMaterial(context.getArgument("item", Identifier.class).toString(),
                                true)))));
        materials.then(ClientCommands.literal("count")
                .then(itemArgument("item").executes(context -> say(context.getSource(),
                        SchematicSession.ignoreMaterial(context.getArgument("item", Identifier.class).toString(),
                                false)))));
        materials.then(ClientCommands.literal("reset")
                .executes(context -> say(context.getSource(), SchematicSession.resetMaterials(null)))
                .then(itemArgument("item").executes(context -> say(context.getSource(),
                        SchematicSession.resetMaterials(context.getArgument("item", Identifier.class).toString())))));
        return materials;
    }

    static void addPasteOptions(LiteralArgumentBuilder<ClientCommandSource> paste) {
        paste.then(ClientCommands.literal("layer")
                .executes(context -> say(context.getSource(), pasteShownLayer(false)))
                .then(simple("air", () -> pasteShownLayer(true))));
        paste.then(ClientCommands.literal("layers")
                .then(ClientCommands.argument("from", IntegerArgumentType.integer(1))
                        .then(ClientCommands.argument("to", IntegerArgumentType.integer(1))
                                .executes(context -> say(context.getSource(), SchematicSession.pasteLayers(
                                        IntegerArgumentType.getInteger(context, "from"),
                                        IntegerArgumentType.getInteger(context, "to"), false)))
                                .then(simple("air", null).executes(context -> say(context.getSource(),
                                        SchematicSession.pasteLayers(IntegerArgumentType.getInteger(context, "from"),
                                                IntegerArgumentType.getInteger(context, "to"), true)))))));
    }

    private static String pasteShownLayer(boolean air) {
        int layer = SchematicSession.layer();
        return layer < 0 ? "Show one layer first (//litematic layer <number>), or use paste layers <from> <to>."
                : SchematicSession.pasteLayers(layer + 1, layer + 1, air);
    }

    private static LiteralArgumentBuilder<ClientCommandSource> tilt(String axisName, Direction.Axis axis) {
        return ClientCommands.literal(axisName)
                .executes(context -> say(context.getSource(), SchematicSession.tilt(axis, 1)))
                .then(ClientCommands.argument("quarter_turns", IntegerArgumentType.integer(-3, 3))
                        .executes(context -> say(context.getSource(), SchematicSession.tilt(axis,
                                IntegerArgumentType.getInteger(context, "quarter_turns")))));
    }

    // ---- verification report ----

    private static int report(ClientCommandSource source, int rows) {
        SchematicVerifier.Report report = SchematicSession.verification();
        if (report == null) {
            SchematicSession.startVerify();
            return say(source, "Checking started; run this again in a moment.");
        }
        say(source, String.format("%.1f%% done: %d of %d blocks right, %d missing, %d wrong, %d extra%s.",
                report.progress() * 100, report.correct(), report.total(), report.missing(), report.wrong(),
                report.extra(), report.unloaded() > 0 ? ", " + report.unloaded() + " not loaded" : "")
                + (report.complete() ? "" : " (still checking)"));
        int first = report.firstUnfinishedLayer();
        if (first >= 0) {
            say(source, "First unfinished layer: " + (first + 1) + " of " + report.layerTotal().length + ".");
        }
        SchematicSession.Placement placement = SchematicSession.placement();
        List<SchematicVerifier.Error> shown = report.errors().stream()
                .filter(error -> error.status() != SchematicVerifier.Status.UNLOADED).limit(rows).toList();
        for (SchematicVerifier.Error error : shown) {
            String where = placement == null ? error.x() + " " + error.y() + " " + error.z()
                    : placement.origin().offset(error.x(), error.y(), error.z()).toShortString();
            say(source, "  " + where + ": " + error.status().name().toLowerCase(java.util.Locale.ROOT).replace('_', ' ')
                    + ", wants " + describe(error.expected()) + (error.actual() == null ? "" : ", has "
                    + describe(error.actual())));
        }
        if (report.errors().size() > shown.size()) {
            say(source, "  … and more; the schematic tools list them all.");
        }
        return 1;
    }

    private static String describe(net.minecraft.world.level.block.state.BlockState state) {
        StringBuilder text = new StringBuilder(BlockEquivalence.name(state.getBlock()));
        boolean first = true;
        for (Property<?> property : state.getProperties()) {
            text.append(first ? "[" : ",").append(property.getName()).append('=')
                    .append(state.getValue(property) instanceof Enum<?> value ? value.name().toLowerCase(java.util.Locale.ROOT)
                            : String.valueOf(state.getValue(property)));
            first = false;
        }
        return first ? text.toString() : text.append(']').toString();
    }

    // ---- material list ----

    private static int listMaterials(ClientCommandSource source, boolean missingOnly, boolean raw) {
        if (SchematicSession.placement() == null) {
            return say(source, "Load a schematic first.");
        }
        if (raw && !SchematicSession.canBreakDown()) {
            return say(source, "Breaking items down needs the recipes, which only a singleplayer world has.");
        }
        List<SchematicSession.Material> materials = raw ? SchematicSession.rawMaterials(missingOnly)
                : SchematicSession.materials();
        if (missingOnly && !raw) {
            materials = materials.stream().filter(material -> material.missing() > 0).toList();
        }
        if (materials.isEmpty()) {
            return say(source, missingOnly ? "Nothing is missing." : "The schematic needs no materials.");
        }
        say(source, (raw ? (missingOnly ? "Raw materials still to gather" : "Raw materials for everything")
                : missingOnly ? "Missing materials" : "Materials") + " (needed / placed / in inventory):");
        materials.stream().limit(SHOWN).forEach(material -> say(source, "  "
                + material.item().getDefaultInstance().getHoverName().getString() + ": " + material.required()
                + " / " + material.placed() + " / " + material.inInventory()
                + (material.missing() > 0 ? "  (missing " + material.missing() + ")" : "")));
        if (materials.size() > SHOWN) {
            say(source, "  … and " + (materials.size() - SHOWN) + " more; the schematic tools list all.");
        }
        if (!raw) {
            long containers = SchematicSession.requiredLines().stream().mapToLong(MaterialList.Line::containers).sum();
            long entities = SchematicSession.requiredLines().stream().mapToLong(MaterialList.Line::entities).sum();
            if (containers + entities > 0) {
                say(source, "Includes " + containers + " items inside containers and " + entities
                        + " in or for entities.");
            }
        }
        return 1;
    }

    // ---- block equivalence ----

    private static LiteralArgumentBuilder<ClientCommandSource> equivalence() {
        LiteralArgumentBuilder<ClientCommandSource> equiv = ClientCommands.literal("equiv");
        equiv.then(ClientCommands.literal("list").executes(context -> {
            List<String> lines = SchematicSession.equivalence().toLines();
            if (lines.isEmpty()) {
                return say(context.getSource(), "No rules. //litematic equiv add <block> <block>… makes blocks "
                        + "count as the same.");
            }
            lines.forEach(line -> say(context.getSource(), line));
            return 1;
        }));
        // equiv add <a> <b> [<c> [<d>]]: up to four blocks, which is what a command line comfortably takes.
        RequiredArgumentBuilder<ClientCommandSource, Identifier> first = blockArgument("a");
        RequiredArgumentBuilder<ClientCommandSource, Identifier> second = blockArgument("b");
        RequiredArgumentBuilder<ClientCommandSource, Identifier> third = blockArgument("c");
        RequiredArgumentBuilder<ClientCommandSource, Identifier> fourth = blockArgument("d");
        third.then(fourth.executes(context -> addGroup(context, "a", "b", "c", "d")));
        third.executes(context -> addGroup(context, "a", "b", "c"));
        second.then(third);
        second.executes(context -> addGroup(context, "a", "b"));
        first.then(second);
        equiv.then(ClientCommands.literal("add").then(first));
        equiv.then(ClientCommands.literal("remove").then(blockArgument("block").executes(context -> {
            Block block = block(context, "block");
            if (block == null) {
                return say(context.getSource(), "Unknown block.");
            }
            boolean[] found = {false};
            String error = SchematicSession.changeEquivalence(rules -> found[0] = rules.removeBlock(block));
            return say(context.getSource(), !error.isEmpty() ? error : found[0]
                    ? BlockEquivalence.name(block) + " no longer stands in for other blocks."
                    : BlockEquivalence.name(block) + " is in no rule.");
        })));
        equiv.then(ClientCommands.literal("ignore")
                .then(ClientCommands.argument("property", StringArgumentType.word())
                        .executes(context -> ignoreProperty(context, true))));
        equiv.then(ClientCommands.literal("unignore")
                .then(ClientCommands.argument("property", StringArgumentType.word())
                        .suggests((context, builder) -> SharedSuggestionProvider.suggest(
                                SchematicSession.equivalence().ignoredProperties(), builder))
                        .executes(context -> ignoreProperty(context, false))));
        equiv.then(simple("clear", () -> {
            String error = SchematicSession.changeEquivalence(BlockEquivalence::clear);
            return error.isEmpty() ? "All rules removed." : error;
        }));
        return equiv;
    }

    private static int addGroup(CommandContext<ClientCommandSource> context, String... names) {
        List<Block> blocks = new ArrayList<>();
        for (String name : names) {
            Block block = block(context, name);
            if (block == null) {
                return say(context.getSource(), "Unknown block.");
            }
            blocks.add(block);
        }
        String error = SchematicSession.changeEquivalence(rules -> rules.addGroup(blocks));
        return say(context.getSource(), error.isEmpty() ? String.join(", ", blocks.stream()
                .map(BlockEquivalence::name).toList()) + " now count as the same." : error);
    }

    private static int ignoreProperty(CommandContext<ClientCommandSource> context, boolean ignore) {
        String property = StringArgumentType.getString(context, "property");
        String error = SchematicSession.changeEquivalence(rules -> rules.ignoreProperty(property, ignore));
        return say(context.getSource(), !error.isEmpty() ? error : ignore
                ? "The " + property + " property is no longer compared." : "The " + property + " property is compared.");
    }

    // ---- arguments ----

    private static RequiredArgumentBuilder<ClientCommandSource, Identifier> blockArgument(String name) {
        return ClientCommands.argument(name, IdentifierArgument.id()).suggests((context, builder) ->
                SharedSuggestionProvider.suggestResource(BuiltInRegistries.BLOCK.keySet(), builder));
    }

    private static RequiredArgumentBuilder<ClientCommandSource, Identifier> itemArgument(String name) {
        return ClientCommands.argument(name, IdentifierArgument.id()).suggests((context, builder) ->
                SharedSuggestionProvider.suggestResource(BuiltInRegistries.ITEM.keySet(), builder));
    }

    private static Block block(CommandContext<ClientCommandSource> context, String name) {
        return BuiltInRegistries.BLOCK.getOptional(context.getArgument(name, Identifier.class)).orElse(null);
    }

    private static LiteralArgumentBuilder<ClientCommandSource> simple(String name, Supplier<String> action) {
        LiteralArgumentBuilder<ClientCommandSource> literal = ClientCommands.literal(name);
        return action == null ? literal
                : literal.executes(context -> say(context.getSource(), action.get()));
    }

    private static int say(ClientCommandSource source, String message) {
        source.sendFeedback(ModText.line("Schematic", message));
        return 1;
    }
}
