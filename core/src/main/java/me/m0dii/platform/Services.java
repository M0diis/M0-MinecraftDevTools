package me.m0dii.platform;

import java.util.ServiceLoader;

/** Looks up the loader-specific implementation of a platform service (see META-INF/services in each loader module). */
public final class Services {
    private Services() {
    }

    public static <T> T load(Class<T> type) {
        return ServiceLoader.load(type, type.getClassLoader())
                .findFirst()
                .orElseThrow(() -> new IllegalStateException("No platform implementation found for " + type.getName()));
    }
}
