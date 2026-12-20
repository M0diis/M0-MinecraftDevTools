package me.m0dii.modules.screenshots;

import com.mojang.blaze3d.Blaze3D;
import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.platform.NativeImage;
import me.m0dii.ModInfo;
import me.m0dii.gui.theme.Theme;
import me.m0dii.gui.theme.ThemeDraw;
import me.m0dii.gui.theme.ThemedScreen;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Util;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.stream.Stream;

/** The screenshots folder as a gallery: newest first, click one to look at it, open it or delete it. */
public class ScreenshotsScreen extends Screen implements ThemedScreen {
    private static final int THUMB_W = 112;
    private static final int THUMB_H = 63;
    private static final int GAP = 6;
    private static final int TOP = 30;
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")
            .withZone(ZoneId.systemDefault());

    /** A picture being loaded; the texture stays {@code null} until it is ready or if the file cannot be read. */
    private static final class Picture {
        private @Nullable Identifier texture;
        private int width;
        private int height;
    }

    private final @Nullable Screen parent;
    private List<Path> files = List.of();
    private final Map<Path, Picture> thumbnails = new HashMap<>();
    private final Map<Path, Picture> full = new HashMap<>();
    /** Index of the screenshot shown large, or -1 for the grid. */
    private int viewing = -1;
    private int scroll;
    private long deleteArmedUntil;
    private boolean closed;
    private int nextTexture;
    private @Nullable Button deleteButton;

    public ScreenshotsScreen(@Nullable Screen parent) {
        super(Component.literal("Screenshots"));
        this.parent = parent;
    }

    public int count() {
        return files.size();
    }

    private Path folder() {
        return this.minecraft.gameDirectory.toPath().resolve("screenshots");
    }

    private static long modified(Path file) {
        try {
            return Files.getLastModifiedTime(file).toMillis();
        } catch (IOException e) {
            return 0;
        }
    }

    private void scan() {
        try (Stream<Path> list = Files.list(folder())) {
            files = list.filter(file -> file.getFileName().toString().endsWith(".png"))
                    .sorted(Comparator.comparingLong(ScreenshotsScreen::modified).reversed())
                    .toList();
        } catch (IOException e) {
            files = List.of();
        }
    }

    @Override
    protected void init() {
        closed = false;
        scan();
        if (viewing >= files.size()) {
            viewing = files.size() - 1;
        }
        deleteButton = null;
        if (viewing < 0) {
            button("Open folder", this.width - 96, 6, 84, this::openFolder);
            return;
        }
        int y = this.height - 26;
        int x = this.width / 2 - 134;
        button("Back", x, y, 64, () -> view(-1));
        button("Open", x + 68, y, 64, () -> Blaze3D.openPath(files.get(viewing)));
        button("Folder", x + 136, y, 64, this::openFolder);
        deleteButton = button("Delete", x + 204, y, 64, this::delete);
    }

    private void openFolder() {
        try {
            Files.createDirectories(folder());
        } catch (IOException e) {
            ModInfo.LOGGER.warn("Could not create {}: {}", folder(), e.getMessage());
        }
        Blaze3D.openPath(folder());
    }

    private Button button(String label, int x, int y, int width, Runnable action) {
        return this.addRenderableWidget(Button.builder(Component.literal(label), pressed -> action.run())
                .bounds(x, y, width, 20)
                .build());
    }

    private void view(int index) {
        viewing = index < 0 || files.isEmpty() ? -1 : Math.min(index, files.size() - 1);
        deleteArmedUntil = 0;
        this.rebuildWidgets();
    }

    private void delete() {
        if (System.currentTimeMillis() > deleteArmedUntil) {
            deleteArmedUntil = System.currentTimeMillis() + 3000;
            return;
        }
        try {
            Files.deleteIfExists(files.get(viewing));
        } catch (IOException e) {
            ModInfo.LOGGER.warn("Could not delete {}: {}", files.get(viewing), e.getMessage());
        }
        scan();
        view(viewing);
    }

    /** Reads the file off the render thread, scaled down to at most the given width. */
    private Picture picture(Map<Path, Picture> cache, Path file, int maxWidth) {
        Picture known = cache.get(file);
        if (known != null) {
            return known;
        }
        Picture picture = new Picture();
        cache.put(file, picture);
        Identifier id = Identifier.fromNamespaceAndPath("m0-dev-tools",
                "screenshot/" + System.identityHashCode(this) + "_" + nextTexture++);
        Util.ioPool().execute(() -> {
            try (InputStream in = Files.newInputStream(file)) {
                NativeImage image = NativeImage.read(in);
                if (image.getWidth() > maxWidth) {
                    NativeImage small = new NativeImage(maxWidth,
                            Math.max(1, image.getHeight() * maxWidth / image.getWidth()), false);
                    image.resizeSubRectTo(0, 0, image.getWidth(), image.getHeight(), small);
                    image.close();
                    image = small;
                }
                NativeImage loaded = image;
                this.minecraft.execute(() -> {
                    if (closed) {
                        loaded.close();
                        return;
                    }
                    picture.width = loaded.getWidth();
                    picture.height = loaded.getHeight();
                    this.minecraft.getTextureManager().register(id, new DynamicTexture(id::toString, loaded));
                    picture.texture = id;
                });
            } catch (IOException e) {
                ModInfo.LOGGER.warn("Could not read {}: {}", file, e.getMessage());
            }
        });
        return picture;
    }

    private void draw(GuiGraphicsExtractor context, Picture picture, int x, int y, int width, int height) {
        if (picture.texture == null) {
            context.fill(x, y, x + width, y + height, Theme.SURFACE_PRESSED);
            return;
        }
        double scale = Math.min(width / (double) picture.width, height / (double) picture.height);
        int w = (int) (picture.width * scale);
        int h = (int) (picture.height * scale);
        context.blit(RenderPipelines.GUI_TEXTURED, picture.texture, x + (width - w) / 2, y + (height - h) / 2,
                0, 0, w, h, picture.width, picture.height, picture.width, picture.height);
    }

    private int columns() {
        return Math.max(1, (this.width - 24 + GAP) / (THUMB_W + GAP));
    }

    private int rows() {
        return Math.max(1, (this.height - TOP - 12 + GAP) / (THUMB_H + GAP));
    }

    private int gridLeft() {
        return (this.width - columns() * (THUMB_W + GAP) + GAP) / 2;
    }

    private int indexAt(double mouseX, double mouseY) {
        int column = (int) Math.floor((mouseX - gridLeft()) / (THUMB_W + GAP));
        int row = (int) Math.floor((mouseY - TOP) / (THUMB_H + GAP));
        if (column < 0 || column >= columns() || row < 0 || row >= rows()) {
            return -1;
        }
        int index = (scroll + row) * columns() + column;
        return index < files.size() ? index : -1;
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor context, int mouseX, int mouseY, float delta) {
        context.fill(0, 0, this.width, this.height, Theme.SCRIM);
        if (viewing >= 0) {
            Path file = files.get(viewing);
            String title = file.getFileName() + " · " + DATE.format(Instant.ofEpochMilli(modified(file)))
                    + " · " + (viewing + 1) + " of " + files.size() + " (← →)";
            context.text(this.font, ThemeDraw.fit(this.font, title, this.width - 24), 12, 10, Theme.TEXT, false);
            draw(context, picture(full, file, 1920), 12, 24, this.width - 24, this.height - 56);
            if (deleteButton != null) {
                deleteButton.setMessage(Component.literal(
                        System.currentTimeMillis() < deleteArmedUntil ? "Sure?" : "Delete"));
            }
        } else {
            context.text(this.font, "Screenshots · " + files.size(), 12, 12, Theme.TEXT, false);
            if (files.isEmpty()) {
                context.text(this.font, "No screenshots yet. Press F2 in the world to take one.", 12, TOP + 8,
                        Theme.TEXT_MUTED, false);
            }
            scroll = Math.clamp(scroll, 0, Math.max(0, (files.size() + columns() - 1) / columns() - rows()));
            int hover = indexAt(mouseX, mouseY);
            for (int i = scroll * columns(); i < files.size() && i < (scroll + rows()) * columns(); i++) {
                int x = gridLeft() + i % columns() * (THUMB_W + GAP);
                int y = TOP + (i / columns() - scroll) * (THUMB_H + GAP);
                if (i == hover) {
                    context.fill(x - 2, y - 2, x + THUMB_W + 2, y + THUMB_H + 2, Theme.ACCENT);
                }
                draw(context, picture(thumbnails, files.get(i), THUMB_W * 2), x, y, THUMB_W, THUMB_H);
            }
        }
        super.extractRenderState(context, mouseX, mouseY, delta);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent click, boolean doubled) {
        if (super.mouseClicked(click, doubled)) {
            return true;
        }
        int index = viewing < 0 ? indexAt(click.x(), click.y()) : -1;
        if (index >= 0 && click.button() == InputConstants.MOUSE_BUTTON_LEFT) {
            view(index);
            return true;
        }
        return false;
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double horizontal, double vertical) {
        if (viewing >= 0) {
            view(Math.max(0, viewing - (int) Math.signum(vertical)));
        } else {
            scroll -= (int) Math.signum(vertical);
        }
        return true;
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (viewing >= 0) {
            if (event.input() == InputConstants.KEY_LEFT || event.input() == InputConstants.KEY_RIGHT) {
                view(Math.max(0, viewing + (event.input() == InputConstants.KEY_LEFT ? -1 : 1)));
                return true;
            }
            if (event.input() == InputConstants.KEY_ESCAPE) {
                view(-1);
                return true;
            }
        }
        return super.keyPressed(event);
    }

    @Override
    public void removed() {
        closed = true;
        Stream.concat(thumbnails.values().stream(), full.values().stream())
                .filter(picture -> picture.texture != null)
                .forEach(picture -> this.minecraft.getTextureManager().release(picture.texture));
        thumbnails.clear();
        full.clear();
        super.removed();
    }

    @Override
    public void onClose() {
        this.minecraft.gui.setScreen(parent);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
