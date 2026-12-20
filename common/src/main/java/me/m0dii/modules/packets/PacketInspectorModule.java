package me.m0dii.modules.packets;

import me.m0dii.utils.ModText;
import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.brigadier.arguments.StringArgumentType;
import me.m0dii.modules.Module;
import me.m0dii.modules.macros.gui.MacroWorkbenchScreen;
import me.m0dii.utils.KeybindCatalog;
import me.m0dii.platform.command.ClientCommandRegistrationCallback;
import me.m0dii.platform.command.ClientCommands;
import me.m0dii.platform.Platform;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.Connection;
import net.minecraft.network.ConnectionProtocol;
import net.minecraft.network.PacketListener;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;

import java.io.IOException;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.text.SimpleDateFormat;
import java.util.*;

/**
 * Packet inspector: while on, records every packet the client sends and receives (play phase) into a ring
 * buffer you can browse with {@code /packets} or the keybind. Bundled packets are listed individually.
 */
public class PacketInspectorModule extends Module {
    public static final PacketInspectorModule INSTANCE = new PacketInspectorModule();
    public static final PacketLog LOG = new PacketLog(5000);
    /** Rules that drop packets or stop recording at one; kept in config/m0-dev-tools/packet-rules.json. */
    public static final PacketRules RULES = new PacketRules();
    private static final int DETAIL_CHARS = 600;
    /** Recent outgoing packets by log id, so one can be sent again or edited. Packets are immutable records. */
    private static final Map<Long, Packet<?>> RETAINED = new LinkedHashMap<>();
    private static final int RETAINED_MAX = 128;
    /** Size of the packet being decoded on this network thread, read by the next incoming record. */
    private static final ThreadLocal<int[]> DECODED_SIZE = ThreadLocal.withInitial(() -> new int[]{-1});
    /** Outgoing packets logged but not encoded yet: packet → entry id (encoding happens on the network thread). */
    private static final Map<Object, Long> PENDING_OUT = new IdentityHashMap<>();

    private PacketInspectorModule() {
        super("packet_inspector", "Packet Inspector", false);
    }

    private static Path rulesFile() {
        return Platform.configDir().resolve("m0-dev-tools").resolve("packet-rules.json");
    }

    public static Path captureDir() {
        return Platform.configDir().resolve("m0-dev-tools").resolve("packet-logs");
    }

    public static void saveRules() {
        try {
            RULES.save(rulesFile());
        } catch (IOException ignored) {
            // rules still apply for this session
        }
    }

    @Override
    public void register() {
        RULES.load(rulesFile());
        registerPressedKeybind(KeybindCatalog.PACKET_INSPECTOR.translationKey(),
                InputConstants.Type.KEYBOARD,
                KeybindCatalog.PACKET_INSPECTOR.defaultKey(),
                PacketInspectorModule::openScreen);

        ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) -> dispatcher.register(
                ClientCommands.literal("packets")
                        .executes(ctx -> {
                            Minecraft client = ctx.getSource().getClient();
                            client.execute(() -> openScreen(client));
                            return 1;
                        })
                        .then(ClientCommands.literal("start").executes(ctx -> {
                            setEnabled(true);
                            ctx.getSource().sendFeedback(ModText.line("Packets", "Recording."));
                            return 1;
                        }))
                        .then(ClientCommands.literal("stop").executes(ctx -> {
                            setEnabled(false);
                            ctx.getSource().sendFeedback(ModText.line("Packets", "Stopped."));
                            return 1;
                        }))
                        .then(ClientCommands.literal("clear").executes(ctx -> {
                            LOG.clear();
                            ctx.getSource().sendFeedback(ModText.line("Packets", "Cleared."));
                            return 1;
                        }))
                        .then(ClientCommands.literal("export").executes(ctx -> {
                            ctx.getSource().sendFeedback(ModText.line("Packets", export()));
                            return 1;
                        }))
                        .then(ClientCommands.literal("unpin").executes(ctx -> {
                            LOG.pin(null);
                            ctx.getSource().sendFeedback(ModText.line("Packets", "Unpinned."));
                            return 1;
                        }))
                        .then(ClientCommands.literal("pin")
                                .then(ClientCommands.argument("packet", StringArgumentType.word())
                                        .suggests((ctx, builder) -> {
                                            String typed = builder.getRemaining().toLowerCase(java.util.Locale.ROOT);
                                            for (String name : LOG.knownNames()) {
                                                if (name.toLowerCase(java.util.Locale.ROOT).contains(typed)) {
                                                    builder.suggest(name);
                                                }
                                            }
                                            return builder.buildFuture();
                                        })
                                        .executes(ctx -> {
                                            String name = StringArgumentType.getString(ctx, "packet");
                                            LOG.pin(name);
                                            if (!isEnabled()) {
                                                setEnabled(true);
                                            }
                                            ctx.getSource().sendFeedback(ModText.line("Packets", "Graphing " + name
                                                    + " per second; open /packets to see it."));
                                            return 1;
                                        })))
                        .then(ClientCommands.literal("save").executes(ctx -> {
                            ctx.getSource().sendFeedback(ModText.line("Packets", saveCapture()));
                            return 1;
                        }))
                        .then(ClientCommands.literal("load")
                                .then(ClientCommands.argument("file", StringArgumentType.greedyString())
                                        .suggests((ctx, builder) -> {
                                            for (String name : PacketCapture.list(captureDir())) {
                                                builder.suggest(name);
                                            }
                                            return builder.buildFuture();
                                        })
                                        .executes(ctx -> {
                                            String file = StringArgumentType.getString(ctx, "file");
                                            Minecraft client = ctx.getSource().getClient();
                                            client.execute(() -> openCapture(client, file));
                                            return 1;
                                        })))
                        .then(ClientCommands.literal("rule")
                                .then(ClientCommands.literal("list").executes(ctx -> {
                                    List<PacketRules.Rule> rules = RULES.all();
                                    if (rules.isEmpty()) {
                                        ctx.getSource().sendFeedback(ModText.line("Packets",
                                                "No rules. /packets rule add <drop|break> <in|out|both> <packet> [text]"));
                                    }
                                    for (int i = 0; i < rules.size(); i++) {
                                        PacketRules.Rule rule = rules.get(i);
                                        ctx.getSource().sendFeedback(ModText.line("Packets", (i + 1) + ". " + rule.describe()
                                                + (rule.enabled ? "" : " (off)") + " · " + rule.hits + " hits"));
                                    }
                                    return 1;
                                }))
                                .then(ClientCommands.literal("clear").executes(ctx -> {
                                    RULES.clear();
                                    saveRules();
                                    ctx.getSource().sendFeedback(ModText.line("Packets", "Rules cleared."));
                                    return 1;
                                }))
                                .then(ClientCommands.literal("remove")
                                        .then(ClientCommands.argument("number", com.mojang.brigadier.arguments.IntegerArgumentType.integer(1))
                                                .executes(ctx -> {
                                                    boolean removed = RULES.remove(com.mojang.brigadier.arguments.IntegerArgumentType
                                                            .getInteger(ctx, "number") - 1);
                                                    saveRules();
                                                    ctx.getSource().sendFeedback(ModText.line("Packets",
                                                            removed ? "Removed." : "No rule with that number."));
                                                    return 1;
                                                })))
                                .then(ClientCommands.literal("add")
                                        .then(ClientCommands.argument("action", StringArgumentType.word())
                                                .suggests((ctx, builder) -> {
                                                    builder.suggest("drop");
                                                    builder.suggest("break");
                                                    return builder.buildFuture();
                                                })
                                                .then(ClientCommands.argument("side", StringArgumentType.word())
                                                        .suggests((ctx, builder) -> {
                                                            builder.suggest("in");
                                                            builder.suggest("out");
                                                            builder.suggest("both");
                                                            return builder.buildFuture();
                                                        })
                                                        .then(ClientCommands.argument("packet", StringArgumentType.word())
                                                                .suggests((ctx, builder) -> {
                                                                    String typed = builder.getRemaining().toLowerCase(Locale.ROOT);
                                                                    for (String name : LOG.knownNames()) {
                                                                        if (name.toLowerCase(Locale.ROOT).contains(typed)) {
                                                                            builder.suggest(name);
                                                                        }
                                                                    }
                                                                    return builder.buildFuture();
                                                                })
                                                                .executes(ctx -> addRule(ctx, ""))
                                                                .then(ClientCommands.argument("text", StringArgumentType.greedyString())
                                                                        .executes(ctx -> addRule(ctx,
                                                                                StringArgumentType.getString(ctx, "text")))))))))
                        .then(ClientCommands.literal("stats").executes(ctx -> {
                            for (String line : statsLines()) {
                                ctx.getSource().sendFeedback(ModText.line("Packets", line));
                            }
                            return 1;
                        }))
                        .then(ClientCommands.literal("top").executes(ctx -> {
                            List<Map.Entry<String, Long>> top = LOG.topCounts(10);
                            if (top.isEmpty()) {
                                ctx.getSource().sendFeedback(ModText.line("Packets", "Nothing recorded yet. /packets start"));
                            }
                            for (Map.Entry<String, Long> entry : top) {
                                ctx.getSource().sendFeedback(ModText.line("Packets", entry.getValue() + "× " + entry.getKey()));
                            }
                            return 1;
                        }))));
    }

    /** Writes the log (oldest first, tab separated) to config/m0-dev-tools/packet-logs/. */
    public static String export() {
        if (LOG.size() == 0) {
            return "Nothing to export. Start recording with /packets start.";
        }
        Path dir = Platform.configDir().resolve("m0-dev-tools").resolve("packet-logs");
        Path file = dir.resolve("packets-" + new SimpleDateFormat("yyyyMMdd-HHmmss").format(new Date()) + ".tsv");
        try {
            Files.createDirectories(dir);
            Files.writeString(file, LOG.export(new SimpleDateFormat("HH:mm:ss.SSS")));
            return "Saved " + LOG.size() + " packets to config/m0-dev-tools/packet-logs/" + file.getFileName();
        } catch (IOException e) {
            return "Export failed: " + e.getMessage();
        }
    }

    public static List<String> statsLines() {
        long now = System.currentTimeMillis();
        List<String> lines = new ArrayList<>();
        lines.add(String.format(java.util.Locale.ROOT, "In: %s/s, %.0f packets/s · Out: %s/s, %.0f packets/s (last 10 s)",
                PacketTraffic.bytes(LOG.bytesIn().average(now, 10)), LOG.packetsIn().average(now, 10),
                PacketTraffic.bytes(LOG.bytesOut().average(now, 10)), LOG.packetsOut().average(now, 10)));
        lines.add("Total: in " + PacketTraffic.bytes(LOG.bytesIn().total()) + ", out " + PacketTraffic.bytes(LOG.bytesOut().total())
                + (LOG.bytesIn().total() == 0 ? " (sizes are only known on servers, not in singleplayer)" : ""));
        for (Map.Entry<String, Long> entry : LOG.topBytes(5)) {
            lines.add("  " + PacketTraffic.bytes(entry.getValue()) + "  " + entry.getKey());
        }
        return lines;
    }

    /** Called by the decoder mixin with the size of the packet about to be read on this thread. */
    public static void noteDecodedSize(int bytes) {
        if (LOG.isRecording()) {
            DECODED_SIZE.get()[0] = bytes;
            LOG.countBytes(PacketLog.Direction.IN, bytes, System.currentTimeMillis());
        }
    }

    /** Called by the encoder mixin after an outgoing packet was encoded. */
    public static void noteEncodedSize(Object packet, int bytes) {
        if (!LOG.isRecording() || !PacketLog.nameOf(packet.getClass()).startsWith("Serverbound")) {
            return;
        }
        long now = System.currentTimeMillis();
        LOG.countBytes(PacketLog.Direction.OUT, bytes, now);
        Long id;
        synchronized (PENDING_OUT) {
            id = PENDING_OUT.remove(packet);
        }
        if (id != null) {
            LOG.setSize(id, PacketLog.Direction.OUT, PacketLog.nameOf(packet.getClass()), bytes, now);
        }
    }

    /** The inspector lives in the Canvas sidebar; every way of opening it opens that tab. */
    public static void openScreen(Minecraft client) {
        client.gui.setScreen(MacroWorkbenchScreen.createFrom(client.gui.screen(), MacroWorkbenchScreen.Tab.PACKETS));
    }

    @Override
    protected void onEnable() {
        LOG.setRecording(true);
    }

    @Override
    protected void onDisable() {
        LOG.setRecording(false);
    }

    private static int addRule(com.mojang.brigadier.context.CommandContext<me.m0dii.platform.command.ClientCommandSource> ctx,
                               String text) {
        String action = StringArgumentType.getString(ctx, "action").toLowerCase(Locale.ROOT);
        String side = StringArgumentType.getString(ctx, "side").toLowerCase(Locale.ROOT);
        PacketRules.Action parsedAction = action.equals("drop") ? PacketRules.Action.DROP
                : action.equals("break") ? PacketRules.Action.BREAK : null;
        PacketRules.Side parsedSide = switch (side) {
            case "in" -> PacketRules.Side.IN;
            case "out" -> PacketRules.Side.OUT;
            case "both" -> PacketRules.Side.BOTH;
            default -> null;
        };
        if (parsedAction == null || parsedSide == null) {
            ctx.getSource().sendFeedback(ModText.line("Packets", "Use: rule add <drop|break> <in|out|both> <packet> [text]"));
            return 0;
        }
        PacketRules.Rule rule = RULES.add(parsedAction, parsedSide, StringArgumentType.getString(ctx, "packet"), text);
        saveRules();
        ctx.getSource().sendFeedback(ModText.line("Packets", "Added: " + rule.describe()
                + (parsedAction == PacketRules.Action.BREAK ? " (stops recording when it appears; start recording first)" : "")));
        return 1;
    }

    /** Writes the log, with each packet's fields, to a capture file that can be opened later. */
    public static String saveCapture() {
        if (LOG.size() == 0) {
            return "Nothing to save. Start recording with /packets start.";
        }
        Path file = captureDir().resolve("capture-" + new SimpleDateFormat("yyyyMMdd-HHmmss").format(new Date())
                + PacketCapture.EXTENSION);
        try {
            PacketCapture.write(LOG, file);
            return "Saved " + LOG.size() + " packets to " + file.getFileName() + ". Open it with /packets load.";
        } catch (IOException e) {
            return "Save failed: " + e.getMessage();
        }
    }

    /** Opens a saved capture in the inspector, away from the live log. */
    public static void openCapture(Minecraft client, String fileName) {
        Path file = captureDir().resolve(fileName).normalize();
        if (!file.startsWith(captureDir().normalize())) {
            return;
        }
        try {
            PacketLog log = PacketCapture.read(file);
            PacketInspectorPanel.setOffline(log, fileName);
            client.gui.setScreen(MacroWorkbenchScreen.createFrom(client.gui.screen(), MacroWorkbenchScreen.Tab.PACKETS));
        } catch (IOException e) {
            if (client.player != null) {
                client.player.sendOverlayMessage(Component.literal("Could not open " + fileName + ": " + e.getMessage()));
            }
        }
    }

    /** The outgoing packet logged under this id, if it is still remembered. */
    public static Packet<?> retained(long id) {
        synchronized (RETAINED) {
            return RETAINED.get(id);
        }
    }

    /** Sends a packet to the server as the player would. Returns a message when it cannot. */
    public static String send(Packet<?> packet) {
        ClientPacketListener listener = Minecraft.getInstance().getConnection();
        if (listener == null) {
            return "Not connected to a world.";
        }
        listener.getConnection().send(packet);
        return "Sent " + PacketLog.nameOf(packet.getClass()) + ".";
    }

    /** The client's own connection: not the integrated server's side, and not server-list pings. */
    private static boolean ours(Connection connection) {
        if (connection.getReceiving() != PacketFlow.CLIENTBOUND) {
            return false;
        }
        ClientPacketListener play = Minecraft.getInstance().getConnection();
        if (play != null) {
            return play.getConnection() == connection;
        }
        PacketListener listener = connection.getPacketListener();
        return listener != null && listener.protocol() != ConnectionProtocol.STATUS;
    }

    private static String phaseOf(Connection connection) {
        PacketListener listener = connection.getPacketListener();
        return listener == null ? "play" : listener.protocol().id();
    }

    /**
     * Called from the network thread by the connection mixin. Records the packet while recording and applies the
     * rules. Returns true when a rule says to drop it.
     */
    public static boolean handle(Connection connection, PacketLog.Direction direction, Packet<?> packet) {
        try {
            boolean recording = LOG.isRecording();
            if ((!recording && RULES.isEmpty()) || !ours(connection)) {
                return false;
            }
            String phase = phaseOf(connection);
            long now = System.currentTimeMillis();
            List<Object> parts = unbundle(packet);
            int decoded = DECODED_SIZE.get()[0];
            DECODED_SIZE.get()[0] = -1;
            boolean drop = false;
            for (Object single : parts) {
                String name = PacketLog.nameOf(single.getClass());
                PacketRules.Rule rule = RULES.isEmpty() ? null
                        : RULES.match(direction, name, () -> PacketLog.describe(single, DETAIL_CHARS));
                // Parts of a bundle arrive as one packet, so only a whole packet can be dropped. And only in play:
                // dropping during login or configuration would just wedge the connection.
                boolean dropThis = rule != null && rule.action == PacketRules.Action.DROP && parts.size() == 1
                        && phase.equals("play");
                drop |= dropThis;
                long id = -1;
                if (LOG.isRecording()) {
                    // Bundles are put together after decoding, so the size belongs to a part, not the bundle.
                    int bytes = direction == PacketLog.Direction.IN && parts.size() == 1 ? decoded : -1;
                    boolean noisy = PacketLog.isNoisy(name);
                    String text = (dropThis ? "[dropped] " : "") + PacketLog.describe(single, DETAIL_CHARS);
                    List<PacketLog.Field> fields = noisy || !(single instanceof Packet<?> typed) ? List.of()
                            : PacketFields.of(typed);
                    id = LOG.add(direction, phase, name, text, fields, now, bytes);
                    if (direction == PacketLog.Direction.OUT && id >= 0) {
                        synchronized (PENDING_OUT) {
                            if (PENDING_OUT.size() > 512) {
                                PENDING_OUT.clear();
                            }
                            PENDING_OUT.put(single, id);
                        }
                        if (!noisy && phase.equals("play") && single instanceof Packet<?> typed) {
                            retain(id, typed);
                        }
                    }
                }
                if (rule != null && rule.action == PacketRules.Action.BREAK && id >= 0) {
                    breakAt(id, rule);
                }
            }
            return drop;
        } catch (RuntimeException ignored) {
            // Never let the inspector disturb networking.
            return false;
        }
    }

    private static void retain(long id, Packet<?> packet) {
        synchronized (RETAINED) {
            RETAINED.put(id, packet);
            while (RETAINED.size() > RETAINED_MAX) {
                RETAINED.remove(RETAINED.keySet().iterator().next());
            }
        }
    }

    /** A breakpoint rule matched: stop recording so the packets before it stay, and tell the player. */
    private static void breakAt(long id, PacketRules.Rule rule) {
        LOG.setBreak(id);
        LOG.setRecording(false);
        Minecraft client = Minecraft.getInstance();
        client.execute(() -> {
            INSTANCE.setEnabled(false);
            if (client.player != null) {
                client.player.sendOverlayMessage(Component.literal("Packet breakpoint: " + rule.describe()
                        + ". Recording stopped; open /packets."));
            }
        });
    }

    /** Expands bundle packets (entity spawns etc. arrive bundled) into their parts. */
    private static List<Object> unbundle(Object packet) {
        if (!packet.getClass().getSimpleName().contains("Bundle")) {
            return List.of(packet);
        }
        try {
            Method subPackets = packet.getClass().getMethod("subPackets");
            Object parts = subPackets.invoke(packet);
            if (parts instanceof Iterable<?> iterable) {
                List<Object> list = new ArrayList<>();
                for (Object part : iterable) {
                    list.add(part);
                }
                return list;
            }
        } catch (ReflectiveOperationException | RuntimeException ignored) {
            // not a bundle with parts
        }
        return List.of(packet);
    }

    @Override
    public List<String> getSettingsDisplay() {
        List<String> settings = new ArrayList<>();
        settings.add("Recording: " + (isEnabled() ? "ON" : "OFF"));
        settings.add("Open inspector");
        settings.add("Clear log");
        return settings;
    }

    @Override
    public void onSettingSelected(int settingIndex) {
        switch (settingIndex) {
            case 0 -> toggleEnabled();
            case 1 -> openScreen(Minecraft.getInstance());
            case 2 -> LOG.clear();
            default -> {
                // nothing
            }
        }
    }

    @Override
    public java.util.function.UnaryOperator<net.minecraft.client.gui.screens.Screen> screen() {
        return parent -> me.m0dii.modules.macros.gui.MacroWorkbenchScreen.create(parent, me.m0dii.modules.macros.gui.MacroWorkbenchScreen.Tab.PACKETS);
    }
}
