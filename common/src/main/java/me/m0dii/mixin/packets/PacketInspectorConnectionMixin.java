package me.m0dii.mixin.packets;

import io.netty.channel.ChannelFutureListener;
import io.netty.channel.ChannelHandlerContext;
import me.m0dii.modules.metrics.Metrics;
import me.m0dii.modules.packets.PacketInspectorModule;
import me.m0dii.modules.packets.PacketLog;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.Packet;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Counts packets for the placeholders, and feeds the packet inspector: recording, and the drop and breakpoint rules. */
@Mixin(Connection.class)
public class PacketInspectorConnectionMixin {

    @Inject(method = "channelRead0", at = @At("HEAD"), cancellable = true)
    private void m0dev$logIncoming(ChannelHandlerContext context, Packet<?> packet, CallbackInfo ci) {
        Metrics.countPacket((Connection) (Object) this, true);
        if (PacketInspectorModule.handle((Connection) (Object) this, PacketLog.Direction.IN, packet)) {
            ci.cancel();
        }
    }

    @Inject(method = "sendPacket", at = @At("HEAD"), cancellable = true)
    private void m0dev$logOutgoing(Packet<?> packet, @Nullable ChannelFutureListener listener, boolean flush, CallbackInfo ci) {
        Metrics.countPacket((Connection) (Object) this, false);
        if (PacketInspectorModule.handle((Connection) (Object) this, PacketLog.Direction.OUT, packet)) {
            ci.cancel();
        }
    }
}
