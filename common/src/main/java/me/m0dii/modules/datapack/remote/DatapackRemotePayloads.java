package me.m0dii.modules.datapack.remote;

import me.m0dii.M0DevToolsClient;
import me.m0dii.platform.network.PayloadTypeRegistry;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/**
 * The wire format for editing a server's datapacks from the client. One request channel and one reply channel
 * carry every operation; bodies are cut into pieces because a serverbound payload may be 32 KiB and a clientbound
 * one 1 MiB.
 */
public final class DatapackRemotePayloads {
    /** Body bytes in one serverbound piece; the arguments and the framing take the rest of 32 KiB. */
    public static final int REQUEST_CHUNK = 16_000;
    public static final int REPLY_CHUNK = 600_000;
    /** The most characters of JSON arguments in a request. */
    public static final int MAX_ARGS = 8_000;

    private DatapackRemotePayloads() {
    }

    public static void registerPayloadTypes() {
        PayloadTypeRegistry.serverboundPlay().register(RequestPayload.ID, RequestPayload.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(ReplyPayload.ID, ReplyPayload.CODEC);
    }

    /** One piece of a request. {@code op} and {@code args} are only filled in on piece 0. */
    public record RequestPayload(int id, String op, String args, int seq, boolean last, byte[] body) implements CustomPacketPayload {
        public static final CustomPacketPayload.Type<RequestPayload> ID = new CustomPacketPayload.Type<>(
                Identifier.fromNamespaceAndPath(M0DevToolsClient.MOD_ID, "datapack_edit/request"));
        public static final StreamCodec<RegistryFriendlyByteBuf, RequestPayload> CODEC = StreamCodec.ofMember(
                (value, buf) -> {
                    buf.writeVarInt(value.id);
                    buf.writeUtf(value.op, 32);
                    buf.writeUtf(value.args, MAX_ARGS);
                    buf.writeVarInt(value.seq);
                    buf.writeBoolean(value.last);
                    buf.writeByteArray(value.body);
                },
                buf -> new RequestPayload(buf.readVarInt(), buf.readUtf(32), buf.readUtf(MAX_ARGS), buf.readVarInt(),
                        buf.readBoolean(), buf.readByteArray(REQUEST_CHUNK + 1024)));

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return ID;
        }
    }

    /** One piece of an answer. On failure the body is the message. */
    public record ReplyPayload(int id, boolean ok, int seq, boolean last, byte[] body) implements CustomPacketPayload {
        public static final CustomPacketPayload.Type<ReplyPayload> ID = new CustomPacketPayload.Type<>(
                Identifier.fromNamespaceAndPath(M0DevToolsClient.MOD_ID, "datapack_edit/reply"));
        public static final StreamCodec<RegistryFriendlyByteBuf, ReplyPayload> CODEC = StreamCodec.ofMember(
                (value, buf) -> {
                    buf.writeVarInt(value.id);
                    buf.writeBoolean(value.ok);
                    buf.writeVarInt(value.seq);
                    buf.writeBoolean(value.last);
                    buf.writeByteArray(value.body);
                },
                buf -> new ReplyPayload(buf.readVarInt(), buf.readBoolean(), buf.readVarInt(), buf.readBoolean(),
                        buf.readByteArray(REPLY_CHUNK + 1024)));

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return ID;
        }
    }
}
