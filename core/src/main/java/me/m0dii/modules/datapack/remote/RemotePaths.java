package me.m0dii.modules.datapack.remote;

import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.regex.Pattern;

/** Rules for the file paths that cross the wire: relative, forward slashes, nothing that can climb out of a pack folder. */
public final class RemotePaths {
    public static final int MAX_PATH = 240;
    private static final Pattern SEGMENT = Pattern.compile("[A-Za-z0-9_.\\- +()\\[\\]#@,=']+");

    private RemotePaths() {
    }

    /** @return the path, or null when it must not be accepted */
    public static String clean(String path) {
        if (path == null || path.isEmpty() || path.length() > MAX_PATH || path.startsWith("/") || path.endsWith("/")
                || path.contains("\\") || path.contains(":")) {
            return null;
        }
        for (String segment : path.split("/", -1)) {
            if (segment.isEmpty() || segment.equals(".") || segment.equals("..") || segment.endsWith(".") || segment.endsWith(" ")
                    || !SEGMENT.matcher(segment).matches() || isReservedWindowsName(segment)) {
                return null;
            }
        }
        return path;
    }

    private static boolean isReservedWindowsName(String segment) {
        String base = segment.contains(".") ? segment.substring(0, segment.indexOf('.')) : segment;
        return base.toUpperCase(java.util.Locale.ROOT).matches("CON|PRN|AUX|NUL|COM[0-9]|LPT[0-9]");
    }

    /**
     * Resolves a wire path under {@code root}, refusing anything that is not plain files and folders: no escaping,
     * and no symbolic link anywhere between the root and the target.
     *
     * @throws java.io.IOException when the path is not acceptable
     */
    public static Path resolve(Path root, String path) throws java.io.IOException {
        String clean = clean(path);
        if (clean == null) {
            throw new java.io.IOException("Not an allowed path: " + path);
        }
        Path current = root;
        for (String segment : clean.split("/")) {
            current = current.resolve(segment);
            if (Files.isSymbolicLink(current)) {
                throw new java.io.IOException("Path goes through a symbolic link: " + path);
            }
        }
        if (!current.normalize().startsWith(root.normalize())) {
            throw new java.io.IOException("Path escapes the packs folder: " + path);
        }
        return current;
    }

    public static String sha1(byte[] data) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-1").digest(data));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
