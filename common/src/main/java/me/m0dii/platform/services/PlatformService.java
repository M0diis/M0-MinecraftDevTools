package me.m0dii.platform.services;

import java.nio.file.Path;

public interface PlatformService {
    String loaderName();

    Path configDir();

    Path gameDir();

    boolean isModLoaded(String modId);

    /** The installed version of this mod. */
    String modVersion();

    String loaderVersion();

    boolean isDevelopmentEnvironment();
}
