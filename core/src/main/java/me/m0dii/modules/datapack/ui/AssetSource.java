package me.m0dii.modules.datapack.ui;

import me.m0dii.modules.datapack.Structure;
import me.m0dii.modules.datapack.TemplatePool;

import java.awt.image.BufferedImage;

/** Where models and textures come from: the resource packs being edited first, then the game's own. */
interface AssetSource {
    /** The JSON text of a model id such as {@code minecraft:block/stone}; null when nobody has it. */
    String modelText(String id);

    /** The picture for a texture id such as {@code minecraft:block/stone}; null when nobody has it. */
    BufferedImage texture(String id);

    /** True when a model (such as {@code minecraft:block/stone}) exists in a pack or the game. */
    default boolean hasModel(String id) {
        return modelText(id) != null;
    }

    /** True when a texture exists in a pack or the game. */
    default boolean hasTexture(String id) {
        return texture(id) != null;
    }

    /** A template pool from the packs being edited, then the game; null when nobody has it. */
    default TemplatePool pool(String id) {
        return null;
    }

    /** A structure file from the packs being edited, then the game; null when nobody has it. */
    default Structure structure(String id) {
        return null;
    }

    /** Average colour (0xRRGGBB) of a block, from its picture; a stable made-up colour when it has none. */
    default int blockColour(String state) {
        return 0x808080;
    }

    /** Ids of every model ({@code "models"}) or texture ({@code "textures"}) in the packs being edited and the game. */
    default java.util.List<String> ids(String kind) {
        return java.util.List.of();
    }

    /** The text of the {@code .png.mcmeta} beside a texture (how a GUI sprite is stretched), or null. */
    default String textureMeta(String id) {
        return null;
    }

    /** The JSON text of a font such as {@code minecraft:default} or {@code my:icons}, from the packs then the game, or null. */
    default String fontText(String id) {
        return null;
    }

    /** The inventory picture of an item or block, or null. */
    default java.awt.image.BufferedImage itemIcon(String id) {
        return null;
    }

    /** Ids of the fonts in the resource packs being edited, such as {@code my:icons}. */
    default java.util.List<String> fontIds() {
        return java.util.List.of();
    }
}
