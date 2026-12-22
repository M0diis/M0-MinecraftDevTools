package me.m0dii.modules.packets;

import me.m0dii.utils.ConfigFileSafety;
import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

/** Saves a {@link PacketLog} to a file and reads it back, so a session can be browsed later or attached to a bug report. */
public final class PacketCapture {
    public static final String EXTENSION = ".packets.json";
    private static final int VERSION = 1;
    private static final Gson GSON = new Gson();

    private PacketCapture() {
    }

    public static void write(PacketLog log, Path file) throws IOException {
        JsonObject root = new JsonObject();
        root.addProperty("version", VERSION);
        root.addProperty("saved", System.currentTimeMillis());
        JsonArray packets = new JsonArray();
        for (PacketLog.Captured captured : log.capture()) {
            PacketLog.Entry entry = captured.entry();
            JsonObject json = new JsonObject();
            json.addProperty("t", entry.timeMs());
            json.addProperty("d", entry.direction().name());
            json.addProperty("p", entry.phase());
            json.addProperty("n", entry.name());
            json.addProperty("s", captured.bytes());
            json.addProperty("x", entry.details());
            JsonArray fields = new JsonArray();
            for (PacketLog.Field field : entry.fields()) {
                JsonArray row = new JsonArray();
                row.add(field.depth());
                row.add(field.name());
                row.add(field.value());
                fields.add(row);
            }
            if (!fields.isEmpty()) {
                json.add("f", fields);
            }
            packets.add(json);
        }
        root.add("packets", packets);
        Files.createDirectories(file.getParent());
        ConfigFileSafety.writeAtomically(file, GSON.toJson(root));
    }

    /** A new, non-recording log holding the file's packets. */
    public static PacketLog read(Path file) throws IOException {
        try {
            JsonObject root = JsonParser.parseString(Files.readString(file)).getAsJsonObject();
            JsonArray packets = root.getAsJsonArray("packets");
            PacketLog log = new PacketLog(Math.max(10, packets.size()));
            log.setRecording(true);
            for (var element : packets) {
                JsonObject json = element.getAsJsonObject();
                List<PacketLog.Field> fields = new ArrayList<>();
                if (json.has("f")) {
                    for (var row : json.getAsJsonArray("f")) {
                        JsonArray cells = row.getAsJsonArray();
                        fields.add(new PacketLog.Field(cells.get(0).getAsInt(), cells.get(1).getAsString(),
                                cells.get(2).getAsString()));
                    }
                }
                log.add(PacketLog.Direction.valueOf(json.get("d").getAsString()), json.get("p").getAsString(),
                        json.get("n").getAsString(), json.get("x").getAsString(), fields, json.get("t").getAsLong(),
                        json.get("s").getAsInt());
            }
            log.setRecording(false);
            return log;
        } catch (RuntimeException e) {
            throw new IOException("Not a packet capture: " + e.getMessage(), e);
        }
    }

    /** Capture file names in a folder, newest first. */
    public static List<String> list(Path dir) {
        if (!Files.isDirectory(dir)) {
            return List.of();
        }
        try (Stream<Path> files = Files.list(dir)) {
            return files.filter(path -> path.getFileName().toString().endsWith(EXTENSION))
                    .sorted((a, b) -> Long.compare(modified(b), modified(a)))
                    .map(path -> path.getFileName().toString())
                    .toList();
        } catch (IOException e) {
            return List.of();
        }
    }

    private static long modified(Path path) {
        try {
            return Files.getLastModifiedTime(path).toMillis();
        } catch (IOException e) {
            return 0;
        }
    }
}
