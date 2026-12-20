package me.m0dii.mixin.gui;

import me.m0dii.utils.Reconnect;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.DisconnectedScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(DisconnectedScreen.class)
public class DisconnectedScreenMixin extends Screen {

    private DisconnectedScreenMixin() {
        super(null);
    }

    @Inject(method = "init", at = @At("TAIL"))
    private void m0dev$addReconnect(CallbackInfo ci) {
        ServerData server = Reconnect.lastServer();
        if (server != null) {
            this.addRenderableWidget(Button.builder(Component.literal("Reconnect to " + server.name),
                            button -> Reconnect.connect(server))
                    .bounds(this.width / 2 - 100, this.height - 28, 200, 20)
                    .build());
        }
    }
}
