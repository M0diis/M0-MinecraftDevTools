package me.m0dii.modules.datapack;

import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;

/**
 * What the editor needs from the running game. Every method may be called from the UI thread; work that touches the
 * game is done on its own thread and delivered through the returned future.
 */
public interface DatapackGame {

    record Completion(int start, int end, String text) {
    }

    record WatchRow(String source, String key, String value) {
    }

    /** The open world's datapacks folder. */
    Path datapacksDir();

    String worldName();

    /** Current data pack format as {major, minor}. */
    int[] packFormat();

    /** Parses commands with the game's own dispatcher; one entry per command, null when it is valid. */
    CompletableFuture<List<Error>> check(List<String> commands);

    /** A command parse error at a position inside the command. */
    record Error(int cursor, String message) {
    }

    CompletableFuture<List<Completion>> complete(String command, int cursor);

    /** Reloads data packs and returns the warnings and errors logged while doing so. */
    CompletableFuture<List<String>> reload();

    /** Runs commands as the player and returns the feedback they produced. */
    CompletableFuture<List<String>> run(List<String> commands);

    /** Current values of the named scoreboard objectives and command storages. */
    CompletableFuture<List<WatchRow>> watch(Set<String> objectives, Set<String> storages);

    /** Ids from a registry, such as {@code minecraft:item}, for form suggestions; empty when unknown. */
    List<String> registryIds(String registry);

    /** Ids of every registry the world has, such as {@code minecraft:item}, sorted. */
    List<String> registryNames();

    /** Ids of the tags in a registry, without the leading {@code #}, sorted; empty when unknown. */
    List<String> tagIds(String registry);

    /** The entry ids a tag resolves to, with nested tags already expanded; empty when unknown. */
    List<String> tagMembers(String registry, String tag);

    /** What one function did while profiling was on; index {@code i} is the i-th command of the function. */
    record FunctionStats(String id, long calls, long[] hits, long[] nanos) {
        public long selfNanos() {
            long total = 0;
            for (long n : nanos) {
                total += n;
            }
            return total;
        }
    }

    /** Function activity since profiling started. Ticks are server ticks that ran at least the function tags. */
    record Profile(boolean running, long ticks, long tickNanos, long maxTickNanos, List<FunctionStats> functions) {
        public static final Profile EMPTY = new Profile(false, 0, 0, 0, List.of());
    }

    /** One scoreboard change. {@code source} is {@code function_id#command_index} or null outside functions. */
    record ScoreEvent(long id, long tick, String kind, String objective, String holder, Integer before, Integer after,
                      String source) {
    }

    /** An objective and everything scored on it. */
    record ObjectiveView(String name, String criteria, String display, java.util.Map<String, Integer> scores) {
    }

    /** Every objective with its scores right now. */
    CompletableFuture<List<ObjectiveView>> scoreboard();

    /** Starts or stops remembering scoreboard changes; {@code reset} forgets the ones so far. */
    CompletableFuture<Void> scoreTracking(boolean on, boolean reset);

    /** The remembered changes newer than {@code id} (use 0 for all), oldest first. */
    CompletableFuture<List<ScoreEvent>> scoreEvents(long id);

    /** Stops drawing the selector in the game. */
    CompletableFuture<Void> xrayOff();

    /** Starts or stops counting function calls and the time spent in each command; {@code reset} clears the totals. */
    CompletableFuture<Profile> profiling(boolean on, boolean reset);

    /** The current totals without changing anything. */
    CompletableFuture<Profile> profile();

    /** Ids of the data files the game has in a folder such as {@code recipe} or {@code loot_table}, sorted. */
    CompletableFuture<List<String>> dataIds(String folder);

    /** The text of one data file, for example folder {@code recipe}, id {@code minecraft:stick}; fails when missing. */
    CompletableFuture<String> dataText(String folder, String id);

    /** The game's resourcepacks folder. */
    Path resourcePacksDir();

    /** Current resource pack format as {major, minor}. */
    int[] resourcePackFormat();

    /** Ids of the client files in an assets folder such as {@code textures/block}, without the extension, sorted. */
    CompletableFuture<List<String>> assetIds(String folder, String extension);

    /** The bytes of one client file, for example folder {@code textures/block}, id {@code minecraft:stone}, {@code .png}. */
    CompletableFuture<byte[]> assetBytes(String folder, String id, String extension);

    /** PNG bytes of the picture for an item, block or spawn egg id from the game's resource packs; null when it has none. */
    byte[] icon(String id);

    /**
     * Decodes a data file with the game's own codec for its kind and returns what it complains about; empty when it is
     * fine or when the kind is not one the game decodes this way. {@code relativePath} is what follows
     * {@code data/<namespace>/}, such as {@code recipe/stick.json}.
     */
    CompletableFuture<List<String>> validate(String relativePath, String json);

    /**
     * Field names the game's own files of the same kind use at a spot in the document, most common first.
     *
     * @param objectPath keys from the root joined with {@code /}, empty for the root
     * @param type       the object's {@code type} value, or null
     */
    CompletableFuture<List<String>> fieldHints(String relativePath, String objectPath, String type);

    /** The bytes of one data file such as a structure, for example folder {@code structure}, id {@code minecraft:igloo/top}. */
    CompletableFuture<byte[]> dataBytes(String folder, String id, String extension);

    /** The data folder a registry's entries live in, such as {@code worldgen/biome}; tags live under {@code tags/}. */
    String elementsDir(String registry);

    /**
     * Turns on the resource pack in the resourcepacks folder with this folder name (if it is not on yet) and reloads
     * the game's resources, so textures and models show. Completes, once the reload is over, with a line saying what happened.
     */
    CompletableFuture<String> enableResourcePack(String folderName);

    /** {@code "on"}, {@code "off"} or {@code "unlisted"} (the game does not see it as a pack) for a folder in resourcepacks. */
    CompletableFuture<String> resourcePackState(String folderName);

    /** True when the world is on a server and the packs in {@link #datapacksDir()} are a copy kept in step with it. */
    default boolean remote() {
        return false;
    }

    /** Something under {@link #datapacksDir()} changed; a remote game sends it to the server soon. */
    default void filesChanged() {
    }

    /** Sends pending changes to the server now. Completes with a note when something needs attention, else with "". */
    default CompletableFuture<String> flush() {
        return CompletableFuture.completedFuture("");
    }

    /** Brings in what changed on the server. Completes with a short description. */
    default CompletableFuture<String> pull() {
        return CompletableFuture.completedFuture("");
    }

    /** Files whose version on the server changed since you last saw it, so that yours were held back. */
    default List<String> conflicts() {
        return List.of();
    }

    /** Sends your versions even where the server's changed. */
    default CompletableFuture<String> forceFlush() {
        return CompletableFuture.completedFuture("");
    }

    /** Receives notes about syncing with a server (conflicts, failures) as they happen. */
    default void onSyncNotice(java.util.function.Consumer<String> listener) {
    }

    /** Shows which entities a selector matches, in the world and as text lines. */
    CompletableFuture<List<String>> xray(String selector);

    /** Text describing the block or entity under the crosshair, ready to paste into a command. */
    CompletableFuture<List<String>> crosshair();
}
