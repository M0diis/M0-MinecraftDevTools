package me.m0dii.modules.profiler;

import me.m0dii.M0DevToolsClient;
import me.m0dii.platform.network.PayloadTypeRegistry;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

import java.util.ArrayList;
import java.util.List;

public final class ProfilerPayloads {
    /** Rows of each list in a report sent to a client. */
    public static final int ROWS = 12;
    private static final int MAX_ROWS = 64;
    private static final int MAX_KEY = 128;

    private ProfilerPayloads() {
    }

    public static void registerPayloadTypes() {
        PayloadTypeRegistry.serverboundPlay().register(SubscribePayload.ID, SubscribePayload.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(ReportPayload.ID, ReportPayload.CODEC);
    }

    /** Starts or stops the once-a-second report. */
    public record SubscribePayload(boolean subscribe) implements CustomPacketPayload {
        public static final CustomPacketPayload.Type<SubscribePayload> ID = new CustomPacketPayload.Type<>(
                Identifier.fromNamespaceAndPath(M0DevToolsClient.MOD_ID, "profiler/subscribe"));
        public static final StreamCodec<RegistryFriendlyByteBuf, SubscribePayload> CODEC = StreamCodec.ofMember(
                (value, buf) -> buf.writeBoolean(value.subscribe), buf -> new SubscribePayload(buf.readBoolean()));

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return ID;
        }
    }

    public record ReportPayload(TickProfiler.Report report) implements CustomPacketPayload {
        public static final CustomPacketPayload.Type<ReportPayload> ID = new CustomPacketPayload.Type<>(
                Identifier.fromNamespaceAndPath(M0DevToolsClient.MOD_ID, "profiler/report"));
        public static final StreamCodec<RegistryFriendlyByteBuf, ReportPayload> CODEC = StreamCodec.ofMember(
                (value, buf) -> write(value.report, buf), buf -> new ReportPayload(read(buf)));

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return ID;
        }
    }

    static void write(TickProfiler.Report report, RegistryFriendlyByteBuf buf) {
        buf.writeVarInt(report.ticks());
        buf.writeDouble(report.avgTickMs());
        buf.writeDouble(report.worstTickMs());
        buf.writeVarLong(report.entityNanos());
        buf.writeVarLong(report.blockEntityNanos());
        writeEntries(report.entityTypes(), buf);
        writeEntries(report.blockEntityTypes(), buf);
        writeEntries(report.levels(), buf);
        buf.writeVarInt(report.chunks().size());
        for (TickProfiler.ChunkEntry chunk : report.chunks()) {
            buf.writeInt(chunk.chunkX());
            buf.writeInt(chunk.chunkZ());
            buf.writeVarLong(chunk.count());
            buf.writeVarLong(chunk.totalNanos());
            buf.writeVarLong(chunk.maxNanos());
        }
        buf.writeVarInt(report.instances().size());
        for (TickProfiler.InstanceEntry instance : report.instances()) {
            buf.writeBoolean(instance.kind() == TickProfiler.Kind.ENTITY);
            buf.writeUtf(instance.type(), MAX_KEY);
            buf.writeInt(instance.x());
            buf.writeInt(instance.y());
            buf.writeInt(instance.z());
            buf.writeVarLong(instance.count());
            buf.writeVarLong(instance.totalNanos());
            buf.writeVarLong(instance.maxNanos());
        }
    }

    static TickProfiler.Report read(RegistryFriendlyByteBuf buf) {
        int ticks = buf.readVarInt();
        double avg = buf.readDouble();
        double worst = buf.readDouble();
        long entityNanos = buf.readVarLong();
        long blockEntityNanos = buf.readVarLong();
        List<TickProfiler.Entry> entities = readEntries(buf);
        List<TickProfiler.Entry> blockEntities = readEntries(buf);
        List<TickProfiler.Entry> levels = readEntries(buf);
        int chunkCount = Math.clamp(buf.readVarInt(), 0, MAX_ROWS);
        List<TickProfiler.ChunkEntry> chunks = new ArrayList<>(chunkCount);
        for (int i = 0; i < chunkCount; i++) {
            chunks.add(new TickProfiler.ChunkEntry(buf.readInt(), buf.readInt(), buf.readVarLong(),
                    buf.readVarLong(), buf.readVarLong()));
        }
        int instanceCount = Math.clamp(buf.readVarInt(), 0, MAX_ROWS);
        List<TickProfiler.InstanceEntry> instances = new ArrayList<>(instanceCount);
        for (int i = 0; i < instanceCount; i++) {
            TickProfiler.Kind kind = buf.readBoolean() ? TickProfiler.Kind.ENTITY : TickProfiler.Kind.BLOCK_ENTITY;
            instances.add(new TickProfiler.InstanceEntry(kind, buf.readUtf(MAX_KEY), buf.readInt(), buf.readInt(),
                    buf.readInt(), buf.readVarLong(), buf.readVarLong(), buf.readVarLong()));
        }
        return new TickProfiler.Report(ticks, avg, worst, entityNanos, blockEntityNanos, entities, blockEntities,
                chunks, instances, levels);
    }

    private static void writeEntries(List<TickProfiler.Entry> entries, RegistryFriendlyByteBuf buf) {
        buf.writeVarInt(entries.size());
        for (TickProfiler.Entry entry : entries) {
            buf.writeUtf(entry.key(), MAX_KEY);
            buf.writeVarLong(entry.count());
            buf.writeVarLong(entry.totalNanos());
            buf.writeVarLong(entry.maxNanos());
        }
    }

    private static List<TickProfiler.Entry> readEntries(RegistryFriendlyByteBuf buf) {
        int size = Math.clamp(buf.readVarInt(), 0, MAX_ROWS);
        List<TickProfiler.Entry> entries = new ArrayList<>(size);
        for (int i = 0; i < size; i++) {
            entries.add(new TickProfiler.Entry(buf.readUtf(MAX_KEY), buf.readVarLong(), buf.readVarLong(),
                    buf.readVarLong()));
        }
        return entries;
    }
}
