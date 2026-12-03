package me.m0dii.modules.loot;

import com.google.gson.JsonElement;
import com.mojang.serialization.JsonOps;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import me.m0dii.M0DevTools;
import me.m0dii.platform.network.ServerPlayNetworking;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.RegistryOps;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.util.context.ContextKey;
import net.minecraft.world.RandomizableContainer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Answers the loot table viewer. For a table, a block, a container or an entity it finds the loot table, writes it
 * out as the game's own JSON, and optionally rolls it many times with the real game code and the player's context
 * (their luck, their held item, whether they killed the mob). Operators only: tables show what is behind a chest.
 */
public final class LootServer {
    /** Rolling stops after this long, however many rolls were asked for, so that a heavy table cannot stall a tick. */
    private static final long BUDGET_NANOS = 1_500_000_000L;
    private static final int MAX_IDS = 300;

    private static boolean registered;

    private LootServer() {
    }

    public static void register() {
        if (registered) {
            return;
        }
        registered = true;
        ServerPlayNetworking.registerGlobalReceiver(LootPayloads.RequestPayload.ID, (payload, context) ->
                context.server().execute(() -> {
                    ServerPlayer player = context.player();
                    if (player == null) {
                        return;
                    }
                    LootPayloads.ReplyPayload reply;
                    try {
                        reply = allowed(context.server(), player) ? handle(context.server(), player, payload)
                                : LootPayloads.ReplyPayload.error("You need permission level 2 to look at loot tables.");
                    } catch (RuntimeException e) {
                        M0DevTools.LOGGER.warn("Loot table request failed", e);
                        reply = LootPayloads.ReplyPayload.error("The server could not read that loot table: "
                                + e.getMessage());
                    }
                    ServerPlayNetworking.send(player, reply);
                }));
    }

    private static boolean allowed(MinecraftServer server, ServerPlayer player) {
        return server.isSingleplayerOwner(player.nameAndId())
                || Commands.hasPermission(Commands.LEVEL_GAMEMASTERS).test(player.createCommandSourceStack());
    }

    /** Where a loot table was found, and what to roll it with. */
    private record Target(ResourceKey<LootTable> key, String kind, @Nullable BlockState state,
                          @Nullable Entity entity, Vec3 origin, String note) {
    }

    private static LootPayloads.ReplyPayload handle(MinecraftServer server, ServerPlayer player,
                                                    LootPayloads.RequestPayload request) {
        if (request.action() == LootPayloads.Action.LIST) {
            return list(server, request.id());
        }
        Target target = resolve(server, player, request);
        if (target == null) {
            return LootPayloads.ReplyPayload.error(switch (request.action()) {
                case BLOCK -> "That block has no loot table (and holds no unopened loot).";
                case ENTITY -> "That entity has no loot table.";
                default -> "There is no loot table called " + request.id() + ". Try /m0loot list " + request.id() + ".";
            });
        }
        if (server.reloadableRegistries().lookup().lookupOrThrow(Registries.LOOT_TABLE).get(target.key()).isEmpty()) {
            return LootPayloads.ReplyPayload.error("There is no loot table called " + target.key().identifier() + ".");
        }
        LootTable table = server.reloadableRegistries().getLootTable(target.key());
        String json = encode(server, table);
        if (json.length() > LootPayloads.MAX_JSON) {
            return LootPayloads.ReplyPayload.error("That loot table is too large to send (" + json.length() + " characters).");
        }
        LootStats stats = new LootStats();
        String note = target.note();
        if (request.rolls() > 0) {
            String problem = simulate(player, table, target, request, stats);
            if (problem != null) {
                note = problem;
            }
        }
        List<LootPayloads.StatLine> lines = stats.lines().stream().limit(400)
                .map(line -> new LootPayloads.StatLine(line.item(), line.total(), line.rollsWith(),
                        line.minPerRoll(), line.maxPerRoll())).toList();
        return new LootPayloads.ReplyPayload(note, target.kind(), target.key().identifier().toString(), json,
                stats.rolls(), stats.emptyRolls(), lines, List.of());
    }

    private static LootPayloads.ReplyPayload list(MinecraftServer server, String filter) {
        String needle = filter.toLowerCase(java.util.Locale.ROOT);
        List<String> ids = server.reloadableRegistries().lookup().lookupOrThrow(Registries.LOOT_TABLE)
                .listElementIds().map(key -> key.identifier().toString())
                .filter(id -> id.toLowerCase(java.util.Locale.ROOT).contains(needle)).sorted().limit(MAX_IDS).toList();
        return new LootPayloads.ReplyPayload(ids.isEmpty() ? "No loot table matches " + filter + "." : "", "list",
                "", "", 0, 0, List.of(), ids);
    }

    private static @Nullable Target resolve(MinecraftServer server, ServerPlayer player,
                                            LootPayloads.RequestPayload request) {
        ServerLevel level = player.level();
        switch (request.action()) {
            case TABLE -> {
                Identifier id = Identifier.tryParse(request.id().contains(":") ? request.id() : "minecraft:" + request.id());
                return id == null ? null : new Target(ResourceKey.create(Registries.LOOT_TABLE, id), "table", null,
                        null, player.position(), "");
            }
            case BLOCK -> {
                BlockPos pos = request.pos();
                if (!level.isLoaded(pos)) {
                    return null;
                }
                BlockState state = level.getBlockState(pos);
                BlockEntity entity = level.getBlockEntity(pos);
                if (entity instanceof RandomizableContainer container && container.getLootTable() != null) {
                    return new Target(container.getLootTable(), "container", state, null, Vec3.atCenterOf(pos),
                            "This container has not been opened yet; this is what it holds when it is.");
                }
                Optional<ResourceKey<LootTable>> drops = state.getBlock().getLootTable();
                return drops.map(key -> new Target(key, "block", state, null, Vec3.atCenterOf(pos),
                        "What breaking this block drops; Fortune and Silk Touch follow your held item.")).orElse(null);
            }
            case ENTITY -> {
                Entity entity = level.getEntity(request.entityId());
                if (entity == null) {
                    return null;
                }
                if (entity instanceof RandomizableContainer container && container.getLootTable() != null) {
                    return new Target(container.getLootTable(), "container", null, entity, entity.position(),
                            "This container has not been opened yet; this is what it holds when it is.");
                }
                Optional<ResourceKey<LootTable>> drops = entity.getLootTable();
                return drops.map(key -> new Target(key, "entity", null, entity, entity.position(),
                        "What this drops when it is killed; Looting follows your held item.")).orElse(null);
            }
            default -> {
                return null;
            }
        }
    }

    /** The table as the game writes it, which is what the viewer reads. */
    public static String encode(MinecraftServer server, LootTable table) {
        RegistryOps<JsonElement> ops = RegistryOps.create(JsonOps.INSTANCE, server.registryAccess());
        JsonElement json = LootTable.DIRECT_CODEC.encodeStart(ops, table).getOrThrow(IllegalStateException::new);
        return json.toString();
    }

    /** Rolls the table with the real game code. Returns a note when something kept it from rolling, else null. */
    private static @Nullable String simulate(ServerPlayer player, LootTable table, Target target,
                                             LootPayloads.RequestPayload request, LootStats stats) {
        ServerLevel level = player.level();
        ItemStack tool = request.useHeldItem() ? player.getMainHandItem().copy() : ItemStack.EMPTY;
        Map<ContextKey<?>, Object> available = new HashMap<>();
        available.put(LootContextParams.ORIGIN, target.origin());
        available.put(LootContextParams.THIS_ENTITY, target.entity() != null ? target.entity() : player);
        available.put(LootContextParams.TOOL, tool);
        available.put(LootContextParams.INTERACTING_ENTITY, player);
        available.put(LootContextParams.TARGET_ENTITY, target.entity() != null ? target.entity() : player);
        if (target.state() != null) {
            available.put(LootContextParams.BLOCK_STATE, target.state());
        }
        if (target.kind().equals("entity")) {
            available.put(LootContextParams.DAMAGE_SOURCE, level.damageSources().playerAttack(player));
            available.put(LootContextParams.ATTACKING_ENTITY, player);
            available.put(LootContextParams.DIRECT_ATTACKING_ENTITY, player);
            if (request.killedByPlayer()) {
                available.put(LootContextParams.LAST_DAMAGE_PLAYER, player);
            }
        }
        LootParams.Builder builder = new LootParams.Builder(level).withLuck(player.getLuck());
        for (ContextKey<?> key : table.getParamSet().allowed()) {
            Object value = available.get(key);
            if (value != null) {
                putParameter(builder, key, value);
            }
        }
        LootParams params;
        try {
            params = builder.create(table.getParamSet());
        } catch (IllegalArgumentException e) {
            return "This table needs context that cannot be made up here (" + e.getMessage() + "); only its structure is shown.";
        }
        return roll(table, params, request.rolls(), stats);
    }

    /** Rolls a table {@code rolls} times with the real game code. Returns a note if it stopped early, else null. */
    public static @Nullable String roll(LootTable table, LootParams params, int rolls, LootStats stats) {
        RandomSource random = RandomSource.create(System.nanoTime());
        long deadline = System.nanoTime() + BUDGET_NANOS;
        for (int i = 0; i < rolls; i++) {
            if ((i & 63) == 0 && System.nanoTime() > deadline) {
                return "Stopped after " + i + " rolls: the table is slow to roll.";
            }
            ObjectArrayList<ItemStack> items = table.getRandomItems(params, random);
            Map<String, Integer> given = new LinkedHashMap<>();
            for (ItemStack stack : items) {
                if (!stack.isEmpty()) {
                    given.merge(BuiltInRegistries.ITEM.getKey(stack.getItem()).toString(), stack.getCount(), Integer::sum);
                }
            }
            stats.addRoll(given);
        }
        return null;
    }

    @SuppressWarnings("unchecked")
    private static <T> void putParameter(LootParams.Builder builder, ContextKey<T> key, Object value) {
        builder.withOptionalParameter(key, (T) value);
    }
}
