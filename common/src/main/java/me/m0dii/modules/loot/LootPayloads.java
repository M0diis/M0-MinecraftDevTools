package me.m0dii.modules.loot;

import me.m0dii.M0DevToolsClient;
import me.m0dii.platform.network.PayloadTypeRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

import java.util.ArrayList;
import java.util.List;

/** The loot table viewer asks the server, because loot tables exist only there. */
public final class LootPayloads {
    /** The longest table JSON that is sent: a custom payload to the client may be 1 MiB. */
    public static final int MAX_JSON = 300_000;
    public static final int MAX_ROLLS = 50_000;
    private static final int MAX_LINES = 400;

    private LootPayloads() {
    }

    public static void registerPayloadTypes() {
        PayloadTypeRegistry.serverboundPlay().register(RequestPayload.ID, RequestPayload.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(ReplyPayload.ID, ReplyPayload.CODEC);
    }

    public enum Action {
        /** Names of loot tables containing {@code id}. */
        LIST,
        /** The table named {@code id}. */
        TABLE,
        /** The block at {@code pos}: what a container there holds when opened, else what the block drops. */
        BLOCK,
        /** The entity with network id {@code entityId}: what a container holds, else what it drops when killed. */
        ENTITY
    }

    /**
     * @param rolls          how many times to roll the table; zero only shows its structure
     * @param killedByPlayer whether the roll counts as a kill by the player (mobs drop more then)
     * @param useHeldItem    whether the item in the player's hand counts as the tool (Fortune, Looting, Silk Touch)
     */
    public record RequestPayload(Action action, String id, BlockPos pos, int entityId, int rolls,
                                 boolean killedByPlayer, boolean useHeldItem) implements CustomPacketPayload {
        public static final CustomPacketPayload.Type<RequestPayload> ID = new CustomPacketPayload.Type<>(
                Identifier.fromNamespaceAndPath(M0DevToolsClient.MOD_ID, "loot/request"));
        public static final StreamCodec<RegistryFriendlyByteBuf, RequestPayload> CODEC = StreamCodec.ofMember(
                (value, buf) -> {
                    buf.writeVarInt(value.action.ordinal());
                    buf.writeUtf(value.id, 256);
                    buf.writeBlockPos(value.pos);
                    buf.writeVarInt(value.entityId);
                    buf.writeVarInt(value.rolls);
                    buf.writeBoolean(value.killedByPlayer);
                    buf.writeBoolean(value.useHeldItem);
                },
                buf -> {
                    Action[] actions = Action.values();
                    int index = buf.readVarInt();
                    return new RequestPayload(actions[Math.clamp(index, 0, actions.length - 1)], buf.readUtf(256),
                            buf.readBlockPos(), buf.readVarInt(), Math.clamp(buf.readVarInt(), 0, MAX_ROLLS),
                            buf.readBoolean(), buf.readBoolean());
                });

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return ID;
        }
    }

    /** One item of a simulation. */
    public record StatLine(String item, long total, int rollsWith, int minPerRoll, int maxPerRoll) {
    }

    /**
     * What the server found out. {@code message} is an error or a note (empty when there is nothing to say);
     * {@code json} is the table as the game writes it, empty when there was none.
     */
    public record ReplyPayload(String message, String kind, String tableId, String json, int rolls, int emptyRolls,
                               List<StatLine> stats, List<String> ids) implements CustomPacketPayload {
        public static final CustomPacketPayload.Type<ReplyPayload> ID = new CustomPacketPayload.Type<>(
                Identifier.fromNamespaceAndPath(M0DevToolsClient.MOD_ID, "loot/reply"));
        public static final StreamCodec<RegistryFriendlyByteBuf, ReplyPayload> CODEC = StreamCodec.ofMember(
                (value, buf) -> {
                    buf.writeUtf(value.message, 1024);
                    buf.writeUtf(value.kind, 32);
                    buf.writeUtf(value.tableId, 256);
                    buf.writeUtf(value.json, MAX_JSON);
                    buf.writeVarInt(value.rolls);
                    buf.writeVarInt(value.emptyRolls);
                    buf.writeVarInt(value.stats.size());
                    for (StatLine line : value.stats) {
                        buf.writeUtf(line.item(), 256);
                        buf.writeVarLong(line.total());
                        buf.writeVarInt(line.rollsWith());
                        buf.writeVarInt(line.minPerRoll());
                        buf.writeVarInt(line.maxPerRoll());
                    }
                    buf.writeVarInt(value.ids.size());
                    for (String id : value.ids) {
                        buf.writeUtf(id, 256);
                    }
                },
                buf -> {
                    String message = buf.readUtf(1024);
                    String kind = buf.readUtf(32);
                    String tableId = buf.readUtf(256);
                    String json = buf.readUtf(MAX_JSON);
                    int rolls = buf.readVarInt();
                    int empty = buf.readVarInt();
                    int statCount = Math.clamp(buf.readVarInt(), 0, MAX_LINES);
                    List<StatLine> stats = new ArrayList<>(statCount);
                    for (int i = 0; i < statCount; i++) {
                        stats.add(new StatLine(buf.readUtf(256), buf.readVarLong(), buf.readVarInt(),
                                buf.readVarInt(), buf.readVarInt()));
                    }
                    int idCount = Math.clamp(buf.readVarInt(), 0, MAX_LINES);
                    List<String> ids = new ArrayList<>(idCount);
                    for (int i = 0; i < idCount; i++) {
                        ids.add(buf.readUtf(256));
                    }
                    return new ReplyPayload(message, kind, tableId, json, rolls, empty, stats, ids);
                });

        public static ReplyPayload error(String message) {
            return new ReplyPayload(message, "", "", "", 0, 0, List.of(), List.of());
        }

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return ID;
        }
    }
}
