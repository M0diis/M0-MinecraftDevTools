package me.m0dii.gui.theme;

/**
 * Design tokens for the mod's flat, dark UI. Colors are ARGB.
 */
public final class Theme {
    // Surfaces, darkest to lightest.
    public static final int SCRIM = 0xE608090F;
    public static final int SIDEBAR = 0xFF0E1118;
    public static final int SURFACE = 0xFF141822;
    public static final int SURFACE_RAISED = 0xFF1A1F2C;
    public static final int SURFACE_HOVER = 0xFF232A3B;
    public static final int SURFACE_PRESSED = 0xFF2B3347;
    public static final int INPUT = 0xFF0C0F16;

    public static final int BORDER = 0xFF2A3246;
    public static final int BORDER_STRONG = 0xFF3E4864;
    public static final int DIVIDER = 0xFF222A3B;

    public static final int TEXT = 0xFFE7EAF0;
    public static final int TEXT_MUTED = 0xFF98A1B3;
    public static final int TEXT_DIM = 0xFF5F6879;

    public static int ACCENT = 0xFF4C8BF5;
    public static int ACCENT_HOVER = 0xFF6A9FF7;
    public static int ACCENT_PRESSED = 0xFF3B76DB;
    public static int ACCENT_SOFT = 0x334C8BF5;
    public static int ACCENT_TEXT = 0xFF9CC1FF;

    /** Opaque stand-in for ACCENT_SOFT where a fill must not show what is behind it. */
    public static int ACCENT_SOFT_SOLID = 0xFF1F2F52;
    /** Dark ink for text placed on a solid accent fill. */
    public static int ON_ACCENT = 0xFF0B1226;
    /** Faint light line along the top inner edge of raised faces. */
    public static final int HIGHLIGHT = 0x14FFFFFF;

    public static final int DANGER = 0xFFE5534B;
    public static final int DANGER_SOFT = 0x33E5534B;
    public static final int SUCCESS = 0xFF3FB950;
    public static final int WARNING = 0xFFD29922;

    public static final int SWITCH_OFF = 0xFF3A4250;
    public static final int KNOB = 0xFFF2F4F8;

    // Spacing scale (GUI pixels).
    public static final int GAP_XS = 2;
    public static final int GAP_S = 4;
    public static final int GAP_M = 8;
    public static final int GAP_L = 12;
    public static final int GAP_XL = 16;

    public static final int CONTROL_H = 18;
    public static final int ROW_H = 20;

    /** A choice of accent: its name, then accent, hover, pressed, text, soft solid and ink colours. */
    private record Accent(String name, int main, int hover, int pressed, int text, int softSolid, int ink) {
    }

    private static final Accent[] ACCENTS = {
            new Accent("Blue", 0xFF4C8BF5, 0xFF6A9FF7, 0xFF3B76DB, 0xFF9CC1FF, 0xFF1F2F52, 0xFF0B1226),
            new Accent("Teal", 0xFF2BB7A8, 0xFF45CDBE, 0xFF22998C, 0xFF8FE6DC, 0xFF163B3C, 0xFF04201D),
            new Accent("Green", 0xFF55B85A, 0xFF70CC74, 0xFF449A49, 0xFFAEE6B0, 0xFF1C3A25, 0xFF07200A),
            new Accent("Violet", 0xFF9B7BF7, 0xFFB095FA, 0xFF8162DB, 0xFFCDBBFF, 0xFF2D2652, 0xFF160E2E),
            new Accent("Rose", 0xFFEC6A9C, 0xFFF286B0, 0xFFCE5585, 0xFFFFB8D2, 0xFF45223A, 0xFF2A0716),
            new Accent("Amber", 0xFFE5A23B, 0xFFEFB556, 0xFFC4872B, 0xFFFFD590, 0xFF42321C, 0xFF251700)
    };

    public static final int ACCENT_COUNT = ACCENTS.length;

    public static String accentName(int index) {
        return ACCENTS[Math.clamp(index, 0, ACCENTS.length - 1)].name();
    }

    /** Switches every accent colour to one of the presets; cheap enough to call each frame. */
    public static void useAccent(int index) {
        Accent accent = ACCENTS[Math.clamp(index, 0, ACCENTS.length - 1)];
        if (ACCENT != accent.main()) {
            ACCENT = accent.main();
            ACCENT_HOVER = accent.hover();
            ACCENT_PRESSED = accent.pressed();
            ACCENT_TEXT = accent.text();
            ACCENT_SOFT = accent.main() & 0xFFFFFF | 0x33000000;
            ACCENT_SOFT_SOLID = accent.softSolid();
            ON_ACCENT = accent.ink();
        }
    }

    private Theme() {
    }
}
