package me.m0dii.gui.theme;

import me.m0dii.utils.ModConfig;

import java.util.HashMap;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.function.LongSupplier;

/**
 * Values that glide to where they should be instead of jumping: hover tints, switch knobs, scroll positions. Ask for
 * the current value every frame with the value it is heading to. Keys are held weakly, so closed screens let go.
 */
public final class Motion {
    /** How quickly things move: the time to cover about two thirds of the way, in seconds. */
    public static final float FAST = 0.05f;
    public static final float SMOOTH = 0.07f;

    private static final class State {
        private float value;
        private long at;
    }

    private static final Map<Object, Map<Object, State>> STATES = new WeakHashMap<>();
    static LongSupplier clock = System::nanoTime;

    private Motion() {
    }

    private static final Object WHOLE = new Object();

    /** The value for {@code key} on its way to {@code target}; a new key starts there. */
    public static float to(Object key, float target, float seconds) {
        return to(key, WHOLE, target, seconds);
    }

    /**
     * The same for one of several things that belong to one owner, such as a row of a list. The owner is held weakly;
     * {@code part} is compared by value and must not refer back to the owner.
     */
    public static float to(Object owner, Object part, float target, float seconds) {
        long now = clock.getAsLong();
        Map<Object, State> parts = STATES.computeIfAbsent(owner, k -> new HashMap<>());
        State state = parts.get(part);
        if (state == null) {
            state = new State();
            state.value = target;
            parts.put(part, state);
        }
        float elapsed = Math.max(0, now - state.at) / 1_000_000_000f;
        state.at = now;
        // Something not drawn for a while is shown as it is now; it has no motion left to finish.
        if (!ModConfig.uiAnimations || elapsed > 0.25f) {
            state.value = target;
        } else {
            state.value += (target - state.value) * (1 - (float) Math.exp(-elapsed / seconds));
            if (Math.abs(target - state.value) < 0.01f) {
                state.value = target;
            }
        }
        return state.value;
    }

    /** 0 to 1 over {@code seconds} from the first time {@code key} is asked about, slowing towards the end. */
    public static float enter(Object key, float seconds) {
        if (!ModConfig.uiAnimations) {
            return 1;
        }
        long now = clock.getAsLong();
        long start = STARTED.computeIfAbsent(key, k -> now);
        float left = 1 - Math.clamp((now - start) / (seconds * 1_000_000_000f), 0, 1);
        return 1 - left * left * left;
    }

    private static final class Appearance {
        private long start;
        private long seen;
    }

    private static final Map<Object, Map<Object, Appearance>> APPEARED = new WeakHashMap<>();

    /**
     * 0 to 1 each time something comes into view: a tab, a popup, a page. Ask every frame it is drawn; after a moment
     * of not being drawn it appears afresh.
     */
    public static float appear(Object owner, Object part, float seconds) {
        if (!ModConfig.uiAnimations) {
            return 1;
        }
        long now = clock.getAsLong();
        Appearance state = APPEARED.computeIfAbsent(owner, k -> new HashMap<>()).computeIfAbsent(part, k -> {
            Appearance fresh = new Appearance();
            fresh.start = now;
            fresh.seen = now;
            return fresh;
        });
        if (now - state.seen > 250_000_000L) {
            state.start = now;
        }
        state.seen = now;
        float left = 1 - Math.clamp((now - state.start) / (seconds * 1_000_000_000f), 0, 1);
        return 1 - left * left * left;
    }

    private static final Map<Object, Long> STARTED = new WeakHashMap<>();
}
