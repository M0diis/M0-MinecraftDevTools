package me.m0dii.modules.macros.gui.inspector;

import me.m0dii.modules.macros.hud.MacroHudDataHandler;

import java.util.List;
import java.util.function.*;

/** One line of the element inspector. Rows are rebuilt every frame and read their values from the element. */
public sealed interface InspectorRow {

    /** Identifies a row across frames (focus, expanded colour picker, revert). */
    default String id() {
        return "";
    }

    record Heading(String title) implements InspectorRow {
    }

    /** Wrapped explanation text. */
    record Hint(String text) implements InspectorRow {
    }

    record Toggle(String id, String label, BooleanSupplier get, Consumer<Boolean> set) implements InspectorRow {
    }

    /**
     * A number: a slider when {@code slider} is set, otherwise minus and plus buttons around a value that can
     * also be typed.
     */
    record Number(String id, String label, DoubleSupplier get, DoubleConsumer set, double min, double max,
                  double step, int decimals, String suffix, boolean slider) implements InspectorRow {

        public double clampAndRound(double value) {
            double scale = Math.pow(10, decimals);
            return Math.clamp(Math.round(value * scale) / scale, min, max);
        }
    }

    /** One of a fixed set; shown as buttons side by side when they fit. */
    record Choice(String id, String label, List<String> options, IntSupplier get, IntConsumer set)
            implements InspectorRow {
    }

    record Anchor(String id, String label, Supplier<MacroHudDataHandler.Anchor> get,
                  Consumer<MacroHudDataHandler.Anchor> set) implements InspectorRow {
    }

    /** An ARGB colour with an expandable picker. */
    record Color(String id, String label, IntSupplier get, IntConsumer set) implements InspectorRow {
    }

    /**
     * @param lines       visible lines; 1 for a single line field
     * @param code        highlight as script
     * @param suggestions choices for what is typed so far; headings are written {@code [Like this]}, entries
     *                    {@code Group :: value}
     */
    record Text(String id, String label, Supplier<String> get, Consumer<String> set, int lines, boolean code,
                Function<String, List<String>> suggestions) implements InspectorRow {
    }

    record Action(String id, String label, Runnable run) implements InspectorRow {
    }
}
