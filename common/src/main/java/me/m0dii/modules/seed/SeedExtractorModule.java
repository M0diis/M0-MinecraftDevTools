package me.m0dii.modules.seed;

import com.google.gson.JsonObject;
import com.mojang.brigadier.arguments.LongArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import me.m0dii.modules.Module;
import me.m0dii.modules.PersistentSettings;
import me.m0dii.modules.map.WorldMapModule;
import me.m0dii.modules.waypoints.WaypointHandler;
import me.m0dii.platform.command.ClientCommandRegistrationCallback;
import me.m0dii.platform.command.ClientCommandSource;
import me.m0dii.platform.command.ClientCommands;
import me.m0dii.platform.event.ClientPlayConnectionEvents;
import me.m0dii.platform.event.ClientTickEvents;
import me.m0dii.modules.seed.cracker.SeedCracker;
import me.m0dii.modules.seed.cracker.config.Config;
import me.m0dii.modules.seed.cracker.config.StructureSave;
import me.m0dii.modules.seed.cracker.cracker.DataAddedEvent;
import me.m0dii.modules.seed.cracker.cracker.storage.DataStorage;
import me.m0dii.modules.seed.cracker.cracker.storage.TimeMachine;
import me.m0dii.modules.seed.cracker.finder.Finder;
import me.m0dii.modules.seed.cracker.finder.ReloadFinders;
import com.seedfinding.mcfeature.structure.RegionStructure;
import me.m0dii.utils.ModText;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.biome.BiomeManager;
import net.minecraft.world.level.levelgen.WorldOptions;
import org.jetbrains.annotations.Nullable;

import java.lang.reflect.Field;
import java.util.OptionalLong;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Finds the seed of the world you are in and hands it to the world map.
 *
 * <p>Singleplayer: read from the integrated server. Multiplayer: the server's {@code /seed} command where it is
 * allowed, and checks against the server's <em>hashed seed</em>, which every client receives: it cannot be turned
 * back into the seed, but it tells for certain whether a candidate is the real one. That also allows two searches:
 * the 65536 seeds that share a 48-bit structure seed (what a seed cracker finds), and every seed that fits in 32 bits.
 */
public class SeedExtractorModule extends Module implements PersistentSettings {
    public static final SeedExtractorModule INSTANCE = new SeedExtractorModule();

    /**
     * The module is switched off for now: it is not in the module list, registers no commands or events, and nothing
     * here runs. Set this to false and restore the two lines that were removed from {@code ModuleRegistry} and
     * {@code M0DevToolsClient} to bring it back.
     */
    private static final boolean DISABLED = true;

    private static final String PREFIX = "Seed Extractor";
    private static final Pattern SEED_REPLY = Pattern.compile("(?i)seed[^-\\d]{0,12}(-?\\d{1,20})");
    private static final long REPLY_WINDOW_MS = 8000;
    private static @Nullable Field zoomSeed;

    /** Send the result to the world map when it is certain. */
    private boolean applyToMap = true;
    /** Watch what the server sends for the structures and features that give the seed away. */
    private boolean passive = true;
    /** Read the seed at once when joining a singleplayer world. */
    private boolean autoSingleplayer = true;

    private volatile long awaitingReplyUntil;
    private volatile @Nullable Result last;
    private final AtomicBoolean scanning = new AtomicBoolean();
    private final AtomicLong scanned = new AtomicLong();
    private volatile boolean cancelScan;

    /** What was found, and how sure we are. */
    public record Result(long seed, String method, boolean verified) {
    }

    private SeedExtractorModule() {
        super("seed_extractor", "Seed Extractor", true);
    }

    /** Set while this mod puts chunks into the client itself (the 3D map): they are not data about the world. */
    private static boolean injecting;

    public static boolean isInjecting() {
        return injecting;
    }

    /** Runs something that hands the client made-up chunks, which the cracker must not take for the server's. */
    public static void inject(Runnable action) {
        boolean before = injecting;
        injecting = true;
        try {
            action.run();
        } finally {
            injecting = before;
        }
    }

    /** Whether the passive cracker is looking at what the server sends. */
    public static boolean isCracking() {
        return !DISABLED && INSTANCE.isEnabled() && INSTANCE.passive && Config.get().active;
    }

    @Override
    public void register() {
        SeedCracker.init();
        SeedCracker.onWorldSeed(seed -> {
            Minecraft client = Minecraft.getInstance();
            client.execute(() -> say(accept(new Result(seed, "passive cracking", false))));
        });
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            if (isCracking() && client.level != null) {
                SeedCracker.get().getDataStorage().tick();
            }
        });
        ClientPlayConnectionEvents.JOIN.register((handler, client) -> {
            onJoin();
        });
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
            last = null;
            if (isCracking()) {
                StructureSave.saveStructures(SeedCracker.get().getDataStorage().baseSeedData);
            }
            SeedCracker.get().reset();
        });
        ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) -> dispatcher.register(
                ClientCommands.literal("seedextractor")
                        .executes(ctx -> reply(ctx.getSource(), get()))
                        .then(ClientCommands.literal("get").executes(ctx -> reply(ctx.getSource(), get())))
                        .then(ClientCommands.literal("status").executes(ctx -> reply(ctx.getSource(), status())))
                        .then(ClientCommands.literal("try")
                                .then(ClientCommands.argument("seed", StringArgumentType.greedyString())
                                        .executes(ctx -> reply(ctx.getSource(),
                                                tryCandidate(StringArgumentType.getString(ctx, "seed"))))))
                        .then(ClientCommands.literal("structure")
                                .then(ClientCommands.argument("structureSeed", LongArgumentType.longArg(0, (1L << 48) - 1))
                                        .executes(ctx -> reply(ctx.getSource(),
                                                completeStructureSeed(LongArgumentType.getLong(ctx, "structureSeed"))))))
                        .then(passiveCommands())
                        .then(ClientCommands.literal("scan").executes(ctx -> reply(ctx.getSource(), scan())))
                        .then(ClientCommands.literal("cancel").executes(ctx -> {
                            cancelScan = true;
                            return reply(ctx.getSource(), "Cancelling the scan.");
                        }))
                        .then(ClientCommands.literal("use")
                                .then(ClientCommands.argument("seed", LongArgumentType.longArg())
                                        .executes(ctx -> reply(ctx.getSource(), use(LongArgumentType.getLong(ctx, "seed")))))))
        );
    }

    private com.mojang.brigadier.builder.LiteralArgumentBuilder<ClientCommandSource> passiveCommands() {
        return ClientCommands.literal("passive")
                .executes(ctx -> reply(ctx.getSource(), passiveStatus()))
                .then(ClientCommands.literal("on").executes(ctx -> {
                    passive = true;
                    return reply(ctx.getSource(), "Passive cracking is on: " + "structures and features that the server sends are watched.");
                }))
                .then(ClientCommands.literal("off").executes(ctx -> {
                    passive = false;
                    return reply(ctx.getSource(), "Passive cracking is off.");
                }))
                .then(ClientCommands.literal("reset").executes(ctx -> {
                    SeedCracker.get().reset();
                    return reply(ctx.getSource(), "Everything collected was cleared.");
                }))
                .then(ClientCommands.literal("reload").executes(ctx -> {
                    new ReloadFinders().reload();
                    return reply(ctx.getSource(), "Looking through the loaded chunks again.");
                }))
                .then(ClientCommands.literal("restore").executes(ctx -> {
                    var saved = StructureSave.loadStructures();
                    for (RegionStructure.Data<?> data : saved) {
                        SeedCracker.get().getDataStorage().addBaseData(data, DataAddedEvent.POKE_LIFTING);
                    }
                    return reply(ctx.getSource(), saved.isEmpty() ? "Nothing was saved for this server."
                            : "Added " + saved.size() + " saved structures.");
                }))
                .then(ClientCommands.literal("finders").executes(ctx -> reply(ctx.getSource(), finderList()))
                        .then(ClientCommands.argument("type", StringArgumentType.word())
                                .then(ClientCommands.literal("on").executes(ctx -> reply(ctx.getSource(),
                                        setFinder(StringArgumentType.getString(ctx, "type"), true))))
                                .then(ClientCommands.literal("off").executes(ctx -> reply(ctx.getSource(),
                                        setFinder(StringArgumentType.getString(ctx, "type"), false))))));
    }

    private static String finderList() {
        StringBuilder text = new StringBuilder("Finders: ");
        for (Finder.Type type : Finder.Type.values()) {
            text.append(type.name().toLowerCase(java.util.Locale.ROOT)).append(type.enabled.get() ? " (on), " : " (off), ");
        }
        return text.substring(0, text.length() - 2) + ". /seedextractor passive finders <type> on|off";
    }

    private static String setFinder(String name, boolean on) {
        for (Finder.Type type : Finder.Type.values()) {
            if (type.name().equalsIgnoreCase(name)) {
                type.enabled.set(on);
                Config.save();
                return type.name().toLowerCase(java.util.Locale.ROOT) + (on ? " is on." : " is off.");
            }
        }
        return "No finder called " + name + ".";
    }

    /** What the passive search has collected and what it still needs. */
    public String passiveStatus() {
        DataStorage storage = SeedCracker.get().getDataStorage();
        TimeMachine machine = storage.getTimeMachine();
        StringBuilder text = new StringBuilder(passive ? "Passive cracking is on. " : "Passive cracking is off. ");
        text.append("Structure bits ").append((int) storage.getBaseBits()).append("/").append((int) storage.getWantedBits())
                .append(", lifting bits ").append((int) storage.getLiftingBits()).append("/40");
        text.append(storage.hashedSeedData != null ? ", hashed seed known" : ", no hashed seed");
        if (machine.pillarSeeds != null) {
            text.append(", pillar seeds ").append(machine.pillarSeeds.size());
        }
        text.append(", structure seeds ").append(machine.structureSeeds.size());
        text.append(", world seeds ").append(machine.worldSeeds.size());
        if (machine.isRunning) {
            text.append(" (searching)");
        }
        text.append(". Walk around and look at desert temples, jungle temples, igloos, swamp huts, shipwrecks, "
                + "monuments or dungeons; about 5 of those are enough.");
        return text.toString();
    }

    private static int reply(ClientCommandSource source, String text) {
        source.sendFeedback(ModText.line(PREFIX, text));
        return 1;
    }

    private static void say(String text) {
        Minecraft client = Minecraft.getInstance();
        client.execute(() -> {
            if (client.player != null) {
                client.player.sendSystemMessage(ModText.line(PREFIX, text));
            }
        });
    }

    public @Nullable Result lastResult() {
        return last;
    }

    // ---- sources ----------------------------------------------------------------------------------------------

    /** The best way available here: the integrated server, or the {@code /seed} command. */
    public String get() {
        Minecraft client = Minecraft.getInstance();
        if (!isEnabled()) {
            return "The module is off.";
        }
        if (client.level == null || client.player == null) {
            return "Join a world first.";
        }
        var server = client.getSingleplayerServer();
        if (server != null) {
            long seed = server.overworld().getSeed();
            return accept(new Result(seed, "this singleplayer world", true));
        }
        awaitingReplyUntil = System.currentTimeMillis() + REPLY_WINDOW_MS;
        client.player.connection.sendCommand("seed");
        return "Asked the server with /seed. If it allows that, the answer is picked up from the chat. "
                + "Otherwise try /seedextractor try <seed>, structure <number> or scan.";
    }

    /** Chat hook: sees the answer to {@code /seed}. */
    public void onChatMessage(Component message) {
        if (DISABLED || System.currentTimeMillis() > awaitingReplyUntil || !isEnabled()) {
            return;
        }
        Matcher matcher = SEED_REPLY.matcher(message.getString());
        if (!matcher.find()) {
            return;
        }
        awaitingReplyUntil = 0;
        long seed;
        try {
            seed = Long.parseLong(matcher.group(1));
        } catch (NumberFormatException e) {
            return;
        }
        say(accept(new Result(seed, "the server's /seed", false)));
    }

    /** A seed given as text or number, checked against the hashed seed. */
    public String tryCandidate(String text) {
        OptionalLong seed = WorldOptions.parseSeed(text.trim());
        if (seed.isEmpty()) {
            return "Not a seed.";
        }
        return accept(new Result(seed.getAsLong(), "the seed you gave", false));
    }

    /** The 48-bit structure seed a cracker finds, completed with the top 16 bits that the hashed seed picks out. */
    public String completeStructureSeed(long structureSeed) {
        OptionalLong hashed = hashedSeed();
        if (hashed.isEmpty()) {
            return "The server's hashed seed is not known here.";
        }
        for (long top = 0; top < 65536; top++) {
            long seed = top << 48 | structureSeed;
            if (BiomeManager.obfuscateSeed(seed) == hashed.getAsLong()) {
                return accept(new Result(seed, "a structure seed and the hashed seed", true));
            }
        }
        return "No seed with that structure seed matches the server's hashed seed.";
    }

    /** Tries every seed that fits in 32 bits (many hand-typed seeds do) against the hashed seed, in the background. */
    public String scan() {
        OptionalLong hashed = hashedSeed();
        if (hashed.isEmpty()) {
            return "The server's hashed seed is not known here.";
        }
        if (!scanning.compareAndSet(false, true)) {
            return "A scan is running: " + scanned.get() * 100 / (1L << 32) + "%.";
        }
        long target = hashed.getAsLong();
        cancelScan = false;
        scanned.set(0);
        int threads = Math.max(1, Runtime.getRuntime().availableProcessors() - 1);
        Thread starter = new Thread(() -> runScan(target, threads), "M0 Seed Scan");
        starter.setDaemon(true);
        starter.start();
        return "Scanning all 32-bit seeds with " + threads + " threads. This takes a few minutes; /seedextractor status "
                + "shows the progress.";
    }

    private void runScan(long target, int threads) {
        AtomicLong found = new AtomicLong(Long.MIN_VALUE);
        AtomicBoolean has = new AtomicBoolean();
        long total = 1L << 32;
        long slice = total / threads;
        Thread[] workers = new Thread[threads];
        for (int t = 0; t < threads; t++) {
            long from = Integer.MIN_VALUE + t * slice;
            long to = t == threads - 1 ? (long) Integer.MAX_VALUE + 1 : from + slice;
            workers[t] = new Thread(() -> {
                for (long seed = from; seed < to && !cancelScan && !has.get(); seed++) {
                    if (BiomeManager.obfuscateSeed(seed) == target) {
                        found.set(seed);
                        has.set(true);
                        return;
                    }
                    if ((seed & 0xFFFFF) == 0) {
                        scanned.addAndGet(0x100000);
                    }
                }
            }, "M0 Seed Scan worker");
            workers[t].setDaemon(true);
            workers[t].start();
        }
        for (Thread worker : workers) {
            try {
                worker.join();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                break;
            }
        }
        scanning.set(false);
        if (has.get()) {
            say(accept(new Result(found.get(), "a scan of all 32-bit seeds", true)));
        } else {
            say(cancelScan ? "The scan was cancelled." : "No 32-bit seed matches: the seed is a full 64-bit number.");
        }
    }

    public String use(long seed) {
        return accept(new Result(seed, "your choice", false));
    }

    public String status() {
        StringBuilder text = new StringBuilder();
        Result result = last;
        text.append(result == null ? "No seed found yet." : "Seed " + result.seed() + " (" + result.method()
                + (result.verified() ? ", confirmed" : ", not confirmed") + ").");
        text.append(hashedSeed().isPresent() ? " The server's hashed seed is known, so candidates can be confirmed."
                : " No hashed seed here.");
        text.append(' ').append(passiveStatus());
        if (scanning.get()) {
            text.append(" Scan: ").append(scanned.get() * 100 / (1L << 32)).append("%.");
        }
        return text.toString();
    }

    // ---- results ----------------------------------------------------------------------------------------------

    /** Checks a candidate against the hashed seed, keeps it and gives it to the map. */
    private String accept(Result candidate) {
        OptionalLong hashed = hashedSeed();
        Result result = candidate;
        if (hashed.isPresent()) {
            boolean matches = BiomeManager.obfuscateSeed(candidate.seed()) == hashed.getAsLong();
            if (!matches) {
                return "Seed " + candidate.seed() + " (" + candidate.method() + ") does not match the server's hashed "
                        + "seed, so it is not this world's seed.";
            }
            result = new Result(candidate.seed(), candidate.method(), true);
        }
        last = result;
        String world = WaypointHandler.currentWorldKey();
        boolean singleplayer = Minecraft.getInstance().getSingleplayerServer() != null;
        if (applyToMap && world != null && !singleplayer && (result.verified() || hashed.isEmpty())) {
            WorldMapModule.INSTANCE.useSeed(world, result.seed());
        }
        return "Seed " + result.seed() + " from " + result.method() + (result.verified() ? ", confirmed by the hashed seed" : "")
                + (applyToMap && !singleplayer ? "; the world map uses it now." : ".");
    }

    /** The hash of the seed that every client gets, which only a correct seed reproduces. */
    public static OptionalLong hashedSeed() {
        Minecraft client = Minecraft.getInstance();
        if (client.level == null) {
            return OptionalLong.empty();
        }
        try {
            if (zoomSeed == null) {
                zoomSeed = BiomeManager.class.getDeclaredField("biomeZoomSeed");
                zoomSeed.setAccessible(true);
            }
            return OptionalLong.of(zoomSeed.getLong(client.level.getBiomeManager()));
        } catch (ReflectiveOperationException | RuntimeException e) {
            return OptionalLong.empty();
        }
    }

    /** Joining a singleplayer world: the seed is right there. */
    public void onJoin() {
        Minecraft client = Minecraft.getInstance();
        if (isEnabled() && autoSingleplayer && client.getSingleplayerServer() != null) {
            last = new Result(client.getSingleplayerServer().overworld().getSeed(), "this singleplayer world", true);
        }
    }

    @Override
    public JsonObject saveSettings() {
        JsonObject json = new JsonObject();
        json.addProperty("applyToMap", applyToMap);
        json.addProperty("autoSingleplayer", autoSingleplayer);
        json.addProperty("passive", passive);
        return json;
    }

    @Override
    public void loadSettings(JsonObject settings) {
        applyToMap = PersistentSettings.readBoolean(settings, "applyToMap", applyToMap);
        autoSingleplayer = PersistentSettings.readBoolean(settings, "autoSingleplayer", autoSingleplayer);
        passive = PersistentSettings.readBoolean(settings, "passive", passive);
    }
}
