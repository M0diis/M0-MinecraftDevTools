package me.m0dii.modules.seed.cracker;

import com.mojang.logging.LogUtils;
import me.m0dii.modules.seed.cracker.config.Config;
import me.m0dii.modules.seed.cracker.cracker.storage.DataStorage;
import me.m0dii.modules.seed.cracker.finder.FinderQueue;
import org.slf4j.Logger;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.LongConsumer;

/**
 * The passive seed cracker, ported from SeedCrackerX (MIT, by KaptainWutax and contributors): finders watch the chunks
 * the server sends for structures and features whose placement depends on the seed, and a search turns what they
 * found into the seed.
 */
public class SeedCracker {
    public static final Logger LOGGER = LogUtils.getLogger();
    private static final SeedCracker INSTANCE = new SeedCracker();
    private static final List<LongConsumer> WORLD_SEED_LISTENERS = new CopyOnWriteArrayList<>();

    private final DataStorage dataStorage = new DataStorage();

    public static SeedCracker get() {
        return INSTANCE;
    }

    /** Loads the settings and sets up the features. */
    public static void init() {
        Config.load();
        Features.init(Config.get().getVersion());
    }

    /** Called (on a worker thread) when the search has narrowed the world seed down to one. */
    public static void onWorldSeed(LongConsumer listener) {
        WORLD_SEED_LISTENERS.add(listener);
    }

    public static void worldSeedFound(long seed) {
        WORLD_SEED_LISTENERS.forEach(listener -> listener.accept(seed));
    }

    public DataStorage getDataStorage() {
        return this.dataStorage;
    }

    public void reset() {
        getDataStorage().clear();
        FinderQueue.get().finderControl.deleteFinders();
    }
}
