package me.m0dii.modules.worldedit;

import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import me.m0dii.modules.schematics.Schematic;
import me.m0dii.platform.command.ClientCommandRegistrationCallback;
import me.m0dii.platform.command.ClientCommandSource;
import me.m0dii.platform.command.ClientCommands;
import me.m0dii.platform.event.ClientTickEvents;
import me.m0dii.render.OverlayBufferSource;
import me.m0dii.render.OverlayRenderEvents;
import me.m0dii.utils.CustomRenderLayers;
import me.m0dii.utils.DrawUtil;
import me.m0dii.utils.ModConfig;
import me.m0dii.utils.ModText;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaternionf;

/**
 * An Axiom-style transform gizmo for the clipboard, drawn around the middle of its ghost:
 * <ul>
 *   <li>three arrows move it along X, Y and Z (hold left-click on an arrow and drag);</li>
 *   <li>three rings rotate it around X, Y and Z by any angle, in steps of the snap setting (hold Shift for one
 *       degree), and the ghost turns while you drag;</li>
 *   <li>the centre cube follows the block you look at; right-click it to paste.</li>
 * </ul>
 * It is always shown while the clipboard holds something, unless "Always show gizmo" is off in the WorldEdit
 * settings; then {@code /gizmo} raises it. Whatever is under the crosshair is drawn bold and named in the action bar.
 */
public final class WorldEditGizmo {
    private enum Handle {
        MOVE_X(0xFF4D4D, 0), MOVE_Y(0x4DFF6A, 1), MOVE_Z(0x4D8DFF, 2),
        ROT_X(0xFF4D4D, 0), ROT_Y(0x4DFF6A, 1), ROT_Z(0x4D8DFF, 2), CENTRE(0xFFFFFF, -1);

        final int color;
        final int axis;

        Handle(int color, int axis) {
            this.color = color;
            this.axis = axis;
        }

        boolean move() {
            return this == MOVE_X || this == MOVE_Y || this == MOVE_Z;
        }

        boolean rotate() {
            return this == ROT_X || this == ROT_Y || this == ROT_Z;
        }

        Vec3 vector() {
            return axis == 0 ? new Vec3(1, 0, 0) : axis == 1 ? new Vec3(0, 1, 0) : new Vec3(0, 0, 1);
        }

        String axisName() {
            return axis == 0 ? "X" : axis == 1 ? "Y" : "Z";
        }
    }

    private static final int RING_SEGMENTS = 64;
    private static final int HOVER_COLOR = 0xFFF2A6;

    private static boolean forced;
    private static boolean dismissed;
    private static @Nullable WorldEditClipboard.Content lastShown;
    private static @Nullable WorldEditClipboard.Content original;
    private static final Quaternionf ORIENTATION = new Quaternionf();
    private static BlockPos anchor = BlockPos.ZERO;

    private static @Nullable Handle dragging;
    private static BlockPos dragStartAnchor = BlockPos.ZERO;
    private static Vec3 dragStartCentre = Vec3.ZERO;
    private static double dragStartParam;
    private static final Quaternionf RING_BASE = new Quaternionf();
    private static double ringPrevAngle;
    private static double ringTotal;
    private static int ringDegrees;
    private static double ringGrabAngle;
    private static String shownLabel = "";
    private static int labelAge;

    private WorldEditGizmo() {
    }

    // ---- state ----------------------------------------------------------------------------------------------

    /** Whether the gizmo is up: something is on the clipboard and the setting (or /gizmo) asks for it. */
    public static boolean active() {
        sync();
        return WorldEditModule.INSTANCE.isEnabled() && WorldEditClipboard.content() != null
                && (forced || (ModConfig.worldEditAlwaysShowGizmo && !dismissed));
    }

    /** The block the middle of the clipboard stands on. */
    public static BlockPos anchor() {
        return anchor;
    }

    /** The corner of the ghost with the lowest coordinates. */
    public static BlockPos minCorner() {
        WorldEditClipboard.Content content = WorldEditClipboard.content();
        if (content == null) {
            return anchor;
        }
        Schematic s = content.schematic();
        return new BlockPos(anchor.getX() - s.sizeX() / 2, anchor.getY() - s.sizeY() / 2, anchor.getZ() - s.sizeZ() / 2);
    }

    public static @Nullable String dragging() {
        return dragging == null ? null : dragging.name();
    }

    /** Whether a handle is under the crosshair, so other tools keep their hands off the click. */
    static boolean isHovered() {
        return dragging != null || (active() && pick() != null);
    }

    /** A clipboard that did not come from the gizmo is a new subject: forget the rotation and place the gizmo. */
    private static void sync() {
        WorldEditClipboard.Content now = WorldEditClipboard.content();
        if (now == lastShown) {
            return;
        }
        lastShown = now;
        original = now;
        ORIENTATION.identity();
        dragging = null;
        if (now != null && WorldEditClipboard.consumeTransformed()) {
            return; // //rotate or //flip: same subject, the gizmo stays put
        }
        if (now != null) {
            dismissed = false;
            placeAnchor(now);
            WorldEditClipboard.showPreview();
        } else {
            forced = false;
        }
    }

    private static void placeAnchor(WorldEditClipboard.Content content) {
        Minecraft client = Minecraft.getInstance();
        if (client.player == null) {
            return;
        }
        Schematic s = content.schematic();
        BlockHitResult hit = lookedAt();
        BlockPos base = hit != null ? hit.getBlockPos().above() : client.player.blockPosition();
        anchor = new BlockPos(base.getX(), base.getY() + s.sizeY() / 2, base.getZ());
    }

    // ---- setup ----------------------------------------------------------------------------------------------

    public static void register() {
        ClientTickEvents.END_CLIENT_TICK.register(WorldEditGizmo::tick);
        OverlayRenderEvents.AFTER_ENTITIES.register(context -> {
            if (active()) {
                render(context.consumers() == null ? OverlayBufferSource.current() : context.consumers(),
                        context.gameRenderer().mainCamera().position());
            }
        });
        ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) -> dispatcher.register(command()));
        WorldEditFaceDrag.register();
    }

    // ---- commands -------------------------------------------------------------------------------------------

    private static LiteralArgumentBuilder<ClientCommandSource> command() {
        LiteralArgumentBuilder<ClientCommandSource> root = ClientCommands.literal("gizmo")
                .requires(WorldEditClientCommands::canUseEditCommands)
                .executes(c -> say(c.getSource(), enter(false, false)));
        root.then(ClientCommands.literal("copy").executes(c -> say(c.getSource(), enter(true, false))));
        root.then(ClientCommands.literal("cut").executes(c -> say(c.getSource(), enter(true, true))));
        root.then(ClientCommands.literal("apply")
                .executes(c -> say(c.getSource(), apply(false)))
                .then(ClientCommands.literal("-a").executes(c -> say(c.getSource(), apply(true)))));
        root.then(ClientCommands.literal("cancel").executes(c -> say(c.getSource(), cancel())));
        root.then(ClientCommands.literal("here").executes(c -> say(c.getSource(), snapToPlayer())));
        root.then(ClientCommands.literal("aim").executes(c -> say(c.getSource(), snapToAim())));
        root.then(ClientCommands.literal("reset").executes(c -> say(c.getSource(), resetRotation())));
        LiteralArgumentBuilder<ClientCommandSource> rotate = ClientCommands.literal("rotate")
                .executes(c -> say(c.getSource(), rotate('y', 90)))
                .then(ClientCommands.argument("degrees", IntegerArgumentType.integer(-3600, 3600))
                        .executes(c -> say(c.getSource(), rotate('y', IntegerArgumentType.getInteger(c, "degrees")))));
        for (char axis : new char[]{'x', 'y', 'z'}) {
            rotate.then(ClientCommands.literal(String.valueOf(axis))
                    .executes(c -> say(c.getSource(), rotate(axis, 90)))
                    .then(ClientCommands.argument("degrees", IntegerArgumentType.integer(-3600, 3600))
                            .executes(c -> say(c.getSource(),
                                    rotate(axis, IntegerArgumentType.getInteger(c, "degrees"))))));
        }
        root.then(rotate);
        root.then(ClientCommands.literal("flip").executes(c -> say(c.getSource(), flipLooking())));
        root.then(ClientCommands.literal("snap").then(ClientCommands.argument("degrees", IntegerArgumentType.integer(1, 90))
                .executes(c -> say(c.getSource(), setSnap(IntegerArgumentType.getInteger(c, "degrees"))))));
        LiteralArgumentBuilder<ClientCommandSource> move = ClientCommands.literal("move");
        for (Direction direction : Direction.values()) {
            move.then(ClientCommands.literal(direction.getName())
                    .executes(c -> say(c.getSource(), nudge(direction, 1)))
                    .then(ClientCommands.argument("blocks", IntegerArgumentType.integer(-4096, 4096))
                            .executes(c -> say(c.getSource(),
                                    nudge(direction, IntegerArgumentType.getInteger(c, "blocks"))))));
        }
        root.then(move);
        return root;
    }

    private static int say(ClientCommandSource source, @Nullable String message) {
        if (message != null && !message.isEmpty()) {
            source.sendFeedback(ModText.line("WE", message));
        }
        return 1;
    }

    private static void say(String message) {
        Minecraft client = Minecraft.getInstance();
        if (client.player != null) {
            client.player.sendSystemMessage(ModText.line("WE", message));
        }
    }

    // ---- actions --------------------------------------------------------------------------------------------

    /** Raises the gizmo on the clipboard, copying (or cutting) the selection first when asked or when it is empty. */
    static @Nullable String enter(boolean fromSelection, boolean cut) {
        Minecraft client = Minecraft.getInstance();
        if (client.player == null || client.level == null) {
            return "Join a world first.";
        }
        if (WorldEditClipboard.content() == null || fromSelection) {
            WorldEditClipboard.copy(message -> {
                if (WorldEditClipboard.content() == null) {
                    say(message);
                    return;
                }
                if (cut) {
                    WorldEditClientOps.sendClear();
                }
                say(start());
            });
            return null;
        }
        return start();
    }

    private static String start() {
        sync();
        WorldEditClipboard.Content content = WorldEditClipboard.content();
        if (content == null) {
            return "The clipboard is empty. Use //copy first.";
        }
        forced = true;
        dismissed = false;
        dragging = null;
        placeAnchor(content);
        WorldEditClipboard.showPreview();
        return "Gizmo up. Drag an arrow to move, a ring to rotate, the centre to place; right-click the centre to paste.";
    }

    static String apply(boolean skipAir) {
        if (!active()) {
            return "The gizmo is not up. Use /gizmo first.";
        }
        WorldEditClipboard.Content content = WorldEditClipboard.content();
        String result = WorldEditClipboard.pasteAt(minCorner().subtract(content.offset()), skipAir);
        dragging = null;
        if (ModConfig.worldEditAlwaysShowGizmo) {
            WorldEditClipboard.showPreview();
        } else {
            forced = false;
        }
        return result;
    }

    static String cancel() {
        if (!active()) {
            return "The gizmo is not up.";
        }
        forced = false;
        dismissed = true;
        dragging = null;
        return "Gizmo hidden until the next copy or /gizmo. The clipboard is kept.";
    }

    static String nudge(Direction direction, int blocks) {
        if (!active()) {
            return "The gizmo is not up. Use /gizmo first.";
        }
        anchor = anchor.relative(direction, blocks);
        WorldEditClipboard.touch();
        return "Gizmo at " + anchor.toShortString() + ".";
    }

    static String setSnap(int degrees) {
        ModConfig.updateAndSave(() -> ModConfig.worldEditGizmoSnapDegrees = Math.clamp(degrees, 1, 90));
        return "Gizmo rotation snaps to " + ModConfig.worldEditGizmoSnapDegrees + " degrees (Shift while dragging: 1).";
    }

    /**
     * Turns the clipboard around one axis by any angle. Around Y, positive turns clockwise seen from above (as
     * //rotate does); around X and Z it follows the right-hand rule.
     */
    static String rotate(char axis, int degrees) {
        if (!active()) {
            return "The gizmo is not up. Use /gizmo first.";
        }
        double radians = Math.toRadians(axis == 'y' ? -degrees : degrees);
        Quaternionf delta = axis == 'x' ? new Quaternionf().rotationX((float) radians)
                : axis == 'y' ? new Quaternionf().rotationY((float) radians)
                : new Quaternionf().rotationZ((float) radians);
        ORIENTATION.set(delta.mul(new Quaternionf(ORIENTATION)));
        String error = applyOrientation();
        return error != null ? error : "Rotated " + degrees + " degrees around " + axis + ".";
    }

    static String resetRotation() {
        if (!active()) {
            return "The gizmo is not up. Use /gizmo first.";
        }
        ORIENTATION.identity();
        String error = applyOrientation();
        return error != null ? error : "Rotation reset.";
    }

    /** Shows the original clipboard turned by {@link #ORIENTATION}; returns why it could not, or null. */
    private static @Nullable String applyOrientation() {
        WorldEditClipboard.Content base = original;
        if (base == null) {
            return "The clipboard is empty.";
        }
        WorldEditClipboard.Content shown;
        if (Math.abs(ORIENTATION.w) > 0.999999f) {
            shown = base;
        } else {
            Schematic turned = base.schematic().rotatedFree(ORIENTATION);
            if (turned == null) {
                return "That is too large to rotate that far.";
            }
            shown = new WorldEditClipboard.Content(turned,
                    new BlockPos(-turned.sizeX() / 2, -turned.sizeY() / 2, -turned.sizeZ() / 2));
        }
        lastShown = shown;
        WorldEditClipboard.set(shown);
        return null;
    }

    private static String flipLooking() {
        Minecraft client = Minecraft.getInstance();
        if (!active() || client.player == null) {
            return "The gizmo is not up. Use /gizmo first.";
        }
        Direction looking = client.player.getXRot() > 60 ? Direction.DOWN
                : client.player.getXRot() < -60 ? Direction.UP : client.player.getDirection();
        return WorldEditClipboard.flip(looking);
    }

    static String snapToPlayer() {
        Minecraft client = Minecraft.getInstance();
        if (!active() || client.player == null) {
            return "The gizmo is not up. Use /gizmo first.";
        }
        BlockPos at = client.player.blockPosition();
        anchor = new BlockPos(at.getX(), at.getY() + WorldEditClipboard.content().schematic().sizeY() / 2, at.getZ());
        WorldEditClipboard.touch();
        return "Gizmo at " + anchor.toShortString() + ".";
    }

    static String snapToAim() {
        BlockHitResult hit = lookedAt();
        if (!active() || hit == null) {
            return active() ? "Look at a block." : "The gizmo is not up. Use /gizmo first.";
        }
        followAim(hit);
        return "Gizmo at " + anchor.toShortString() + ".";
    }

    private static void followAim(BlockHitResult hit) {
        Schematic s = WorldEditClipboard.content().schematic();
        BlockPos base = hit.getBlockPos().above();
        BlockPos moved = new BlockPos(base.getX(), base.getY() + s.sizeY() / 2, base.getZ());
        if (!moved.equals(anchor)) {
            anchor = moved;
            WorldEditClipboard.touch();
        }
    }

    private static @Nullable BlockHitResult lookedAt() {
        Minecraft client = Minecraft.getInstance();
        if (client.player == null) {
            return null;
        }
        HitResult hit = client.player.pick(128, 1.0f, false);
        return hit instanceof BlockHitResult block && hit.getType() == HitResult.Type.BLOCK ? block : null;
    }

    // ---- geometry -------------------------------------------------------------------------------------------

    /** The middle of the ghost, which is where the arrows meet and what the rings turn around. */
    private static Vec3 centre() {
        Schematic s = WorldEditClipboard.content().schematic();
        return new Vec3(anchor.getX() + 0.5 * (s.sizeX() & 1), anchor.getY() + 0.5 * (s.sizeY() & 1),
                anchor.getZ() + 0.5 * (s.sizeZ() & 1));
    }

    static Vec3 eye() {
        return Minecraft.getInstance().player.getEyePosition();
    }

    static Vec3 look() {
        return Minecraft.getInstance().player.getLookAngle();
    }

    /** How long the arrows are: big enough for the clipboard, and never too small to grab from afar. */
    private static double length(Vec3 centre) {
        Schematic s = WorldEditClipboard.content().schematic();
        double base = Math.max(3, Math.max(s.sizeX(), Math.max(s.sizeY(), s.sizeZ())) / 2.0 + 2);
        return Math.max(base, eye().distanceTo(centre) * 0.2);
    }

    private static double ringRadius(double length) {
        return length * 0.62;
    }

    /** Distance from a ray to a segment {a, b}, and how far along the ray that closest point lies. */
    static double[] rayToSegment(Vec3 origin, Vec3 dir, Vec3 a, Vec3 b) {
        Vec3 u = b.subtract(a);
        double len = u.length();
        u = u.scale(1.0 / len);
        Vec3 w = origin.subtract(a);
        double bb = dir.dot(u);
        double dd = dir.dot(w);
        double ee = u.dot(w);
        double denom = 1 - bb * bb;
        double s;
        double t;
        if (denom < 1.0e-6) {
            s = 0;
            t = ee;
        } else {
            s = (bb * ee - dd) / denom;
            t = (ee - bb * dd) / denom;
        }
        t = Math.max(0, Math.min(len, t));
        s = Math.max(0, s);
        return new double[]{origin.add(dir.scale(s)).distanceTo(a.add(u.scale(t))), s};
    }

    private static Vec3 ringPoint(Vec3 centre, int axis, double radius, double angle) {
        Vec3[] basis = basis(axis);
        return centre.add(basis[0].scale(Math.cos(angle) * radius)).add(basis[1].scale(Math.sin(angle) * radius));
    }

    /** Two unit vectors in the plane of a ring; turning from the first to the second is positive about the axis. */
    private static Vec3[] basis(int axis) {
        Vec3 n = axis == 0 ? new Vec3(1, 0, 0) : axis == 1 ? new Vec3(0, 1, 0) : new Vec3(0, 0, 1);
        Vec3 u = axis == 0 ? new Vec3(0, 1, 0) : axis == 1 ? new Vec3(0, 0, 1) : new Vec3(1, 0, 0);
        return new Vec3[]{u, n.cross(u)};
    }

    /** The handle nearest the player's view ray, or null. */
    private static @Nullable Handle pick() {
        Minecraft client = Minecraft.getInstance();
        if (client.player == null || WorldEditClipboard.content() == null) {
            return null;
        }
        Vec3 eye = eye();
        Vec3 look = look();
        Vec3 c = centre();
        double len = length(c);
        double dist = eye.distanceTo(c);
        double tolerance = Math.max(0.3, dist * 0.028);
        double[] centreHit = rayToSegment(eye, look, c.subtract(0.001, 0, 0), c.add(0.001, 0, 0));
        if (centreHit[0] < tolerance * 1.3) {
            return Handle.CENTRE;
        }
        Handle best = null;
        double bestScore = Double.MAX_VALUE;
        for (Handle handle : new Handle[]{Handle.MOVE_X, Handle.MOVE_Y, Handle.MOVE_Z}) {
            double[] hit = rayToSegment(eye, look, c.add(handle.vector().scale(len * 0.15)), c.add(handle.vector().scale(len)));
            // Arrows win ties with the rings they cross.
            double score = hit[1] - tolerance * 2;
            if (hit[0] < tolerance && score < bestScore) {
                bestScore = score;
                best = handle;
            }
        }
        double r = ringRadius(len);
        for (Handle handle : new Handle[]{Handle.ROT_X, Handle.ROT_Y, Handle.ROT_Z}) {
            for (int i = 0; i < RING_SEGMENTS; i++) {
                double[] hit = rayToSegment(eye, look, ringPoint(c, handle.axis, r, Math.PI * 2 * i / RING_SEGMENTS),
                        ringPoint(c, handle.axis, r, Math.PI * 2 * (i + 1) / RING_SEGMENTS));
                if (hit[0] < tolerance && hit[1] < bestScore) {
                    bestScore = hit[1];
                    best = handle;
                }
            }
        }
        return best;
    }

    /** Position along an axis line (through {@code origin}) that is nearest the view ray; NaN when parallel. */
    static double axisParam(Vec3 axis, Vec3 origin) {
        Vec3 look = look();
        Vec3 w = eye().subtract(origin);
        double b = look.dot(axis);
        double d = look.dot(w);
        double e = axis.dot(w);
        double denom = 1 - b * b;
        return denom < 0.02 ? Double.NaN : (e - b * d) / denom;
    }

    /** Where the view ray crosses the plane of a ring, as an angle around the ring's axis; NaN when edge-on. */
    private static double planeAngle(int axis, Vec3 centre) {
        Vec3 n = new Vec3(axis == 0 ? 1 : 0, axis == 1 ? 1 : 0, axis == 2 ? 1 : 0);
        Vec3 look = look();
        double facing = look.dot(n);
        if (Math.abs(facing) < 0.05) {
            return Double.NaN;
        }
        double t = centre.subtract(eye()).dot(n) / facing;
        if (t < 0) {
            return Double.NaN;
        }
        Vec3 p = eye().add(look.scale(t)).subtract(centre);
        Vec3[] basis = basis(axis);
        return Math.atan2(p.dot(basis[1]), p.dot(basis[0]));
    }

    // ---- input ----------------------------------------------------------------------------------------------

    /** Called before a brush or tool sees the click. Returns true when the gizmo took it. */
    public static boolean handleClick(boolean left) {
        Minecraft client = Minecraft.getInstance();
        if (!active() || client.player == null || client.gui.screen() != null) {
            return false;
        }
        Handle handle = pick();
        if (handle == null) {
            return false;
        }
        if (handle == Handle.CENTRE && !left) {
            say(apply(false));
            return true;
        }
        if (!left) {
            return false;
        }
        Vec3 c = centre();
        if (handle.move()) {
            double param = axisParam(handle.vector(), c);
            if (Double.isNaN(param)) {
                return true;
            }
            dragStartAnchor = anchor;
            dragStartCentre = c;
            dragStartParam = param;
        } else if (handle.rotate()) {
            double angle = planeAngle(handle.axis, c);
            if (Double.isNaN(angle)) {
                return true;
            }
            dragStartCentre = c;
            RING_BASE.set(ORIENTATION);
            ringPrevAngle = angle;
            ringGrabAngle = angle;
            ringTotal = 0;
            ringDegrees = 0;
        }
        dragging = handle;
        return true;
    }

    private static void tick(Minecraft client) {
        if (client.level == null || client.player == null) {
            dragging = null;
            return;
        }
        boolean up = active();
        if (dragging != null && (!up || !client.options.keyAttack.isDown())) {
            dragging = null;
        }
        if (dragging != null) {
            drag(client);
        }
        updateLabel(client, up);
    }

    private static void drag(Minecraft client) {
        Handle handle = dragging;
        if (handle.move()) {
            double param = axisParam(handle.vector(), dragStartCentre);
            if (Double.isNaN(param)) {
                return;
            }
            int blocks = (int) Math.round(param - dragStartParam);
            Direction direction = handle == Handle.MOVE_X ? Direction.EAST
                    : handle == Handle.MOVE_Y ? Direction.UP : Direction.SOUTH;
            BlockPos moved = dragStartAnchor.relative(direction, blocks);
            if (!moved.equals(anchor)) {
                anchor = moved;
                WorldEditClipboard.touch();
            }
        } else if (handle.rotate()) {
            double angle = planeAngle(handle.axis, dragStartCentre);
            if (Double.isNaN(angle)) {
                return;
            }
            double step = angle - ringPrevAngle;
            while (step > Math.PI) {
                step -= Math.PI * 2;
            }
            while (step < -Math.PI) {
                step += Math.PI * 2;
            }
            ringTotal += step;
            ringPrevAngle = angle;
            int snap = client.player.isShiftKeyDown() ? 1 : Math.max(1, ModConfig.worldEditGizmoSnapDegrees);
            double rawDegrees = Math.toDegrees(ringTotal);
            int degrees = (int) (Math.round(rawDegrees / snap) * snap);
            // Hysteresis: stay on the current step until the pointer is clearly nearer the next one.
            if (degrees != ringDegrees && Math.abs(rawDegrees - ringDegrees) < snap * 0.5 + Math.min(1.5, snap * 0.2)) {
                degrees = ringDegrees;
            }
            if (degrees != ringDegrees) {
                ringDegrees = degrees;
                ORIENTATION.set(new Quaternionf().rotationAxis((float) Math.toRadians(degrees),
                                (float) handle.vector().x, (float) handle.vector().y, (float) handle.vector().z)
                        .mul(new Quaternionf(RING_BASE)));
                String error = applyOrientation();
                if (error != null) {
                    say(error);
                    dragging = null;
                }
            }
        } else {
            BlockHitResult hit = lookedAt();
            if (hit != null) {
                followAim(hit);
            }
        }
    }

    // ---- the label ------------------------------------------------------------------------------------------

    private static @Nullable String label(boolean up) {
        if (up) {
            Handle handle = dragging != null ? dragging : pick();
            if (handle != null) {
                boolean grabbed = dragging != null;
                if (handle.move()) {
                    return grabbed ? "Move " + handle.axisName() + ": " + anchor.toShortString()
                            : "Move along " + handle.axisName() + " - hold left-click and drag";
                }
                if (handle.rotate()) {
                    return grabbed ? "Rotate " + handle.axisName() + ": " + (ringDegrees > 0 ? "+" : "") + ringDegrees
                            + " degrees (Shift: 1 degree steps)"
                            : "Rotate around " + handle.axisName() + " - hold left-click and drag ("
                            + ModConfig.worldEditGizmoSnapDegrees + " degree steps, Shift: 1)";
                }
                return grabbed ? "Placing: " + anchor.toShortString()
                        : "Drag to place on the block you look at - right-click to paste";
            }
        }
        return WorldEditFaceDrag.label();
    }

    private static void updateLabel(Minecraft client, boolean up) {
        String text = label(up);
        if (text == null) {
            if (!shownLabel.isEmpty()) {
                shownLabel = "";
                client.player.sendOverlayMessage(Component.empty());
            }
            return;
        }
        if (!text.equals(shownLabel) || ++labelAge > 20) {
            shownLabel = text;
            labelAge = 0;
            client.player.sendOverlayMessage(Component.literal(text));
        }
    }

    // ---- rendering ------------------------------------------------------------------------------------------

    private static void render(OverlayBufferSource consumers, Vec3 camera) {
        if (WorldEditClipboard.content() == null) {
            return;
        }
        VertexConsumer visible = consumers.getBuffer(RenderTypes.LINES);
        VertexConsumer through = consumers.getBuffer(CustomRenderLayers.LINES_NO_DEPTH);
        Handle hovered = dragging != null ? dragging : pick();
        Vec3 c = centre();
        double len = length(c);
        double r = ringRadius(len);

        for (Handle handle : new Handle[]{Handle.ROT_X, Handle.ROT_Y, Handle.ROT_Z}) {
            boolean on = hovered == handle;
            int color = shade(handle, hovered);
            float width = on ? 9.0f : 3.0f;
            float alpha = alphaFor(handle, hovered);
            for (int i = 0; i < RING_SEGMENTS; i++) {
                Vec3 a = ringPoint(c, handle.axis, r, Math.PI * 2 * i / RING_SEGMENTS);
                Vec3 b = ringPoint(c, handle.axis, r, Math.PI * 2 * (i + 1) / RING_SEGMENTS);
                if (on) {
                    line(visible, through, camera, a, b, handle.color, width + 7, 0.28f);
                }
                line(visible, through, camera, a, b, color, width, alpha);
            }
            if (on) {
                protractor(visible, through, camera, c, handle, r);
            }
        }
        for (Handle handle : new Handle[]{Handle.MOVE_X, Handle.MOVE_Y, Handle.MOVE_Z}) {
            boolean on = hovered == handle;
            int color = shade(handle, hovered);
            float width = on ? 9.0f : 3.5f;
            float alpha = alphaFor(handle, hovered);
            Vec3 dir = handle.vector();
            Vec3 tip = c.add(dir.scale(len));
            Vec3 start = c.add(dir.scale(len * 0.15));
            if (on) {
                line(visible, through, camera, start, tip, handle.color, width + 7, 0.28f);
            }
            line(visible, through, camera, start, tip, color, width, alpha);
            // The head: a cone of eight lines.
            Vec3 side1 = dir.cross(Math.abs(dir.y) < 0.9 ? new Vec3(0, 1, 0) : new Vec3(1, 0, 0)).normalize();
            Vec3 side2 = dir.cross(side1).normalize();
            double headLength = len * (on ? 0.2 : 0.14);
            double headRadius = headLength * 0.4;
            Vec3 back = tip.subtract(dir.scale(headLength));
            for (int i = 0; i < 8; i++) {
                double a = Math.PI * 2 * i / 8;
                Vec3 rim = back.add(side1.scale(Math.cos(a) * headRadius)).add(side2.scale(Math.sin(a) * headRadius));
                line(visible, through, camera, tip, rim, color, width, alpha);
            }
        }
        // The centre: a cube that grows and turns white when hovered.
        boolean centreOn = hovered == Handle.CENTRE;
        double h = Math.max(0.2, len * (centreOn ? 0.07 : 0.045));
        box(visible, through, camera, c.x - h, c.y - h, c.z - h, c.x + h, c.y + h, c.z + h,
                shade(Handle.CENTRE, hovered), centreOn ? 6.0f : 3.0f, alphaFor(Handle.CENTRE, hovered));

        // The ghost's outline, rotated clipboard included.
        Schematic s = WorldEditClipboard.content().schematic();
        BlockPos min = minCorner();
        box(visible, through, camera, min.getX(), min.getY(), min.getZ(),
                min.getX() + s.sizeX(), min.getY() + s.sizeY(), min.getZ() + s.sizeZ(), 0x55FFFF, 2.0f, 0.8f);
    }

    private static int shade(Handle handle, @Nullable Handle hovered) {
        return handle == hovered ? mix(handle.color, HOVER_COLOR, 0.65) : handle.color;
    }

    /** Everything else steps back while one handle is hovered or grabbed. */
    private static float alphaFor(Handle handle, @Nullable Handle hovered) {
        return hovered == null || hovered == handle ? 1.0f : 0.3f;
    }

    private static int mix(int a, int b, double amount) {
        int r = (int) (((a >> 16) & 0xFF) * (1 - amount) + ((b >> 16) & 0xFF) * amount);
        int g = (int) (((a >> 8) & 0xFF) * (1 - amount) + ((b >> 8) & 0xFF) * amount);
        int bl = (int) ((a & 0xFF) * (1 - amount) + (b & 0xFF) * amount);
        return r << 16 | g << 8 | bl;
    }

    /** Degree ticks on the hovered ring, and while dragging the arc swept so far. */
    private static void protractor(VertexConsumer visible, VertexConsumer through, Vec3 camera, Vec3 c,
                                   Handle handle, double r) {
        for (int deg = 0; deg < 360; deg += 15) {
            double angle = Math.toRadians(deg);
            double outer = deg % 90 == 0 ? 0.16 : 0.08;
            line(visible, through, camera, ringPoint(c, handle.axis, r * (1 - outer), angle),
                    ringPoint(c, handle.axis, r * (1 + outer), angle), HOVER_COLOR, 3.0f, 0.9f);
        }
        if (dragging == handle) {
            double from = ringGrabAngle;
            double to = ringGrabAngle + Math.toRadians(ringDegrees);
            int steps = Math.max(2, Math.abs(ringDegrees) / 3);
            Vec3 previous = ringPoint(c, handle.axis, r, from);
            line(visible, through, camera, c, previous, 0xFFFFFF, 3.0f, 0.9f);
            for (int i = 1; i <= steps; i++) {
                Vec3 next = ringPoint(c, handle.axis, r * 1.04, from + (to - from) * i / steps);
                line(visible, through, camera, previous, next, 0xFFFFFF, 7.0f, 1.0f);
                previous = next;
            }
            line(visible, through, camera, c, previous, 0xFFFFFF, 4.0f, 1.0f);
        }
    }

    static void box(VertexConsumer visible, VertexConsumer through, Vec3 camera,
                    double x1, double y1, double z1, double x2, double y2, double z2, int color, float width, float alpha) {
        double[][] corners = {{x1, y1, z1}, {x2, y1, z1}, {x2, y1, z2}, {x1, y1, z2},
                {x1, y2, z1}, {x2, y2, z1}, {x2, y2, z2}, {x1, y2, z2}};
        int[][] edges = {{0, 1}, {1, 2}, {2, 3}, {3, 0}, {4, 5}, {5, 6}, {6, 7}, {7, 4}, {0, 4}, {1, 5}, {2, 6}, {3, 7}};
        for (int[] edge : edges) {
            double[] a = corners[edge[0]];
            double[] b = corners[edge[1]];
            line(visible, through, camera, new Vec3(a[0], a[1], a[2]), new Vec3(b[0], b[1], b[2]), color, width, alpha);
        }
    }

    static void line(VertexConsumer visible, VertexConsumer through, Vec3 camera,
                     Vec3 a, Vec3 b, int rgb, float width, float alpha) {
        float r = (rgb >> 16 & 0xFF) / 255.0f;
        float g = (rgb >> 8 & 0xFF) / 255.0f;
        float bl = (rgb & 0xFF) / 255.0f;
        DrawUtil.drawLineSafe(visible, a.x - camera.x, a.y - camera.y, a.z - camera.z,
                b.x - camera.x, b.y - camera.y, b.z - camera.z, r, g, bl, alpha, width);
        DrawUtil.drawLineSafe(through, a.x - camera.x, a.y - camera.y, a.z - camera.z,
                b.x - camera.x, b.y - camera.y, b.z - camera.z, r, g, bl, alpha * 0.4f, width);
    }
}
