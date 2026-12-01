package me.m0dii.modules.metrics;

import me.m0dii.modules.packets.PacketTraffic;
import me.m0dii.platform.event.ClientTickEvents;
import me.m0dii.platform.network.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.Connection;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Locale;

/**
 * The numbers behind the server and packet placeholders. The server report is only requested while a placeholder
 * reads it. Without the mod on the server (or without permission) the tick rate is estimated from the time updates
 * the server sends, and mob caps are unknown.
 */
public final class Metrics {
    /** How long after the last read the report stays requested. */
    private static final long WANTED_MS = 5000;
    private static final long FRESH_MS = 3000;
    private static final int AVERAGE_SECONDS = 5;

    private static final PacketTraffic PACKETS_IN = new PacketTraffic();
    private static final PacketTraffic PACKETS_OUT = new PacketTraffic();
    private static final TickRateEstimate ESTIMATE = new TickRateEstimate();

    private static long wantedAt = -WANTED_MS;
    private static long reportedAt;
    private static MetricsPayloads.MetricsPayload report;
    private static boolean subscribed;
    private static ClientPacketListener connection;

    private Metrics() {
    }

    public static void register() {
        ClientPlayNetworking.registerGlobalReceiver(MetricsPayloads.MetricsPayload.ID, (payload, context) ->
                context.client().execute(() -> {
                    report = payload;
                    reportedAt = System.currentTimeMillis();
                }));
        ClientTickEvents.END_CLIENT_TICK.register(Metrics::tick);
    }

    private static void tick(Minecraft client) {
        if (client.getConnection() != connection) {
            connection = client.getConnection();
            subscribed = false;
            report = null;
            ESTIMATE.clear();
            PACKETS_IN.clear();
            PACKETS_OUT.clear();
        }
        if (connection == null || !ClientPlayNetworking.canSend(MetricsPayloads.SubscribePayload.ID)) {
            return;
        }
        long now = System.currentTimeMillis();
        boolean wanted = now - wantedAt < WANTED_MS;
        // Asked again while nothing arrives: the player may have been made an operator since.
        boolean unanswered = wanted && now - reportedAt > WANTED_MS && client.level != null
                && client.level.getGameTime() % 100 == 0;
        if (wanted != subscribed || unanswered) {
            ClientPlayNetworking.send(new MetricsPayloads.SubscribePayload(wanted));
            subscribed = wanted;
        }
    }

    /** Called from the network thread for every packet; only those of the client's play connection count. */
    public static void countPacket(Connection sender, boolean incoming) {
        ClientPacketListener listener = Minecraft.getInstance().getConnection();
        // In singleplayer the integrated server has a connection of its own.
        if (listener != null && listener.getConnection() == sender) {
            (incoming ? PACKETS_IN : PACKETS_OUT).add(1, System.currentTimeMillis());
        }
    }

    /** Called on the client thread for every time update of the server. */
    public static void onServerTime(long gameTime) {
        ESTIMATE.add(gameTime, System.currentTimeMillis());
    }

    private static @Nullable MetricsPayloads.MetricsPayload report() {
        long now = System.currentTimeMillis();
        wantedAt = now;
        return report != null && now - reportedAt < FRESH_MS ? report : null;
    }

    /** The value of a {@code server.*} or {@code client.packets_*} token, or {@code null} for other tokens. */
    public static @Nullable String resolve(String token) {
        return switch (token) {
            case "client.packets_in" -> perSecond(PACKETS_IN);
            case "client.packets_out" -> perSecond(PACKETS_OUT);
            case "server.tps" -> {
                MetricsPayloads.MetricsPayload current = report();
                double estimate = ESTIMATE.ticksPerSecond();
                yield current != null ? decimal(current.tps()) : estimate < 0 ? "?" : "~" + decimal(estimate);
            }
            case "server.mspt" -> {
                MetricsPayloads.MetricsPayload current = report();
                yield current == null ? "?" : decimal(current.mspt());
            }
            default -> token.startsWith("server.mobcap")
                    ? mobCap(token.substring("server.mobcap".length()), caps()) : null;
        };
    }

    private static @Nullable List<MetricsPayloads.MobCap> caps() {
        MetricsPayloads.MetricsPayload current = report();
        return current == null ? null : current.mobCaps();
    }

    /**
     * @param rest what follows {@code server.mobcap}: nothing for all categories, {@code .monster} for one as
     *             "count/cap", or {@code .monster.count} and {@code .monster.max}
     */
    static @Nullable String mobCap(String rest, @Nullable List<MetricsPayloads.MobCap> caps) {
        if (!rest.isEmpty() && !rest.startsWith(".")) {
            return null;
        }
        if (caps == null) {
            return "?";
        }
        if (rest.isEmpty()) {
            return String.join(", ", caps.stream()
                    .filter(cap -> cap.count() > 0 || cap.cap() > 0)
                    .map(cap -> cap.category() + " " + cap.count() + "/" + cap.cap())
                    .toList());
        }
        String[] parts = rest.substring(1).split("\\.", 2);
        for (MetricsPayloads.MobCap cap : caps) {
            if (cap.category().equalsIgnoreCase(parts[0])) {
                if (parts.length == 1) {
                    return cap.count() + "/" + cap.cap();
                }
                return switch (parts[1]) {
                    case "count" -> String.valueOf(cap.count());
                    case "max" -> String.valueOf(cap.cap());
                    default -> "?";
                };
            }
        }
        return "?";
    }

    private static String perSecond(PacketTraffic traffic) {
        return String.valueOf(Math.round(traffic.average(System.currentTimeMillis(), AVERAGE_SECONDS)));
    }

    private static String decimal(double value) {
        return String.format(Locale.ROOT, "%.1f", value);
    }
}
