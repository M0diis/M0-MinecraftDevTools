package me.m0dii.modules.metrics;

import me.m0dii.M0DevToolsClient;
import me.m0dii.platform.network.PayloadTypeRegistry;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

import java.util.ArrayList;
import java.util.List;

public final class MetricsPayloads {
    private static final int MAX_CATEGORIES = 64;

    private MetricsPayloads() {
    }

    public static void registerPayloadTypes() {
        PayloadTypeRegistry.serverboundPlay().register(SubscribePayload.ID, SubscribePayload.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(MetricsPayload.ID, MetricsPayload.CODEC);
    }

    /** How many mobs of a category the player's dimension has, and how many may spawn. */
    public record MobCap(String category, int count, int cap) {
    }

    /** Starts or stops the once-a-second report. */
    public record SubscribePayload(boolean subscribe) implements CustomPacketPayload {
        public static final CustomPacketPayload.Type<SubscribePayload> ID = new CustomPacketPayload.Type<>(
                Identifier.fromNamespaceAndPath(M0DevToolsClient.MOD_ID, "metrics/subscribe"));
        public static final StreamCodec<RegistryFriendlyByteBuf, SubscribePayload> CODEC = StreamCodec.ofMember(
                (value, buf) -> buf.writeBoolean(value.subscribe), buf -> new SubscribePayload(buf.readBoolean()));

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return ID;
        }
    }

    public record MetricsPayload(float tps, float mspt, List<MobCap> mobCaps) implements CustomPacketPayload {
        public static final CustomPacketPayload.Type<MetricsPayload> ID = new CustomPacketPayload.Type<>(
                Identifier.fromNamespaceAndPath(M0DevToolsClient.MOD_ID, "metrics/report"));
        public static final StreamCodec<RegistryFriendlyByteBuf, MetricsPayload> CODEC = StreamCodec.ofMember(
                (value, buf) -> {
                    buf.writeFloat(value.tps);
                    buf.writeFloat(value.mspt);
                    buf.writeVarInt(value.mobCaps.size());
                    for (MobCap cap : value.mobCaps) {
                        buf.writeUtf(cap.category(), 64);
                        buf.writeVarInt(cap.count());
                        buf.writeVarInt(cap.cap());
                    }
                },
                buf -> {
                    float tps = buf.readFloat();
                    float mspt = buf.readFloat();
                    int size = Math.clamp(buf.readVarInt(), 0, MAX_CATEGORIES);
                    List<MobCap> caps = new ArrayList<>(size);
                    for (int i = 0; i < size; i++) {
                        caps.add(new MobCap(buf.readUtf(64), buf.readVarInt(), buf.readVarInt()));
                    }
                    return new MetricsPayload(tps, mspt, List.copyOf(caps));
                });

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return ID;
        }
    }
}
