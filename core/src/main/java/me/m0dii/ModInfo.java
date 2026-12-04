package me.m0dii;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/** What every layer needs to know about the mod itself: its id and the shared logger. */
public final class ModInfo {
    public static final String MOD_ID = "m0-dev-tools";
    public static final Logger LOGGER = LogManager.getLogger(MOD_ID);

    private ModInfo() {
    }
}
