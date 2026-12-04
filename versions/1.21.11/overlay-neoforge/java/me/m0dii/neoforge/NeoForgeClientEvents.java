package me.m0dii.neoforge;

import me.m0dii.platform.command.ClientCommandBridge;
import me.m0dii.platform.event.ClientLifecycleEvents;
import me.m0dii.platform.event.ClientPlayConnectionEvents;
import me.m0dii.platform.event.ClientSendMessageEvents;
import me.m0dii.platform.event.ClientTickEvents;
import me.m0dii.platform.event.ScreenInputEvents;
import me.m0dii.render.OverlayRenderEvents;
import net.minecraft.client.Minecraft;
import net.neoforged.neoforge.client.event.ClientChatEvent;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterClientCommandsEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.client.event.lifecycle.ClientStoppingEvent;
import net.neoforged.neoforge.common.NeoForge;

/** Forwards NeoForge's client events to the loader-neutral events. */
final class NeoForgeClientEvents {
    private NeoForgeClientEvents() {
    }

    static void register() {
        NeoForge.EVENT_BUS.addListener((ClientTickEvent.Post event) ->
                ClientTickEvents.fireEndTick(Minecraft.getInstance()));
        NeoForge.EVENT_BUS.addListener((ClientStoppingEvent event) ->
                ClientLifecycleEvents.fireStopping(Minecraft.getInstance()));

        NeoForge.EVENT_BUS.addListener((ClientPlayerNetworkEvent.LoggingIn event) ->
                ClientPlayConnectionEvents.fireJoin(event.getPlayer().connection, Minecraft.getInstance()));
        NeoForge.EVENT_BUS.addListener((ClientPlayerNetworkEvent.LoggingOut event) -> {
            // Also posted when leaving a screen without ever having joined; only a real session counts.
            if (event.getPlayer() != null) {
                ClientPlayConnectionEvents.fireDisconnect(event.getPlayer().connection, Minecraft.getInstance());
            }
        });

        NeoForge.EVENT_BUS.addListener((ClientChatEvent event) -> {
            if (!ClientSendMessageEvents.fireAllowChat(event.getMessage())) {
                event.setCanceled(true);
            }
        });

        NeoForge.EVENT_BUS.addListener((RegisterClientCommandsEvent event) -> ClientCommandBridge.register(
                event.getDispatcher(), event.getBuildContext(), NeoForgeCommandSource::new));

        registerScreenInput();
        registerLevelRendering();
    }

    private static void registerScreenInput() {
        NeoForge.EVENT_BUS.addListener((ScreenEvent.MouseButtonPressed.Pre event) -> {
            if (!ScreenInputEvents.fireMouseClick(event.getScreen(), event.getMouseButtonEvent())) {
                event.setCanceled(true);
            }
        });
        NeoForge.EVENT_BUS.addListener((ScreenEvent.MouseButtonReleased.Pre event) ->
                ScreenInputEvents.fireMouseRelease(event.getScreen(), event.getMouseButtonEvent()));
        NeoForge.EVENT_BUS.addListener((ScreenEvent.MouseScrolled.Pre event) -> {
            if (!ScreenInputEvents.fireMouseScroll(event.getScreen(), event.getMouseX(), event.getMouseY(),
                    event.getScrollDeltaX(), event.getScrollDeltaY())) {
                event.setCanceled(true);
            }
        });
        NeoForge.EVENT_BUS.addListener((ScreenEvent.KeyPressed.Pre event) -> {
            if (!ScreenInputEvents.fireKeyPress(event.getScreen(), event.getKeyEvent())) {
                event.setCanceled(true);
            }
        });
    }

    /** 1.21.11 draws the overlays immediately, after the entities, into the game's own buffers. */
    private static void registerLevelRendering() {
        NeoForge.EVENT_BUS.addListener((RenderLevelStageEvent.AfterEntities event) ->
                OverlayRenderEvents.fire(Minecraft.getInstance().renderBuffers().bufferSource(),
                        Minecraft.getInstance().gameRenderer));
    }
}
