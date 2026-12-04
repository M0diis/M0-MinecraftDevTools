package me.m0dii.platform.event;

public final class ClientSendMessageEvents {
    /** Return false to keep an outgoing chat message (not a command) from being sent. */
    public static final Event<AllowChat> ALLOW_CHAT = new Event<>();

    private ClientSendMessageEvents() {
    }

    /** Stops at the first listener that refuses, matching Fabric's behaviour. */
    public static boolean fireAllowChat(String message) {
        for (AllowChat listener : ALLOW_CHAT.listeners()) {
            if (!listener.allowSendChatMessage(message)) {
                return false;
            }
        }
        return true;
    }

    @FunctionalInterface
    public interface AllowChat {
        boolean allowSendChatMessage(String message);
    }
}
