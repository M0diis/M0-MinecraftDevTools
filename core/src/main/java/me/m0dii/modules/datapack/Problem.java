package me.m0dii.modules.datapack;

/** A diagnostic. Lines and columns are zero based; {@code file} may be null when it is not known. */
public record Problem(String file, int line, int column, String message, boolean warning) {
    public static Problem error(int line, int column, String message) {
        return new Problem(null, line, column, message, false);
    }

    public Problem in(String path) {
        return new Problem(path, line, column, message, warning);
    }
}
