package me.m0dii.modules.datapack;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.FileVisitResult;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/** File access for one world's {@code datapacks} folder. Nothing outside that folder can be read or written. */
public final class PackWorkspace {
    private static final long MAX_TEXT_BYTES = 2L * 1024 * 1024;
    private static final Pattern NAMESPACE = Pattern.compile("[a-z0-9_.-]+");

    private final Path root;

    private Runnable onChange = () -> {
    };

    /** Called after anything in the workspace was written, moved or deleted through this object. */
    public void onChange(Runnable listener) {
        this.onChange = listener == null ? () -> {
        } : listener;
    }

    private void changed() {
        onChange.run();
    }

    public PackWorkspace(Path root) {
        this.root = root.toAbsolutePath().normalize();
    }

    public Path root() {
        return root;
    }

    /** Folder packs only; zipped packs cannot be edited. */
    public List<Path> packs() throws IOException {
        if (!Files.isDirectory(root)) {
            return List.of();
        }
        try (Stream<Path> children = Files.list(root)) {
            return children.filter(p -> Files.isDirectory(p) && Files.isRegularFile(p.resolve("pack.mcmeta")))
                    .sorted(Comparator.comparing(p -> p.getFileName().toString().toLowerCase(java.util.Locale.ROOT)))
                    .toList();
        }
    }

    public static boolean validNamespace(String namespace) {
        return namespace != null && NAMESPACE.matcher(namespace).matches()
                && !namespace.equals(".") && !namespace.equals("..");
    }

    /** Creates {@code <root>/<name>} with a pack.mcmeta and an empty namespace folder. */
    private Path createPackImpl(String name, String namespace, String description, int format, int minorFormat) throws IOException {
        if (name == null || name.isBlank() || name.contains("/") || name.contains("\\") || name.startsWith(".")) {
            throw new IOException("Pick a folder name without slashes that does not start with a dot.");
        }
        if (!validNamespace(namespace)) {
            throw new IOException("A namespace may only use a-z, 0-9, _ . and -");
        }
        Path pack = resolve(root.resolve(name));
        if (Files.exists(pack)) {
            throw new IOException("\"" + name + "\" already exists.");
        }
        Files.createDirectories(pack.resolve("data").resolve(namespace).resolve("function"));
        write(pack.resolve("pack.mcmeta"), PackTemplates.packMeta(description, format, minorFormat));
        return pack;
    }

    public String read(Path file) throws IOException {
        Path safe = resolve(file);
        if (Files.size(safe) > MAX_TEXT_BYTES) {
            throw new IOException("File is too large for the editor (over 2 MB).");
        }
        return Files.readString(safe, StandardCharsets.UTF_8).replace("\r\n", "\n");
    }

    private static final long MAX_BINARY_BYTES = 16L * 1024 * 1024;

    public byte[] readBytes(Path file) throws IOException {
        Path safe = resolve(file);
        if (Files.size(safe) > MAX_BINARY_BYTES) {
            throw new IOException("File is too large for the editor (over 16 MB).");
        }
        return Files.readAllBytes(safe);
    }

    private void writeBytesImpl(Path file, byte[] data) throws IOException {
        Path safe = resolve(file);
        Files.createDirectories(safe.getParent());
        Path temp = Files.createTempFile(safe.getParent(), ".m0ide", ".tmp");
        try {
            Files.write(temp, data);
            Files.move(temp, safe, StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(temp);
        }
    }

    /** Creates {@code <root>/<name>} as a resource pack: a pack.mcmeta and an empty namespace under {@code assets}. */
    private Path createResourcePackImpl(String name, String namespace, String description, int format, int minorFormat) throws IOException {
        if (name == null || name.isBlank() || name.contains("/") || name.contains("\\") || name.startsWith(".")) {
            throw new IOException("Pick a folder name without slashes that does not start with a dot.");
        }
        if (!validNamespace(namespace)) {
            throw new IOException("A namespace may only use a-z, 0-9, _ . and -");
        }
        Path pack = resolve(root.resolve(name));
        if (Files.exists(pack)) {
            throw new IOException("\"" + name + "\" already exists.");
        }
        Files.createDirectories(pack.resolve("assets").resolve(namespace).resolve("textures"));
        write(pack.resolve("pack.mcmeta"), PackTemplates.packMeta(description, format, minorFormat));
        return pack;
    }

    private void writeImpl(Path file, String text) throws IOException {
        Path safe = resolve(file);
        Files.createDirectories(safe.getParent());
        Path temp = Files.createTempFile(safe.getParent(), ".m0ide", ".tmp");
        try {
            Files.writeString(temp, text, StandardCharsets.UTF_8);
            Files.move(temp, safe, StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(temp);
        }
    }

    /**
     * Writes a template's files into a pack. Existing files are left alone, except tag files, whose values are
     * merged so that a second tick function is added next to the first.
     *
     * @return the files that were created or changed
     */
    private List<Path> applyImpl(Path pack, Map<String, String> files) throws IOException {
        List<Path> changed = new java.util.ArrayList<>();
        for (Map.Entry<String, String> entry : files.entrySet()) {
            Path target = resolve(pack.resolve(entry.getKey()));
            if (!Files.exists(target) && entry.getValue().startsWith(PackTemplates.BINARY)) {
                writeBytes(target, java.util.Base64.getDecoder().decode(entry.getValue().substring(PackTemplates.BINARY.length())));
                changed.add(target);
            } else if (!Files.exists(target)) {
                write(target, entry.getValue());
                changed.add(target);
            } else if (entry.getKey().contains("/tags/")) {
                String merged = PackTemplates.mergeTag(read(target), entry.getValue());
                write(target, merged);
                changed.add(target);
            } else if (entry.getKey().contains("/lang/")) {
                write(target, PackTemplates.mergeLang(read(target), entry.getValue()));
                changed.add(target);
            }
        }
        return changed;
    }

    private Path renameImpl(Path file, String newName) throws IOException {
        if (newName == null || newName.isBlank() || newName.contains("/") || newName.contains("\\")) {
            throw new IOException("Names cannot be empty or contain slashes.");
        }
        Path from = resolve(file);
        Path to = resolve(from.resolveSibling(newName));
        if (from.getFileName().toString().equalsIgnoreCase(newName) && Files.exists(to) && Files.isSameFile(from, to)) {
            // Only the case changes on a case-insensitive disk, where a direct move does nothing.
            Path between = Files.createTempDirectory(from.getParent(), ".rename");
            try {
                Path parked = Files.move(from, between.resolve(newName));
                try {
                    return Files.move(parked, to);
                } catch (IOException e) {
                    Files.move(parked, from);
                    throw e;
                }
            } finally {
                Files.deleteIfExists(between);
            }
        }
        if (Files.exists(to)) {
            throw new IOException(newName + " already exists.");
        }
        return Files.move(from, to);
    }

    /** True for symbolic links and for Windows junctions, which Java reports as folders of kind "other". */
    private static boolean isLink(Path path) {
        try {
            BasicFileAttributes attrs = Files.readAttributes(path, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
            return isLink(attrs);
        } catch (IOException e) {
            return false;
        }
    }

    private static boolean isLink(BasicFileAttributes attrs) {
        return attrs.isSymbolicLink() || attrs.isDirectory() && attrs.isOther();
    }

    /** Deletes a file or folder. Symbolic links and junctions are removed, never followed. */
    private void deleteImpl(Path file) throws IOException {
        Path safe = resolve(file);
        if (safe.equals(root)) {
            throw new IOException("Refusing to delete the packs folder.");
        }
        Files.walkFileTree(safe, new SimpleFileVisitor<>() {
            @Override
            public FileVisitResult preVisitDirectory(Path dir, BasicFileAttributes attrs) throws IOException {
                if (isLink(attrs)) {
                    Files.delete(dir);
                    return FileVisitResult.SKIP_SUBTREE;
                }
                return FileVisitResult.CONTINUE;
            }

            @Override
            public FileVisitResult visitFile(Path path, BasicFileAttributes attrs) throws IOException {
                Files.delete(path);
                return FileVisitResult.CONTINUE;
            }

            @Override
            public FileVisitResult postVisitDirectory(Path dir, IOException failure) throws IOException {
                if (failure != null) {
                    throw failure;
                }
                Files.delete(dir);
                return FileVisitResult.CONTINUE;
            }
        });
    }

    /** Moves a file or folder into another folder of the workspace; fails rather than overwrite. */
    private Path moveImpl(Path file, Path folder) throws IOException {
        Path from = resolve(file);
        Path target = resolve(folder);
        if (!Files.isDirectory(target)) {
            throw new IOException(target.getFileName() + " is not a folder.");
        }
        if (target.startsWith(from)) {
            throw new IOException("A folder cannot go inside itself.");
        }
        Path to = resolve(target.resolve(from.getFileName().toString()));
        if (Files.exists(to)) {
            throw new IOException(to.getFileName() + " already exists there.");
        }
        return Files.move(from, to);
    }

    /** Copies a file or folder next to itself (or into {@code folder}) under a free name such as {@code a copy.json}. */
    private Path copyImpl(Path file, Path folder) throws IOException {
        Path from = resolve(file);
        Path target = resolve(folder);
        String name = from.getFileName().toString();
        int dot = name.lastIndexOf('.');
        String stem = dot > 0 && Files.isRegularFile(from) ? name.substring(0, dot) : name;
        String ext = dot > 0 && Files.isRegularFile(from) ? name.substring(dot) : "";
        Path to = target.resolve(name);
        for (int i = 1; Files.exists(to); i++) {
            to = target.resolve(stem + (i == 1 ? "_copy" : "_copy" + i) + ext);
        }
        to = resolve(to);
        copyTree(from, to);
        return to;
    }

    /** Copies a file or folder from anywhere on disk into a folder of the workspace; fails rather than overwrite. */
    private Path importFromImpl(Path outside, Path folder) throws IOException {
        Path target = resolve(folder);
        Path to = resolve(target.resolve(outside.getFileName().toString()));
        if (Files.exists(to)) {
            throw new IOException(to.getFileName() + " already exists there.");
        }
        copyTree(outside, to);
        return to;
    }

    /** Takes a file or folder out of the workspace to a temporary place so it can be brought back; returns where it went. */
    private Path trashImpl(Path file) throws IOException {
        Path safe = resolve(file);
        if (safe.equals(root)) {
            throw new IOException("Refusing to delete the packs folder.");
        }
        Path holder = Files.createTempDirectory("m0-trash");
        Path kept = holder.resolve(safe.getFileName().toString());
        if (!isLink(safe)) {
            copyTree(safe, kept);
        }
        delete(safe);
        return kept;
    }

    /** Puts something taken by {@link #trash} back where it was. */
    private void restoreImpl(Path trashed, Path original) throws IOException {
        Path to = resolve(original);
        if (Files.exists(to)) {
            throw new IOException(to.getFileName() + " exists again, so the old one was not brought back.");
        }
        if (!Files.exists(trashed)) {
            throw new IOException(to.getFileName() + " was a link. Only the link was removed: its files are still where it pointed, "
                    + "so link it again.");
        }
        Files.createDirectories(to.getParent());
        copyTree(trashed, to);
        try (Stream<Path> walk = Files.walk(trashed)) {
            for (Path path : walk.sorted(Comparator.reverseOrder()).toList()) {
                Files.delete(path);
            }
        }
        Files.deleteIfExists(trashed.getParent());
    }

    /** Copies what a file, folder or link holds; links further down are left out. */
    private static void copyTree(Path source, Path to) throws IOException {
        Path from = isLink(source) ? source.toRealPath() : source;
        Files.walkFileTree(from, new SimpleFileVisitor<>() {
            @Override
            public FileVisitResult preVisitDirectory(Path dir, BasicFileAttributes attrs) throws IOException {
                if (!dir.equals(from) && isLink(attrs)) {
                    return FileVisitResult.SKIP_SUBTREE;
                }
                Files.createDirectories(to.resolve(from.relativize(dir).toString()));
                return FileVisitResult.CONTINUE;
            }

            @Override
            public FileVisitResult visitFile(Path path, BasicFileAttributes attrs) throws IOException {
                if (!attrs.isSymbolicLink()) {
                    Path target = path.equals(from) ? to : to.resolve(from.relativize(path).toString());
                    Files.createDirectories(target.getParent());
                    Files.copy(path, target);
                }
                return FileVisitResult.CONTINUE;
            }
        });
    }

    /** Normalises a path and checks that it stays inside the workspace, also after following links. */
    public Path resolve(Path file) throws IOException {
        Path path = (file.isAbsolute() ? file : root.resolve(file)).toAbsolutePath().normalize();
        if (!path.startsWith(root)) {
            throw new IOException("Path is outside the packs folder.");
        }
        // A pack folder may itself be a link (a common way to keep packs in a git checkout); links below it may not.
        Path relative = root.relativize(path);
        Path current = root;
        for (int i = 0; i < relative.getNameCount(); i++) {
            current = current.resolve(relative.getName(i));
            if (i > 0 && isLink(current)) {
                throw new IOException("Path goes through a symbolic link.");
            }
        }
        return path;
    }

    /** {@code data/<ns>/function/a/b.mcfunction} becomes {@code ns:a/b}; null for files that have no id. */
    public static String resourceId(Path pack, Path file) {
        Path relative = pack.toAbsolutePath().normalize().relativize(file.toAbsolutePath().normalize());
        int count = relative.getNameCount();
        if (count >= 4 && relative.getName(0).toString().equals("assets")) {
            // assets/<ns>/textures/block/x.png is ns:block/x; models, block states and the like the same way.
            String kind = relative.getName(2).toString();
            int start = kind.equals("textures") || kind.equals("models") || kind.equals("blockstates") || kind.equals("items") || kind.equals("sounds")
                    || kind.equals("font") ? 3 : 2;
            StringBuilder id = new StringBuilder(relative.getName(1).toString()).append(':');
            for (int i = start; i < count; i++) {
                if (i > start) {
                    id.append('/');
                }
                id.append(relative.getName(i));
            }
            int dot = id.lastIndexOf(".");
            return dot > id.lastIndexOf("/") && dot > id.indexOf(":") ? id.substring(0, dot) : id.toString();
        }
        if (count < 4 || !relative.getName(0).toString().equals("data")) {
            return null;
        }
        int first = relative.getName(2).toString().equals("tags") || relative.getName(2).toString().equals("worldgen") ? 4 : 3;
        if (count <= first) {
            return null;
        }
        StringBuilder id = new StringBuilder(relative.getName(1).toString()).append(':');
        for (int i = first; i < count; i++) {
            if (i > first) {
                id.append('/');
            }
            id.append(relative.getName(i));
        }
        int dot = id.lastIndexOf(".");
        return dot > id.lastIndexOf("/") && dot > id.indexOf(":") ? id.substring(0, dot) : id.toString();
    }

    public Path createPack(String name, String namespace, String description, int format, int minorFormat) throws IOException {
        Path result = createPackImpl(name, namespace, description, format, minorFormat);
        changed();
        return result;
    }

    public void writeBytes(Path file, byte[] data) throws IOException {
        writeBytesImpl(file, data);
        changed();
    }

    public Path createResourcePack(String name, String namespace, String description, int format, int minorFormat) throws IOException {
        Path result = createResourcePackImpl(name, namespace, description, format, minorFormat);
        changed();
        return result;
    }

    public void write(Path file, String text) throws IOException {
        writeImpl(file, text);
        changed();
    }

    public List<Path> apply(Path pack, Map<String, String> files) throws IOException {
        List<Path> result = applyImpl(pack, files);
        changed();
        return result;
    }

    public Path rename(Path file, String newName) throws IOException {
        Path result = renameImpl(file, newName);
        changed();
        return result;
    }

    public void delete(Path file) throws IOException {
        deleteImpl(file);
        changed();
    }

    public Path move(Path file, Path folder) throws IOException {
        Path result = moveImpl(file, folder);
        changed();
        return result;
    }

    public Path copy(Path file, Path folder) throws IOException {
        Path result = copyImpl(file, folder);
        changed();
        return result;
    }

    public Path importFrom(Path outside, Path folder) throws IOException {
        Path result = importFromImpl(outside, folder);
        changed();
        return result;
    }

    public Path trash(Path file) throws IOException {
        Path result = trashImpl(file);
        changed();
        return result;
    }

    public void restore(Path trashed, Path original) throws IOException {
        restoreImpl(trashed, original);
        changed();
    }
}
