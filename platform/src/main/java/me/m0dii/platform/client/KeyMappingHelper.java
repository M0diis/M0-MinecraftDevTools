package me.m0dii.platform.client;

import net.minecraft.client.KeyMapping;

public final class KeyMappingHelper {
    private KeyMappingHelper() {
    }

    public static KeyMapping registerKeyMapping(KeyMapping keyMapping) {
        return ClientServices.CLIENT.registerKeyMapping(keyMapping);
    }
}
