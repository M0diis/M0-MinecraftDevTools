package me.m0dii.modules.worldedit;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.suggestion.Suggestions;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;
import me.m0dii.modules.debugdraw.DebugDrawManager;
import me.m0dii.platform.command.ClientCommandRegistrationCallback;
import me.m0dii.platform.command.ClientCommandSource;
import me.m0dii.platform.command.ClientCommands;
import me.m0dii.platform.network.ClientPlayNetworking;
import me.m0dii.utils.ModText;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

/**
 * Client side of the extended WorldEdit: the generic operation commands, session state (global mask, limit,
 * symmetry), and brush and tool bindings on items. Every edit is sent to the server companion as a
 * {@link WorldEditExecPayload}.
 */
public final class WorldEditClientOps {
    /** {@code //name} commands that edit the selection or the player's position. */
    private static final List<String> DOUBLE_SLASH = List.of("pyramid", "hpyramid", "line", "curve", "generate", "deform",
            "revolve", "hollow", "center", "forestgen", "flora", "overlay", "naturalize", "smooth", "drain", "fixwater",
            "fixlava", "snow", "thaw", "green", "removeabove", "removebelow", "removenear", "replacenear", "fill",
            "fillr", "count", "distr", "butcher", "remove");
    /** Ops whose first argument is a block pattern or mask, for tab completion. */
    private static final List<String> BLOCK_FIRST = List.of("pyramid", "hpyramid", "line", "curve", "generate", "center",
            "overlay", "removenear", "fill", "fillr", "count", "hollow");
    /** {@code /name} (single slash) navigation commands. */
    private static final List<String> SINGLE_SLASH = List.of("ascend", "descend", "ceil", "thru", "jumpto", "unstuck", "up");

    private static String globalMask = "";
    private static String brushMask = "";
    private static int limit = -1;
    private static int brushSize = 5;
    private static String material = "stone";
    private static int range = 128;
    private static Integer mirrorX;
    private static Integer mirrorY;
    private static Integer mirrorZ;
    private static int radial = 1;
    private static int radialX;
    private static int radialZ;
    private static BlockPos farPos1;
    private static BlockPos farPos2;
    private static final Map<String, String> BRUSHES = new HashMap<>();
    private static final Map<String, String> TOOLS = new HashMap<>();

    private WorldEditClientOps() {
    }

    public static void register() {
        ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) -> {
            for (String name : DOUBLE_SLASH) {
                dispatcher.register(withArgs("/" + name, name, BLOCK_FIRST.contains(name), false));
            }
            for (String name : SINGLE_SLASH) {
                dispatcher.register(withArgs(name, name, false, true));
            }
            // WorldEdit's own commands are //-prefixed everywhere else, so //up works as /up does.
            dispatcher.register(withArgs("/up", "up", false, true));
            dispatcher.register(withArgs("/cut", "cut", false, false));
            dispatcher.register(session("/gmask", WorldEditClientOps::gmask));
            dispatcher.register(session("/limit", WorldEditClientOps::limit));
            dispatcher.register(session("/calc", WorldEditClientOps::calc));
            dispatcher.register(session("/chunk", WorldEditClientOps::chunk));
            dispatcher.register(session("/help", WorldEditClientOps::help));
            dispatcher.register(session("brush", WorldEditClientOps::brush));
            dispatcher.register(session("none", (ctx, args) -> unbind(ctx)));
            dispatcher.register(session("tool", WorldEditClientOps::tool));
            dispatcher.register(session("mask", WorldEditClientOps::maskCmd));
            dispatcher.register(session("material", WorldEditClientOps::materialCmd));
            dispatcher.register(session("size", WorldEditClientOps::sizeCmd));
            dispatcher.register(session("range", WorldEditClientOps::rangeCmd));
            dispatcher.register(session("sym", WorldEditClientOps::sym));
        });
    }

    // ---------------------------------------------------------------- command plumbing

    private static LiteralArgumentBuilder<ClientCommandSource> base(String literal) {
        return ClientCommands.literal(literal).requires(WorldEditClientCommands::canUseEditCommands);
    }

    private static LiteralArgumentBuilder<ClientCommandSource> withArgs(String literal, String op, boolean blocks, boolean aim) {
        return base(literal)
                .executes(ctx -> exec(ctx.getSource(), op, "", aim))
                .then(ClientCommands.argument("args", StringArgumentType.greedyString())
                        .suggests((ctx, builder) -> blocks ? WorldEditClientCommands.suggestBlockArgument(builder) : builder.buildFuture())
                        .executes(ctx -> exec(ctx.getSource(), op, StringArgumentType.getString(ctx, "args"), aim)));
    }

    private interface Handler {
        int run(CommandContext<ClientCommandSource> ctx, String args);
    }

    private static LiteralArgumentBuilder<ClientCommandSource> session(String literal, Handler handler) {
        return base(literal)
                .executes(ctx -> handler.run(ctx, ""))
                .then(ClientCommands.argument("args", StringArgumentType.greedyString())
                        .suggests((ctx, builder) -> suggestFor(literal, builder))
                        .executes(ctx -> handler.run(ctx, StringArgumentType.getString(ctx, "args"))));
    }

    private static CompletableFuture<Suggestions> suggestFor(String literal, SuggestionsBuilder builder) {
        String remaining = builder.getRemaining();
        boolean first = remaining.indexOf(' ') < 0;
        switch (literal) {
            case "brush" -> {
                if (first) {
                    WorldEditBrushOps.BRUSH_TYPES.forEach(builder::suggest);
                    builder.suggest("none");
                    return builder.buildFuture();
                }
                return WorldEditClientCommands.suggestBlockArgument(builder);
            }
            case "tool" -> {
                if (first) {
                    WorldEditBrushOps.TOOL_TYPES.forEach(builder::suggest);
                    builder.suggest("none");
                    return builder.buildFuture();
                }
                return WorldEditClientCommands.suggestBlockArgument(builder);
            }
            case "sym" -> {
                for (String s : List.of("x", "y", "z", "radial", "off", "status")) builder.suggest(s);
                return builder.buildFuture();
            }
            case "material", "mask", "/gmask" -> {
                return WorldEditClientCommands.suggestBlockArgument(builder);
            }
            default -> {
                return builder.buildFuture();
            }
        }
    }

    private static void say(CommandContext<ClientCommandSource> ctx, String message) {
        ctx.getSource().sendFeedback(ModText.line("WE", message));
    }

    private static void say(String message) {
        Minecraft client = Minecraft.getInstance();
        if (client.player != null) {
            client.player.sendSystemMessage(ModText.line("WE", message));
        }
    }

    // ------------------------------------------------------------------- sending

    private static String options() {
        StringBuilder sb = new StringBuilder();
        String mask = combinedMask(false);
        if (!mask.isEmpty()) {
            sb.append("gmask=").append(mask).append('|');
        }
        if (limit > 0) {
            sb.append("limit=").append(limit).append('|');
        }
        String sym = symmetrySpec();
        if (!sym.isEmpty()) {
            sb.append("sym=").append(sym);
        }
        return sb.toString();
    }

    private static String combinedMask(boolean brush) {
        if (brush && !brushMask.isEmpty() && !globalMask.isEmpty()) {
            return "(" + globalMask + ")&(" + brushMask + ")";
        }
        if (brush && !brushMask.isEmpty()) {
            return brushMask;
        }
        return globalMask;
    }

    private static String symmetrySpec() {
        List<String> parts = new java.util.ArrayList<>();
        if (mirrorX != null) parts.add("x:" + mirrorX);
        if (mirrorY != null) parts.add("y:" + mirrorY);
        if (mirrorZ != null) parts.add("z:" + mirrorZ);
        if (radial > 1) parts.add("r:" + radial + ":" + radialX + ":" + radialZ);
        return String.join(",", parts);
    }

    private static boolean canSend() {
        Minecraft client = Minecraft.getInstance();
        if (!WorldEditClientCommands.supportsServerBackedWorldEdit(client)) {
            say("Server-side WorldEdit support is not available on this server.");
            return false;
        }
        return true;
    }

    private static int exec(ClientCommandSource source, String op, String args, boolean aim) {
        Minecraft client = Minecraft.getInstance();
        if (client.player == null || !canSend()) {
            return 0;
        }
        BlockHitResult hit = aim ? hit(range) : null;
        if (aim && hit == null && op.equals("jumpto")) {
            say("Look at a block to jump to.");
            return 0;
        }
        if (op.equals("cut")) {
            WorldEditClipboard.copy(message -> say(message));
            op = "clear";
        }
        send(op, args, hit == null ? null : hit.getBlockPos(), options());
        return 1;
    }

    /** Lets a middle click that lands on a face of the selection start resizing it. */
    public static void beginFaceDrag() {
        if (WorldEditModule.INSTANCE.isEnabled()) {
            WorldEditFaceDrag.tryBegin();
        }
    }

    /** Clears the selection on the server, as the second half of {@code //cut}. */
    static void sendClear() {
        if (canSend()) {
            send("clear", "", null, options());
        }
    }

    /** Tells the server the current global mask, limit and symmetry, which the older edit packets do not carry. */
    static void sendSession() {
        send("session", "", null, options());
    }

    private static void send(String op, String args, BlockPos aim, String options) {
        WorldEditSelection selection = WorldEditSelection.fromDebugDrawSelection();
        ClientPlayNetworking.send(new WorldEditExecPayload(op, args, options, selection != null,
                selection == null ? BlockPos.ZERO : selection.min(), selection == null ? BlockPos.ZERO : selection.max(),
                WorldEditClientCommands.currentSelectionShapeName(), aim != null, aim));
    }

    private static BlockHitResult hit(double reach) {
        Minecraft client = Minecraft.getInstance();
        if (client.player == null) {
            return null;
        }
        HitResult result = client.player.pick(reach, 1.0F, false);
        return result instanceof BlockHitResult block && result.getType() == HitResult.Type.BLOCK ? block : null;
    }

    // ----------------------------------------------------------- session commands

    private static int gmask(CommandContext<ClientCommandSource> ctx, String args) {
        globalMask = args.trim();
        say(ctx, globalMask.isEmpty() ? "Global mask disabled." : "Global mask set to " + globalMask + ".");
        return 1;
    }

    private static int limit(CommandContext<ClientCommandSource> ctx, String args) {
        String a = args.trim();
        if (a.isEmpty() || a.equalsIgnoreCase("off") || a.equals("-1")) {
            limit = -1;
        } else {
            try {
                limit = Math.max(1, Integer.parseInt(a));
            } catch (NumberFormatException e) {
                say(ctx, "Usage: //limit [blocks|off]");
                return 0;
            }
        }
        say(ctx, limit < 0 ? "Block limit disabled." : "Block limit set to " + limit + ".");
        return 1;
    }

    private static int calc(CommandContext<ClientCommandSource> ctx, String args) {
        if (args.isBlank()) {
            say(ctx, "Usage: //calc <expression>");
            return 0;
        }
        try {
            double value = WorldEditExpression.evaluate(args);
            say(ctx, args + " = " + (value == Math.rint(value) && Math.abs(value) < 1e15 ? String.valueOf((long) value) : String.valueOf(value)));
            return 1;
        } catch (IllegalArgumentException e) {
            say(ctx, e.getMessage());
            return 0;
        }
    }

    private static int chunk(CommandContext<ClientCommandSource> ctx, String args) {
        Minecraft client = Minecraft.getInstance();
        if (client.player == null || client.level == null) {
            return 0;
        }
        int cx = client.player.blockPosition().getX() >> 4;
        int cz = client.player.blockPosition().getZ() >> 4;
        String a = args.trim();
        if (a.startsWith("-c")) {
            String[] xz = a.substring(2).trim().split("[ ,]+");
            try {
                cx = Integer.parseInt(xz[0]);
                cz = Integer.parseInt(xz[1]);
            } catch (RuntimeException e) {
                say(ctx, "Usage: //chunk [-c <chunkX> <chunkZ>]");
                return 0;
            }
        }
        BlockPos min = new BlockPos(cx * 16, client.level.getMinY(), cz * 16);
        BlockPos max = new BlockPos(cx * 16 + 15, client.level.getMaxY() - 1, cz * 16 + 15);
        DebugDrawManager.setSelectionBounds(min, max);
        say(ctx, "Selected chunk " + cx + ", " + cz + ".");
        return 1;
    }

    private static int help(CommandContext<ClientCommandSource> ctx, String args) {
        say(ctx, "Region/shape: //pyramid //hpyramid //line //curve //generate //deform //revolve //hollow //center //forestgen //flora");
        say(ctx, "Terrain: //overlay //naturalize //smooth //drain //fixwater //fixlava //snow //thaw //green //removeabove //removebelow //removenear //replacenear //fill //fillr");
        say(ctx, "Info: //count //distr //calc //chunk. Mobs: //butcher //remove. Session: //gmask //limit //cut");
        say(ctx, "Navigation: /ascend /descend /ceil /thru /jumpto /up /unstuck");
        say(ctx, "Brushes: /brush <type> ... (sphere cylinder clipboard smooth gravity surface paint flatten extinguish) /none /mask /material /size /range");
        say(ctx, "Tools: /tool <tree|deltree|repl|flood|info|lrbuild|farwand|navwand>. Gizmo: /gizmo [copy|cut]. Symmetry: /sym x|y|z|radial <n>|off");
        return 1;
    }

    private static int maskCmd(CommandContext<ClientCommandSource> ctx, String args) {
        brushMask = args.trim();
        say(ctx, brushMask.isEmpty() ? "Brush mask disabled." : "Brush mask set to " + brushMask + ".");
        return 1;
    }

    private static int materialCmd(CommandContext<ClientCommandSource> ctx, String args) {
        if (!args.isBlank()) {
            material = args.trim();
        }
        say(ctx, "Brush material: " + material);
        return 1;
    }

    private static int sizeCmd(CommandContext<ClientCommandSource> ctx, String args) {
        if (!args.isBlank()) {
            try {
                brushSize = Math.max(1, Math.min(64, Integer.parseInt(args.trim())));
            } catch (NumberFormatException e) {
                say(ctx, "Usage: /size <radius>");
                return 0;
            }
        }
        say(ctx, "Brush size: " + brushSize);
        return 1;
    }

    private static int rangeCmd(CommandContext<ClientCommandSource> ctx, String args) {
        if (!args.isBlank()) {
            try {
                range = Math.max(5, Math.min(512, Integer.parseInt(args.trim())));
            } catch (NumberFormatException e) {
                say(ctx, "Usage: /range <blocks>");
                return 0;
            }
        }
        say(ctx, "Tool range: " + range);
        return 1;
    }

    private static int sym(CommandContext<ClientCommandSource> ctx, String args) {
        Minecraft client = Minecraft.getInstance();
        if (client.player == null) {
            return 0;
        }
        BlockPos p = client.player.blockPosition();
        String[] words = args.trim().split("\\s+");
        switch (words[0].toLowerCase()) {
            case "x" -> mirrorX = mirrorX == null ? Integer.valueOf(p.getX() * 2) : null;
            case "y" -> mirrorY = mirrorY == null ? Integer.valueOf(p.getY() * 2) : null;
            case "z" -> mirrorZ = mirrorZ == null ? Integer.valueOf(p.getZ() * 2) : null;
            case "radial" -> {
                int n = 4;
                try {
                    if (words.length > 1) n = Math.max(1, Math.min(64, Integer.parseInt(words[1])));
                } catch (NumberFormatException ignored) {
                }
                radial = n;
                radialX = p.getX() * 2;
                radialZ = p.getZ() * 2;
            }
            case "off" -> {
                mirrorX = null;
                mirrorY = null;
                mirrorZ = null;
                radial = 1;
            }
            case "status", "" -> {
            }
            default -> {
                say(ctx, "Usage: /sym <x|y|z|radial [count]|off|status>. Planes pass through the block you stand on.");
                return 0;
            }
        }
        String spec = symmetrySpec();
        say(ctx, spec.isEmpty() ? "Symmetry off." : "Symmetry: " + (mirrorX != null ? "mirror X@" + mirrorX / 2 + " " : "")
                + (mirrorY != null ? "mirror Y@" + mirrorY / 2 + " " : "") + (mirrorZ != null ? "mirror Z@" + mirrorZ / 2 + " " : "")
                + (radial > 1 ? radial + "x radial@" + radialX / 2 + "," + radialZ / 2 : ""));
        return 1;
    }

    // ------------------------------------------------------------ brushes & tools

    private static String heldItem() {
        Minecraft client = Minecraft.getInstance();
        return BuiltInRegistries.ITEM.getKey(client.player.getMainHandItem().getItem()).toString();
    }

    private static int unbind(CommandContext<ClientCommandSource> ctx) {
        Minecraft client = Minecraft.getInstance();
        if (client.player == null) {
            return 0;
        }
        String item = heldItem();
        boolean hadBrush = BRUSHES.remove(item) != null;
        boolean hadTool = TOOLS.remove(item) != null;
        say(ctx, hadBrush || hadTool ? "Unbound " + item + "." : "Nothing is bound to " + item + ".");
        return 1;
    }

    private static int brush(CommandContext<ClientCommandSource> ctx, String args) {
        Minecraft client = Minecraft.getInstance();
        if (client.player == null) {
            return 0;
        }
        List<String> words = WorldEditOps.tokens(args);
        if (words.isEmpty()) {
            say(ctx, "Usage: /brush <" + String.join("|", WorldEditBrushOps.BRUSH_TYPES) + "> ... Hold the item to bind, then right-click.");
            return 0;
        }
        // Flags may come before or after the type ("-h sphere ..." or "sphere -h ..."); the server reads them first.
        List<String> rest = new java.util.ArrayList<>(words);
        List<String> flagWords = new java.util.ArrayList<>();
        while (!rest.isEmpty() && isFlag(rest.get(0))) {
            flagWords.add(rest.remove(0));
        }
        if (rest.isEmpty()) {
            say(ctx, "Usage: /brush <" + String.join("|", WorldEditBrushOps.BRUSH_TYPES) + "> ...");
            return 0;
        }
        String type = rest.remove(0).toLowerCase();
        if (type.equals("none")) {
            return unbind(ctx);
        }
        if (!WorldEditBrushOps.BRUSH_TYPES.contains(type)) {
            say(ctx, "Brushes: " + String.join(", ", WorldEditBrushOps.BRUSH_TYPES));
            return 0;
        }
        while (!rest.isEmpty() && isFlag(rest.get(0))) {
            flagWords.add(rest.remove(0));
        }
        List<String> tail = rest;
        boolean needsPattern = List.of("sphere", "cylinder", "surface", "paint").contains(type);
        if (needsPattern && (tail.isEmpty() || isNumber(tail.get(0)))) {
            tail.add(0, material);
        }
        boolean hasRadius = needsPattern ? tail.size() >= 2 : !tail.isEmpty();
        if (!hasRadius && !type.equals("clipboard")) {
            tail.add(String.valueOf(brushSize));
        }
        StringBuilder out = new StringBuilder();
        for (String flag : flagWords) out.append(flag).append(' ');
        out.append(type);
        for (String a : tail) out.append(' ').append(a);
        BRUSHES.put(heldItem(), out.toString());
        TOOLS.remove(heldItem());
        say(ctx, "Bound " + type + " brush to " + heldItem() + ": " + out + ". Right-click to use.");
        return 1;
    }

    private static boolean isFlag(String word) {
        return word.length() > 1 && word.charAt(0) == '-' && Character.isLetter(word.charAt(1));
    }

    private static boolean isNumber(String text) {
        try {
            Double.parseDouble(text);
            return true;
        } catch (NumberFormatException e) {
            return false;
        }
    }

    private static int tool(CommandContext<ClientCommandSource> ctx, String args) {
        Minecraft client = Minecraft.getInstance();
        if (client.player == null) {
            return 0;
        }
        List<String> words = WorldEditOps.tokens(args);
        if (words.isEmpty()) {
            say(ctx, "Usage: /tool <" + String.join("|", WorldEditBrushOps.TOOL_TYPES) + "|none> [args]");
            return 0;
        }
        String type = words.get(0).toLowerCase();
        if (type.equals("none")) {
            return unbind(ctx);
        }
        if (!WorldEditBrushOps.TOOL_TYPES.contains(type)) {
            say(ctx, "Tools: " + String.join(", ", WorldEditBrushOps.TOOL_TYPES));
            return 0;
        }
        String rest = String.join(" ", words.subList(1, words.size()));
        if ((type.equals("repl") || type.equals("flood")) && rest.isBlank()) {
            rest = material + (type.equals("flood") ? " " + Math.min(brushSize, 20) : "");
        }
        if (type.equals("lrbuild") && WorldEditOps.tokens(rest).size() < 2) {
            say(ctx, "Usage: /tool lrbuild <left-pattern> <right-pattern>");
            return 0;
        }
        TOOLS.put(heldItem(), (type + " " + rest).trim());
        BRUSHES.remove(heldItem());
        say(ctx, "Bound tool '" + (type + " " + rest).trim() + "' to " + heldItem() + ".");
        return 1;
    }

    /**
     * Called from the use/attack mixins. Returns true when the click was taken by a bound brush or tool.
     */
    public static boolean handleClick(boolean left) {
        Minecraft client = Minecraft.getInstance();
        if (WorldEditGizmo.handleClick(left)) {
            return true;
        }
        if (client.player == null || client.level == null || client.gui.screen() != null
                || !WorldEditModule.INSTANCE.isEnabled() || (BRUSHES.isEmpty() && TOOLS.isEmpty())) {
            return false;
        }
        String item = heldItem();
        String brush = BRUSHES.get(item);
        String tool = TOOLS.get(item);
        if (brush == null && tool == null) {
            return false;
        }
        if (brush != null && left) {
            return false;
        }
        if (!canSend()) {
            return true;
        }
        BlockHitResult hit = hit(range);
        if (hit == null) {
            say("No block in range (" + range + "). Raise it with /range.");
            return true;
        }
        BlockPos pos = hit.getBlockPos();
        if (brush != null) {
            if (brush.contains("clipboard")) {
                say(WorldEditClipboard.pasteAt(pos.above(), brush.contains("-a")));
                return true;
            }
            send("brush", brush, pos, withBrushMask());
            return true;
        }
        List<String> words = WorldEditOps.tokens(tool);
        String type = words.get(0);
        String rest = String.join(" ", words.subList(1, words.size()));
        String opts = options();
        switch (type) {
            case "repl" -> {
                if (!left) send("tool.set", rest, pos, opts);
                else return false;
            }
            case "lrbuild" -> {
                List<String> patterns = WorldEditOps.tokens(rest);
                if (left) {
                    send("tool.set", patterns.get(0), pos, opts);
                } else {
                    send("tool.set", patterns.get(1), pos.relative(hit.getDirection()), opts);
                }
            }
            case "flood" -> send("tool.flood", rest, pos, opts);
            case "tree" -> send("tool.tree", rest, pos, opts);
            case "deltree" -> send("tool.deltree", "", pos, opts);
            case "info" -> send("tool.info", "", pos, opts);
            case "navwand" -> {
                if (left) send("jumpto", "", pos, opts);
                else send("thru", "", null, opts);
            }
            case "farwand" -> {
                if (left) farPos1 = pos; else farPos2 = pos;
                DebugDrawManager.setSelectionCorners(farPos1 == null ? pos : farPos1, farPos2 == null ? pos : farPos2);
                say((left ? "First" : "Second") + " position set to " + pos.toShortString() + ".");
            }
            default -> {
                return false;
            }
        }
        return true;
    }

    private static String withBrushMask() {
        String mask = combinedMask(true);
        StringBuilder sb = new StringBuilder();
        if (!mask.isEmpty()) sb.append("gmask=").append(mask).append('|');
        if (limit > 0) sb.append("limit=").append(limit).append('|');
        String sym = symmetrySpec();
        if (!sym.isEmpty()) sb.append("sym=").append(sym);
        return sb.toString();
    }

    /** For tests and diagnostics. */
    static Map<String, String> bindings() {
        Map<String, String> all = new LinkedHashMap<>(BRUSHES);
        TOOLS.forEach((k, v) -> all.put(k, "tool " + v));
        return all;
    }
}
