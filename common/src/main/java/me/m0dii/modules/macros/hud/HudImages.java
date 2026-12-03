package me.m0dii.modules.macros.hud;

import com.mojang.blaze3d.platform.NativeImage;
import me.m0dii.M0DevTools;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Finds the texture for an IMAGE element. A source is either a resource id such as
 * {@code minecraft:textures/item/diamond.png}, or {@code file:name.png} for a PNG in the
 * {@code config/m0-dev-tools/images} folder, which is loaded once.
 */
public final class HudImages {
    public static final String FOLDER = "config/m0-dev-tools/images";

    private static final Map<String, Identifier> FILES = new HashMap<>();
    private static final Map<String, Boolean> FAILED = new HashMap<>();

    private HudImages() {
    }

    /** The texture to draw, or null when the source is empty or cannot be loaded. */
    public static Identifier resolve(String source) {
        if (source == null || source.isBlank()) {
            return null;
        }
        String src = source.trim();
        if (src.regionMatches(true, 0, "file:", 0, 5)) {
            return file(src.substring(5).trim());
        }
        return Identifier.tryParse(src.toLowerCase(Locale.ROOT).contains(":") ? src : "minecraft:" + src);
    }

    private static Identifier file(String name) {
        if (name.isEmpty() || name.contains("..") || name.contains("/") || name.contains("\\")) {
            return null;
        }
        Identifier cached = FILES.get(name);
        if (cached != null) {
            return cached;
        }
        if (FAILED.containsKey(name)) {
            return null;
        }
        Path path = Minecraft.getInstance().gameDirectory.toPath().resolve(FOLDER).resolve(name);
        try (InputStream in = Files.newInputStream(path)) {
            NativeImage image = NativeImage.read(in);
            Identifier id = Identifier.fromNamespaceAndPath("m0devtools", "hud_image/" + Integer.toHexString(name.hashCode()));
            Minecraft.getInstance().getTextureManager().register(id, new DynamicTexture(() -> "m0 hud image " + name, image));
            FILES.put(name, id);
            return id;
        } catch (Exception e) {
            FAILED.put(name, Boolean.TRUE);
            M0DevTools.LOGGER.warn("Could not load HUD image {}: {}", path, e.getMessage());
            return null;
        }
    }

    /** Forget failed loads so that a file added later is picked up. */
    public static void retry() {
        FAILED.clear();
    }
}
