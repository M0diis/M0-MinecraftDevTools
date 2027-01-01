package me.m0dii.modules.schematics;

import me.m0dii.modules.worldedit.WorldEditClipboard;
import me.m0dii.modules.worldedit.WorldEditGizmo;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import me.m0dii.render.OverlayBufferSource;
import me.m0dii.render.OverlayRenderEvents;
import me.m0dii.utils.DrawUtil;
import me.m0dii.modules.schematics.verify.SchematicVerifier;
import me.m0dii.utils.ModConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.color.block.BlockTintSource;
import net.minecraft.client.model.geom.builders.UVPair;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3fc;

import java.util.ArrayList;
import java.util.List;

/**
 * Draws the placed schematic: missing blocks as translucent block models, and coloured outlines where the world
 * differs. Only the surroundings of the player are compared, a few times per second.
 */
final class SchematicRenderer {
    private static final int RESCAN_TICKS = 5;
    private static final int MAX_GHOST_VERTICES = 120_000;
    private static final int MAX_OUTLINES = 3000;

    /** How a position in the world compares to the schematic. */
    enum Difference {
        NONE, MISSING, EXTRA, WRONG_BLOCK, WRONG_STATE
    }

    /** A ghost model vertex, relative to the placement origin. */
    private record Vertex(float x, float y, float z, int color, float u, float v, float nx, float ny, float nz) {
    }

    private record Outline(BlockPos pos, float red, float green, float blue) {
    }

    /**
     * What to draw for a box of blocks.
     *
     * @param layer      the only height to show, or -1
     * @param mistakes   whether to outline blocks that differ; without it, differing blocks are shown as ghosts
     * @param boxColor   the colour of the surrounding box
     */
    private record Target(Schematic schematic, BlockPos origin, int layer, boolean mistakes, int boxColor) {
    }

    private record Scene(Target target, List<Vertex> ghosts, List<Outline> outlines) {
    }

    /** One drawn box of blocks and when it was last compared with the world. */
    private static final class View {
        private Scene scene;
        private int ticks;
        private int revision = -1;

        void update(Minecraft client, Target target, int currentRevision) {
            if (target == null) {
                scene = null;
                return;
            }
            if (++ticks < RESCAN_TICKS && revision == currentRevision && scene != null
                    && scene.target().origin().equals(target.origin())) {
                return;
            }
            ticks = 0;
            revision = currentRevision;
            scene = scan(client, client.level, target, client.player.blockPosition());
        }
    }

    private static final View PLACEMENT = new View();
    private static final View CLIPBOARD = new View();

    private SchematicRenderer() {
    }

    static void register() {
        OverlayRenderEvents.AFTER_ENTITIES.register(SchematicRenderer::render);
    }

    static Difference compare(BlockState expected, BlockState actual) {
        // The same rules as the verifier, so that what is outlined in the world and what is counted agree.
        return switch (SchematicVerifier.classify(expected, actual, SchematicSession.equivalence())) {
            case CORRECT, UNLOADED -> Difference.NONE;
            case MISSING -> Difference.MISSING;
            case WRONG_BLOCK -> Difference.WRONG_BLOCK;
            case WRONG_STATE -> Difference.WRONG_STATE;
            case EXTRA -> Difference.EXTRA;
        };
    }

    /** Compares the placed schematic with the world. */
    static void tick(Minecraft client) {
        SchematicSession.Placement placement = SchematicSession.placement();
        Target target = placement == null || client.level == null || client.player == null
                || !placement.dimension().equals(client.level.dimension()) ? null
                : new Target(placement.schematic(), placement.origin(), SchematicSession.layer(), true, 0xCCFFFFFF);
        PLACEMENT.update(client, target, SchematicSession.revision());
    }

    static void reset() {
        PLACEMENT.scene = null;
    }

    /** Follows the player with the ghost of what {@code //paste} would build. */
    static void tickClipboard(Minecraft client) {
        WorldEditClipboard.Content content = WorldEditClipboard.content();
        Target target = content == null || !WorldEditClipboard.previewShown() || client.level == null
                || client.player == null ? null : new Target(content.schematic(),
                WorldEditGizmo.active() ? WorldEditGizmo.minCorner()
                : client.player.blockPosition().offset(content.offset()), -1, false, 0xCC55FFFF);
        CLIPBOARD.update(client, target, WorldEditClipboard.revision());
    }

    private static Scene scan(Minecraft client, ClientLevel level, Target target, BlockPos center) {
        Schematic schematic = target.schematic();
        BlockPos origin = target.origin();
        int radius = ModConfig.schematicRenderDistance;
        int layer = target.layer();
        int fromX = Math.max(0, center.getX() - radius - origin.getX());
        int toX = Math.min(schematic.sizeX() - 1, center.getX() + radius - origin.getX());
        int fromY = Math.max(layer < 0 ? 0 : layer, center.getY() - radius - origin.getY());
        int toY = Math.min(layer < 0 ? schematic.sizeY() - 1 : layer, center.getY() + radius - origin.getY());
        int fromZ = Math.max(0, center.getZ() - radius - origin.getZ());
        int toZ = Math.min(schematic.sizeZ() - 1, center.getZ() + radius - origin.getZ());

        List<Vertex> ghosts = new ArrayList<>();
        List<Outline> outlines = new ArrayList<>();
        List<BlockStateModelPart> parts = new ArrayList<>();
        RandomSource random = RandomSource.create();
        int alpha = Math.clamp(Math.round(ModConfig.schematicGhostOpacity * 255), 0, 255);
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int y = fromY; y <= toY; y++) {
            for (int z = fromZ; z <= toZ; z++) {
                for (int x = fromX; x <= toX; x++) {
                    BlockState expected = schematic.get(x, y, z);
                    if (expected == null) {
                        continue;
                    }
                    pos.set(origin.getX() + x, origin.getY() + y, origin.getZ() + z);
                    if (level.isOutsideBuildHeight(pos) || !level.getChunkSource().hasChunk(pos.getX() >> 4, pos.getZ() >> 4)) {
                        continue;
                    }
                    Difference difference = compare(expected, level.getBlockState(pos));
                    if (difference == Difference.NONE) {
                        continue;
                    }
                    // A paste preview shows every block that would change the world.
                    if (difference == Difference.MISSING || !target.mistakes() && !expected.isAir()) {
                        if (target.mistakes() && !ModConfig.schematicShowGhost || ghosts.size() >= MAX_GHOST_VERTICES) {
                            continue;
                        }
                        parts.clear();
                        random.setSeed(expected.getSeed(pos));
                        client.getModelManager().getBlockStateModelSet().get(expected).collectParts(random, parts);
                        boolean hasModel = false;
                        for (BlockStateModelPart part : parts) {
                            hasModel |= addQuads(ghosts, part.getQuads(null), client, level, expected, pos, x, y, z, alpha);
                            for (Direction side : Direction.values()) {
                                List<BakedQuad> quads = part.getQuads(side);
                                hasModel |= !quads.isEmpty();
                                if (!hidden(schematic, layer, x, y, z, side)) {
                                    addQuads(ghosts, quads, client, level, expected, pos, x, y, z, alpha);
                                }
                            }
                        }
                        // Fluids, chests, signs and the like have no block model; they get an outline instead.
                        if (!hasModel && outlines.size() < MAX_OUTLINES) {
                            outlines.add(new Outline(pos.immutable(), 0.35f, 0.7f, 1.0f));
                        }
                    } else if (target.mistakes() && ModConfig.schematicShowErrors && outlines.size() < MAX_OUTLINES) {
                        outlines.add(switch (difference) {
                            case WRONG_BLOCK -> new Outline(pos.immutable(), 1.0f, 0.25f, 0.25f);
                            case WRONG_STATE -> new Outline(pos.immutable(), 1.0f, 0.7f, 0.15f);
                            default -> new Outline(pos.immutable(), 0.9f, 0.3f, 1.0f);
                        });
                    }
                }
            }
        }
        return new Scene(target, List.copyOf(ghosts), List.copyOf(outlines));
    }

    /** A face against a solid block of the schematic cannot be seen. */
    private static boolean hidden(Schematic schematic, int layer, int x, int y, int z, Direction side) {
        if (layer >= 0 && side.getAxis() == Direction.Axis.Y) {
            return false;
        }
        BlockState neighbor = schematic.get(x + side.getStepX(), y + side.getStepY(), z + side.getStepZ());
        return neighbor != null && neighbor.isSolidRender();
    }

    private static boolean addQuads(List<Vertex> target, List<BakedQuad> quads, Minecraft client, ClientLevel level,
                                    BlockState state, BlockPos pos, int x, int y, int z, int alpha) {
        for (BakedQuad quad : quads) {
            int tint = 0xFFFFFF;
            if (quad.materialInfo().tintIndex() >= 0) {
                BlockTintSource source = client.getBlockColors().getTintSource(state, quad.materialInfo().tintIndex());
                if (source != null) {
                    tint = source.colorInWorld(state, level, pos) & 0xFFFFFF;
                }
            }
            int color = alpha << 24 | tint;
            Direction face = quad.direction();
            for (int i = 0; i < BakedQuad.VERTEX_COUNT; i++) {
                Vector3fc at = quad.position(i);
                long uv = quad.packedUV(i);
                target.add(new Vertex(x + at.x(), y + at.y(), z + at.z(), color, UVPair.unpackU(uv), UVPair.unpackV(uv),
                        face.getStepX(), face.getStepY(), face.getStepZ()));
            }
        }
        return !quads.isEmpty();
    }

    private static void render(OverlayRenderEvents.OverlayRenderContext context) {
        if (context.gameRenderer().mainCamera() == null) {
            return;
        }
        // Checked again here so that a removed schematic disappears at once.
        if (SchematicSession.placement() != null && SchematicModule.INSTANCE.isEnabled()) {
            draw(context, PLACEMENT.scene);
        }
        if (WorldEditClipboard.previewShown()) {
            draw(context, CLIPBOARD.scene);
        }
    }

    private static void draw(OverlayRenderEvents.OverlayRenderContext context, Scene current) {
        if (current == null) {
            return;
        }
        Vec3 camera = context.gameRenderer().mainCamera().position();
        BlockPos origin = current.target().origin();
        OverlayBufferSource consumers = context.consumers();
        if (!current.ghosts().isEmpty()) {
            RenderType type = RenderTypes.entityTranslucent(TextureAtlas.LOCATION_BLOCKS);
            PoseStack pose = new PoseStack();
            pose.translate(origin.getX() - camera.x, origin.getY() - camera.y, origin.getZ() - camera.z);
            List<Vertex> vertices = current.ghosts();
            consumers.addSubmission(collector -> collector.submitCustomGeometry(pose, type,
                    (matrix, buffer) -> write(buffer, matrix, vertices)));
        }

        VertexConsumer lines = consumers.getBuffer(RenderTypes.LINES);
        for (Outline outline : current.outlines()) {
            double x = outline.pos().getX() - camera.x;
            double y = outline.pos().getY() - camera.y;
            double z = outline.pos().getZ() - camera.z;
            // A hair outside the block: inside it, a block that is really there (stone where cobblestone belongs)
            // hides the box from close up, so the mistake would only show from far away or once it is broken.
            DrawUtil.drawOutlinedBox(lines, x - 0.004, y - 0.004, z - 0.004, x + 1.004, y + 1.004, z + 1.004,
                    outline.red(), outline.green(), outline.blue(), 0.9f, 1.5f);
        }
        Schematic schematic = current.target().schematic();
        int color = current.target().boxColor();
        DrawUtil.drawOutlinedBox(lines, origin.getX() - camera.x, origin.getY() - camera.y, origin.getZ() - camera.z,
                origin.getX() + schematic.sizeX() - camera.x, origin.getY() + schematic.sizeY() - camera.y,
                origin.getZ() + schematic.sizeZ() - camera.z, (color >> 16 & 0xFF) / 255.0f,
                (color >> 8 & 0xFF) / 255.0f, (color & 0xFF) / 255.0f, (color >>> 24) / 255.0f, 2.0f);
    }

    private static void write(VertexConsumer buffer, PoseStack.Pose pose, List<Vertex> vertices) {
        for (Vertex vertex : vertices) {
            buffer.addVertex(pose, vertex.x(), vertex.y(), vertex.z())
                    .setColor(vertex.color())
                    .setUv(vertex.u(), vertex.v())
                    .setOverlay(OverlayTexture.NO_OVERLAY)
                    .setLight(LightCoordsUtil.FULL_BRIGHT)
                    .setNormal(pose, vertex.nx(), vertex.ny(), vertex.nz());
        }
    }
}
