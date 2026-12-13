package me.m0dii.modules.datapack.remote;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

/**
 * The server's side of editing datapack files from far away: list them, hand them out, and apply a batch of
 * changes. Everything is confined to one folder, with limits on how much can be read or written. A change is
 * refused (and reported) when the file is no longer what the editor last saw, so two people do not overwrite each other.
 */
public final class RemoteFiles {
    public record Entry(String path, long size, String sha1) {
    }

    /** {@code op} is {@code write} or {@code delete}; {@code base} is the hash the editor last saw, or null for a new file. */
    public record Change(String op, String path, String base) {
    }

    public record Result(int applied, List<String> conflicts, List<String> refused) {
    }

    private final Path root;
    private final long maxFile;
    private final long maxTotal;
    private final int maxFiles;

    public RemoteFiles(Path root, long maxFile, long maxTotal, int maxFiles) {
        this.root = root.toAbsolutePath().normalize();
        this.maxFile = maxFile;
        this.maxTotal = maxTotal;
        this.maxFiles = maxFiles;
    }

    public Path root() {
        return root;
    }

    public long maxFile() {
        return maxFile;
    }

    public long maxTotal() {
        return maxTotal;
    }

    public int maxFiles() {
        return maxFiles;
    }

    /** Every regular file under the root that fits the limits; files with unusable names or links are left out. */
    public List<Entry> manifest() throws IOException {
        List<Entry> entries = new ArrayList<>();
        if (!Files.isDirectory(root)) {
            return entries;
        }
        try (Stream<Path> walk = Files.walk(root)) {
            for (Path file : walk.filter(Files::isRegularFile).sorted(Comparator.naturalOrder()).toList()) {
                if (Files.isSymbolicLink(file) || entries.size() >= maxFiles) {
                    continue;
                }
                String relative = root.relativize(file).toString().replace('\\', '/');
                long size = Files.size(file);
                if (RemotePaths.clean(relative) == null || size > maxFile || file.getFileName().toString().startsWith(".m0edit")) {
                    continue;
                }
                entries.add(new Entry(relative, size, RemotePaths.sha1(Files.readAllBytes(file))));
            }
        }
        return entries;
    }

    /** The named files, bundled. Missing or unusable paths are skipped. */
    public byte[] fetch(List<String> paths) throws IOException {
        Map<String, byte[]> files = new LinkedHashMap<>();
        long total = 0;
        for (String path : paths) {
            Path file = RemotePaths.resolve(root, path);
            if (!Files.isRegularFile(file) || Files.size(file) > maxFile) {
                continue;
            }
            total += Files.size(file);
            if (total > maxTotal) {
                throw new IOException("That is more than " + maxTotal / (1024 * 1024) + " MB; fetch fewer files at once.");
            }
            files.put(path, Files.readAllBytes(file));
        }
        return RemoteZips.pack(files);
    }

    /**
     * @param writes the new contents for every {@code write} change, by path
     * @param force  apply even when the server's file changed since the editor saw it
     */
    public Result apply(List<Change> changes, Map<String, byte[]> writes, boolean force) throws IOException {
        List<String> conflicts = new ArrayList<>();
        List<String> refused = new ArrayList<>();
        int applied = 0;
        long written = 0;
        for (Change change : changes) {
            Path file;
            try {
                file = RemotePaths.resolve(root, change.path());
            } catch (IOException e) {
                refused.add(change.path() + ": " + e.getMessage());
                continue;
            }
            String current = Files.isRegularFile(file) ? RemotePaths.sha1(Files.readAllBytes(file)) : null;
            boolean same = current == null ? change.base() == null : current.equals(change.base());
            if (!same && !force) {
                conflicts.add(change.path());
                continue;
            }
            if (change.op().equals("delete")) {
                if (current != null) {
                    Files.delete(file);
                    prune(file.getParent());
                    applied++;
                }
            } else if (change.op().equals("write")) {
                byte[] data = writes.get(change.path());
                if (data == null) {
                    refused.add(change.path() + ": no contents sent");
                    continue;
                }
                written += data.length;
                if (data.length > maxFile || written > maxTotal) {
                    refused.add(change.path() + ": too big");
                    continue;
                }
                Files.createDirectories(file.getParent());
                Path temp = Files.createTempFile(file.getParent(), ".m0edit", ".tmp");
                try {
                    Files.write(temp, data);
                    Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING);
                } finally {
                    Files.deleteIfExists(temp);
                }
                applied++;
            } else {
                refused.add(change.path() + ": unknown change " + change.op());
            }
        }
        return new Result(applied, conflicts, refused);
    }

    /** Removes folders left empty by a delete, up to the root. */
    private void prune(Path folder) throws IOException {
        while (folder != null && !folder.equals(root) && folder.startsWith(root)) {
            try (Stream<Path> children = Files.list(folder)) {
                if (children.findAny().isPresent()) {
                    return;
                }
            }
            Files.delete(folder);
            folder = folder.getParent();
        }
    }
}
