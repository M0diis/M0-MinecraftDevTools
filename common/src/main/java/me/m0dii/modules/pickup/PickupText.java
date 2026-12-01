package me.m0dii.modules.pickup;

/** The wording and timing of a pickup row. */
final class PickupText {
    private static final int SLIDE_IN_MS = 200;
    private static final int LEAVE_MS = 600;

    private PickupText() {
    }

    /**
     * @param name  empty to leave the name out
     * @param total how many are in the inventory, or a negative number to leave it out
     */
    static String line(String name, int amount, int total, boolean showCount, boolean countAfterName) {
        StringBuilder line = new StringBuilder();
        if (showCount && !countAfterName) {
            line.append('+').append(amount);
        }
        if (!name.isEmpty()) {
            line.append(line.isEmpty() ? "" : " ").append(name);
        }
        if (showCount && countAfterName) {
            line.append(line.isEmpty() ? "x" : " x").append(amount);
        }
        if (total >= 0) {
            line.append(line.isEmpty() ? "(" : " (").append(total).append(')');
        }
        return line.toString();
    }

    /** From 0 (gone) to 1 (fully shown): rises when a row appears and falls before it expires. */
    static float visibility(long sinceCreated, long sinceUpdated, int durationMs) {
        float arriving = Math.clamp(sinceCreated / (float) SLIDE_IN_MS, 0.0f, 1.0f);
        int leave = Math.min(LEAVE_MS, durationMs / 2);
        float leaving = Math.clamp((durationMs - sinceUpdated) / (float) leave, 0.0f, 1.0f);
        return Math.min(arriving, leaving);
    }
}
