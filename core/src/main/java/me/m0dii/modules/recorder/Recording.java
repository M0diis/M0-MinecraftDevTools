package me.m0dii.modules.recorder;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

import java.util.ArrayList;
import java.util.List;

/** One recorded run: the start point and one frame per game tick. */
public final class Recording {
    public static final int FORWARD = 1;
    public static final int BACK = 1 << 1;
    public static final int LEFT = 1 << 2;
    public static final int RIGHT = 1 << 3;
    public static final int JUMP = 1 << 4;
    public static final int SNEAK = 1 << 5;
    public static final int SPRINT = 1 << 6;
    public static final int ATTACK = 1 << 7;
    public static final int USE = 1 << 8;
    /** A container or inventory screen was open during this tick. */
    public static final int SCREEN = 1 << 9;

    /** Event kinds: a click in the open container (slot, button, click type), opening the inventory, closing a screen. */
    public static final int EV_CLICK = 0;
    public static final int EV_OPEN_INVENTORY = 1;
    public static final int EV_CLOSE = 2;

    /** What the player did in one tick. */
    public record Frame(int flags, float yaw, float pitch, int slot, List<int[]> events, double x, double y, double z) {
        public Frame(int flags, float yaw, float pitch, int slot) {
            this(flags, yaw, pitch, slot, List.of(), Double.NaN, Double.NaN, Double.NaN);
        }

        public Frame(int flags, float yaw, float pitch, int slot, List<int[]> events) {
            this(flags, yaw, pitch, slot, events, Double.NaN, Double.NaN, Double.NaN);
        }

        /** Older recordings carry no positions, so they replay without drift correction. */
        public boolean hasPosition() {
            return !Double.isNaN(x);
        }

        public boolean has(int flag) {
            return (flags & flag) != 0;
        }
    }

    public String name;
    public String dimension = "";
    public double startX;
    public double startY;
    public double startZ;
    public final List<Frame> frames = new ArrayList<>();

    public Recording(String name) {
        this.name = name;
    }

    public double seconds() {
        return frames.size() / 20.0;
    }

    public JsonObject toJson() {
        JsonObject root = new JsonObject();
        root.addProperty("version", 3);
        root.addProperty("name", name);
        root.addProperty("dimension", dimension);
        root.addProperty("x", startX);
        root.addProperty("y", startY);
        root.addProperty("z", startZ);
        JsonArray data = new JsonArray();
        for (Frame frame : frames) {
            JsonArray row = new JsonArray();
            row.add(frame.flags());
            row.add(Math.round(frame.yaw() * 100f) / 100f);
            row.add(Math.round(frame.pitch() * 100f) / 100f);
            row.add(frame.slot());
            if (!frame.events().isEmpty() || frame.hasPosition()) {
                JsonArray events = new JsonArray();
                for (int[] event : frame.events()) {
                    JsonArray one = new JsonArray();
                    for (int value : event) {
                        one.add(value);
                    }
                    events.add(one);
                }
                row.add(events);
            }
            if (frame.hasPosition()) {
                row.add(Math.round(frame.x() * 1000.0) / 1000.0);
                row.add(Math.round(frame.y() * 1000.0) / 1000.0);
                row.add(Math.round(frame.z() * 1000.0) / 1000.0);
            }
            data.add(row);
        }
        root.add("frames", data);
        return root;
    }

    public static Recording fromJson(JsonObject root) {
        Recording recording = new Recording(root.get("name").getAsString());
        recording.dimension = root.has("dimension") ? root.get("dimension").getAsString() : "";
        recording.startX = root.get("x").getAsDouble();
        recording.startY = root.get("y").getAsDouble();
        recording.startZ = root.get("z").getAsDouble();
        for (var element : root.getAsJsonArray("frames")) {
            JsonArray row = element.getAsJsonArray();
            List<int[]> events = new ArrayList<>();
            if (row.size() > 4) {
                for (var one : row.get(4).getAsJsonArray()) {
                    JsonArray values = one.getAsJsonArray();
                    int[] event = new int[values.size()];
                    for (int i = 0; i < event.length; i++) {
                        event[i] = values.get(i).getAsInt();
                    }
                    events.add(event);
                }
            }
            boolean pos = row.size() > 7;
            recording.frames.add(new Frame(row.get(0).getAsInt(), row.get(1).getAsFloat(), row.get(2).getAsFloat(),
                    row.get(3).getAsInt(), events, pos ? row.get(5).getAsDouble() : Double.NaN,
                    pos ? row.get(6).getAsDouble() : Double.NaN, pos ? row.get(7).getAsDouble() : Double.NaN));
        }
        return recording;
    }
}
