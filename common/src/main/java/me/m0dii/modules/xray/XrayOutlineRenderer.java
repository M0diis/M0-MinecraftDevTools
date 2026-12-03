package me.m0dii.modules.xray;

import com.mojang.blaze3d.vertex.VertexConsumer;
import me.m0dii.render.OverlayBufferSource;
import me.m0dii.render.OverlayRenderEvents;
import me.m0dii.utils.CustomRenderLayers;
import me.m0dii.utils.DrawUtil;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.phys.Vec3;

import java.util.*;

public final class XrayOutlineRenderer {
    private static final int SCAN_CHUNK_BUDGET_PER_FRAME = 4;

    private static boolean registered;

    private static final Map<Long, List<XrayHit>> cachedHitsByChunk = new HashMap<>();
    private static final ArrayDeque<ChunkPos> pendingChunkScans = new ArrayDeque<>();
    private static final Set<Long> pendingChunkKeys = new HashSet<>();
    private static final Set<Long> desiredChunkKeys = new HashSet<>();
    private static final Map<Block, XrayManager.XrayBlockConfig> activeConfigsByBlock = new HashMap<>();

    private static ClientLevel cachedWorld;

    private XrayOutlineRenderer() {
    }

    public static void register() {
        if (registered) {
            return;
        }
        registered = true;

        OverlayRenderEvents.AFTER_ENTITIES.register(context -> {
            if (!XrayModule.INSTANCE.isEnabled()) {
                return;
            }

            Minecraft client = Minecraft.getInstance();
            if (client.player == null || client.level == null) {
                clearCache();
                return;
            }

            int searchRadius = XrayManager.getDisplayRange();
            if (searchRadius <= 0) {
                clearCache();
                return;
            }

            boolean trackedBlocksChanged = refreshActiveConfigsByBlock();
            if (activeConfigsByBlock.isEmpty()) {
                clearCache();
                return;
            }

            BlockPos center = client.player.blockPosition();
            if (client.level != cachedWorld || trackedBlocksChanged) {
                clearCache();
                cachedWorld = client.level;
            }

            int centerChunkX = center.getX() >> 4;
            int centerChunkZ = center.getZ() >> 4;
            int chunkRadius = Math.max(1, (int) Math.ceil(searchRadius / 16.0));

            syncDesiredChunks(client.level, centerChunkX, centerChunkZ, chunkRadius);
            processPendingChunkScans(client.level);

            OverlayBufferSource consumers = context.consumers();
            if (consumers == null) {
                consumers = OverlayBufferSource.current();
            }

            VertexConsumer lines = consumers.getBuffer(RenderTypes.LINES);
            VertexConsumer linesNoDepth = consumers.getBuffer(CustomRenderLayers.LINES_NO_DEPTH);
            Vec3 cameraPos = context.gameRenderer().mainCamera().position();

            renderCachedHits(lines, linesNoDepth, cameraPos, center, searchRadius);
        });
    }

    public static void clearCache() {
        cachedHitsByChunk.clear();
        pendingChunkScans.clear();
        pendingChunkKeys.clear();
        desiredChunkKeys.clear();
        cachedWorld = null;
    }

    private static boolean refreshActiveConfigsByBlock() {
        Set<Block> previousBlocks = new HashSet<>(activeConfigsByBlock.keySet());
        activeConfigsByBlock.clear();

        for (Map.Entry<String, XrayManager.XrayBlockConfig> entry : XrayManager.getXrayBlocks().entrySet()) {
            XrayManager.XrayBlockConfig config = entry.getValue();
            if (config == null || !config.enabled) {
                continue;
            }

            Identifier id = Identifier.tryParse(entry.getKey());
            if (id == null || !BuiltInRegistries.BLOCK.containsKey(id)) {
                continue;
            }

            activeConfigsByBlock.put(BuiltInRegistries.BLOCK.getValue(id), config);
        }

        return !previousBlocks.equals(activeConfigsByBlock.keySet());
    }

    private static void syncDesiredChunks(ClientLevel world, int centerChunkX, int centerChunkZ, int chunkRadius) {
        desiredChunkKeys.clear();
        List<ChunkPos> missingChunks = new ArrayList<>();

        for (int chunkX = centerChunkX - chunkRadius; chunkX <= centerChunkX + chunkRadius; chunkX++) {
            for (int chunkZ = centerChunkZ - chunkRadius; chunkZ <= centerChunkZ + chunkRadius; chunkZ++) {
                if (world.getChunkSource().getChunk(chunkX, chunkZ, ChunkStatus.FULL, false) == null) {
                    continue;
                }

                ChunkPos chunkPos = new ChunkPos(chunkX, chunkZ);
                long key = chunkPos.pack();
                desiredChunkKeys.add(key);

                if (!cachedHitsByChunk.containsKey(key) && !pendingChunkKeys.contains(key)) {
                    missingChunks.add(chunkPos);
                }
            }
        }

        cachedHitsByChunk.keySet().removeIf(key -> !desiredChunkKeys.contains(key));

        ArrayDeque<ChunkPos> retainedQueue = new ArrayDeque<>();
        Set<Long> retainedKeys = new HashSet<>();
        for (ChunkPos chunkPos : pendingChunkScans) {
            long key = chunkPos.pack();
            if (!desiredChunkKeys.contains(key) || cachedHitsByChunk.containsKey(key) || !retainedKeys.add(key)) {
                continue;
            }
            retainedQueue.addLast(chunkPos);
        }

        missingChunks.sort(Comparator.comparingLong(pos -> distanceSq(centerChunkX, centerChunkZ, pos.x(), pos.z())));
        for (ChunkPos chunkPos : missingChunks) {
            long key = chunkPos.pack();
            if (!retainedKeys.add(key)) {
                continue;
            }
            retainedQueue.addLast(chunkPos);
        }

        pendingChunkScans.clear();
        pendingChunkScans.addAll(retainedQueue);
        pendingChunkKeys.clear();
        pendingChunkKeys.addAll(retainedKeys);
    }

    private static void processPendingChunkScans(ClientLevel world) {
        int processed = 0;
        while (processed < SCAN_CHUNK_BUDGET_PER_FRAME && !pendingChunkScans.isEmpty()) {
            ChunkPos chunkPos = pendingChunkScans.pollFirst();
            long key = chunkPos.pack();
            pendingChunkKeys.remove(key);

            if (!desiredChunkKeys.contains(key) || cachedHitsByChunk.containsKey(key)) {
                continue;
            }

            cachedHitsByChunk.put(key, scanChunk(world, chunkPos));
            processed++;
        }
    }

    private static List<XrayHit> scanChunk(ClientLevel world, ChunkPos chunkPos) {
        if (!(world.getChunkSource().getChunk(chunkPos.x(), chunkPos.z(), ChunkStatus.FULL, false) instanceof LevelChunk chunk)) {
            return List.of();
        }

        List<XrayHit> hits = new ArrayList<>();
        LevelChunkSection[] sections = chunk.getSections();
        int baseX = chunkPos.getMinBlockX();
        int baseZ = chunkPos.getMinBlockZ();
        // Whole column, section by section: results never depend on where the player is standing,
        // so moving around never invalidates the cache (that used to redraw every highlight).
        for (int i = 0; i < sections.length; i++) {
            LevelChunkSection section = sections[i];
            if (section == null || section.hasOnlyAir()
                    || !section.maybeHas(state -> activeConfigsByBlock.containsKey(state.getBlock()))) {
                continue;
            }
            int baseY = world.getMinY() + i * 16;
            for (int y = 0; y < 16; y++) {
                for (int z = 0; z < 16; z++) {
                    for (int x = 0; x < 16; x++) {
                        Block block = section.getBlockState(x, y, z).getBlock();
                        if (activeConfigsByBlock.containsKey(block)) {
                            hits.add(new XrayHit(new BlockPos(baseX + x, baseY + y, baseZ + z), block));
                        }
                    }
                }
            }
        }
        return hits;
    }

    private static void renderCachedHits(VertexConsumer lines,
                                         VertexConsumer linesNoDepth,
                                         Vec3 cameraPos,
                                         BlockPos center,
                                         int searchRadius) {
        int centerX = center.getX();
        int centerY = center.getY();
        int centerZ = center.getZ();
        double cameraX = cameraPos.x;
        double cameraY = cameraPos.y;
        double cameraZ = cameraPos.z;

        for (List<XrayHit> chunkHits : cachedHitsByChunk.values()) {
            for (XrayHit hit : chunkHits) {
                BlockPos pos = hit.pos();
                if (Math.abs(pos.getX() - centerX) > searchRadius
                        || Math.abs(pos.getY() - centerY) > searchRadius
                        || Math.abs(pos.getZ() - centerZ) > searchRadius) {
                    continue;
                }

                XrayManager.XrayBlockConfig blockConfig = activeConfigsByBlock.get(hit.block());
                if (blockConfig == null) {
                    continue;
                }

                float r = ((blockConfig.color >> 16) & 0xFF) / 255.0f;
                float g = ((blockConfig.color >> 8) & 0xFF) / 255.0f;
                float b = (blockConfig.color & 0xFF) / 255.0f;

                double minX = pos.getX() - cameraX - 0.003;
                double minBlockY = pos.getY() - cameraY - 0.003;
                double minZ = pos.getZ() - cameraZ - 0.003;
                double maxX = minX + 1.006;
                double maxBlockY = minBlockY + 1.006;
                double maxZ = minZ + 1.006;

                DrawUtil.drawOutlinedBoxSafe(lines, minX, minBlockY, minZ, maxX, maxBlockY, maxZ, r, g, b, 1.0f, 1.5f);
                DrawUtil.drawOutlinedBoxSafe(linesNoDepth, minX, minBlockY, minZ, maxX, maxBlockY, maxZ, r, g, b, 0.5f, 1.0f);
            }
        }
    }

    private static long distanceSq(int ax, int az, int bx, int bz) {
        long dx = ax - bx;
        long dz = az - bz;
        return dx * dx + dz * dz;
    }

    private record XrayHit(BlockPos pos, Block block) {
    }
}
