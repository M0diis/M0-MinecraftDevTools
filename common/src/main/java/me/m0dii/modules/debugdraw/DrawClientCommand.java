package me.m0dii.modules.debugdraw;

import net.minecraft.world.phys.Vec3;
import java.util.function.ToIntFunction;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.ClickEvent;
import me.m0dii.utils.ModText;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.suggestion.Suggestions;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;
import me.m0dii.platform.command.ClientCommandRegistrationCallback;
import me.m0dii.platform.command.ClientCommands;
import me.m0dii.platform.command.ClientCommandSource;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.BlockHitResult;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import static me.m0dii.utils.CommandSuggestions.suggestToken;
import static me.m0dii.utils.CommandSuggestions.tokenBuilder;

public final class DrawClientCommand {
    private static final int DEFAULT_COLOR = 0x00FFFF;
    private static final double DEFAULT_SECONDS = 20.0;
    private static final int DEFAULT_SEGMENTS = 36;

    private static final Map<String, Integer> NAMED_COLORS = Map.ofEntries(
            Map.entry("red", 0xFF5555),
            Map.entry("green", 0x55FF55),
            Map.entry("blue", 0x55AAFF),
            Map.entry("cyan", 0x00FFFF),
            Map.entry("magenta", 0xFF55FF),
            Map.entry("yellow", 0xFFFF55),
            Map.entry("orange", 0xFFAA00),
            Map.entry("white", 0xFFFFFF),
            Map.entry("gray", 0xA0A0A0)
    );

    private DrawClientCommand() {
    }

    public static void register() {
        ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) ->
                dispatcher.register(ClientCommands.literal("draw")
                        .executes(DrawClientCommand::showHelp)
                        .then(ClientCommands.argument("args", StringArgumentType.greedyString())
                                .suggests(DrawClientCommand::suggestArgs)
                                .executes(DrawClientCommand::handleArgs))));
    }

    private record HelpPage(String title, List<ModText.Command> commands) {
    }

    private static ModText.Command help(String syntax, String description) {
        return new ModText.Command(syntax, description);
    }

    private static final List<HelpPage> HELP = List.of(
            new HelpPage("shapes", List.of(
                    help("/draw line <from> <to> [color] [seconds]", "A line between two points"),
                    help("/draw box <from> <to> [color] [seconds]", "A box between two corners"),
                    help("/draw boxlook [color] [seconds]", "A box around the block you look at"),
                    help("/draw circle <pos> <radius> [color] [seconds]", "A flat circle"),
                    help("/draw sphere <pos> <radius> [color] [seconds]", "A sphere"),
                    help("/draw diamond <pos> <radius> [color] [seconds]", "An octahedron"),
                    help("/draw cylinder <pos> <radius> <height> [color]", "An upright cylinder"),
                    help("/draw cone <pos> <radius> <height> [color]", "A cone"),
                    help("/draw pyramid <pos> <radius> <height> [color]", "A square pyramid"),
                    help("/draw cuboid <pos> <radius> <height> [color]", "A box around a centre"))),
            new HelpPage("select", List.of(
                    help("/draw select on|off|toggle|status", "Selecting with clicks"),
                    help("/draw select pos1|pos2 [look|here|<pos>]", "Set a corner"),
                    help("/draw select set <from> <to>", "Set both corners"),
                    help("/draw select mode <wand|any>", "Which clicks select"),
                    help("/draw select wand [item|hand|default]", "The wand item"),
                    help("/draw select shape [box|circle|cylinder|sphere]", "Shape inside the corners"),
                    help("/draw select color [slot] [color]", "Selection colours"),
                    help("/draw select add [color] [seconds]", "Keep the selection as a shape"),
                    help("/draw select save|load|clear", "Store or drop the selection"))),
            new HelpPage("manage", List.of(
                    help("/draw ui", "Open the editor"),
                    help("/draw list", "Show active shapes"),
                    help("/draw remove <id>", "Remove one shape"),
                    help("/draw clear", "Remove all shapes"),
                    help("/draw save", "Write shapes to disk"),
                    help("/draw load", "Read shapes from disk"))));

    private static int showHelp(CommandContext<ClientCommandSource> context) {
        return showHelpPage(context, HELP.getFirst().title());
    }

    /** One chat message per page, with tabs to the others. */
    private static int showHelpPage(CommandContext<ClientCommandSource> context, String title) {
        var player = context.getSource().getPlayer();
        if (player == null) {
            return 0;
        }
        HelpPage page = HELP.stream().filter(p -> p.title().equalsIgnoreCase(title)).findFirst().orElse(HELP.getFirst());
        MutableComponent message = Component.empty().append(ModText.heading("Debug Draw", page.title()));
        message.append("\n");
        for (HelpPage other : HELP) {
            boolean current = other == page;
            message.append(ModText.button(other.title(), current ? ModText.TEXT : ModText.ACCENT,
                    new ClickEvent.RunCommand("/draw help " + other.title()), "Show " + other.title() + " commands"));
            message.append(" ");
        }
        message.append(ModText.button("open editor", ModText.SUCCESS, new ClickEvent.RunCommand("/draw ui"),
                "Open the Debug Draw editor"));
        for (ModText.Command command : page.commands()) {
            message.append("\n ").append(ModText.command(command));
        }
        player.sendSystemMessage(message);
        return 1;
    }

    private static int handleArgs(CommandContext<ClientCommandSource> context) {
        String[] tokens = StringArgumentType.getString(context, "args").trim().split("\\s+");
        if (tokens.length == 0 || tokens[0].isBlank()) {
            return showHelp(context);
        }

        return switch (tokens[0].toLowerCase(Locale.ROOT)) {
            case "line" -> line(context, tokens);
            case "box" -> box(context, tokens);
            case "circle" -> circle(context, tokens);
            case "cylinder" -> cylinder(context, tokens);
            case "sphere" -> sphere(context, tokens);
            case "diamond" -> diamond(context, tokens);
            case "pyramid" -> pyramid(context, tokens);
            case "cone" -> cone(context, tokens);
            case "cuboid" -> cuboid(context, tokens);
            case "boxlook" -> boxLook(context, tokens);
            case "select", "sel" -> selection(context, tokens);
            case "list" -> list(context);
            case "remove" -> remove(context, tokens);
            case "clear" -> clear(context);
            case "save" -> save(context);
            case "load" -> load(context);
            case "ui" -> openUi(context);
            case "help" -> showHelpPage(context, tokens.length > 1 ? tokens[1] : "");
            default -> showHelp(context);
        };
    }

    /** The arguments of one shape command; the optional ones follow the {@code required} tokens. */
    private record ShapeArgs(String[] tokens, int required, Vec3 origin) {
        double x(int index) {
            return parseCoord(tokens[index], origin.x);
        }

        double y(int index) {
            return parseCoord(tokens[index], origin.y);
        }

        double z(int index) {
            return parseCoord(tokens[index], origin.z);
        }

        double number(int index) {
            return Double.parseDouble(tokens[index]);
        }

        int color() {
            return tokens.length > required ? parseColorToken(tokens[required]) : DEFAULT_COLOR;
        }

        double seconds() {
            return tokens.length > required + 1 ? parseSeconds(tokens[required + 1]) : DEFAULT_SECONDS;
        }

        int segments() {
            return tokens.length > required + 2 ? Integer.parseInt(tokens[required + 2]) : DEFAULT_SEGMENTS;
        }
    }

    private static int addShape(CommandContext<ClientCommandSource> context, String[] t, String shape, String usage,
                                int required, ToIntFunction<ShapeArgs> add) {
        if (t.length < required) {
            send(context, "Expected: /draw " + shape + " " + usage);
            return 0;
        }
        Minecraft client = context.getSource().getClient();
        if (client.player == null) {
            return 0;
        }

        try {
            ShapeArgs args = new ShapeArgs(t, required, client.player.position());
            int id = add.applyAsInt(args);
            send(context, "Added " + shape + " #" + id + " color=" + DebugDrawManager.formatColor(args.color()));
            return 1;
        } catch (Exception e) {
            send(context, "Invalid " + shape + " args: " + e.getMessage());
            return 0;
        }
    }

    private static int line(CommandContext<ClientCommandSource> context, String[] t) {
        return addShape(context, t, "line", "<x1> <y1> <z1> <x2> <y2> <z2> [color] [seconds]", 7,
                a -> DebugDrawManager.addLine(a.x(1), a.y(2), a.z(3), a.x(4), a.y(5), a.z(6),
                        a.color(), a.seconds()));
    }

    private static int box(CommandContext<ClientCommandSource> context, String[] t) {
        return addShape(context, t, "box", "<x1> <y1> <z1> <x2> <y2> <z2> [color] [seconds]", 7,
                a -> DebugDrawManager.addBox(a.x(1), a.y(2), a.z(3), a.x(4), a.y(5), a.z(6),
                        a.color(), a.seconds()));
    }

    private static int circle(CommandContext<ClientCommandSource> context, String[] t) {
        return addShape(context, t, "circle", "<x> <y> <z> <radius> [color] [seconds] [segments]", 5,
                a -> DebugDrawManager.addCircle(a.x(1), a.y(2), a.z(3), a.number(4),
                        a.color(), a.seconds(), a.segments()));
    }

    private static int cylinder(CommandContext<ClientCommandSource> context, String[] t) {
        return addShape(context, t, "cylinder", "<x> <y> <z> <radius> <height> [color] [seconds] [segments]", 6,
                a -> DebugDrawManager.addCylinder(a.x(1), a.y(2), a.z(3), a.number(4), a.number(5),
                        a.color(), a.seconds(), a.segments()));
    }

    private static int sphere(CommandContext<ClientCommandSource> context, String[] t) {
        return addShape(context, t, "sphere", "<x> <y> <z> <radius> [color] [seconds] [segments]", 5,
                a -> DebugDrawManager.addSphere(a.x(1), a.y(2), a.z(3), a.number(4),
                        a.color(), a.seconds(), a.segments()));
    }

    private static int diamond(CommandContext<ClientCommandSource> context, String[] t) {
        return addShape(context, t, "diamond", "<x> <y> <z> <radius> [color] [seconds]", 5,
                a -> DebugDrawManager.addDiamond(a.x(1), a.y(2), a.z(3), a.number(4),
                        a.color(), a.seconds()));
    }

    private static int pyramid(CommandContext<ClientCommandSource> context, String[] t) {
        return addShape(context, t, "pyramid", "<x> <y> <z> <radius> <height> [color] [seconds]", 6,
                a -> DebugDrawManager.addPyramid(a.x(1), a.y(2), a.z(3), a.number(4), a.number(5),
                        a.color(), a.seconds()));
    }

    private static int cone(CommandContext<ClientCommandSource> context, String[] t) {
        return addShape(context, t, "cone", "<x> <y> <z> <radius> <height> [color] [seconds] [segments]", 6,
                a -> DebugDrawManager.addCone(a.x(1), a.y(2), a.z(3), a.number(4), a.number(5),
                        a.color(), a.seconds(), a.segments()));
    }

    private static int cuboid(CommandContext<ClientCommandSource> context, String[] t) {
        return addShape(context, t, "cuboid", "<x> <y> <z> <radius> <height> [color] [seconds]", 6, a -> {
            double x = a.x(1);
            double y = a.y(2);
            double z = a.z(3);
            double radius = a.number(4);
            return DebugDrawManager.addBox(x - radius, y, z - radius, x + radius, y + a.number(5), z + radius,
                    a.color(), a.seconds());
        });
    }

    private static int boxLook(CommandContext<ClientCommandSource> context, String[] t) {
        Minecraft client = context.getSource().getClient();
        if (client.player == null || client.level == null) {
            return 0;
        }
        if (!(client.hitResult instanceof BlockHitResult hit)) {
            send(context, "No block under crosshair.");
            return 0;
        }

        try {
            int color = t.length >= 2 ? parseColorToken(t[1]) : DEFAULT_COLOR;
            double seconds = t.length >= 3 ? parseSeconds(t[2]) : DEFAULT_SECONDS;
            double x = hit.getBlockPos().getX();
            double y = hit.getBlockPos().getY();
            double z = hit.getBlockPos().getZ();
            int id = DebugDrawManager.addBox(x, y, z, x + 1.0, y + 1.0, z + 1.0, color, seconds);
            send(context, "Added looked-block box #" + id + " color=" + DebugDrawManager.formatColor(color));
            return 1;
        } catch (Exception e) {
            send(context, "Invalid boxlook args: " + e.getMessage());
            return 0;
        }
    }

    private static int selection(CommandContext<ClientCommandSource> context, String[] t) {
        if (t.length < 2) {
            send(context, "Selection: " + DebugDrawManager.selectionStatus());
            return 1;
        }
        String sub = t[1].toLowerCase(Locale.ROOT);
        return switch (sub) {
            case "on" -> {
                DebugDrawManager.setSelectionEnabled(true);
                send(context, "Selection tool enabled.");
                if (!DebugDrawManager.isSelectionUseAnyClick() && !DebugDrawManager.isSelectionWandEquipped()) {
                    send(context, "Hold " + DebugDrawManager.getSelectionWandItemId() + " to select with clicks, or use /draw select mode any.");
                }
                yield 1;
            }
            case "off" -> {
                DebugDrawManager.setSelectionEnabled(false);
                send(context, "Selection tool disabled.");
                yield 1;
            }
            case "toggle" -> {
                boolean next = !DebugDrawManager.isSelectionEnabled();
                DebugDrawManager.setSelectionEnabled(next);
                send(context, "Selection tool " + (next ? "enabled" : "disabled") + ".");
                yield 1;
            }
            case "left", "pos1", "p1" -> {
                if (t.length >= 3 && "here".equalsIgnoreCase(t[2])) {
                    Minecraft client = context.getSource().getClient();
                    if (client.player == null) {
                        yield 0;
                    }
                    BlockPos pos = client.player.blockPosition();
                    DebugDrawManager.setSelectionPos(false, pos);
                    send(context, "Set pos1 to " + pos.toShortString() + " (player).");
                    yield 1;
                }
                if (t.length >= 3 && "look".equalsIgnoreCase(t[2])) {
                    boolean ok = DebugDrawManager.pickSelectionPos(false);
                    send(context, ok ? "Set pos1 from crosshair block." : "No block under crosshair.");
                    yield ok ? 1 : 0;
                }
                if (t.length >= 5) {
                    Minecraft client = context.getSource().getClient();
                    if (client.player == null) {
                        yield 0;
                    }
                    try {
                        BlockPos pos = new BlockPos(
                                (int) Math.floor(parseCoord(t[2], client.player.getX())),
                                (int) Math.floor(parseCoord(t[3], client.player.getY())),
                                (int) Math.floor(parseCoord(t[4], client.player.getZ())));
                        DebugDrawManager.setSelectionPos(false, pos);
                        send(context, "Set pos1 to " + pos.toShortString() + ".");
                        yield 1;
                    } catch (Exception e) {
                        send(context, "Invalid pos1 coords: " + e.getMessage());
                        yield 0;
                    }
                }
                boolean ok = DebugDrawManager.pickSelectionPos(false);
                send(context, ok ? "Set pos1 from crosshair block." : "No block under crosshair.");
                yield ok ? 1 : 0;
            }
            case "right", "pos2", "p2" -> {
                if (t.length >= 3 && "here".equalsIgnoreCase(t[2])) {
                    Minecraft client = context.getSource().getClient();
                    if (client.player == null) {
                        yield 0;
                    }
                    BlockPos pos = client.player.blockPosition();
                    DebugDrawManager.setSelectionPos(true, pos);
                    send(context, "Set pos2 to " + pos.toShortString() + " (player).");
                    yield 1;
                }
                if (t.length >= 3 && "look".equalsIgnoreCase(t[2])) {
                    boolean ok = DebugDrawManager.pickSelectionPos(true);
                    send(context, ok ? "Set pos2 from crosshair block." : "No block under crosshair.");
                    yield ok ? 1 : 0;
                }
                if (t.length >= 5) {
                    Minecraft client = context.getSource().getClient();
                    if (client.player == null) {
                        yield 0;
                    }
                    try {
                        BlockPos pos = new BlockPos(
                                (int) Math.floor(parseCoord(t[2], client.player.getX())),
                                (int) Math.floor(parseCoord(t[3], client.player.getY())),
                                (int) Math.floor(parseCoord(t[4], client.player.getZ())));
                        DebugDrawManager.setSelectionPos(true, pos);
                        send(context, "Set pos2 to " + pos.toShortString() + ".");
                        yield 1;
                    } catch (Exception e) {
                        send(context, "Invalid pos2 coords: " + e.getMessage());
                        yield 0;
                    }
                }
                boolean ok = DebugDrawManager.pickSelectionPos(true);
                send(context, ok ? "Set pos2 from crosshair block." : "No block under crosshair.");
                yield ok ? 1 : 0;
            }
            case "set" -> {
                if (t.length < 8) {
                    send(context, "Usage: /draw select set <x1> <y1> <z1> <x2> <y2> <z2>");
                    yield 0;
                }
                Minecraft client = context.getSource().getClient();
                if (client.player == null) {
                    yield 0;
                }
                try {
                    BlockPos pos1 = new BlockPos(
                            (int) Math.floor(parseCoord(t[2], client.player.getX())),
                            (int) Math.floor(parseCoord(t[3], client.player.getY())),
                            (int) Math.floor(parseCoord(t[4], client.player.getZ())));
                    BlockPos pos2 = new BlockPos(
                            (int) Math.floor(parseCoord(t[5], client.player.getX())),
                            (int) Math.floor(parseCoord(t[6], client.player.getY())),
                            (int) Math.floor(parseCoord(t[7], client.player.getZ())));
                    DebugDrawManager.setSelectionCorners(pos1, pos2);
                    send(context, "Set both positions: pos1=" + pos1.toShortString() + " pos2=" + pos2.toShortString());
                    yield 1;
                } catch (Exception e) {
                    send(context, "Invalid set coords: " + e.getMessage());
                    yield 0;
                }
            }
            case "clear" -> {
                DebugDrawManager.clearSelectionPositions();
                send(context, "Cleared selection positions.");
                yield 1;
            }
            case "mode" -> {
                if (t.length < 3) {
                    send(context, "Selection mode: " + (DebugDrawManager.isSelectionUseAnyClick() ? "any" : "wand"));
                    send(context, "Usage: /draw select mode <wand|any>");
                    yield 1;
                }
                String mode = t[2].toLowerCase(Locale.ROOT);
                if ("any".equals(mode) || "all".equals(mode)) {
                    DebugDrawManager.setSelectionUseAnyClick(true);
                    send(context, "Selection mode set to any-click.");
                    yield 1;
                }
                if ("wand".equals(mode) || "tool".equals(mode)) {
                    DebugDrawManager.setSelectionUseAnyClick(false);
                    send(context, "Selection mode set to wand-only.");
                    yield 1;
                }
                send(context, "Unknown mode: " + t[2] + " (use wand or any)");
                yield 0;
            }
            case "wand" -> {
                Minecraft client = context.getSource().getClient();
                if (t.length < 3) {
                    send(context, "Selection wand: " + DebugDrawManager.getSelectionWandItemId());
                    send(context, "Wand equipped: " + (DebugDrawManager.isSelectionWandEquipped() ? "yes" : "no"));
                    send(context, "Usage: /draw select wand [item_id|hand|default]");
                    yield 1;
                }
                String token = t[2].toLowerCase(Locale.ROOT);
                String wandValue;
                if ("hand".equals(token)) {
                    if (client.player == null || client.player.getMainHandItem().isEmpty()) {
                        send(context, "Hold an item in your main hand first.");
                        yield 0;
                    }
                    wandValue = BuiltInRegistries.ITEM.getKey(client.player.getMainHandItem().getItem()).toString();
                } else {
                    wandValue = token;
                }
                boolean ok = DebugDrawManager.setSelectionWandItem(wandValue);
                if (!ok) {
                    send(context, "Invalid item id: " + t[2]);
                    yield 0;
                }
                send(context, "Selection wand set to " + DebugDrawManager.getSelectionWandItemId() + ".");
                yield 1;
            }
            case "shape" -> {
                if (t.length < 3) {
                    send(context, "Current selection shape: " + DebugDrawManager.getSelectionShape().name().toLowerCase(Locale.ROOT));
                    send(context, "Usage: /draw select shape <box|circle|cylinder|sphere>");
                    yield 1;
                }
                DebugDrawManager.SelectionShape shape = parseSelectionShape(t[2]);
                if (shape == null) {
                    send(context, "Unknown selection shape: " + t[2]);
                    yield 0;
                }
                DebugDrawManager.setSelectionShape(shape);
                send(context, "Selection shape set to " + shape.name().toLowerCase(Locale.ROOT) + ".");
                yield 1;
            }
            case "color", "colors" -> handleSelectionColor(context, t);
            case "add" -> {
                try {
                    int color = t.length >= 3 ? parseColorToken(t[2]) : DEFAULT_COLOR;
                    double seconds = t.length >= 4 ? parseSeconds(t[3]) : DEFAULT_SECONDS;
                    int id = DebugDrawManager.addSelectionShape(color, seconds);
                    if (id < 0) {
                        send(context, "Set both selection points first (left click + right click).");
                        yield 0;
                    }
                    send(context, "Added selection " + DebugDrawManager.getSelectionShape().name().toLowerCase(Locale.ROOT)
                            + " #" + id + " color=" + DebugDrawManager.formatColor(color));
                    yield 1;
                } catch (Exception e) {
                    send(context, "Invalid select add args: " + e.getMessage());
                    yield 0;
                }
            }
            case "status" -> {
                send(context, "Selection: " + DebugDrawManager.selectionStatus());
                yield 1;
            }
            case "save" -> {
                boolean ok = DebugDrawManager.saveSelection();
                send(context, ok ? "Saved selection tool state." : "Failed to save selection tool state.");
                yield ok ? 1 : 0;
            }
            case "load" -> {
                boolean ok = DebugDrawManager.loadSelection();
                send(context, ok ? "Loaded selection tool state." : "Failed to load selection tool state.");
                yield ok ? 1 : 0;
            }
            default -> showHelp(context);
        };
    }

    private static int list(CommandContext<ClientCommandSource> context) {
        List<String> active = DebugDrawManager.describeActive();
        if (active.isEmpty()) {
            send(context, "No active debug draw shapes.");
            return 1;
        }
        send(context, "Active debug draw shapes: " + active.size());
        for (String line : active) {
            send(context, " - " + line);
        }
        return 1;
    }

    private static int handleSelectionColor(CommandContext<ClientCommandSource> context, String[] t) {
        if (t.length < 3) {
            sendSelectionColors(context);
            send(context, "Usage: /draw select color <pos1|pos2|connector|box|grid|shape|all> <color>");
            send(context, "Usage: /draw select color reset");
            return 1;
        }

        String token = t[2].toLowerCase(Locale.ROOT);
        if ("reset".equals(token) || "default".equals(token) || "defaults".equals(token)) {
            DebugDrawManager.resetSelectionColors();
            send(context, "Reset selection colors to defaults.");
            sendSelectionColors(context);
            return 1;
        }

        if (t.length < 4) {
            SelectionColorSlot slot = parseSelectionColorSlot(token);
            if (slot == null && !"all".equals(token)) {
                send(context, "Unknown selection color slot: " + t[2]);
                return 0;
            }
            if ("all".equals(token)) {
                sendSelectionColors(context);
            } else {
                send(context, "Selection color " + token + "=" + DebugDrawManager.formatColor(DebugDrawManager.getSelectionColor(slot)));
            }
            return 1;
        }

        int color;
        try {
            color = parseColorToken(t[3]);
        } catch (Exception e) {
            send(context, "Invalid color: " + e.getMessage());
            return 0;
        }

        if ("all".equals(token)) {
            for (SelectionColorSlot slot : SelectionColorSlot.values()) {
                DebugDrawManager.setSelectionColor(slot, color);
            }
            send(context, "Set all selection colors to " + DebugDrawManager.formatColor(color) + ".");
            return 1;
        }

        SelectionColorSlot slot = parseSelectionColorSlot(token);
        if (slot == null) {
            send(context, "Unknown selection color slot: " + t[2]);
            return 0;
        }

        DebugDrawManager.setSelectionColor(slot, color);
        send(context, "Set selection color " + token + "=" + DebugDrawManager.formatColor(color) + ".");
        return 1;
    }

    private static void sendSelectionColors(CommandContext<ClientCommandSource> context) {
        send(context, "Selection colors:"
                + " pos1=" + DebugDrawManager.formatColor(DebugDrawManager.getSelectionColor(SelectionColorSlot.POS1))
                + " pos2=" + DebugDrawManager.formatColor(DebugDrawManager.getSelectionColor(SelectionColorSlot.POS2))
                + " connector=" + DebugDrawManager.formatColor(DebugDrawManager.getSelectionColor(SelectionColorSlot.CONNECTOR))
                + " box=" + DebugDrawManager.formatColor(DebugDrawManager.getSelectionColor(SelectionColorSlot.BOX))
                + " grid=" + DebugDrawManager.formatColor(DebugDrawManager.getSelectionColor(SelectionColorSlot.GRID))
                + " shape=" + DebugDrawManager.formatColor(DebugDrawManager.getSelectionColor(SelectionColorSlot.SHAPE)));
    }

    private static int remove(CommandContext<ClientCommandSource> context, String[] t) {
        if (t.length < 2) {
            send(context, "Expected: /draw remove <id>");
            return 0;
        }
        try {
            int id = Integer.parseInt(t[1]);
            boolean removed = DebugDrawManager.remove(id);
            send(context, removed ? "Removed shape #" + id : "Shape #" + id + " not found.");
            return removed ? 1 : 0;
        } catch (Exception e) {
            send(context, "Invalid id: " + t[1]);
            return 0;
        }
    }

    private static int clear(CommandContext<ClientCommandSource> context) {
        int removed = DebugDrawManager.clear();
        send(context, "Cleared " + removed + " debug draw shape(s).");
        return 1;
    }

    private static int save(CommandContext<ClientCommandSource> context) {
        int saved = DebugDrawManager.saveToDisk();
        send(context, saved >= 0 ? "Saved " + saved + " shape(s)." : "Failed to save shapes.");
        return saved >= 0 ? 1 : 0;
    }

    private static int load(CommandContext<ClientCommandSource> context) {
        int loaded = DebugDrawManager.loadFromDisk();
        send(context, loaded >= 0 ? "Loaded " + loaded + " shape(s)." : "Failed to load shapes.");
        return loaded >= 0 ? 1 : 0;
    }

    private static int openUi(CommandContext<ClientCommandSource> context) {
        Minecraft client = context.getSource().getClient();
        client.execute(() -> client.gui.setScreen(DebugDrawScreen.create(client.gui.screen())));
        return 1;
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

    public static int parseColorToken(String token) {
        String t = token.trim().toLowerCase(Locale.ROOT);
        if (NAMED_COLORS.containsKey(t)) {
            return NAMED_COLORS.get(t);
        }
        if (t.startsWith("#")) {
            t = t.substring(1);
        }
        if (!t.matches("[0-9a-f]{6}")) {
            throw new IllegalArgumentException("color must be #RRGGBB or a known name");
        }
        return Integer.parseInt(t, 16) & 0xFFFFFF;
    }

    private static double parseSeconds(String token) {
        double value = Double.parseDouble(token);
        if (value <= 0.0) {
            throw new IllegalArgumentException("seconds must be > 0");
        }
        return Math.min(value, 3600.0);
    }

    private static void send(CommandContext<ClientCommandSource> context, String message) {
        var player = context.getSource().getPlayer();
        if (player != null) {
            player.sendSystemMessage(ModText.line("Draw", message));
        }
    }

    private static CompletableFuture<Suggestions> suggestArgs(CommandContext<ClientCommandSource> context, SuggestionsBuilder builder) {
        String[] tokens = tokenizeSuggestionInput(builder.getRemaining());
        int index = suggestionTokenIndex(builder.getRemaining());
        String prefix = suggestionTokenPrefix(builder.getRemaining());

        if (tokens.length == 0 || index == 0) {
            return suggestToken(builder, prefix, List.of("line", "box", "circle", "cylinder", "sphere", "diamond", "pyramid", "cone", "cuboid", "boxlook", "select", "sel", "list", "remove", "clear", "save", "load", "ui", "help"));
        }

        String sub = tokens[0].toLowerCase(Locale.ROOT);
        if ("remove".equals(sub) && index == 1) {
            SuggestionsBuilder tokenBuilder = tokenBuilder(builder);
            for (DebugDrawManager.ShapeDescriptor shape : DebugDrawManager.getActiveShapeDescriptors()) {
                String id = Integer.toString(shape.id());
                if (id.startsWith(prefix)) {
                    tokenBuilder.suggest(id);
                }
            }
            return tokenBuilder.buildFuture();
        }

        if (List.of("line", "box").contains(sub)) {
            if (index >= 1 && index <= 6) {
                return suggestToken(builder, prefix, List.of("~"));
            } else if (index == 7) {
                return suggestToken(builder, prefix, colorSuggestions());
            } else if (index == 8) {
                return suggestToken(builder, prefix, List.of("20", "60"));
            }
            return builder.buildFuture();
        }

        if (List.of("circle", "sphere").contains(sub)) {
            if (index >= 1 && index <= 3) {
                return suggestToken(builder, prefix, List.of("~"));
            } else if (index == 4) {
                return suggestToken(builder, prefix, List.of("3", "5", "8"));
            } else if (index == 5) {
                return suggestToken(builder, prefix, colorSuggestions());
            } else if (index == 6) {
                return suggestToken(builder, prefix, List.of("20", "60"));
            } else if (index == 7) {
                return suggestToken(builder, prefix, List.of("36", "48"));
            }
            return builder.buildFuture();
        }

        if ("diamond".equals(sub)) {
            if (index >= 1 && index <= 3) {
                return suggestToken(builder, prefix, List.of("~"));
            } else if (index == 4) {
                return suggestToken(builder, prefix, List.of("3", "5", "8"));
            } else if (index == 5) {
                return suggestToken(builder, prefix, colorSuggestions());
            } else if (index == 6) {
                return suggestToken(builder, prefix, List.of("20", "60"));
            }
            return builder.buildFuture();
        }

        if ("cylinder".equals(sub)) {
            if (index >= 1 && index <= 3) {
                return suggestToken(builder, prefix, List.of("~"));
            } else if (index == 4 || index == 5) {
                return suggestToken(builder, prefix, List.of("3", "4", "8"));
            } else if (index == 6) {
                return suggestToken(builder, prefix, colorSuggestions());
            } else if (index == 7) {
                return suggestToken(builder, prefix, List.of("20", "60"));
            } else if (index == 8) {
                return suggestToken(builder, prefix, List.of("36", "48"));
            }
            return builder.buildFuture();
        }

        if (List.of("pyramid", "cuboid", "cone").contains(sub)) {
            if (index >= 1 && index <= 3) {
                return suggestToken(builder, prefix, List.of("~"));
            } else if (index == 4 || index == 5) {
                return suggestToken(builder, prefix, List.of("3", "4", "8"));
            } else if (index == 6) {
                return suggestToken(builder, prefix, colorSuggestions());
            } else if (index == 7) {
                return suggestToken(builder, prefix, List.of("20", "60"));
            } else if ("cone".equals(sub) && index == 8) {
                return suggestToken(builder, prefix, List.of("36", "48"));
            }
            return builder.buildFuture();
        }

        if ("boxlook".equals(sub)) {
            if (index == 1) {
                return suggestToken(builder, prefix, colorSuggestions());
            } else if (index == 2) {
                return suggestToken(builder, prefix, List.of("20", "60"));
            }
            return builder.buildFuture();
        }

        if ("select".equals(sub) || "sel".equals(sub)) {
            if (index == 1) {
                return suggestToken(builder, prefix, List.of("on", "off", "toggle", "status", "clear", "mode", "wand", "shape", "color", "pos1", "pos2", "set", "add", "save", "load"));
            }

            if (tokens.length >= 2) {
                String selectSub = tokens[1].toLowerCase(Locale.ROOT);
                if ("shape".equals(selectSub) && index == 2) {
                    return suggestToken(builder, prefix, List.of("box", "circle", "cylinder", "sphere"));
                } else if ("mode".equals(selectSub) && index == 2) {
                    return suggestToken(builder, prefix, List.of("wand", "any"));
                } else if ("color".equals(selectSub) || "colors".equals(selectSub)) {
                    if (index == 2) {
                        return suggestToken(builder, prefix, List.of("pos1", "pos2", "connector", "box", "grid", "shape", "all", "reset"));
                    } else if (index == 3 && !"reset".equals(tokens[2].toLowerCase(Locale.ROOT))) {
                        return suggestToken(builder, prefix, colorSuggestions());
                    }
                } else if ("wand".equals(selectSub) && index == 2) {
                    return suggestToken(builder, prefix, List.of("hand", "default", "minecraft:wooden_axe", "minecraft:blaze_rod", "minecraft:stick"));
                } else if (List.of("left", "right", "pos1", "pos2", "p1", "p2").contains(selectSub)) {
                    if (index == 2) {
                        return suggestToken(builder, prefix, List.of("look", "here", "~"));
                    } else if (index <= 4) {
                        return suggestToken(builder, prefix, List.of("~"));
                    }
                } else if ("set".equals(selectSub)) {
                    if (index >= 2 && index <= 7) {
                        return suggestToken(builder, prefix, List.of("~"));
                    }
                } else if ("add".equals(selectSub)) {
                    if (index == 2) {
                        return suggestToken(builder, prefix, colorSuggestions());
                    } else if (index == 3) {
                        return suggestToken(builder, prefix, List.of("20", "60"));
                    }
                }
            }
        }

        return builder.buildFuture();
    }

    private static String[] tokenizeSuggestionInput(String remaining) {
        String trimmed = remaining.trim();
        return trimmed.isEmpty() ? new String[0] : trimmed.split("\\s+");
    }

    private static int suggestionTokenIndex(String remaining) {
        String[] tokens = tokenizeSuggestionInput(remaining);
        if (tokens.length == 0) {
            return 0;
        }
        return remaining.endsWith(" ") ? tokens.length : tokens.length - 1;
    }

    private static String suggestionTokenPrefix(String remaining) {
        if (remaining.isEmpty() || remaining.endsWith(" ")) {
            return "";
        }
        int lastSpace = remaining.lastIndexOf(' ');
        return (lastSpace >= 0 ? remaining.substring(lastSpace + 1) : remaining).toLowerCase(Locale.ROOT);
    }
    private static List<String> colorSuggestions() {
        return List.of("#00FFFF", "red", "green", "blue", "cyan", "magenta", "yellow", "orange", "white", "gray");
    }

    private static DebugDrawManager.SelectionShape parseSelectionShape(String token) {
        return switch (token.toLowerCase(Locale.ROOT)) {
            case "box", "cuboid" -> DebugDrawManager.SelectionShape.BOX;
            case "circle", "disk" -> DebugDrawManager.SelectionShape.CIRCLE;
            case "cylinder" -> DebugDrawManager.SelectionShape.CYLINDER;
            case "sphere" -> DebugDrawManager.SelectionShape.SPHERE;
            default -> null;
        };
    }

    private static SelectionColorSlot parseSelectionColorSlot(String token) {
        return switch (token.toLowerCase(Locale.ROOT)) {
            case "pos1", "p1", "primary" -> SelectionColorSlot.POS1;
            case "pos2", "p2", "secondary" -> SelectionColorSlot.POS2;
            case "connector", "line", "link" -> SelectionColorSlot.CONNECTOR;
            case "box", "bounds", "outline" -> SelectionColorSlot.BOX;
            case "grid", "subdivides", "subdivisions" -> SelectionColorSlot.GRID;
            case "shape", "preview" -> SelectionColorSlot.SHAPE;
            default -> null;
        };
    }
}

