package me.m0dii.modules.datapack.remote;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

/** Bundles files into one body for the wire, and unpacks them with limits so a hostile body cannot blow up memory. */
public final class RemoteZips {
    private RemoteZips() {
    }

    public static byte[] pack(Map<String, byte[]> files) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(out)) {
            zip.setLevel(6);
            for (Map.Entry<String, byte[]> file : files.entrySet()) {
                zip.putNextEntry(new ZipEntry(file.getKey()));
                zip.write(file.getValue());
                zip.closeEntry();
            }
        }
        return out.toByteArray();
    }

    /**
     * @param maxFile  the most bytes one entry may unpack to
     * @param maxTotal the most bytes all entries together may unpack to
     * @throws IOException when an entry has a path that {@link RemotePaths#clean} refuses, or a limit is passed
     */
    public static Map<String, byte[]> unpack(byte[] zipBytes, long maxFile, long maxTotal, int maxEntries) throws IOException {
        Map<String, byte[]> files = new LinkedHashMap<>();
        long total = 0;
        try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(zipBytes))) {
            ZipEntry entry;
            while ((entry = zip.getNextEntry()) != null) {
                if (entry.isDirectory()) {
                    continue;
                }
                if (files.size() >= maxEntries) {
                    throw new IOException("Too many files in one upload.");
                }
                String name = RemotePaths.clean(entry.getName());
                if (name == null) {
                    throw new IOException("Not an allowed path in the upload: " + entry.getName());
                }
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                byte[] buffer = new byte[16384];
                long size = 0;
                int read;
                while ((read = zip.read(buffer)) > 0) {
                    size += read;
                    total += read;
                    if (size > maxFile || total > maxTotal) {
                        throw new IOException("An upload is bigger than the allowed size.");
                    }
                    out.write(buffer, 0, read);
                }
                files.put(name, out.toByteArray());
            }
        }
        return files;
    }
}
