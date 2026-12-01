package me.m0dii.modules.schematics;

import me.m0dii.M0DevToolsClient;
import me.m0dii.platform.network.PayloadTypeRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

public final class SchematicPayloads {
    /** A packet to the server is limited to 32767 bytes, including the other fields. */
    static final int PART_BYTES = 30_000;
    static final int MAX_PARTS = 128;

    private SchematicPayloads() {
    }

    public static void registerPayloadTypes() {
        PayloadTypeRegistry.serverboundPlay().register(PastePartPayload.ID, PastePartPayload.CODEC);
    }

    /** One slice of a compressed litematic that the server should paste once all slices arrived. */
    public record PastePartPayload(int index, int count, BlockPos origin, boolean includeAir,
                                   byte[] data) implements CustomPacketPayload {
        public static final CustomPacketPayload.Type<PastePartPayload> ID = new CustomPacketPayload.Type<>(
                Identifier.fromNamespaceAndPath(M0DevToolsClient.MOD_ID, "schematic/paste"));
        public static final StreamCodec<RegistryFriendlyByteBuf, PastePartPayload> CODEC = StreamCodec.ofMember(
                (value, buf) -> {
                    buf.writeVarInt(value.index);
                    buf.writeVarInt(value.count);
                    buf.writeBlockPos(value.origin);
                    buf.writeBoolean(value.includeAir);
                    buf.writeByteArray(value.data);
                },
                buf -> new PastePartPayload(buf.readVarInt(), buf.readVarInt(), buf.readBlockPos(), buf.readBoolean(),
                        buf.readByteArray(PART_BYTES)));

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return ID;
        }
    }
}
