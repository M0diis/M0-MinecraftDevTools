package me.m0dii.neoforge.platform;

import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

import java.util.ArrayList;
import java.util.List;

/** Every clientbound payload type; NeoForge requires the client to register a handler for each of them. */
final class NeoForgeClientboundTypes {
    private static final List<CustomPacketPayload.Type<?>> TYPES = new ArrayList<>();

    private NeoForgeClientboundTypes() {
    }

    static synchronized void add(CustomPacketPayload.Type<?> type) {
        TYPES.add(type);
    }

    static synchronized List<CustomPacketPayload.Type<?>> all() {
        return List.copyOf(TYPES);
    }
}
