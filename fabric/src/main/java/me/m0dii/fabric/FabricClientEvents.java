package me.m0dii.fabric;

import me.m0dii.platform.command.ClientCommandBridge;
import me.m0dii.platform.event.ClientLifecycleEvents;
import me.m0dii.platform.event.ClientPlayConnectionEvents;
import me.m0dii.platform.event.ClientSendMessageEvents;
import me.m0dii.platform.event.ClientTickEvents;
import me.m0dii.platform.event.ScreenInputEvents;
import me.m0dii.render.OverlayBufferSource;
import me.m0dii.render.OverlayRenderEvents;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelExtractionEvents;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenKeyboardEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenMouseEvents;

/** Forwards Fabric's client events to the loader-neutral events. */
final class FabricClientEvents {
    private static final RenderStateDataKey<OverlayBufferSource> OVERLAYS =
            RenderStateDataKey.create(() -> "m0dev overlays");

    private FabricClientEvents() {
    }

    static void register() {
        net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents.END_CLIENT_TICK
                .register(ClientTickEvents::fireEndTick);
        net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents.CLIENT_STOPPING
                .register(ClientLifecycleEvents::fireStopping);

        net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents.JOIN.register((handler, sender, client) ->
                ClientPlayConnectionEvents.fireJoin(handler, client));
        net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents.DISCONNECT
                .register(ClientPlayConnectionEvents::fireDisconnect);

        net.fabricmc.fabric.api.client.message.v1.ClientSendMessageEvents.ALLOW_CHAT
                .register(ClientSendMessageEvents::fireAllowChat);

        ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) ->
                ClientCommandBridge.register(dispatcher, registryAccess, FabricCommandSource::new));

        ScreenEvents.AFTER_INIT.register((client, screen, scaledWidth, scaledHeight) -> {
            ScreenMouseEvents.allowMouseClick(screen).register(ScreenInputEvents::fireMouseClick);
            ScreenMouseEvents.beforeMouseRelease(screen).register(ScreenInputEvents::fireMouseRelease);
            ScreenMouseEvents.allowMouseScroll(screen).register(ScreenInputEvents::fireMouseScroll);
            ScreenKeyboardEvents.allowKeyPress(screen).register(ScreenInputEvents::fireKeyPress);
        });

        LevelExtractionEvents.END_EXTRACTION.register(context ->
                context.levelState().setData(OVERLAYS, OverlayRenderEvents.extract(context.gameRenderer())));
        LevelRenderEvents.COLLECT_SUBMITS.register(context -> {
            OverlayBufferSource buffers = context.levelState().getData(OVERLAYS);
            if (buffers != null) {
                buffers.submit(context.submitNodeCollector());
            }
        });
    }
}
