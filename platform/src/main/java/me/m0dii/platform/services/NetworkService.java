package me.m0dii.platform.services;

import me.m0dii.platform.network.ServerPlayNetworking;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;

public interface NetworkService {
    <T extends CustomPacketPayload> void registerServerbound(CustomPacketPayload.Type<T> type,
                                                             StreamCodec<? super RegistryFriendlyByteBuf, T> codec);

    <T extends CustomPacketPayload> void registerClientbound(CustomPacketPayload.Type<T> type,
                                                             StreamCodec<? super RegistryFriendlyByteBuf, T> codec);

    <T extends CustomPacketPayload> void registerServerReceiver(CustomPacketPayload.Type<T> type,
                                                                ServerPlayNetworking.PlayPayloadHandler<T> handler);

    void sendToPlayer(ServerPlayer player, CustomPacketPayload payload);

    boolean canSendToPlayer(ServerPlayer player, CustomPacketPayload.Type<?> type);
}
