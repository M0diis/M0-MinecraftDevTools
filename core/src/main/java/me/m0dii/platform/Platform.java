package me.m0dii.platform;

import me.m0dii.platform.services.PlatformService;

import java.nio.file.Path;

/** Loader information that is safe to use from both sides. */
public final class Platform {
    private Platform() {
    }

    private static final class Holder {
        private static final PlatformService SERVICE = Services.load(PlatformService.class);
    }

    /** Human readable loader name: "Fabric" or "NeoForge". */
    public static String loaderName() {
        return Holder.SERVICE.loaderName();
    }

    public static Path configDir() {
        return Holder.SERVICE.configDir();
    }

    public static Path gameDir() {
        return Holder.SERVICE.gameDir();
    }

    public static boolean isModLoaded(String modId) {
        return Holder.SERVICE.isModLoaded(modId);
    }

    /** The installed version of this mod. */
    public static String modVersion() {
        return Holder.SERVICE.modVersion();
    }

    public static String loaderVersion() {
        return Holder.SERVICE.loaderVersion();
    }

    public static boolean isDevelopmentEnvironment() {
        return Holder.SERVICE.isDevelopmentEnvironment();
    }
}
