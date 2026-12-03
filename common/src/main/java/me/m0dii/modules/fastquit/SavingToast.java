package me.m0dii.modules.fastquit;

import me.m0dii.gui.theme.Theme;
import me.m0dii.gui.theme.ThemeDraw;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.toasts.Toast;
import net.minecraft.client.gui.components.toasts.ToastManager;

import java.util.Locale;

/**
 * Stays on screen (title screen included) while a world you left is still saving, with the time so far and a moving
 * bar, then says it is saved. It is how the quit shows that the world is not lost although the game moved on.
 */
final class SavingToast implements Toast {
    private static final int WIDTH = 168;
    private static final int HEIGHT = 32;
    private static final long LINGER_MS = 2500;

    private final Object token;
    private final String name;
    private final long startNanos = System.nanoTime();
    private volatile boolean done;
    private volatile long doneAtNanos;
    private volatile double seconds;

    SavingToast(Object token, String name) {
        this.token = token;
        this.name = name;
    }

    void finish(double seconds) {
        this.seconds = seconds;
        this.doneAtNanos = System.nanoTime();
        this.done = true;
    }

    @Override
    public Visibility getWantedVisibility() {
        return this.done && (System.nanoTime() - this.doneAtNanos) / 1_000_000L > LINGER_MS ? Visibility.HIDE : Visibility.SHOW;
    }

    @Override
    public void update(ToastManager manager, long visibleMillis) {
    }

    @Override
    public Object getToken() {
        return this.token;
    }

    @Override
    public int width() {
        return WIDTH;
    }

    @Override
    public int height() {
        return HEIGHT;
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, Font font, long visibleMillis) {
        ThemeDraw.box(graphics, 0, 0, WIDTH, HEIGHT, Theme.SURFACE);
        ThemeDraw.outline(graphics, 0, 0, WIDTH, HEIGHT, this.done ? 0xFF3FB950 : Theme.BORDER_STRONG);
        String title = this.done ? "World saved" : "Saving world…";
        graphics.text(font, title, 7, 6, Theme.TEXT, false);
        double elapsed = this.done ? this.seconds : (System.nanoTime() - this.startNanos) / 1.0E9;
        String detail = ThemeDraw.fit(font, "\"" + this.name + "\"  ·  " + String.format(Locale.ROOT, "%.1fs", elapsed), WIDTH - 14);
        graphics.text(font, detail, 7, 16, Theme.TEXT_MUTED, false);

        int barX = 7;
        int barY = HEIGHT - 6;
        int barW = WIDTH - 14;
        graphics.fill(barX, barY, barX + barW, barY + 2, Theme.DIVIDER);
        if (this.done) {
            graphics.fill(barX, barY, barX + barW, barY + 2, 0xFF3FB950);
        } else {
            // The server does not report its progress, so a block sweeps along the bar while it works.
            int block = barW / 4;
            double phase = (System.nanoTime() - this.startNanos) / 1.0E9 * 0.9 % 2.0;
            double t = phase < 1.0 ? phase : 2.0 - phase;
            int from = barX + (int) ((barW - block) * t);
            graphics.fill(from, barY, from + block, barY + 2, Theme.ACCENT);
        }
    }
}
