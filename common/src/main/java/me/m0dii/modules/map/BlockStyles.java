package me.m0dii.modules.map;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import me.m0dii.M0DevTools;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.builders.UVPair;
import net.minecraft.client.renderer.block.BlockStateModelSet;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.joml.Vector3fc;

import java.io.IOException;
import java.io.InputStream;
import java.util.*;

/**
 * What each block looks like from above, built from its model and textures (so resource packs apply). Used on the
 * client thread only.
 */
final class BlockStyles {
    static final int SIZE = 16;

    /**
     * @param pixels    the top view, {@code SIZE × SIZE} ARGB; transparent where the block leaves a gap
     * @param average   the mean colour of the drawn pixels (opaque)
     * @param coverage  how much of the square is drawn, 0 to 1
     * @param tintIndex which tint of the block colours the top, or -1
     */
    record Style(String name, int[] pixels, int average, double coverage, int tintIndex) {
    }

    private static final Style NOTHING = new Style("", new int[SIZE * SIZE], 0, 0.0, -1);

    private static final Map<BlockState, Style> BY_STATE = new IdentityHashMap<>();
    private static final Map<String, Style> BY_NAME = new HashMap<>();
    private static final Map<Identifier, int[]> TEXTURES = new HashMap<>();
    /** Models are rebuilt when resource packs change; the styles have to follow. */
    private static BlockStateModelSet builtFrom;

    private BlockStyles() {
    }

    private static void checkResources() {
        BlockStateModelSet current = Minecraft.getInstance().getModelManager().getBlockStateModelSet();
        if (current != builtFrom) {
            clear();
            builtFrom = current;
        }
    }

    static void clear() {
        BY_STATE.clear();
        BY_NAME.clear();
        TEXTURES.clear();
        builtFrom = null;
    }

    static Style of(BlockState state) {
        checkResources();
        Style style = BY_STATE.get(state);
        if (style == null) {
            String name = BlockStateParser.serialize(state);
            style = build(name, state);
            BY_STATE.put(state, style);
            BY_NAME.put(name, style);
        }
        return style;
    }

    /** The style of a stored block name; empty for names this game does not know. */
    static Style of(String name) {
        if (name.isEmpty()) {
            return NOTHING;
        }
        checkResources();
        Style style = BY_NAME.get(name);
        if (style == null) {
            try {
                style = of(BlockStateParser.parseForBlock(BuiltInRegistries.BLOCK, name, false).blockState());
            } catch (CommandSyntaxException e) {
                style = NOTHING;
            }
            BY_NAME.put(name, style);
        }
        return style;
    }

    private static Style build(String name, BlockState state) {
        try {
            int[] pixels = new int[SIZE * SIZE];
            int tintIndex = -1;
            if (state.getBlock() instanceof LiquidBlock) {
                var fluid = Minecraft.getInstance().getModelManager().getFluidStateModelSet().get(state.getFluidState());
                System.arraycopy(texture(fluid.stillMaterial().sprite()), 0, pixels, 0, pixels.length);
                tintIndex = fluid.tintSource() == null ? -1 : 0;
            } else {
                BlockStateModel model = Minecraft.getInstance().getModelManager().getBlockStateModelSet().get(state);
                List<BakedQuad> up = topQuads(model);
                for (BakedQuad quad : up) {
                    if (paint(pixels, quad) && quad.materialInfo().tintIndex() >= 0) {
                        tintIndex = quad.materialInfo().tintIndex();
                    }
                }
                // Plants and the like have no face that looks up: show their texture as it is.
                if (Arrays.stream(pixels).allMatch(pixel -> (pixel >>> 24) == 0)) {
                    System.arraycopy(texture(model.particleMaterial().sprite()), 0, pixels, 0, pixels.length);
                    tintIndex = Minecraft.getInstance().getBlockColors().getTintSources(state).isEmpty() ? -1 : 0;
                }
            }
            return withAverage(name, pixels, tintIndex);
        } catch (RuntimeException e) {
            M0DevTools.LOGGER.warn("No map texture for {}: {}", name, e.toString());
            return NOTHING;
        }
    }

    /** Faces seen from above, lowest first so that higher ones are painted over them. */
    private static List<BakedQuad> topQuads(BlockStateModel model) {
        List<BlockStateModelPart> parts = new ArrayList<>();
        model.collectParts(RandomSource.create(42L), parts);
        List<BakedQuad> result = new ArrayList<>();
        for (BlockStateModelPart part : parts) {
            result.addAll(part.getQuads(Direction.UP));
            for (BakedQuad quad : part.getQuads(null)) {
                if (quad.direction() == Direction.UP) {
                    result.add(quad);
                }
            }
        }
        result.sort(Comparator.comparingDouble(quad ->
                quad.position0().y() + quad.position1().y() + quad.position2().y() + quad.position3().y()));
        return result;
    }

    /** Projects a face onto the square; returns whether any pixel was painted. */
    private static boolean paint(int[] pixels, BakedQuad quad) {
        TextureAtlasSprite sprite = quad.materialInfo().sprite();
        int[] texture = texture(sprite);
        Vector3fc p0 = quad.position0();
        Vector3fc p1 = quad.position1();
        Vector3fc p3 = quad.position3();
        double ax = p1.x() - p0.x();
        double az = p1.z() - p0.z();
        double bx = p3.x() - p0.x();
        double bz = p3.z() - p0.z();
        double area = ax * bz - az * bx;
        if (Math.abs(area) < 1.0e-6) {
            return false;
        }
        double width = sprite.getU1() - sprite.getU0();
        double height = sprite.getV1() - sprite.getV0();
        boolean painted = false;
        for (int z = 0; z < SIZE; z++) {
            for (int x = 0; x < SIZE; x++) {
                double dx = (x + 0.5) / SIZE - p0.x();
                double dz = (z + 0.5) / SIZE - p0.z();
                // How far along the two edges that start at the first corner.
                double s = (dx * bz - dz * bx) / area;
                double t = (ax * dz - az * dx) / area;
                if (s < -0.001 || s > 1.001 || t < -0.001 || t > 1.001) {
                    continue;
                }
                double u = mix(quad, 0, s, t);
                double v = mix(quad, 1, s, t);
                int tx = Math.clamp((int) ((u - sprite.getU0()) / width * SIZE), 0, SIZE - 1);
                int ty = Math.clamp((int) ((v - sprite.getV0()) / height * SIZE), 0, SIZE - 1);
                int color = texture[ty * SIZE + tx];
                if ((color >>> 24) != 0) {
                    pixels[z * SIZE + x] = color;
                    painted = true;
                }
            }
        }
        return painted;
    }

    private static double mix(BakedQuad quad, int axis, double s, double t) {
        double c0 = coordinate(quad.packedUV0(), axis);
        double c1 = coordinate(quad.packedUV1(), axis);
        double c3 = coordinate(quad.packedUV3(), axis);
        return c0 + s * (c1 - c0) + t * (c3 - c0);
    }

    private static float coordinate(long packed, int axis) {
        return axis == 0 ? UVPair.unpackU(packed) : UVPair.unpackV(packed);
    }

    /** The first frame of a sprite's texture, scaled to {@code SIZE}. */
    private static int[] texture(TextureAtlasSprite sprite) {
        Identifier name = sprite.contents().name();
        return TEXTURES.computeIfAbsent(name, ignored -> {
            int[] result = new int[SIZE * SIZE];
            Identifier file = name.withPath("textures/" + name.getPath() + ".png");
            Optional<net.minecraft.server.packs.resources.Resource> resource =
                    Minecraft.getInstance().getResourceManager().getResource(file);
            if (resource.isEmpty()) {
                return result;
            }
            try (InputStream in = resource.get().open(); NativeImage image = NativeImage.read(in)) {
                // Animated textures are a column of square frames.
                int frame = Math.min(image.getWidth(), image.getHeight());
                for (int y = 0; y < SIZE; y++) {
                    for (int x = 0; x < SIZE; x++) {
                        result[y * SIZE + x] = image.getPixel(x * frame / SIZE, y * frame / SIZE);
                    }
                }
            } catch (IOException e) {
                M0DevTools.LOGGER.warn("Could not read {}: {}", file, e.getMessage());
            }
            return result;
        });
    }

    private static Style withAverage(String name, int[] pixels, int tintIndex) {
        long r = 0;
        long g = 0;
        long b = 0;
        long weight = 0;
        for (int pixel : pixels) {
            int alpha = pixel >>> 24;
            r += (long) ((pixel >> 16) & 0xFF) * alpha;
            g += (long) ((pixel >> 8) & 0xFF) * alpha;
            b += (long) (pixel & 0xFF) * alpha;
            weight += alpha;
        }
        if (weight == 0) {
            return new Style(name, pixels, 0, 0.0, tintIndex);
        }
        int average = 0xFF000000 | (int) (r / weight) << 16 | (int) (g / weight) << 8 | (int) (b / weight);
        return new Style(name, pixels, average, weight / (255.0 * pixels.length), tintIndex);
    }
}
