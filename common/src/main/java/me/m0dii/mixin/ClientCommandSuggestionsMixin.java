package me.m0dii.mixin;

import com.mojang.brigadier.CommandDispatcher;
import me.m0dii.platform.command.ClientCommandBridge;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.ClientSuggestionProvider;
import net.minecraft.network.protocol.game.ClientboundCommandsPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** After the loader added its client commands (priority above the default, so this runs later). */
@Mixin(value = ClientPacketListener.class, priority = 1500)
public abstract class ClientCommandSuggestionsMixin {
    @Shadow
    private CommandDispatcher<ClientSuggestionProvider> commands;

    @Inject(method = "handleCommands", at = @At("RETURN"))
    private void m0dev$completeClientCommands(ClientboundCommandsPacket packet, CallbackInfo ci) {
        ClientCommandBridge.addSuggestions(this.commands);
    }
}
