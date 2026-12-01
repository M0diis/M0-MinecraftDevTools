package me.m0dii.modules.tweaks;

import me.m0dii.M0DevToolsClient;
import me.m0dii.platform.event.ServerLifecycleEvents;
import me.m0dii.platform.network.PayloadTypeRegistry;
import me.m0dii.platform.network.ServerPlayNetworking;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.Player;

import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Flying through blocks in creative mode. The server checks movement too, so the client only passes through blocks on
 * a server that has the mod and was told that the player wants to.
 */
public final class CreativeNoClip {
    private static final Set<UUID> SERVER_PLAYERS = ConcurrentHashMap.newKeySet();
    /** Whether the local player asked the current server for no-clip. */
    private static volatile boolean clientRequested;
    private static boolean registered;

    private CreativeNoClip() {
    }

    public static void registerPayloadTypes() {
        PayloadTypeRegistry.serverboundPlay().register(NoClipPayload.ID, NoClipPayload.CODEC);
    }

    public static void registerReceivers() {
        if (registered) {
            return;
        }
        registered = true;
        ServerPlayNetworking.registerGlobalReceiver(NoClipPayload.ID, (payload, context) ->
                context.server().execute(() -> {
                    if (payload.enabled()) {
                        SERVER_PLAYERS.add(context.player().getUUID());
                    } else {
                        SERVER_PLAYERS.remove(context.player().getUUID());
                    }
                }));
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> SERVER_PLAYERS.clear());
    }

    static void setClientRequested(boolean requested) {
        clientRequested = requested;
    }

    /** Whether this player passes through blocks right now, on either side. */
    public static boolean isActive(Player player) {
        if (!player.isCreative() || !player.getAbilities().flying) {
            return false;
        }
        if (player.level().isClientSide()) {
            return clientRequested && player.isLocalPlayer();
        }
        return SERVER_PLAYERS.contains(player.getUUID());
    }

    public record NoClipPayload(boolean enabled) implements CustomPacketPayload {
        public static final CustomPacketPayload.Type<NoClipPayload> ID = new CustomPacketPayload.Type<>(
                Identifier.fromNamespaceAndPath(M0DevToolsClient.MOD_ID, "tweaks/creative_noclip"));
        public static final StreamCodec<RegistryFriendlyByteBuf, NoClipPayload> CODEC = StreamCodec.ofMember(
                (value, buf) -> buf.writeBoolean(value.enabled), buf -> new NoClipPayload(buf.readBoolean()));

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return ID;
        }
    }
}
