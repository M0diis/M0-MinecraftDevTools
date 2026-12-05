package me.m0dii.modules.packets;

import java.util.*;

/**
 * Thread-safe ring buffer of recent packets plus per-type counters. Packets arrive on the network thread;
 * the screen reads snapshots on the client thread. Holds plain strings only, never packet objects.
 */
public final class PacketLog {
    public enum Direction {
        IN("◀ in"),
        OUT("▶ out");

        public final String label;

        Direction(String label) {
            this.label = label;
        }
    }

    /** One line of a packet's structure: nesting depth, field name and a readable value. */
    public record Field(int depth, String name, String value) {
    }

    /** A logged packet. {@code phase} is the connection phase (play, configuration, login ...). */
    public record Entry(long id, long timeMs, Direction direction, String phase, String name, String details,
                        List<Field> fields) {
        public Entry(long id, long timeMs, Direction direction, String name, String details) {
            this(id, timeMs, direction, "play", name, details, List.of());
        }
    }

    /** An entry with its size, as stored in capture files. */
    public record Captured(Entry entry, int bytes) {
    }

    /** Packets that arrive many times a second and drown everything else. Hidden while "hide noisy" is on. */
    static final Set<String> NOISY = Set.of(
            "ClientboundMoveEntityPacket", "ClientboundMoveEntityPacket.Pos", "ClientboundMoveEntityPacket.Rot",
            "ClientboundMoveEntityPacket.PosRot", "ClientboundRotateHeadPacket", "ClientboundSetEntityMotionPacket",
            "ClientboundTeleportEntityPacket", "ClientboundEntityPositionSyncPacket", "ClientboundSetTimePacket",
            "ClientboundKeepAlivePacket", "ServerboundKeepAlivePacket", "ClientboundPingPacket", "ServerboundPongPacket",
            "ServerboundMovePlayerPacket", "ServerboundMovePlayerPacket.Pos", "ServerboundMovePlayerPacket.Rot",
            "ServerboundMovePlayerPacket.PosRot", "ServerboundMovePlayerPacket.StatusOnly", "ServerboundClientTickEndPacket",
            "ClientboundBundlePacket", "ClientboundBundleDelimiterPacket", "ClientboundSetEntityDataPacket",
            "ClientboundUpdateAttributesPacket", "ClientboundLevelChunkWithLightPacket", "ClientboundLightUpdatePacket",
            "ClientboundChunkBatchStartPacket", "ClientboundChunkBatchFinishedPacket", "ServerboundChunkBatchReceivedPacket",
            "ServerboundPlayerInputPacket", "ClientboundSoundPacket", "ClientboundLevelParticlesPacket");

    /** True for packet types that arrive many times a second. */
    public static boolean isNoisy(String name) {
        return NOISY.contains(name);
    }

    private final int capacity;
    private final Deque<Entry> entries = new ArrayDeque<>();
    private final Map<String, Long> counts = new LinkedHashMap<>();
    /** Bytes per entry id, when known (sizes of outgoing packets arrive after the entry is made). */
    private final Map<Long, Integer> sizes = new HashMap<>();
    private final Map<String, Long> bytesByType = new HashMap<>();
    private final PacketTraffic bytesIn = new PacketTraffic();
    private final PacketTraffic bytesOut = new PacketTraffic();
    private final PacketTraffic packetsIn = new PacketTraffic();
    private final PacketTraffic packetsOut = new PacketTraffic();
    private final PacketTraffic pinnedRate = new PacketTraffic();
    private volatile String pinned;
    /** Entry id of the last packet that hit a breakpoint rule, or -1. */
    private volatile long breakId = -1;
    private long nextId = 1;
    private volatile boolean recording;

    public PacketLog(int capacity) {
        this.capacity = Math.max(10, capacity);
    }

    public boolean isRecording() {
        return recording;
    }

    public void setRecording(boolean recording) {
        this.recording = recording;
    }

    public synchronized void add(Direction direction, String name, String details, long timeMs) {
        add(direction, name, details, timeMs, -1);
    }

    /** Records a packet; {@code bytes} is its size or -1 when not known (yet). Returns the entry id, or -1. */
    public synchronized long add(Direction direction, String name, String details, long timeMs, int bytes) {
        return add(direction, "play", name, details, List.of(), timeMs, bytes);
    }

    /** Records a packet with its connection phase and structure. */
    public synchronized long add(Direction direction, String phase, String name, String details, List<Field> fields,
                                 long timeMs, int bytes) {
        if (!recording) {
            return -1;
        }
        long id = nextId++;
        entries.addLast(new Entry(id, timeMs, direction, phase, name, details, fields));
        while (entries.size() > capacity) {
            sizes.remove(entries.removeFirst().id());
        }
        counts.merge(direction.name() + " " + name, 1L, Long::sum);
        (direction == Direction.IN ? packetsIn : packetsOut).add(1, timeMs);
        if (name.equals(pinned)) {
            pinnedRate.add(1, timeMs);
        }
        if (bytes >= 0) {
            recordSize(id, direction, name, bytes, timeMs);
        }
        return id;
    }

    /** Adds the size of an already recorded packet (outgoing packets are measured after they are logged). */
    public synchronized void setSize(long id, Direction direction, String name, int bytes, long timeMs) {
        if (id < 0 || sizes.containsKey(id) || !recording) {
            return;
        }
        boolean present = !entries.isEmpty() && id >= entries.peekFirst().id();
        if (present) {
            recordSize(id, direction, name, bytes, timeMs);
        }
    }

    private void recordSize(long id, Direction direction, String name, int bytes, long timeMs) {
        sizes.put(id, bytes);
        bytesByType.merge(direction.name() + " " + name, (long) bytes, Long::sum);
    }

    /** Bytes on the connection, counted where packets are encoded/decoded (independent of the entry list). */
    public void countBytes(Direction direction, int bytes, long timeMs) {
        if (recording && bytes > 0) {
            (direction == Direction.IN ? bytesIn : bytesOut).add(bytes, timeMs);
        }
    }

    /** Size in bytes of the entry, or -1 when unknown (e.g. singleplayer, where packets are not encoded). */
    public synchronized int sizeOf(long id) {
        return sizes.getOrDefault(id, -1);
    }

    public synchronized void clear() {
        entries.clear();
        counts.clear();
        sizes.clear();
        bytesByType.clear();
        bytesIn.clear();
        bytesOut.clear();
        packetsIn.clear();
        packetsOut.clear();
        pinnedRate.clear();
        breakId = -1;
    }

    /** Remembers the packet that hit a breakpoint; the screen jumps to it. */
    public void setBreak(long id) {
        breakId = id;
    }

    public long breakId() {
        return breakId;
    }

    /** All entries, oldest first, with their sizes: what a capture file stores. */
    public synchronized List<Captured> capture() {
        List<Captured> all = new ArrayList<>(entries.size());
        for (Entry entry : entries) {
            all.add(new Captured(entry, sizes.getOrDefault(entry.id(), -1)));
        }
        return all;
    }

    /** Milliseconds since the previous entry, or -1 for the first one. */
    public synchronized long gapBefore(long id) {
        Entry previous = null;
        for (Entry entry : entries) {
            if (entry.id() == id) {
                return previous == null ? -1 : entry.timeMs() - previous.timeMs();
            }
            previous = entry;
        }
        return -1;
    }

    /** Milliseconds since the previous packet of the same type and direction, or -1 when there is none. */
    public synchronized long gapBeforeSameType(long id) {
        Entry target = null;
        for (Entry entry : entries) {
            if (entry.id() == id) {
                target = entry;
                break;
            }
        }
        if (target == null) {
            return -1;
        }
        Entry previous = null;
        for (Entry entry : entries) {
            if (entry.id() == id) {
                break;
            }
            if (entry.direction() == target.direction() && entry.name().equals(target.name())) {
                previous = entry;
            }
        }
        return previous == null ? -1 : target.timeMs() - previous.timeMs();
    }

    // ---- traffic ------------------------------------------------------------------------------------------

    public PacketTraffic bytesIn() {
        return bytesIn;
    }

    public PacketTraffic bytesOut() {
        return bytesOut;
    }

    public PacketTraffic packetsIn() {
        return packetsIn;
    }

    public PacketTraffic packetsOut() {
        return packetsOut;
    }

    /** Graphs one packet type per second (null stops). */
    public synchronized void pin(String name) {
        pinned = name == null || name.isBlank() ? null : name.trim();
        pinnedRate.clear();
    }

    public String pinned() {
        return pinned;
    }

    public PacketTraffic pinnedRate() {
        return pinnedRate;
    }

    /** Packet type names seen since the last clear (for command suggestions). */
    public synchronized List<String> knownNames() {
        TreeSet<String> names = new TreeSet<>();
        for (String key : counts.keySet()) {
            names.add(key.substring(key.indexOf(' ') + 1));
        }
        return new ArrayList<>(names);
    }

    /** Types that used the most bytes since the last clear, highest first. */
    public synchronized List<Map.Entry<String, Long>> topBytes(int limit) {
        return bytesByType.entrySet().stream()
                .sorted(Map.Entry.<String, Long>comparingByValue().reversed())
                .limit(limit)
                .map(e -> Map.entry(e.getKey(), e.getValue()))
                .toList();
    }

    /** Tab-separated lines, oldest first: time, direction, packet, bytes, details. */
    public synchronized String export(java.text.SimpleDateFormat time) {
        StringBuilder out = new StringBuilder("time\tdirection\tpacket\tbytes\tdetails\n");
        for (Entry entry : entries) {
            int size = sizes.getOrDefault(entry.id(), -1);
            out.append(time.format(new Date(entry.timeMs()))).append('\t')
                    .append(entry.direction().name()).append('\t')
                    .append(entry.name()).append('\t')
                    .append(size < 0 ? "" : Integer.toString(size)).append('\t')
                    .append(entry.details().replace('\t', ' ')).append('\n');
        }
        return out.toString();
    }

    public synchronized int size() {
        return entries.size();
    }

    /**
     * Newest first. {@code filter} is space-separated words that must all appear in the name or details;
     * a word starting with '-' excludes matches.
     */
    public synchronized List<Entry> snapshot(String filter, boolean showIn, boolean showOut, boolean hideNoisy) {
        String[] words = filter == null || filter.isBlank() ? new String[0] : filter.trim().toLowerCase(Locale.ROOT).split("\\s+");
        List<Entry> result = new ArrayList<>();
        var iterator = entries.descendingIterator();
        while (iterator.hasNext()) {
            Entry entry = iterator.next();
            if ((entry.direction() == Direction.IN && !showIn) || (entry.direction() == Direction.OUT && !showOut)) {
                continue;
            }
            if (hideNoisy && NOISY.contains(entry.name())) {
                continue;
            }
            if (matches(entry, words)) {
                result.add(entry);
            }
        }
        return result;
    }

    /** Most frequent packet types since the last clear, highest first. */
    public synchronized List<Map.Entry<String, Long>> topCounts(int limit) {
        return counts.entrySet().stream()
                .sorted(Map.Entry.<String, Long>comparingByValue().reversed())
                .limit(limit)
                .map(e -> Map.entry(e.getKey(), e.getValue()))
                .toList();
    }

    static boolean matches(Entry entry, String[] words) {
        String haystack = (entry.name() + " " + entry.details()).toLowerCase(Locale.ROOT);
        for (String word : words) {
            boolean exclude = word.startsWith("-") && word.length() > 1;
            boolean hit = termMatches(entry, haystack, exclude ? word.substring(1) : word);
            if (exclude == hit) {
                return false;
            }
        }
        return true;
    }

    /**
     * A plain word appears in the name or text. A {@code key:value} word also matches a field whose name contains
     * the key and whose value contains the value; {@code phase:} and {@code dir:} match the entry itself.
     */
    private static boolean termMatches(Entry entry, String haystack, String word) {
        if (haystack.contains(word)) {
            return true;
        }
        int colon = word.indexOf(':');
        if (colon <= 0 || colon == word.length() - 1) {
            return false;
        }
        String key = word.substring(0, colon);
        String value = word.substring(colon + 1);
        if (key.equals("phase")) {
            return entry.phase().toLowerCase(Locale.ROOT).contains(value);
        }
        if (key.equals("dir")) {
            return entry.direction().name().toLowerCase(Locale.ROOT).equals(value);
        }
        for (Field field : entry.fields()) {
            if (field.name().toLowerCase(Locale.ROOT).contains(key)
                    && field.value().toLowerCase(Locale.ROOT).contains(value)) {
                return true;
            }
        }
        return false;
    }

    /** Readable packet name: nested classes keep their outer name, e.g. "ServerboundMovePlayerPacket.Pos". */
    public static String nameOf(Class<?> type) {
        String name = type.getName();
        int dot = name.lastIndexOf('.');
        return (dot >= 0 ? name.substring(dot + 1) : name).replace('$', '.');
    }

    /** First {@code max} characters of a packet's toString(), on one line. */
    public static String describe(Object packet, int max) {
        String text;
        try {
            text = String.valueOf(packet);
        } catch (RuntimeException e) {
            text = "<toString failed: " + e.getClass().getSimpleName() + ">";
        }
        text = text.replace('\n', ' ').replace('\r', ' ');
        return text.length() > max ? text.substring(0, max) + "…" : text;
    }
}
