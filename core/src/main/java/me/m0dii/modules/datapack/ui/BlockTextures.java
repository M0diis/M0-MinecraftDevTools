package me.m0dii.modules.datapack.ui;

import me.m0dii.modules.datapack.ModelPreview;

import java.awt.image.BufferedImage;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;

/**
 * Finds the picture on each side of a block so a 3D view can draw real blocks. Sides are in the order +x, -x, +y, -y,
 * +z, -z (east, west, up, down, south, north); a side with no picture is null. Blocking: call it off the UI thread.
 */
final class BlockTextures {
    private static final ModelPreview.Face[] SIDES = {ModelPreview.Face.EAST, ModelPreview.Face.WEST, ModelPreview.Face.UP,
            ModelPreview.Face.DOWN, ModelPreview.Face.SOUTH, ModelPreview.Face.NORTH};
    private static final BufferedImage[] NONE = new BufferedImage[6];

    private final Function<String, String> models;
    private final Function<String, BufferedImage> textures;
    private final Map<String, BufferedImage[]> cache = new ConcurrentHashMap<>();

    BlockTextures(Function<String, String> models, Function<String, BufferedImage> textures) {
        this.models = models;
        this.textures = textures;
    }

    /** @param state a block id with or without properties */
    BufferedImage[] of(String state) {
        String id = ModelPreview.normal(state.replaceAll("\\[.*", ""));
        return cache.computeIfAbsent(id, this::load);
    }

    /** What is already loaded for the block, or null; never blocks. */
    BufferedImage[] peek(String state) {
        return cache.get(ModelPreview.normal(state.replaceAll("\\[.*", "")));
    }

    private BufferedImage[] load(String id) {
        try {
            String name = id.substring(id.indexOf(':') + 1);
            String ns = id.substring(0, id.indexOf(':'));
            ModelPreview.Model model = ModelPreview.load(ns + ":block/" + name, models);
            if (model.flat() || model.elements().isEmpty()) {
                return NONE;
            }
            BufferedImage[] out = new BufferedImage[6];
            for (int side = 0; side < 6; side++) {
                for (var element : model.elements()) {
                    ModelPreview.FaceView face = element.faces().get(SIDES[side]);
                    if (face != null && face.texture() != null) {
                        BufferedImage picture = textures.apply(face.texture());
                        if (picture != null) {
                            // Animated textures are a tall strip of frames; use the first.
                            int w = picture.getWidth();
                            out[side] = picture.getHeight() > w ? picture.getSubimage(0, 0, w, w) : picture;
                            break;
                        }
                    }
                }
            }
            return out;
        } catch (RuntimeException e) {
            return NONE;
        }
    }

    /** True for blocks whose grey picture the game tints green. */
    static boolean tinted(String state, int side) {
        String id = state.replaceAll("\\[.*", "");
        return id.endsWith("_leaves") || id.equals("minecraft:grass_block") && side == 2 || id.equals("minecraft:short_grass")
                || id.equals("minecraft:tall_grass") || id.equals("minecraft:fern") || id.equals("minecraft:vine");
    }
}
