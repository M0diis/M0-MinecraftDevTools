package me.m0dii.modules.selectorxray;

import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.brigadier.StringReader;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import me.m0dii.modules.Module;
import me.m0dii.modules.selectorxray.SelectorXrayEvaluator.Result;
import me.m0dii.modules.selectorxray.SelectorXrayEvaluator.Seen;
import me.m0dii.modules.ranges.RangeMath;
import me.m0dii.platform.command.ClientCommandRegistrationCallback;
import me.m0dii.platform.command.ClientCommands;
import me.m0dii.platform.event.ClientPlayConnectionEvents;
import me.m0dii.platform.event.ClientTickEvents;
import me.m0dii.render.OverlayBufferSource;
import me.m0dii.render.OverlayRenderEvents;
import me.m0dii.render.WorldText;
import me.m0dii.utils.DrawUtil;
import me.m0dii.utils.ModText;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.commands.arguments.selector.EntitySelector;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.*;

/**
 * Selector X-ray: shows in the world which entities a target selector matches, and for the others which conditions
 * they fail. The selector is evaluated by the server's own code, as if you ran it where you stand.
 */
public class SelectorXrayModule extends Module {
    public static final SelectorXrayModule INSTANCE = new SelectorXrayModule();

    private static final int MAX_LABELS = 40;
    private static final int REFRESH_TICKS = 10;

    /** Where a selector is evaluated when there is no integrated server: a dedicated server reached by remote editing. */
    public interface RemoteSource {
        boolean available();

        java.util.concurrent.CompletableFuture<Result> evaluate(String selector);
    }

    private static volatile RemoteSource remote;

    public static void setRemote(RemoteSource source) {
        remote = source;
    }

    private volatile Result result;
    private volatile String selector;
    private int ticks;
    private boolean pending;

    private SelectorXrayModule() {
        super("selector_xray", "Selector X-ray", false);
    }

    @Override
    public void register() {
        ClientTickEvents.END_CLIENT_TICK.register(this::tick);
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> clear());
        OverlayRenderEvents.AFTER_ENTITIES.register(context -> {
            Result current = result;
            if (!isEnabled() || current == null || isClientNull()) {
                return;
            }
            OverlayBufferSource consumers = context.consumers() != null ? context.consumers() : OverlayBufferSource.current();
            if (consumers == null || context.gameRenderer() == null) {
                return;
            }
            render(current, consumers, context.gameRenderer().mainCamera());
        });
        ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) ->
                dispatcher.register(ClientCommands.literal("selectorxray")
                        .then(ClientCommands.literal("off").executes(ctx -> {
                            clear();
                            ctx.getSource().sendFeedback(ModText.line("Xray", "Selector X-ray off."));
                            return 1;
                        }))
                        .then(ClientCommands.argument("selector", StringArgumentType.greedyString()).executes(ctx -> {
                            run(StringArgumentType.getString(ctx, "selector"));
                            return 1;
                        }))));
    }

    @Override
    public void onDisable() {
        selector = null;
        result = null;
    }

    /** Stops drawing and forgets the selector. Call on the client thread. */
    public void stop() {
        clear();
    }

    private void clear() {
        selector = null;
        result = null;
        if (isEnabled()) {
            setEnabled(false);
        }
    }

    private void run(String text) {
        Minecraft client = getClient();
        IntegratedServer server = client.getSingleplayerServer();
        RemoteSource far = remote;
        if (server == null && far != null && far.available() && client.player != null) {
            far.evaluate(text).whenComplete((evaluated, failure) -> client.execute(() -> {
                if (failure != null) {
                    say(String.valueOf(failure.getCause() != null ? failure.getCause().getMessage() : failure.getMessage()));
                    return;
                }
                selector = evaluated.selector();
                result = evaluated;
                setEnabled(true);
                SelectorXrayEvaluator.describe(evaluated).forEach(this::say);
            }));
            return;
        }
        if (server == null || client.player == null) {
            say("Selector X-ray works in singleplayer and for the LAN host only: it needs the server's entity data.");
            return;
        }
        UUID uuid = client.player.getUUID();
        server.execute(() -> {
            ServerPlayer player = server.getPlayerList().getPlayer(uuid);
            if (player != null) {
                List<String> lines = show(server, player, text);
                client.execute(() -> lines.forEach(this::say));
            }
        });
    }

    private void say(String line) {
        if (getClient().player != null) {
            getClient().player.sendSystemMessage(ModText.line("Xray", line));
        }
    }

    private void tick(Minecraft client) {
        String text = selector;
        IntegratedServer server = client.getSingleplayerServer();
        RemoteSource far = server == null ? remote : null;
        if (!isEnabled() || text == null || (server == null && (far == null || !far.available())) || client.player == null
                || pending || ++ticks < REFRESH_TICKS) {
            return;
        }
        ticks = 0;
        pending = true;
        if (far != null) {
            far.evaluate(text).whenComplete((evaluated, failure) -> client.execute(() -> {
                pending = false;
                if (failure == null && text.equals(selector)) {
                    result = evaluated;
                }
            }));
            return;
        }
        UUID uuid = client.player.getUUID();
        server.execute(() -> {
            try {
                ServerPlayer player = server.getPlayerList().getPlayer(uuid);
                // The selector may have been changed or switched off while this was queued.
                if (player != null && text.equals(selector)) {
                    result = SelectorXrayEvaluator.evaluate(server, player, text);
                }
            } catch (CommandSyntaxException | RuntimeException e) {
                selector = null;
            } finally {
                client.execute(() -> pending = false);
            }
        });
    }

    /** Draws a result that was evaluated on a server. Call on the client thread. */
    public void showResult(Result evaluated) {
        selector = evaluated.selector();
        result = evaluated;
        setEnabled(true);
    }

    /** Evaluates the selector, keeps highlighting it, and describes the outcome. Call on the server thread. */
    public List<String> show(MinecraftServer server, ServerPlayer player, String text) {
        Result evaluated;
        try {
            evaluated = SelectorXrayEvaluator.evaluate(server, player, text.strip());
        } catch (CommandSyntaxException | IllegalArgumentException e) {
            return List.of(e.getMessage());
        }
        selector = evaluated.selector();
        result = evaluated;
        Minecraft.getInstance().execute(() -> setEnabled(true));

        List<String> lines = new ArrayList<>();
        lines.add(evaluated.selector() + " matches " + evaluated.matched() + " entit" + (evaluated.matched() == 1 ? "y" : "ies") + ".");
        evaluated.seen().stream().filter(Seen::matched).limit(15)
                .forEach(seen -> lines.add("  + " + seen.name()));
        evaluated.seen().stream().filter(seen -> !seen.matched()).limit(15)
                .forEach(seen -> lines.add("  - " + seen.name() + ": fails " + String.join(", ", seen.failed())));
        return lines;
    }

    // ---- rendering ----

    private void render(Result current, OverlayBufferSource consumers, Camera camera) {
        Vec3 cam = camera.position();
        VertexConsumer lines = consumers.getBuffer(RenderTypes.LINES);
        if (current.volume() != null) {
            box(lines, cam, current.volume(), 0.4f, 0.7f, 1.0f);
        }
        rings(lines, cam, current.origin(), current.max(), 0.4f, 0.7f, 1.0f);
        rings(lines, cam, current.origin(), current.min(), 1.0f, 0.75f, 0.2f);

        List<Seen> labelled = new ArrayList<>();
        for (Seen seen : current.seen()) {
            AABB box = live(seen);
            if (seen.matched()) {
                box(lines, cam, box, 0.35f, 0.9f, 0.4f);
            } else {
                box(lines, cam, box, 1.0f, 0.35f, 0.3f);
                if (seen.id() != getClient().player.getId()) {
                    labelled.add(seen);
                }
            }
        }
        labelled.stream()
                .sorted(Comparator.comparingDouble(seen -> seen.box().getCenter().distanceToSqr(cam)))
                .limit(MAX_LABELS)
                .forEach(seen -> {
                    AABB box = live(seen);
                    List<WorldText.Line> text = seen.failed().stream()
                            .map(reason -> new WorldText.Line(reason, 0xFF7B72)).toList();
                    WorldText.draw(consumers, camera,
                            new Vec3(box.getCenter().x, box.maxY + 0.4, box.getCenter().z), text);
                });
    }

    /** The entity's current box when the client still tracks it, so outlines follow movement between refreshes. */
    private AABB live(Seen seen) {
        Entity entity = getClient().level.getEntity(seen.id());
        if (entity == null) {
            return seen.box();
        }
        // Entities are drawn between their last and current tick position; the outline has to be as well, or it
        // trails the model while moving.
        float partial = getClient().getDeltaTracker().getGameTimeDeltaPartialTick(false);
        return entity.getBoundingBox().move(entity.getPosition(partial).subtract(entity.position()));
    }

    private static void box(VertexConsumer lines, Vec3 cam, AABB box, float r, float g, float b) {
        DrawUtil.drawOutlinedBoxSafe(lines, box.minX - cam.x, box.minY - cam.y, box.minZ - cam.z,
                box.maxX - cam.x, box.maxY - cam.y, box.maxZ - cam.z, r, g, b, 0.9f, 2.0f);
    }

    /** A distance limit is a sphere: draw its three great circles. */
    private static void rings(VertexConsumer lines, Vec3 cam, Vec3 centre, double radius, float r, float g, float b) {
        if (radius <= 0 || radius > 256) {
            return;
        }
        List<double[]> points = RangeMath.circle(0, 0, radius, RangeMath.segmentsFor(radius));
        Vec3 c = centre.subtract(cam);
        for (int i = 1; i < points.size(); i++) {
            double[] p = points.get(i - 1);
            double[] q = points.get(i);
            DrawUtil.drawLineSafe(lines, c.x + p[0], c.y, c.z + p[1], c.x + q[0], c.y, c.z + q[1], r, g, b, 0.7f, 2.0f);
            DrawUtil.drawLineSafe(lines, c.x + p[0], c.y + p[1], c.z, c.x + q[0], c.y + q[1], c.z, r, g, b, 0.7f, 2.0f);
            DrawUtil.drawLineSafe(lines, c.x, c.y + p[0], c.z + p[1], c.x, c.y + q[0], c.z + q[1], r, g, b, 0.7f, 2.0f);
        }
    }
}
