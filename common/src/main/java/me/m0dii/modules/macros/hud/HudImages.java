package me.m0dii.modules.macros.hud;

import me.m0dii.M0DevTools;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;

import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.metadata.IIOMetadataNode;
import javax.imageio.stream.ImageInputStream;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Finds the texture for an IMAGE element. A source is either a resource id such as
 * {@code minecraft:textures/item/diamond.png}, or {@code file:name.png} for a PNG, JPG or (animated) GIF in the
 * {@code config/m0-dev-tools/images} folder (or {@code config/images}), which is loaded once.
 */
public final class HudImages {
    public static final String FOLDER = "config/m0-dev-tools/images";
    private static final String[] FOLDERS = {FOLDER, "config/images"};

    private static final class Loaded {
        final List<Identifier> frames = new ArrayList<>();
        final List<Integer> delaysMs = new ArrayList<>();
        int totalMs;
    }

    private static final Map<String, Loaded> FILES = new HashMap<>();
    private static final Map<String, Long> FAILED = new HashMap<>();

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
        if (name.length() >= 2 && name.startsWith("\"") && name.endsWith("\"")) {
            name = name.substring(1, name.length() - 1).trim();
        }
        if (name.isEmpty() || name.contains("..") || name.contains("/") || name.contains("\\")) {
            return null;
        }
        Loaded loaded = FILES.get(name);
        if (loaded == null) {
            Long failedAt = FAILED.get(name);
            if (failedAt != null && System.currentTimeMillis() - failedAt < 3000) {
                return null;
            }
            loaded = load(name);
            if (loaded == null) {
                FAILED.put(name, System.currentTimeMillis());
                return null;
            }
            FILES.put(name, loaded);
        }
        if (loaded.frames.size() == 1 || loaded.totalMs <= 0) {
            return loaded.frames.get(0);
        }
        long t = System.currentTimeMillis() % loaded.totalMs;
        for (int i = 0; i < loaded.frames.size(); i++) {
            t -= loaded.delaysMs.get(i);
            if (t < 0) {
                return loaded.frames.get(i);
            }
        }
        return loaded.frames.get(0);
    }

    private static Loaded load(String name) {
        Path path = null;
        try {
            Path root = Minecraft.getInstance().gameDirectory.toPath();
            for (String folder : FOLDERS) {
                Path candidate = root.resolve(folder).resolve(name);
                if (Files.isRegularFile(candidate)) {
                    path = candidate;
                    break;
                }
            }
            if (path == null) {
                M0DevTools.LOGGER.warn("HUD image {} not found in {} or config/images", name, FOLDER);
                return null;
            }
            List<BufferedImage> images = new ArrayList<>();
            List<Integer> delays = new ArrayList<>();
            readFrames(path, images, delays);
            if (images.isEmpty()) {
                M0DevTools.LOGGER.warn("Could not decode HUD image {}", path);
                return null;
            }
            Loaded out = new Loaded();
            String key = Integer.toHexString(name.hashCode());
            for (int i = 0; i < images.size(); i++) {
                BufferedImage img = images.get(i);
                Identifier id = Identifier.fromNamespaceAndPath("m0devtools", "hud_image/" + key + "_" + i);
                DynamicTexture texture = new DynamicTexture(() -> "m0 hud image", img.getWidth(), img.getHeight(), true);
                for (int y = 0; y < img.getHeight(); y++) {
                    for (int x = 0; x < img.getWidth(); x++) {
                        texture.getPixels().setPixel(x, y, img.getRGB(x, y));
                    }
                }
                texture.upload();
                Minecraft.getInstance().getTextureManager().register(id, texture);
                out.frames.add(id);
                out.delaysMs.add(delays.get(i));
                out.totalMs += delays.get(i);
            }
            return out;
        } catch (Throwable e) {
            M0DevTools.LOGGER.warn("Could not load HUD image {}: {}", path != null ? path : name, e.toString());
            return null;
        }
    }

    /** Decodes every frame (GIFs are composited onto a canvas) with its delay in milliseconds. */
    private static void readFrames(Path path, List<BufferedImage> images, List<Integer> delays) throws Exception {
        try (ImageInputStream in = ImageIO.createImageInputStream(path.toFile())) {
            Iterator<ImageReader> readers = ImageIO.getImageReaders(in);
            if (!readers.hasNext()) {
                return;
            }
            ImageReader reader = readers.next();
            try {
                reader.setInput(in, false);
                int count = Math.min(reader.getNumImages(true), 200);
                BufferedImage canvas = null;
                for (int i = 0; i < count; i++) {
                    BufferedImage frame = reader.read(i);
                    int left = 0;
                    int top = 0;
                    int delay = 100;
                    String disposal = "none";
                    int w = frame.getWidth();
                    int h = frame.getHeight();
                    if (count > 1) {
                        try {
                            var meta = reader.getImageMetadata(i);
                            var root = (IIOMetadataNode) meta.getAsTree("javax_imageio_gif_image_1.0");
                            var desc = (IIOMetadataNode) root.getElementsByTagName("ImageDescriptor").item(0);
                            left = Integer.parseInt(desc.getAttribute("imageLeftPosition"));
                            top = Integer.parseInt(desc.getAttribute("imageTopPosition"));
                            var ctl = (IIOMetadataNode) root.getElementsByTagName("GraphicControlExtension").item(0);
                            if (ctl != null) {
                                delay = Integer.parseInt(ctl.getAttribute("delayTime")) * 10;
                                disposal = ctl.getAttribute("disposalMethod");
                            }
                        } catch (Exception ignored) {
                            // not a GIF, treat as a plain frame
                        }
                    }
                    if (count == 1) {
                        images.add(frame);
                        delays.add(1000);
                        return;
                    }
                    if (canvas == null) {
                        int cw = w + left;
                        int ch = h + top;
                        try {
                            var sm = reader.getStreamMetadata();
                            var sroot = (IIOMetadataNode) sm.getAsTree("javax_imageio_gif_stream_1.0");
                            var sd = (IIOMetadataNode) sroot.getElementsByTagName("LogicalScreenDescriptor").item(0);
                            cw = Integer.parseInt(sd.getAttribute("logicalScreenWidth"));
                            ch = Integer.parseInt(sd.getAttribute("logicalScreenHeight"));
                        } catch (Exception ignored) {
                            // fall back to the first frame's size
                        }
                        canvas = new BufferedImage(cw, ch, BufferedImage.TYPE_INT_ARGB);
                    }
                    BufferedImage before = disposal.equals("restoreToPrevious") ? copy(canvas) : null;
                    Graphics2D g = canvas.createGraphics();
                    g.drawImage(frame, left, top, null);
                    g.dispose();
                    images.add(copy(canvas));
                    delays.add(Math.max(delay, 20));
                    if (disposal.equals("restoreToBackgroundColor")) {
                        Graphics2D c = canvas.createGraphics();
                        c.setComposite(java.awt.AlphaComposite.Clear);
                        c.fillRect(left, top, w, h);
                        c.dispose();
                    } else if (before != null) {
                        canvas = before;
                    }
                }
            } finally {
                reader.dispose();
            }
        }
    }

    private static BufferedImage copy(BufferedImage src) {
        BufferedImage out = new BufferedImage(src.getWidth(), src.getHeight(), BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = out.createGraphics();
        g.drawImage(src, 0, 0, null);
        g.dispose();
        return out;
    }

    /** Forget failed loads so that a file added later is picked up. */
    public static void retry() {
        FAILED.clear();
    }
}
