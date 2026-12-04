package me.m0dii.modules.scripting;



/**
 * Kotlin scripting ships as a separate add-on because its compiler is by far the largest part of the mod. This tells
 * whether the add-on is installed, and points the player to it when it is needed.
 */
public final class KotlinAddon {
    /** Where the add-on is published. */
    public static final String DOWNLOAD_URL = "https://github.com/M0diis/M0-MinecraftDevTools/releases";
    public static final String MISSING_MESSAGE =
            "Kotlin scripting needs the M0-Dev-Tools Kotlin add-on, which is not installed.";

    private static final String ENGINE_FACTORY =
            "kotlin.script.experimental.jsr223.KotlinJsr223DefaultScriptEngineFactory";
    /** A keybind or automation rule can fail many times a second; one chat prompt a minute is enough. */
    private static final long PROMPT_INTERVAL_MS = 60_000L;

    private static final boolean INSTALLED = isPresent();
    private static long lastPromptMs;

    private KotlinAddon() {
    }

    public static boolean isInstalled() {
        return INSTALLED;
    }
    public static synchronized boolean claimPrompt(long nowMs) {
        if (lastPromptMs != 0 && nowMs - lastPromptMs < PROMPT_INTERVAL_MS) {
            return false;
        }
        lastPromptMs = nowMs;
        return true;
    }

    private static boolean isPresent() {
        try {
            Class.forName(ENGINE_FACTORY, false, KotlinAddon.class.getClassLoader());
            return true;
        } catch (ClassNotFoundException | LinkageError e) {
            return false;
        }
    }
}
