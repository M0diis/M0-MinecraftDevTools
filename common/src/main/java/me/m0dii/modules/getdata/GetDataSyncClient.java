package me.m0dii.modules.getdata;

import me.m0dii.platform.event.ClientPlayConnectionEvents;
import me.m0dii.platform.network.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;

public final class GetDataSyncClient {
    private static final AtomicLong NEXT_REQUEST_ID = new AtomicLong(1L);
    private static final Map<Long, Consumer<CompoundTag>> BLOCK_CALLBACKS = new ConcurrentHashMap<>();
    private static boolean registered = false;

    private GetDataSyncClient() {
    }

    public static void registerReceivers() {
        if (registered) {
            return;
        }
        registered = true;

        ClientPlayNetworking.registerGlobalReceiver(GetDataSyncPayloads.BlockNbtResponsePayload.ID, (payload, context) -> {
            Consumer<CompoundTag> callback = BLOCK_CALLBACKS.remove(payload.requestId());
            if (callback == null) {
                return;
            }
            context.client().execute(() -> callback.accept(payload.nbt() == null ? new CompoundTag() : payload.nbt()));
        });
        // Unanswered requests belong to the connection that made them.
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> BLOCK_CALLBACKS.clear());
    }

    public static boolean requestBlockNbt(BlockPos pos, Consumer<CompoundTag> callback) {
        Minecraft client = Minecraft.getInstance();
        if (client.getConnection() == null || pos == null || callback == null
                || !ClientPlayNetworking.canSend(GetDataSyncPayloads.BlockNbtRequestPayload.ID)) {
            return false;
        }

        long requestId = NEXT_REQUEST_ID.getAndIncrement();
        BLOCK_CALLBACKS.put(requestId, callback);

        ClientPlayNetworking.send(new GetDataSyncPayloads.BlockNbtRequestPayload(requestId, pos));
        return true;
    }
}

