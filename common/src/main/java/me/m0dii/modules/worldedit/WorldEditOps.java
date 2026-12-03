package me.m0dii.modules.worldedit;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import me.m0dii.platform.network.ServerPlayNetworking;
import me.m0dii.utils.ModText;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

/** Server-side registry and shared context for the named WorldEdit operations. */
final class WorldEditOps {
    /** One named operation. Throw {@link IllegalArgumentException} for a user-facing error. */
    @FunctionalInterface
    interface Op {
        void run(Ctx ctx) throws Exception;
    }

    static final Map<String, Op> OPS = new LinkedHashMap<>();
    /** The last session options (global mask, limit, symmetry) each player sent, for the older fixed-shape edits. */
    private static final Map<java.util.UUID, String> SESSIONS = new java.util.concurrent.ConcurrentHashMap<>();

    private WorldEditOps() {
    }

    static void register(String name, Op op) {
        OPS.put(name, op);
    }

    private static boolean loaded;

    static synchronized void init() {
        if (loaded) {
            return;
        }
        loaded = true;
        WorldEditGenerationOps.register();
        WorldEditTerrainOps.register();
        WorldEditBrushOps.register();
    }

    static void register() {
        init();
        ServerPlayNetworking.registerGlobalReceiver(WorldEditExecPayload.ID, (payload, context) ->
                context.server().execute(() -> handle(context.player(), payload)));
    }

    static void handle(ServerPlayer player, WorldEditExecPayload payload) {
        if (player == null) {
            return;
        }
        if (!Commands.hasPermission(Commands.LEVEL_GAMEMASTERS).test(player.createCommandSourceStack())) {
            player.sendSystemMessage(ModText.line("WE", "You need permission level 2 to use mod WorldEdit."));
            return;
        }
        if (payload.op().equals("session")) {
            SESSIONS.put(player.getUUID(), payload.options());
            return;
        }
        if (WorldEditTasks.isBusy(player)) {
            return;
        }
        Op op = OPS.get(payload.op());
        if (op == null) {
            player.sendSystemMessage(ModText.line("WE", "Unknown WorldEdit operation: " + payload.op()));
            return;
        }
        try {
            op.run(new Ctx(player, payload));
        } catch (IllegalArgumentException | IllegalStateException | ArithmeticException | CommandSyntaxException e) {
            player.sendSystemMessage(ModText.line("WE", String.valueOf(e.getMessage())));
        } catch (Exception e) {
            player.sendSystemMessage(ModText.line("WE", payload.op() + " failed: " + e));
        }
    }

    static boolean sessionActive(ServerPlayer player) {
        String options = SESSIONS.get(player.getUUID());
        return options != null && !options.isBlank();
    }

    /** A context carrying the player's session options, for edits that arrive through the older request payload. */
    static Ctx sessionCtx(ServerPlayer player) throws CommandSyntaxException {
        return new Ctx(player, new WorldEditExecPayload("", "", SESSIONS.getOrDefault(player.getUUID(), ""), false, null, null, null, false, null));
    }

    /** Splits on whitespace outside of brackets. */
    static List<String> tokens(String args) {
        List<String> out = new ArrayList<>();
        int depth = 0;
        int start = -1;
        for (int i = 0; i < args.length(); i++) {
            char c = args.charAt(i);
            if (c == '[' || c == '{' || c == '(') depth++;
            if (c == ']' || c == '}' || c == ')') depth--;
            boolean space = Character.isWhitespace(c) && depth <= 0;
            if (space && start >= 0) {
                out.add(args.substring(start, i));
                start = -1;
            } else if (!space && start < 0) {
                start = i;
            }
        }
        if (start >= 0) {
            out.add(args.substring(start));
        }
        return out;
    }

    /** Everything an operation needs: the player, its arguments, the selection and the edit plan. */
    static final class Ctx {
        final ServerPlayer player;
        final ServerLevel world;
        final WorldEditExecPayload payload;
        final Random random = new Random();
        private final List<String> tokens;
        private final Set<Character> flags = new LinkedHashSet<>();
        private int next;
        private final Options options;
        private final LinkedHashMap<BlockPos, WorldEditBlockTarget> plan = new LinkedHashMap<>();

        Ctx(ServerPlayer player, WorldEditExecPayload payload) throws CommandSyntaxException {
            this.player = player;
            this.world = player.level();
            this.payload = payload;
            this.tokens = new ArrayList<>(tokens(payload.args()));
            // Leading -x flags (not negative numbers).
            while (!tokens.isEmpty() && tokens.get(0).length() >= 2 && tokens.get(0).charAt(0) == '-'
                    && Character.isLetter(tokens.get(0).charAt(1))) {
                for (char c : tokens.remove(0).substring(1).toCharArray()) {
                    flags.add(c);
                }
            }
            this.options = Options.parse(this, payload.options());
        }

        boolean flag(char c) {
            return flags.contains(c);
        }

        boolean hasMore() {
            return next < tokens.size();
        }

        String word(String usage) {
            if (!hasMore()) {
                throw new IllegalArgumentException("Usage: " + usage);
            }
            return tokens.get(next++);
        }

        String word(String usage, String fallback) {
            return hasMore() ? tokens.get(next++) : fallback;
        }

        int integer(String usage) {
            return parseInt(word(usage));
        }

        int integer(String usage, int fallback) {
            return hasMore() ? parseInt(tokens.get(next++)) : fallback;
        }

        double number(String usage, double fallback) {
            if (!hasMore()) return fallback;
            String raw = tokens.get(next++);
            try {
                return Double.parseDouble(raw);
            } catch (NumberFormatException e) {
                throw new IllegalArgumentException("Not a number: " + raw);
            }
        }

        /** The remaining tokens joined as written. */
        String rest() {
            String out = String.join(" ", tokens.subList(Math.min(next, tokens.size()), tokens.size()));
            next = tokens.size();
            return out;
        }

        private static int parseInt(String raw) {
            try {
                return Integer.parseInt(raw);
            } catch (NumberFormatException e) {
                throw new IllegalArgumentException("Not a whole number: " + raw);
            }
        }

        WorldEditBlockTarget pattern(String spec) throws CommandSyntaxException {
            return WorldEditSyncServer.pattern(world, spec);
        }

        WorldEditMasks.Mask mask(String spec) throws CommandSyntaxException {
            return WorldEditSyncServer.mask(world, spec);
        }

        WorldEditRegionMask region() {
            if (!payload.hasSelection()) {
                throw new IllegalArgumentException("Make a selection first.");
            }
            return WorldEditRegionMask.fromSelection(new WorldEditSelection(payload.min(), payload.max()), payload.selectionShape());
        }

        /** The brush/aim position when given, otherwise the block the player stands in. */
        BlockPos anchor() {
            return payload.hasAim() ? payload.aim() : player.blockPosition();
        }

        BlockState state(BlockPos pos) {
            return world.getBlockState(pos);
        }

        boolean air(BlockPos pos) {
            return world.getBlockState(pos).isAir();
        }

        /** Queues a block edit; the global mask and the edit limit are applied here. */
        void put(BlockPos pos, WorldEditBlockTarget target) {
            BlockPos key = pos.immutable();
            if (!world.hasChunk(key.getX() >> 4, key.getZ() >> 4)) {
                return;
            }
            if (options.gmask != null && !options.gmask.test(world, key)) {
                return;
            }
            if (plan.size() >= options.limit && !plan.containsKey(key)) {
                throw new IllegalArgumentException("Edit limit of " + options.limit + " blocks reached (//limit).");
            }
            plan.put(key, target);
        }

        void put(BlockPos pos, BlockState state) {
            put(pos, WorldEditBlockSnapshot.of(state, null));
        }

        boolean planned(BlockPos pos) {
            return plan.containsKey(pos);
        }

        /** Applies symmetry, then sends the plan to the undoable edit queue. */
        void commit(String label) {
            options.symmetry.expand(plan, this);
            WorldEditSyncServer.commitPlan(player, label, plan);
        }

        /**
         * Runs an edit that writes the world itself (a tree feature, say) and records it for undo by comparing the box
         * before and after.
         */
        void direct(String label, BlockPos min, BlockPos max, Runnable action) {
            WorldEditSelection box = new WorldEditSelection(min, max);
            WorldEditLimits.validate(List.of(box), world.getMinY(), world.getMaxY());
            Map<BlockPos, WorldEditBlockSnapshot> before = new LinkedHashMap<>();
            BlockPos.betweenClosed(box.min(), box.max()).forEach(p -> before.put(p.immutable(), WorldEditBlockSnapshot.capture(world, p)));
            action.run();
            List<WorldEditServerHistory.WorldEditServerChange> changes = new ArrayList<>();
            for (Map.Entry<BlockPos, WorldEditBlockSnapshot> entry : before.entrySet()) {
                WorldEditBlockSnapshot after = WorldEditBlockSnapshot.capture(world, entry.getKey());
                if (!after.equals(entry.getValue())) {
                    changes.add(new WorldEditServerHistory.WorldEditServerChange(entry.getKey(), entry.getValue(), after));
                }
            }
            WorldEditServerHistory.pushUndo(player, label, world.dimension(), changes);
            say(label + " changed " + changes.size() + " block(s).");
        }

        int planSize() {
            return plan.size();
        }

        void say(String message) {
            player.sendSystemMessage(ModText.line("WE", message));
        }
    }

    /** Session state sent along with every request. */
    static final class Options {
        WorldEditMasks.Mask gmask;
        int limit = Integer.MAX_VALUE;
        Symmetry symmetry = Symmetry.NONE;

        static Options parse(Ctx ctx, String text) throws CommandSyntaxException {
            Options options = new Options();
            for (String part : text.split("\\|")) {
                int eq = part.indexOf('=');
                if (eq < 0) continue;
                String key = part.substring(0, eq);
                String value = part.substring(eq + 1);
                switch (key) {
                    case "gmask" -> options.gmask = value.isBlank() ? null : ctx.mask(value);
                    case "limit" -> {
                        try {
                            options.limit = Math.max(1, Integer.parseInt(value));
                        } catch (NumberFormatException ignored) {
                        }
                    }
                    case "sym" -> options.symmetry = Symmetry.parse(value);
                    default -> {
                    }
                }
            }
            return options;
        }
    }

    /**
     * Axiom-style symmetry: mirrors across x/y/z planes (doubled coordinates, so planes can sit between blocks) and
     * optional radial copies around the Y axis. Spec: {@code x:<2c>,y:<2c>,z:<2c>,r:<count>:<2cx>:<2cz>}.
     */
    static final class Symmetry {
        static final Symmetry NONE = new Symmetry(null, null, null, 1, 0, 0);
        final Integer mirrorX;
        final Integer mirrorY;
        final Integer mirrorZ;
        final int radial;
        final int radialX;
        final int radialZ;

        Symmetry(Integer mirrorX, Integer mirrorY, Integer mirrorZ, int radial, int radialX, int radialZ) {
            this.mirrorX = mirrorX;
            this.mirrorY = mirrorY;
            this.mirrorZ = mirrorZ;
            this.radial = radial;
            this.radialX = radialX;
            this.radialZ = radialZ;
        }

        static Symmetry parse(String spec) {
            Integer mx = null, my = null, mz = null;
            int radial = 1, rx = 0, rz = 0;
            for (String part : spec.split(",")) {
                String[] f = part.split(":");
                try {
                    switch (f[0]) {
                        case "x" -> mx = Integer.parseInt(f[1]);
                        case "y" -> my = Integer.parseInt(f[1]);
                        case "z" -> mz = Integer.parseInt(f[1]);
                        case "r" -> {
                            radial = Math.max(1, Math.min(64, Integer.parseInt(f[1])));
                            rx = Integer.parseInt(f[2]);
                            rz = Integer.parseInt(f[3]);
                        }
                        default -> {
                        }
                    }
                } catch (RuntimeException ignored) {
                }
            }
            return new Symmetry(mx, my, mz, radial, rx, rz);
        }

        boolean active() {
            return mirrorX != null || mirrorY != null || mirrorZ != null || radial > 1;
        }

        void expand(LinkedHashMap<BlockPos, WorldEditBlockTarget> plan, Ctx ctx) {
            if (!active()) {
                return;
            }
            Map<BlockPos, WorldEditBlockTarget> extra = new LinkedHashMap<>();
            for (Map.Entry<BlockPos, WorldEditBlockTarget> entry : plan.entrySet()) {
                for (int flipMask = 0; flipMask < 8; flipMask++) {
                    boolean fx = (flipMask & 1) != 0, fy = (flipMask & 2) != 0, fz = (flipMask & 4) != 0;
                    if ((fx && mirrorX == null) || (fy && mirrorY == null) || (fz && mirrorZ == null)) {
                        continue;
                    }
                    for (int k = 0; k < radial; k++) {
                        if (flipMask == 0 && k == 0) {
                            continue;
                        }
                        BlockPos p = entry.getKey();
                        int x = p.getX(), y = p.getY(), z = p.getZ();
                        if (fx) x = mirrorX - x;
                        if (fy) y = mirrorY - y;
                        if (fz) z = mirrorZ - z;
                        // Doubled coordinates of the block centre; the mirror planes are doubled too.
                        Rotation rotation = Rotation.NONE;
                        if (k > 0) {
                            double angle = Math.PI * 2 * k / radial;
                            double dx = x - (radialX / 2.0 - 0.0);
                            double dz = z - (radialZ / 2.0 - 0.0);
                            double rxp = dx * Math.cos(angle) - dz * Math.sin(angle);
                            double rzp = dx * Math.sin(angle) + dz * Math.cos(angle);
                            x = (int) Math.round(radialX / 2.0 + rxp);
                            z = (int) Math.round(radialZ / 2.0 + rzp);
                            if (radial % 4 == 0 || radial == 2) {
                                int quarter = (int) Math.round(angle / (Math.PI / 2)) % 4;
                                rotation = Rotation.values()[quarter];
                            }
                        }
                        if (fx && fz) {
                            rotation = rotation.getRotated(Rotation.CLOCKWISE_180);
                        }
                        Mirror mirror = fx != fz ? (fx ? Mirror.FRONT_BACK : Mirror.LEFT_RIGHT) : Mirror.NONE;
                        WorldEditBlockTarget target = entry.getValue();
                        if (target instanceof WorldEditBlockSnapshot snapshot) {
                            target = snapshot.transformed(mirror, rotation);
                        }
                        BlockPos image = new BlockPos(x, y, z);
                        if (!plan.containsKey(image) && ctx.world.hasChunk(x >> 4, z >> 4)) {
                            extra.put(image, target);
                        }
                    }
                }
            }
            plan.putAll(extra);
        }
    }
}
