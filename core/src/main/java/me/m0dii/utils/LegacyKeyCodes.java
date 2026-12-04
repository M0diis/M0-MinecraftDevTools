package me.m0dii.utils;

import java.util.HashMap;
import java.util.Map;

/**
 * Converts GLFW key codes (Minecraft 1.21.x and earlier) to the SDL scancodes Minecraft uses since 26.x.
 * Configs written by older versions of the mod store raw GLFW codes and must be translated once on load.
 * The scancodes are written out as numbers so this class needs no game classes; LegacyKeyCodesTest in the game-bound
 * layer checks them against the game's own key constants.
 */
public final class LegacyKeyCodes {
    private static final Map<Integer, Integer> GLFW_TO_SCANCODE = new HashMap<>();

    /** GLFW code, SDL scancode, GLFW code, SDL scancode, ... */
    private static final int[] TABLE = {
            32, 44, 39, 52, 44, 54, 45, 45, 46, 55, 47, 56, 48, 39, 49, 30,
            50, 31, 51, 32, 52, 33, 53, 34, 54, 35, 55, 36, 56, 37, 57, 38,
            59, 51, 61, 46, 65, 4, 66, 5, 67, 6, 68, 7, 69, 8, 70, 9,
            71, 10, 72, 11, 73, 12, 74, 13, 75, 14, 76, 15, 77, 16, 78, 17,
            79, 18, 80, 19, 81, 20, 82, 21, 83, 22, 84, 23, 85, 24, 86, 25,
            87, 26, 88, 27, 89, 28, 90, 29, 91, 47, 92, 49, 93, 48, 96, 53,
            161, 100, 256, 41, 257, 40, 258, 43, 259, 42, 260, 73, 261, 76, 262, 79,
            263, 80, 264, 81, 265, 82, 266, 75, 267, 78, 268, 74, 269, 77, 280, 57,
            281, 71, 282, 83, 283, 70, 284, 72, 290, 58, 291, 59, 292, 60, 293, 61,
            294, 62, 295, 63, 296, 64, 297, 65, 298, 66, 299, 67, 300, 68, 301, 69,
            302, 104, 303, 105, 304, 106, 305, 107, 306, 108, 307, 109, 308, 110, 309, 111,
            310, 112, 311, 113, 312, 114, 313, 115, 320, 98, 321, 89, 322, 90, 323, 91,
            324, 92, 325, 93, 326, 94, 327, 95, 328, 96, 329, 97, 330, 99, 331, 84,
            332, 85, 333, 86, 334, 87, 335, 88, 336, 103, 340, 225, 341, 224, 342, 226,
            343, 227, 344, 229, 345, 228, 346, 230, 347, 231, 348, 101,
    };

    static {
        for (int i = 0; i < TABLE.length; i += 2) {
            GLFW_TO_SCANCODE.put(TABLE[i], TABLE[i + 1]);
        }
    }

    private LegacyKeyCodes() {
    }

    /**
     * @return the SDL scancode for a GLFW key code, or -1 (unbound) when the key has no equivalent.
     * Negative input (already unbound) is returned unchanged.
     */
    public static int fromGlfw(int glfwKeyCode) {
        if (glfwKeyCode < 0) {
            return glfwKeyCode;
        }
        return GLFW_TO_SCANCODE.getOrDefault(glfwKeyCode, -1);
    }
}
