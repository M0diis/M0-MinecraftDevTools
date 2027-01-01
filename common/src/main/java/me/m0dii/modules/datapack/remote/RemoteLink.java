package me.m0dii.modules.datapack.remote;

import com.google.gson.Gson;
import me.m0dii.modules.selectorxray.SelectorXrayEvaluator;
import me.m0dii.modules.selectorxray.SelectorXrayModule;
import me.m0dii.platform.event.ClientPlayConnectionEvents;
import me.m0dii.platform.network.ClientPlayNetworking;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/** The client's end of the datapack editing channel: sends requests in pieces and puts the answers back together. */
public final class RemoteLink implements RemoteMirror.Transport {
    public static final RemoteLink INSTANCE = new RemoteLink();
    private static final Gson GSON = new Gson();
    private static boolean registered;

    private static final class Pending {
        final CompletableFuture<byte[]> future = new CompletableFuture<>();
        final ByteArrayOutputStream body = new ByteArrayOutputStream();
    }

    private final Map<Integer, Pending> pending = new ConcurrentHashMap<>();
    private final AtomicInteger ids = new AtomicInteger(1);
    private final AtomicInteger connection = new AtomicInteger();
    /** Whether the server let us in, cached for the connection; null until asked. */
    private volatile Boolean allowed;
    private volatile String denial = "";

    private RemoteLink() {
    }

    /** Hooks the reply channel and the disconnect event; call once at start-up. */
    public static synchronized void register() {
        if (registered) {
            return;
        }
        registered = true;
        ClientPlayNetworking.registerGlobalReceiver(DatapackRemotePayloads.ReplyPayload.ID, (payload, context) -> INSTANCE.received(payload));
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> INSTANCE.reset());
        SelectorXrayModule.setRemote(new SelectorXrayModule.RemoteSource() {
            @Override
            public boolean available() {
                return INSTANCE.hasChannel();
            }

            @Override
            public CompletableFuture<SelectorXrayEvaluator.Result> evaluate(String selector) {
                return INSTANCE.ensureAllowed().thenCompose(ok -> INSTANCE.request("xray", GSON.toJson(Map.of("selector", selector)), null, 15))
                        .thenApply(bytes -> SelectorXrayEvaluator.fromWire(GSON.fromJson(new String(bytes, StandardCharsets.UTF_8),
                                SelectorXrayEvaluator.Wire.class)));
            }
        });
    }

    /** True when the server we are connected to has the mod and its editing channel. */
    public boolean hasChannel() {
        return ClientPlayNetworking.canSend(DatapackRemotePayloads.RequestPayload.ID);
    }

    /** Changes with every connection, so that work meant for one server never reaches the next. */
    public int connection() {
        return connection.get();
    }

    /** A transport that stops working when this connection ends. */
    public RemoteMirror.Transport bound(int to) {
        return (op, args, body) -> sameConnection(to).thenCompose(ok -> call(op, args, body));
    }

    public CompletableFuture<Void> sameConnection(int expected) {
        return expected == connection.get() ? CompletableFuture.completedFuture(null)
                : CompletableFuture.failedFuture(new IllegalStateException(
                        "This window belongs to an earlier connection. Run /packide again to edit here."));
    }

    private void reset() {
        connection.incrementAndGet();
        allowed = null;
        hello = null;
        denial = "";
        pending.values().forEach(p -> p.future.completeExceptionally(new IllegalStateException("Disconnected from the server.")));
        pending.clear();
    }

    private volatile com.google.gson.JsonObject hello;

    /** The server's answer to "may I edit, and what are the limits?", asked once per connection. */
    public CompletableFuture<com.google.gson.JsonObject> hello() {
        com.google.gson.JsonObject known = hello;
        if (known != null) {
            return CompletableFuture.completedFuture(known);
        }
        return request("hello", "{}", null, 15).thenApply(bytes -> {
            var parsed = GSON.fromJson(new String(bytes, StandardCharsets.UTF_8), com.google.gson.JsonObject.class);
            hello = parsed;
            allowed = parsed.get("allowed").getAsBoolean();
            denial = parsed.get("reason").getAsString();
            return parsed;
        });
    }

    /** Asks once per connection whether this player may edit; fails with the server's reason when not. */
    public CompletableFuture<Boolean> ensureAllowed() {
        Boolean known = allowed;
        if (known != null) {
            return known ? CompletableFuture.completedFuture(true) : CompletableFuture.failedFuture(new IllegalStateException(denial));
        }
        return hello().thenCompose(parsed -> allowed ? CompletableFuture.completedFuture(true)
                : CompletableFuture.failedFuture(new IllegalStateException(denial)));
    }

    public CompletableFuture<byte[]> request(String op, String args, byte[] body, int timeoutSeconds) {
        if (!hasChannel()) {
            return CompletableFuture.failedFuture(new IllegalStateException("This server does not have the M0 Dev Tools mod."));
        }
        if (args.length() > DatapackRemotePayloads.MAX_ARGS) {
            return CompletableFuture.failedFuture(new IllegalArgumentException("That request is too long to send."));
        }
        int id = ids.getAndIncrement();
        Pending slot = new Pending();
        pending.put(id, slot);
        byte[] data = body == null ? new byte[0] : body;
        int size = DatapackRemotePayloads.REQUEST_CHUNK;
        int pieces = Math.max(1, (data.length + size - 1) / size);
        for (int i = 0; i < pieces; i++) {
            int from = i * size;
            byte[] part = java.util.Arrays.copyOfRange(data, from, Math.min(data.length, from + size));
            ClientPlayNetworking.send(new DatapackRemotePayloads.RequestPayload(id, i == 0 ? op : "", i == 0 ? args : "", i,
                    i == pieces - 1, part));
        }
        return slot.future.orTimeout(timeoutSeconds, TimeUnit.SECONDS).whenComplete((value, failure) -> pending.remove(id));
    }

    private void received(DatapackRemotePayloads.ReplyPayload piece) {
        Pending slot = pending.get(piece.id());
        if (slot == null) {
            return;
        }
        slot.body.writeBytes(piece.body());
        if (!piece.last()) {
            return;
        }
        byte[] all = slot.body.toByteArray();
        if (piece.ok()) {
            slot.future.complete(all);
        } else {
            slot.future.completeExceptionally(new IllegalStateException(new String(all, StandardCharsets.UTF_8)));
        }
    }

    @Override
    public CompletableFuture<RemoteMirror.Reply> call(String op, String args, byte[] body) {
        int timeout = op.equals("apply") || op.equals("fetch") || op.equals("manifest") ? 120 : 60;
        return ensureAllowed().thenCompose(ok -> request(op, args, body, timeout)).thenApply(bytes ->
                op.equals("fetch") ? new RemoteMirror.Reply("{}", bytes) : new RemoteMirror.Reply(new String(bytes, StandardCharsets.UTF_8), null));
    }
}
