package me.m0dii.modules.datapack.ui;

import me.m0dii.modules.datapack.DialogRenderer;
import me.m0dii.modules.datapack.glyph.GlyphFont;
import me.m0dii.modules.datapack.glyph.McFont;

import java.awt.image.BufferedImage;
import java.util.HashMap;
import java.util.Map;

/** Feeds the dialog renderer from the game and the packs being edited; fonts are built once and kept for a few seconds. */
final class DialogAssets implements DialogRenderer.Assets {
    private final AssetSource source;
    private final Map<String, McFont> fonts = new HashMap<>();
    private final Map<String, Long> loadedAt = new HashMap<>();
    private final Map<String, BufferedImage> textures = new HashMap<>();

    DialogAssets(AssetSource source) {
        this.source = source;
    }

    @Override
    public synchronized BufferedImage texture(String id) {
        return textures.computeIfAbsent(id, source::texture);
    }

    @Override
    public String meta(String textureId) {
        return source.textureMeta(textureId);
    }

    @Override
    public synchronized McFont font(String id) {
        String key = id == null ? "minecraft:default" : id.contains(":") ? id : "minecraft:" + id;
        Long at = loadedAt.get(key);
        boolean fresh = at != null && (key.equals("minecraft:default") || System.currentTimeMillis() - at < 4000);
        if (!fresh) {
            McFont built = build(key);
            fonts.put(key, built);
            loadedAt.put(key, System.currentTimeMillis());
        }
        return fonts.get(key);
    }

    private McFont build(String key) {
        String text = source.fontText(key);
        if (text == null) {
            return null;
        }
        try {
            GlyphFont resolved = GlyphFont.resolve(GlyphFont.parse(text), source::fontText);
            return new McFont(resolved, ref -> source.texture(ref.endsWith(".png") ? ref.substring(0, ref.length() - 4) : ref));
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    @Override
    public BufferedImage item(String id) {
        return source.itemIcon(id);
    }
}
