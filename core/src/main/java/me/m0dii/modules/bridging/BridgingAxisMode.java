package me.m0dii.modules.bridging;

public enum BridgingAxisMode {
    HORIZONTAL,
    VERTICAL,
    BOTH;

    /** Whether a face on a horizontal axis (otherwise a vertical one) is allowed. */
    public boolean supports(boolean horizontalAxis) {
        return switch (this) {
            case HORIZONTAL -> horizontalAxis;
            case VERTICAL -> !horizontalAxis;
            case BOTH -> true;
        };
    }

    public BridgingAxisMode next() {
        BridgingAxisMode[] values = values();
        return values[(ordinal() + 1) % values.length];
    }
}
