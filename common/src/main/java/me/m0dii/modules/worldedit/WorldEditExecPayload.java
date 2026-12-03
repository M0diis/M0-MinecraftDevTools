package me.m0dii.modules.worldedit;

import me.m0dii.M0DevToolsClient;
import me.m0dii.platform.network.PayloadTypeRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/**
 * A named WorldEdit operation (pyramid, brush, smooth, ...) with free-form arguments. The client carries the session
 * state (global mask, symmetry, limit) in {@code options}, so the server keeps none.
 */
public record WorldEditExecPayload(String op,
                                   String args,
                                   String options,
                                   boolean hasSelection,
                                   BlockPos min,
                                   BlockPos max,
                                   String selectionShape,
                                   boolean hasAim,
                                   BlockPos aim) implements CustomPacketPayload {
    public static final CustomPacketPayload.Type<WorldEditExecPayload> ID = new CustomPacketPayload.Type<>(
            Identifier.fromNamespaceAndPath(M0DevToolsClient.MOD_ID, "worldedit/exec"));
    public static final StreamCodec<RegistryFriendlyByteBuf, WorldEditExecPayload> CODEC = StreamCodec.ofMember(
            (value, buf) -> {
                buf.writeUtf(value.op);
                buf.writeUtf(value.args, 4096);
                buf.writeUtf(value.options, 4096);
                buf.writeBoolean(value.hasSelection);
                buf.writeBlockPos(value.min);
                buf.writeBlockPos(value.max);
                buf.writeUtf(value.selectionShape, 8192);
                buf.writeBoolean(value.hasAim);
                buf.writeBlockPos(value.aim);
            },
            buf -> new WorldEditExecPayload(buf.readUtf(), buf.readUtf(4096), buf.readUtf(4096), buf.readBoolean(),
                    buf.readBlockPos(), buf.readBlockPos(), buf.readUtf(8192), buf.readBoolean(), buf.readBlockPos()));

    public WorldEditExecPayload {
        args = args == null ? "" : args;
        options = options == null ? "" : options;
        min = min == null ? BlockPos.ZERO : min;
        max = max == null ? BlockPos.ZERO : max;
        aim = aim == null ? BlockPos.ZERO : aim;
        selectionShape = selectionShape == null ? "BOX" : selectionShape;
    }

    static void registerPayloadType() {
        PayloadTypeRegistry.serverboundPlay().register(ID, CODEC);
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return ID;
    }
}
