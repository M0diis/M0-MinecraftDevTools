package me.m0dii.modules.datapack.ui;

import me.m0dii.modules.datapack.DatapackGame;

import javax.imageio.ImageIO;
import javax.swing.*;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Minecraft's own item, block and spawn egg textures for ids shown in the editor. They are read from the game's resource
 * packs in the background, so a row first shows a blank square and repaints once its picture is ready.
 */
final class GameIcons {
    static final int SIZE = 20;
    static final Icon BLANK = new ImageIcon(new BufferedImage(SIZE, SIZE, BufferedImage.TYPE_INT_ARGB));

    private static final Map<String, Icon> CACHE = new ConcurrentHashMap<>();
    private static final Set<String> LOADING = ConcurrentHashMap.newKeySet();
    private static final ExecutorService POOL = Executors.newSingleThreadExecutor(task -> {
        Thread thread = new Thread(task, "M0 datapack icons");
        thread.setDaemon(true);
        return thread;
    });

    private GameIcons() {
    }

    /** The picture for an id such as {@code minecraft:stick} or {@code #minecraft:logs}; blank when it has none. */
    static Icon of(DatapackGame game, String id, Component repaint) {
        if (id == null || id.isBlank() || id.startsWith("#")) {
            return BLANK;
        }
        String key = id.contains(":") ? id : "minecraft:" + id;
        Icon cached = CACHE.get(key);
        if (cached != null) {
            return cached;
        }
        if (LOADING.add(key)) {
            POOL.execute(() -> {
                Icon icon = BLANK;
                try {
                    byte[] png = game.icon(key);
                    BufferedImage image = png == null ? null : ImageIO.read(new ByteArrayInputStream(png));
                    if (image != null) {
                        icon = new ImageIcon(scaled(image));
                    }
                } catch (Exception e) {
                    // A texture that cannot be read is simply left blank.
                }
                CACHE.put(key, icon);
                LOADING.remove(key);
                SwingUtilities.invokeLater(repaint::repaint);
            });
        }
        return BLANK;
    }

    /** Animated textures are tall strips of frames; take the first one. */
    private static Image scaled(BufferedImage source) {
        BufferedImage frame = source.getHeight() > source.getWidth()
                ? source.getSubimage(0, 0, source.getWidth(), source.getWidth()) : source;
        BufferedImage out = new BufferedImage(SIZE, SIZE, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = out.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
        g.drawImage(frame, 0, 0, SIZE, SIZE, null);
        g.dispose();
        return out;
    }
}
