package me.m0dii.platform.event;

import net.minecraft.client.Minecraft;

public final class ClientLifecycleEvents {
    public static final Event<ClientStopping> CLIENT_STOPPING = new Event<>();

    private ClientLifecycleEvents() {
    }

    public static void fireStopping(Minecraft client) {
        for (ClientStopping listener : CLIENT_STOPPING.listeners()) {
            listener.onClientStopping(client);
        }
    }

    @FunctionalInterface
    public interface ClientStopping {
        void onClientStopping(Minecraft client);
    }
}
