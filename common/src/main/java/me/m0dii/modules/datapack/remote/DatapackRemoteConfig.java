package me.m0dii.modules.datapack.remote;

import me.m0dii.utils.ConfigFileSafety;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import me.m0dii.ModInfo;
import me.m0dii.platform.Platform;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;

/**
 * Who may edit a server's datapacks through the mod. It is off until an owner turns it on in
 * {@code config/m0-dev-tools-datapack-editor.json}; then permission level 4 or a name on the list is needed. The
 * owner of a singleplayer world never needs the file.
 */
public final class DatapackRemoteConfig {
    public static final String FILE_NAME = "m0-dev-tools-datapack-editor.json";
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    /** Fields are public for Gson; the comment keys explain the file to whoever opens it. */
    public boolean enabled = false;
    public List<String> allowedPlayers = List.of();
    /** The permission level a player needs when not on the list: 2 (game master) to 4 (owner). */
    public int minimumLevel = 4;
    public int maxFileMegabytes = 8;
    public int maxTotalMegabytes = 64;
    public int maxFiles = 5000;
    public String about = "Lets players edit this server's datapacks from the M0 Dev Tools datapack editor. Set enabled to true to allow it. "
            + "Players need permission level minimumLevel (4 by default), or to be named in allowedPlayers (names or UUIDs). Writes stay inside the world's datapacks folder and are logged.";

    private static long loadedAt;
    private static long loadedSize = -1;
    private static DatapackRemoteConfig cached = new DatapackRemoteConfig();

    private static Path file() {
        return Platform.configDir().resolve(FILE_NAME);
    }

    /** Reads the file, writing a disabled default the first time so that it can be found and edited. */
    public static synchronized DatapackRemoteConfig get(boolean createIfMissing) {
        Path file = file();
        try {
            if (!Files.exists(file)) {
                if (createIfMissing) {
                    Files.createDirectories(file.getParent());
                    ConfigFileSafety.writeAtomically(file, GSON.toJson(new DatapackRemoteConfig()));
                }
                cached = new DatapackRemoteConfig();
                return cached;
            }
            long modified = Files.getLastModifiedTime(file).toMillis();
            long size = Files.size(file);
            if (modified != loadedAt || size != loadedSize) {
                DatapackRemoteConfig read = GSON.fromJson(Files.readString(file), DatapackRemoteConfig.class);
                cached = read == null ? new DatapackRemoteConfig() : read;
                loadedAt = modified;
                loadedSize = size;
            }
        } catch (IOException | RuntimeException e) {
            ModInfo.LOGGER.warn("Could not read {}; remote datapack editing stays off", file, e);
            cached = new DatapackRemoteConfig();
        }
        return cached;
    }

    public boolean listed(String name, String uuid) {
        if (allowedPlayers == null) {
            return false;
        }
        for (String entry : allowedPlayers) {
            if (entry.equalsIgnoreCase(name) || entry.toLowerCase(Locale.ROOT).equals(uuid.toLowerCase(Locale.ROOT))) {
                return true;
            }
        }
        return false;
    }

    public long maxFileBytes() {
        return Math.clamp(maxFileMegabytes, 1, 64) * 1024L * 1024L;
    }

    public long maxTotalBytes() {
        return Math.clamp(maxTotalMegabytes, 1, 512) * 1024L * 1024L;
    }

    public int maxFileCount() {
        return Math.clamp(maxFiles, 100, 50_000);
    }
}
