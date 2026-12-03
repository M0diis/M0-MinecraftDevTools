package me.m0dii.modules.worlddl;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.shorts.ShortArrayList;
import it.unimi.dsi.fastutil.shorts.ShortList;
import me.m0dii.M0DevTools;
import me.m0dii.platform.command.ClientCommandRegistrationCallback;
import me.m0dii.platform.command.ClientCommandSource;
import me.m0dii.platform.command.ClientCommands;
import me.m0dii.platform.event.ClientPlayConnectionEvents;
import me.m0dii.platform.event.ClientTickEvents;
import me.m0dii.utils.ModText;
import net.minecraft.SharedConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.StringTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.DataLayer;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.UpgradeData;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.chunk.storage.RegionFileStorage;
import net.minecraft.world.level.chunk.storage.RegionStorageInfo;
import net.minecraft.world.level.chunk.storage.SerializableChunkData;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.lighting.LevelLightEngine;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * World downloader: while it runs, every chunk the server sends is written into a new singleplayer save, so you can
 * open that world afterwards. It saves what the client knows: blocks, block entities (signs, banners, spawners; not
 * what is inside chests), lighting and heightmaps. No entities, no players, no villagers' trades. Worlds from servers
 * that forbid it are not yours to copy: use it where it is allowed. The terrain you did not visit is generated fresh
 * when the world is opened.
 */
public final class WorldDownloader {
    private static final int SAVES_PER_TICK = 4;
    private static final int RESAVE_TICKS = 600;
    private static final int RESAVE_RADIUS = 10;

    private static Session session;

    private WorldDownloader() {
    }

    public static void register() {
        WorldDownloaderModule.INSTANCE.register();
        ClientTickEvents.END_CLIENT_TICK.register(WorldDownloader::tick);
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
            if (session != null) {
                finish("You left the server.");
            }
        });
        ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) -> dispatcher.register(command()));
    }

    public static boolean active() {
        return session != null;
    }

    // ---- commands -------------------------------------------------------------------------------------------

    private static LiteralArgumentBuilder<ClientCommandSource> command() {
        return ClientCommands.literal("worlddl")
                .executes(c -> say(c.getSource(), status()))
                .then(ClientCommands.literal("start")
                        .executes(c -> say(c.getSource(), start(null)))
                        .then(ClientCommands.argument("name", StringArgumentType.greedyString())
                                .executes(c -> say(c.getSource(), start(StringArgumentType.getString(c, "name"))))))
                .then(ClientCommands.literal("stop").executes(c -> say(c.getSource(), stop())))
                .then(ClientCommands.literal("save").executes(c -> say(c.getSource(), saveNow())))
                .then(ClientCommands.literal("status").executes(c -> say(c.getSource(), status())));
    }

    private static int say(ClientCommandSource source, String message) {
        source.sendFeedback(ModText.line("WorldDL", message));
        return 1;
    }

    public static String start(String requested) {
        Minecraft client = Minecraft.getInstance();
        if (client.level == null || client.player == null) {
            return "Join a world first.";
        }
        if (client.getSingleplayerServer() != null) {
            return "This is a singleplayer world: its save is on disk already.";
        }
        if (session != null) {
            return "Already downloading into \"" + session.name + "\". /worlddl stop first.";
        }
        String name = sanitize(requested != null && !requested.isBlank() ? requested : defaultName(client));
        Path folder = client.gameDirectory.toPath().resolve("saves").resolve(name);
        if (Files.exists(folder)) {
            return "A world called \"" + name + "\" exists already. Pick another name: /worlddl start <name>";
        }
        try {
            Files.createDirectories(folder);
        } catch (IOException e) {
            return "Could not create " + folder + ": " + e.getMessage();
        }
        session = new Session(name, folder);
        session.rememberSpawn(client);
        return "Downloading into saves/" + name + ". Chunks are written as the server sends them. /worlddl stop when done.";
    }

    public static String stop() {
        if (session == null) {
            return "Not downloading.";
        }
        String name = session.name;
        int saved = session.written;
        finish(null);
        return "Saved " + saved + " chunks into saves/" + name + ". Open it from the singleplayer list.";
    }

    public static String saveNow() {
        if (session == null) {
            return "Not downloading. /worlddl start";
        }
        Minecraft client = Minecraft.getInstance();
        if (client.level != null) {
            session.queueAll(client.level);
        }
        return "Queued every loaded chunk; they are written over the next few seconds.";
    }

    public static String status() {
        if (session == null) {
            return "Not downloading. /worlddl start [name]";
        }
        return "Downloading into saves/" + session.name + ": " + session.written + " chunks written, "
                + session.queue.size() + " waiting.";
    }

    private static String defaultName(Minecraft client) {
        String base = client.getCurrentServer() != null ? client.getCurrentServer().ip : "world";
        return "Downloaded " + base + " " + java.time.LocalDateTime.now()
                .format(java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd HH-mm"));
    }

    private static String sanitize(String name) {
        String clean = name.replaceAll("[\\\\/:*?\"<>|]", "_").strip();
        return clean.isEmpty() ? "Downloaded world" : clean;
    }

    // ---- running --------------------------------------------------------------------------------------------

    private static void tick(Minecraft client) {
        if (session == null) {
            return;
        }
        if (client.level == null || client.player == null) {
            return; // the disconnect handler finishes
        }
        session.tick(client);
    }

    /** Called when the server is about to make the client forget a chunk: write it first. */
    public static void beforeForget(ChunkPos pos) {
        Minecraft client = Minecraft.getInstance();
        if (session != null && client.level != null) {
            session.write(client.level, pos);
        }
    }

    private static void finish(String reason) {
        Session ended = session;
        session = null;
        Minecraft client = Minecraft.getInstance();
        if (client.level != null) {
            ended.queueAll(client.level);
            ended.drain(client.level, Integer.MAX_VALUE);
        }
        ended.close();
        if (reason != null && client.player != null) {
            client.player.sendSystemMessage(ModText.line("WorldDL", reason + " Saved " + ended.written
                    + " chunks into saves/" + ended.name + "."));
        }
        M0DevTools.LOGGER.info("[WorldDL] Wrote {} chunks into {}", ended.written, ended.folder);
    }

    private static final class Session {
        final String name;
        final Path folder;
        int written;
        int ticks;
        final Map<ResourceKey<Level>, RegionFileStorage> storages = new HashMap<>();
        final Map<ResourceKey<Level>, Long2ObjectOpenHashMap<LevelChunk>> saved = new HashMap<>();
        final java.util.ArrayDeque<ChunkPos> queue = new java.util.ArrayDeque<>();
        BlockPos spawn = BlockPos.ZERO;
        String spawnDimension = "minecraft:overworld";
        float yaw;

        Session(String name, Path folder) {
            this.name = name;
            this.folder = folder;
        }

        void rememberSpawn(Minecraft client) {
            if (client.player != null && client.level != null) {
                spawn = client.player.blockPosition();
                spawnDimension = client.level.dimension().identifier().toString();
                yaw = client.player.getYRot();
            }
        }

        void tick(Minecraft client) {
            ClientLevel level = client.level;
            rememberSpawn(client);
            if (++ticks % 20 == 0) {
                scan(level, client);
            }
            drain(level, SAVES_PER_TICK);
        }

        /** Queues chunks that are new or changed since they were written. */
        void scan(ClientLevel level, Minecraft client) {
            int radius = Math.max(client.options.getEffectiveRenderDistance(), 2) + 2;
            int centerX = client.player.getBlockX() >> 4;
            int centerZ = client.player.getBlockZ() >> 4;
            Long2ObjectOpenHashMap<LevelChunk> known = saved.computeIfAbsent(level.dimension(), k -> new Long2ObjectOpenHashMap<>());
            boolean resave = ticks % RESAVE_TICKS == 0;
            for (int x = centerX - radius; x <= centerX + radius; x++) {
                for (int z = centerZ - radius; z <= centerZ + radius; z++) {
                    LevelChunk chunk = level.getChunkSource().getChunk(x, z, ChunkStatus.FULL, false);
                    if (chunk == null) {
                        continue;
                    }
                    long key = ChunkPos.pack(x, z);
                    LevelChunk before = known.get(key);
                    boolean near = Math.max(Math.abs(x - centerX), Math.abs(z - centerZ)) <= RESAVE_RADIUS;
                    if (before != chunk || (resave && near && chunk.isUnsaved())) {
                        queue.add(new ChunkPos(x, z));
                    }
                }
            }
        }

        void queueAll(ClientLevel level) {
            Minecraft client = Minecraft.getInstance();
            int radius = Math.max(client.options.getEffectiveRenderDistance(), 2) + 4;
            if (me.m0dii.modules.chunkkeep.KeepChunksModule.radius() > 0) {
                radius = Math.max(radius, me.m0dii.modules.chunkkeep.KeepChunksModule.radius());
            }
            int centerX = client.player == null ? 0 : client.player.getBlockX() >> 4;
            int centerZ = client.player == null ? 0 : client.player.getBlockZ() >> 4;
            for (int x = centerX - radius; x <= centerX + radius; x++) {
                for (int z = centerZ - radius; z <= centerZ + radius; z++) {
                    if (level.getChunkSource().getChunk(x, z, ChunkStatus.FULL, false) != null) {
                        queue.add(new ChunkPos(x, z));
                    }
                }
            }
        }

        void drain(ClientLevel level, int max) {
            for (int i = 0; i < max && !queue.isEmpty(); i++) {
                write(level, queue.poll());
            }
        }

        void write(ClientLevel level, ChunkPos pos) {
            LevelChunk chunk = level.getChunkSource().getChunk(pos.x(), pos.z(), ChunkStatus.FULL, false);
            if (chunk == null) {
                return;
            }
            try {
                CompoundTag tag = serialize(level, chunk).write();
                NbtUtils.addCurrentDataVersion(tag);
                storage(level.dimension()).write(pos, tag);
                saved.computeIfAbsent(level.dimension(), k -> new Long2ObjectOpenHashMap<>()).put(pos.pack(), chunk);
                written++;
            } catch (IOException | RuntimeException e) {
                M0DevTools.LOGGER.warn("[WorldDL] Could not write chunk {}", pos, e);
            }
        }

        RegionFileStorage storage(ResourceKey<Level> dimension) throws IOException {
            RegionFileStorage storage = storages.get(dimension);
            if (storage == null) {
                Path regions = dimensionFolder(dimension).resolve("region");
                Files.createDirectories(regions);
                storage = new RegionFileStorage(new RegionStorageInfo(name, dimension, "chunk"), regions, false);
                storages.put(dimension, storage);
            }
            return storage;
        }

        Path dimensionFolder(ResourceKey<Level> dimension) {
            if (dimension == Level.OVERWORLD) {
                return folder;
            }
            if (dimension == Level.NETHER) {
                return folder.resolve("DIM-1");
            }
            if (dimension == Level.END) {
                return folder.resolve("DIM1");
            }
            return folder.resolve("dimensions").resolve(dimension.identifier().getNamespace())
                    .resolve(dimension.identifier().getPath());
        }

        void close() {
            for (RegionFileStorage storage : storages.values()) {
                try {
                    storage.close();
                } catch (IOException e) {
                    M0DevTools.LOGGER.warn("[WorldDL] Could not close a region file", e);
                }
            }
            storages.clear();
            try {
                writeLevelData();
            } catch (IOException e) {
                M0DevTools.LOGGER.warn("[WorldDL] Could not write level.dat", e);
            }
        }

        void writeLevelData() throws IOException {
            var version = SharedConstants.getCurrentVersion();
            CompoundTag data = new CompoundTag();
            NbtUtils.addCurrentDataVersion(data);
            data.putInt("version", 19133);
            data.putString("LevelName", name);
            data.putLong("LastPlayed", System.currentTimeMillis());
            data.putInt("GameType", 1);
            data.putBoolean("initialized", true);
            data.putBoolean("allowCommands", true);
            data.putLong("Time", 0);
            CompoundTag versionTag = new CompoundTag();
            versionTag.putInt("Id", version.dataVersion().version());
            versionTag.putString("Name", version.name());
            versionTag.putString("Series", version.dataVersion().series());
            versionTag.putBoolean("Snapshot", !version.stable());
            data.put("Version", versionTag);
            CompoundTag difficulty = new CompoundTag();
            difficulty.putString("difficulty", "normal");
            difficulty.putBoolean("hardcore", false);
            difficulty.putBoolean("locked", false);
            data.put("difficulty_settings", difficulty);
            CompoundTag spawnTag = new CompoundTag();
            spawnTag.putIntArray("pos", new int[]{spawn.getX(), spawn.getY(), spawn.getZ()});
            spawnTag.putString("dimension", spawnDimension);
            spawnTag.putFloat("yaw", yaw);
            spawnTag.putFloat("pitch", 0f);
            data.put("spawn", spawnTag);
            CompoundTag packs = new CompoundTag();
            ListTag enabled = new ListTag();
            enabled.add(StringTag.valueOf("vanilla"));
            packs.put("Enabled", enabled);
            packs.put("Disabled", new ListTag());
            data.put("DataPacks", packs);
            CompoundTag root = new CompoundTag();
            root.put("Data", data);
            NbtIo.writeCompressed(root, folder.resolve("level.dat"));
        }
    }

    /** The chunk as the server would save it, built from what the client has (no server level needed). */
    public static SerializableChunkData serialize(ClientLevel level, LevelChunk chunk) {
        ChunkPos pos = chunk.getPos();
        List<SerializableChunkData.SectionData> sections = new ArrayList<>();
        LevelChunkSection[] chunkSections = chunk.getSections();
        LevelLightEngine light = level.getLightEngine();
        for (int y = light.getMinLightSection(); y < light.getMaxLightSection(); y++) {
            int index = chunk.getSectionIndexFromSectionY(y);
            boolean inChunk = index >= 0 && index < chunkSections.length;
            DataLayer sky = light.getLayerListener(LightLayer.SKY).getDataLayerData(SectionPos.of(pos, y));
            DataLayer block = light.getLayerListener(LightLayer.BLOCK).getDataLayerData(SectionPos.of(pos, y));
            DataLayer skyCopy = sky != null && !sky.isEmpty() ? sky.copy() : null;
            DataLayer blockCopy = block != null && !block.isEmpty() ? block.copy() : null;
            if (inChunk || skyCopy != null || blockCopy != null) {
                sections.add(new SerializableChunkData.SectionData(y, inChunk ? chunkSections[index].copy() : null,
                        blockCopy, skyCopy));
            }
        }
        List<CompoundTag> blockEntities = new ArrayList<>();
        for (BlockPos blockPos : chunk.getBlockEntitiesPos()) {
            CompoundTag tag = chunk.getBlockEntityNbtForSaving(blockPos, level.registryAccess());
            if (tag != null) {
                blockEntities.add(tag);
            }
        }
        Map<Heightmap.Types, long[]> heightmaps = new EnumMap<>(Heightmap.Types.class);
        for (Map.Entry<Heightmap.Types, Heightmap> entry : chunk.getHeightmaps()) {
            if (ChunkStatus.FULL.heightmapsAfter().contains(entry.getKey())) {
                heightmaps.put(entry.getKey(), entry.getValue().getRawData().clone());
            }
        }
        ShortList[] postProcessing = new ShortList[chunk.getSectionsCount()];
        for (int i = 0; i < postProcessing.length; i++) {
            postProcessing[i] = new ShortArrayList();
        }
        CompoundTag structures = new CompoundTag();
        structures.put("starts", new CompoundTag());
        structures.put("References", new CompoundTag());
        return new SerializableChunkData(level.palettedContainerFactory(), pos, chunk.getMinSectionY(),
                level.getGameTime(), chunk.getInhabitedTime(), ChunkStatus.FULL, null, null, UpgradeData.EMPTY,
                heightmaps, new ChunkAccess.PackedTicks(List.of(), List.of()), postProcessing, true, sections,
                List.of(), blockEntities, structures);
    }

    /** Writes just a level.dat for a world with this name into the folder (the tests check vanilla accepts it). */
    public static void writeSample(Path folder, String name) throws IOException {
        Files.createDirectories(folder);
        Session sample = new Session(name, folder);
        sample.spawn = new BlockPos(0, 64, 0);
        sample.writeLevelData();
    }
}
