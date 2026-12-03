package me.m0dii.modules.schematics;

import me.m0dii.platform.Platform;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.stream.Stream;

/**
 * Files in the {@code schematics} folder of the game directory, which Litematica uses too. Names are relative paths;
 * the {@code .litematic} extension is left off, {@code .schem} is part of the name.
 */
public final class SchematicFiles {
    public static final String EXTENSION = ".litematic";
    public static final String SPONGE_EXTENSION = ".schem";

    private SchematicFiles() {
    }

    public static Path folder() {
        return Platform.gameDir().resolve("schematics");
    }

    public static List<String> list() {
        Path folder = folder();
        if (!Files.isDirectory(folder)) {
            return List.of();
        }
        List<String> names = new ArrayList<>();
        try (Stream<Path> files = Files.walk(folder, 4)) {
            files.filter(Files::isRegularFile).forEach(path -> {
                String name = folder.relativize(path).toString().replace('\\', '/');
                if (name.toLowerCase(Locale.ROOT).endsWith(EXTENSION)) {
                    names.add(name.substring(0, name.length() - EXTENSION.length()));
                } else if (isSponge(name)) {
                    names.add(name);
                }
            });
        } catch (IOException e) {
            return List.of();
        }
        names.sort(String.CASE_INSENSITIVE_ORDER);
        return names;
    }

    /** The file of a name, or {@code null} when the name is empty or would leave the folder. */
    static @Nullable Path resolve(Path folder, String name) {
        String trimmed = name == null ? "" : name.trim();
        if (trimmed.toLowerCase(Locale.ROOT).endsWith(EXTENSION)) {
            trimmed = trimmed.substring(0, trimmed.length() - EXTENSION.length());
        }
        if (trimmed.isEmpty() || trimmed.endsWith("/") || trimmed.chars().anyMatch(c -> c < 32 || "<>:\"\\|?*".indexOf(c) >= 0)) {
            return null;
        }
        for (String part : trimmed.split("/", -1)) {
            if (part.isEmpty() || part.equals(".") || part.equals("..")) {
                return null;
            }
        }
        return folder.resolve(isSponge(trimmed) ? trimmed : trimmed + EXTENSION);
    }

    /** A file kept next to a schematic ({@code castle.materials.json} for {@code castle}), or null for a bad name. */
    public static @Nullable Path sidecar(Path folder, String name, String suffix) {
        Path file = resolve(folder, name);
        if (file == null) {
            return null;
        }
        String fileName = file.getFileName().toString();
        String lower = fileName.toLowerCase(Locale.ROOT);
        int cut = lower.endsWith(EXTENSION) ? fileName.length() - EXTENSION.length()
                : lower.endsWith(SPONGE_EXTENSION) ? fileName.length() - SPONGE_EXTENSION.length() : fileName.length();
        return file.resolveSibling(fileName.substring(0, cut) + suffix);
    }

    /** The rules for blocks that count as the same, shared by every schematic. */
    public static Path equivalenceFile() {
        return folder().resolve("equivalence.txt");
    }

    private static boolean isSponge(String name) {
        return name.toLowerCase(Locale.ROOT).endsWith(SPONGE_EXTENSION);
    }

    static LitematicCodec.Result load(String name) throws IOException {
        Path file = resolve(folder(), name);
        if (file == null || !Files.isRegularFile(file)) {
            throw new IOException("No schematic named " + name);
        }
        CompoundTag root = NbtIo.readCompressed(file, LitematicCodec.accounter());
        return isSponge(name) ? SpongeSchematicCodec.read(root, name, Schematic.MAX_CELLS)
                : LitematicCodec.read(root, Schematic.MAX_CELLS);
    }

    static void save(String name, Schematic schematic, boolean overwrite) throws IOException {
        Path file = resolve(folder(), name);
        if (file == null) {
            throw new IOException("Not a usable file name: " + name);
        }
        if (!overwrite && Files.exists(file)) {
            throw new FileAlreadyExistsException(name);
        }
        Files.createDirectories(file.getParent());
        Path temporary = file.resolveSibling(file.getFileName() + ".tmp");
        NbtIo.writeCompressed(isSponge(file.getFileName().toString())
                ? SpongeSchematicCodec.write(schematic) : LitematicCodec.write(schematic), temporary);
        Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING);
    }
}
