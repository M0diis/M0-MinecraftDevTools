package me.m0dii.modules.debugdraw;

import java.util.List;

/** Ready-made colour sets for the selection outline. */
public final class SelectionStyle {

    /** Colours in the order of {@link DebugDrawManager.SelectionColorSlot}: pos1, pos2, connector, box, grid, shape. */
    public record Theme(String name, int[] colors) {
        public int color(DebugDrawManager.SelectionColorSlot slot) {
            return colors[slot.ordinal()];
        }
    }

    public static final List<Theme> THEMES = List.of(
            new Theme("Default", new int[]{0x59FF59, 0xFF5959, 0xFFFFFF, 0xFFF24D, 0x73FF73, 0x33FFAA}),
            new Theme("WE CUI", new int[]{0x33CC33, 0x3333CC, 0xCCCCCC, 0xCC3333, 0xCC4C4C, 0xCC3333}),
            new Theme("Ocean", new int[]{0x7CF0C8, 0xFFB86B, 0xCFE8FF, 0x4FC3F7, 0x2E7FB8, 0x80DEEA}),
            new Theme("Contrast", new int[]{0x00FF00, 0xFF00FF, 0xFFFFFF, 0xFFFF00, 0xFFFFFF, 0x00FFFF}),
            new Theme("CB safe", new int[]{0x0072B2, 0xE69F00, 0xFFFFFF, 0xF0E442, 0x56B4E9, 0xCC79A7}),
            new Theme("Mono", new int[]{0xFFFFFF, 0xBDBDBD, 0x9E9E9E, 0xFFFFFF, 0x757575, 0xE0E0E0}));

    private SelectionStyle() {
    }
}
