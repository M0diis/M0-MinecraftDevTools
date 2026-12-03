package me.m0dii.modules.worlddl;

import me.m0dii.modules.Module;
import me.m0dii.utils.ModText;
import net.minecraft.client.Minecraft;

import java.util.ArrayList;
import java.util.List;

/** The ClickHUD entry of the world downloader; the work is done by {@link WorldDownloader}. */
public class WorldDownloaderModule extends Module {
    public static final WorldDownloaderModule INSTANCE = new WorldDownloaderModule();

    private WorldDownloaderModule() {
        super("world_downloader", "World Downloader", true);
    }

    @Override
    public boolean hasSettings() {
        return true;
    }

    @Override
    public List<String> getSettingsDisplay() {
        List<String> settings = new ArrayList<>();
        settings.add(WorldDownloader.active() ? "Stop and save the download" : "Start downloading this world");
        settings.add("Write the loaded chunks now");
        settings.add(WorldDownloader.status());
        return settings;
    }

    @Override
    public void onSettingSelected(int settingIndex) {
        String message = switch (settingIndex) {
            case 0 -> WorldDownloader.active() ? WorldDownloader.stop() : WorldDownloader.start(null);
            case 1 -> WorldDownloader.saveNow();
            default -> null;
        };
        Minecraft client = Minecraft.getInstance();
        if (message != null && client.player != null) {
            client.player.sendSystemMessage(ModText.line("WorldDL", message));
        }
    }
}
