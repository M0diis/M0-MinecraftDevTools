package me.m0dii.modules.datapack;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Enumeration;
import java.util.List;
import java.util.Locale;
import java.util.TreeSet;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * Reads the {@code data} and {@code assets} of a folder, a zipped pack or a mod jar so that parts of it can be copied into
 * your own packs, optionally under a different namespace. Paths are checked so that nothing can land outside a pack.
 */
public final class PackImporter implements AutoCloseable {
    private static final long MAX_FILE = 64L * 1024 * 1024;
    private static final Pattern TEXT = Pattern.compile(".*\\.(json|mcfunction|mcmeta|txt|properties)$");

    public record Entry(String path, long size) {
        public boolean data() {
            return path.startsWith("data/");
        }

        /** The namespace folder, such as {@code minecraft}, or null for files outside one. */
        public String namespace() {
            String[] parts = path.split("/");
            return parts.length >= 3 ? parts[1] : null;
        }
    }

    public record Result(int copied, int skipped, List<String> problems) {
    }

    private final Path source;
    private final ZipFile zip;

    private PackImporter(Path source, ZipFile zip) {
        this.source = source;
        this.zip = zip;
    }

    public static PackImporter open(Path source) throws IOException {
        if (Files.isDirectory(source)) {
            return new PackImporter(source.toAbsolutePath().normalize(), null);
        }
        String name = source.getFileName().toString().toLowerCase(Locale.ROOT);
        if (!(name.endsWith(".zip") || name.endsWith(".jar"))) {
            throw new IOException("Pick a folder, a .zip or a .jar.");
        }
        return new PackImporter(source, new ZipFile(source.toFile()));
    }

    /** Whether a path is somewhere an import may read from or write to: under data/ or assets/, and clean. */
    static boolean allowed(String path) {
        if (path.contains("\\") || path.startsWith("/") || path.contains("//") || path.endsWith("/")) {
            return false;
        }
        for (String part : path.split("/")) {
            if (part.isEmpty() || part.equals(".") || part.equals("..") || part.contains(":")) {
                return false;
            }
        }
        return path.startsWith("data/") || path.startsWith("assets/");
    }

    public List<Entry> entries() throws IOException {
        List<Entry> found = new ArrayList<>();
        if (zip != null) {
            Enumeration<? extends ZipEntry> all = zip.entries();
            while (all.hasMoreElements()) {
                ZipEntry entry = all.nextElement();
                if (!entry.isDirectory() && allowed(entry.getName())) {
                    found.add(new Entry(entry.getName(), entry.getSize()));
                }
            }
        } else {
            try (Stream<Path> walk = Files.walk(source)) {
                for (Path path : walk.filter(Files::isRegularFile).toList()) {
                    String relative = source.relativize(path).toString().replace('\\', '/');
                    if (allowed(relative) && !Files.isSymbolicLink(path)) {
                        found.add(new Entry(relative, Files.size(path)));
                    }
                }
            }
        }
        found.sort((a, b) -> a.path().compareTo(b.path()));
        return found;
    }

    public List<String> namespaces() throws IOException {
        TreeSet<String> names = new TreeSet<>();
        for (Entry entry : entries()) {
            if (entry.namespace() != null) {
                names.add(entry.namespace());
            }
        }
        return List.copyOf(names);
    }

    private byte[] read(Entry entry) throws IOException {
        if (entry.size() > MAX_FILE) {
            throw new IOException("too large (over 64 MB)");
        }
        if (zip != null) {
            ZipEntry zipEntry = zip.getEntry(entry.path());
            if (zipEntry == null) {
                throw new IOException("missing");
            }
            try (InputStream in = zip.getInputStream(zipEntry)) {
                return in.readNBytes((int) MAX_FILE + 1);
            }
        }
        return Files.readAllBytes(source.resolve(entry.path()));
    }

    /**
     * Copies the chosen entries. {@code data/} files go into {@code dataPack} and {@code assets/} files into
     * {@code resourcePack}; either may be null to leave that half out. Existing files are skipped unless
     * {@code overwrite}. With {@code from} and {@code to}, that namespace is renamed in paths and in text files.
     */
    public Result copy(Collection<Entry> chosen, Path dataPack, PackWorkspace dataWorkspace, Path resourcePack,
                       PackWorkspace resourceWorkspace, String from, String to, boolean overwrite) {
        int copied = 0;
        int skipped = 0;
        List<String> problems = new ArrayList<>();
        boolean rename = from != null && to != null && !from.isBlank() && !to.isBlank() && !from.equals(to);
        if (rename && !PackWorkspace.validNamespace(to)) {
            return new Result(0, 0, List.of("The new namespace may only use a-z, 0-9, _ . and -"));
        }
        for (Entry entry : chosen) {
            Path pack = entry.data() ? dataPack : resourcePack;
            PackWorkspace workspace = entry.data() ? dataWorkspace : resourceWorkspace;
            if (pack == null || workspace == null) {
                skipped++;
                continue;
            }
            String target = entry.path();
            if (rename && from.equals(entry.namespace())) {
                String[] parts = target.split("/");
                parts[1] = to;
                target = String.join("/", parts);
            }
            if (!allowed(target)) {
                problems.add(entry.path() + ": unsafe path");
                continue;
            }
            try {
                Path file = workspace.resolve(pack.resolve(target));
                if (Files.exists(file) && !overwrite) {
                    skipped++;
                    continue;
                }
                byte[] bytes = read(entry);
                if (rename && TEXT.matcher(target).matches()) {
                    String text = new String(bytes, StandardCharsets.UTF_8);
                    bytes = text.replaceAll("(?<![a-z0-9_.\\-])" + Pattern.quote(from) + ":", java.util.regex.Matcher.quoteReplacement(to) + ":")
                            .getBytes(StandardCharsets.UTF_8);
                }
                workspace.writeBytes(file, bytes);
                copied++;
            } catch (IOException | RuntimeException e) {
                problems.add(entry.path() + ": " + e.getMessage());
            }
        }
        return new Result(copied, skipped, problems);
    }

    @Override
    public void close() throws IOException {
        if (zip != null) {
            zip.close();
        }
    }
}
