package me.m0dii.platform.event;

import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;

/** Input on any open screen, observed before the screen itself handles it. */
public final class ScreenInputEvents {
    public static final Event<AllowMouseClick> ALLOW_MOUSE_CLICK = new Event<>();
    public static final Event<BeforeMouseRelease> BEFORE_MOUSE_RELEASE = new Event<>();
    public static final Event<AllowMouseScroll> ALLOW_MOUSE_SCROLL = new Event<>();
    public static final Event<AllowKeyPress> ALLOW_KEY_PRESS = new Event<>();

    private ScreenInputEvents() {
    }

    public static boolean fireMouseClick(Screen screen, MouseButtonEvent event) {
        for (AllowMouseClick listener : ALLOW_MOUSE_CLICK.listeners()) {
            if (!listener.allowMouseClick(screen, event)) {
                return false;
            }
        }
        return true;
    }

    public static void fireMouseRelease(Screen screen, MouseButtonEvent event) {
        for (BeforeMouseRelease listener : BEFORE_MOUSE_RELEASE.listeners()) {
            listener.beforeMouseRelease(screen, event);
        }
    }

    public static boolean fireMouseScroll(Screen screen, double mouseX, double mouseY, double horizontal, double vertical) {
        for (AllowMouseScroll listener : ALLOW_MOUSE_SCROLL.listeners()) {
            if (!listener.allowMouseScroll(screen, mouseX, mouseY, horizontal, vertical)) {
                return false;
            }
        }
        return true;
    }

    public static boolean fireKeyPress(Screen screen, KeyEvent event) {
        for (AllowKeyPress listener : ALLOW_KEY_PRESS.listeners()) {
            if (!listener.allowKeyPress(screen, event)) {
                return false;
            }
        }
        return true;
    }

    @FunctionalInterface
    public interface AllowMouseClick {
        boolean allowMouseClick(Screen screen, MouseButtonEvent event);
    }

    @FunctionalInterface
    public interface BeforeMouseRelease {
        void beforeMouseRelease(Screen screen, MouseButtonEvent event);
    }

    @FunctionalInterface
    public interface AllowMouseScroll {
        boolean allowMouseScroll(Screen screen, double mouseX, double mouseY, double horizontal, double vertical);
    }

    @FunctionalInterface
    public interface AllowKeyPress {
        boolean allowKeyPress(Screen screen, KeyEvent event);
    }
}
