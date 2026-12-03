package me.m0dii.modules.worldedit;

import com.mojang.blaze3d.vertex.VertexConsumer;
import me.m0dii.modules.debugdraw.DebugDrawManager;
import me.m0dii.platform.event.ClientTickEvents;
import me.m0dii.render.OverlayBufferSource;
import me.m0dii.render.OverlayRenderEvents;
import me.m0dii.utils.CustomRenderLayers;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * Resizes the selection by its faces: look at a face of the selection box, then hold the middle mouse button and drag.
 * Dragging out of the box grows that side; dragging into it shrinks it. Works for every selection shape through the
 * box around it.
 */
public final class WorldEditFaceDrag {
    private static final int COLOR = 0xFFE066;
    private static final int DRAG_COLOR = 0xFFFFFF;

    private static @Nullable Direction hovered;
    private static @Nullable Direction dragging;
    private static BlockPos startMin = BlockPos.ZERO;
    private static BlockPos startMax = BlockPos.ZERO;
    private static Vec3 startCentre = Vec3.ZERO;
    private static double startParam;
    private static int delta;

    private WorldEditFaceDrag() {
    }

    static void register() {
        ClientTickEvents.END_CLIENT_TICK.register(WorldEditFaceDrag::tick);
        OverlayRenderEvents.AFTER_ENTITIES.register(context -> {
            WorldEditSelection selection = selection();
            if (selection != null) {
                render(context.consumers() == null ? OverlayBufferSource.current() : context.consumers(),
                        context.gameRenderer().mainCamera().position(), selection);
            }
        });
    }

    private static @Nullable WorldEditSelection selection() {
        Minecraft client = Minecraft.getInstance();
        if (client.player == null || client.level == null || !WorldEditModule.INSTANCE.isEnabled()
                || !DebugDrawManager.isSelectionEnabled()) {
            return null;
        }
        return WorldEditSelection.fromDebugDrawSelection();
    }

    public static @Nullable Direction dragging() {
        return dragging;
    }

    /** The face under the crosshair, for tests and the label. */
    public static @Nullable Direction hovered() {
        return dragging != null ? dragging : hovered;
    }

    /** Called from the key handling of every tick: takes a middle click that lands on a face. */
    static boolean tryBegin() {
        return begin(true);
    }

    /** Starts resizing the face under the crosshair without waiting for a middle click (for tests). */
    public static boolean beginDrag() {
        return begin(false);
    }

    private static boolean begin(boolean needClick) {
        Minecraft client = Minecraft.getInstance();
        if (dragging != null || client.gui.screen() != null) {
            return false;
        }
        WorldEditSelection selection = selection();
        if (selection == null) {
            return false;
        }
        Direction face = faceUnderCrosshair(selection);
        if (face == null || (needClick && !client.options.keyPickItem.consumeClick())) {
            return false;
        }
        begin(selection, face);
        return true;
    }

    static void begin(WorldEditSelection selection, Direction face) {
        dragging = face;
        startMin = selection.min();
        startMax = selection.max();
        startCentre = faceCentre(startMin, startMax, face);
        startParam = WorldEditGizmo.axisParam(normal(face), startCentre);
        delta = 0;
    }

    private static Vec3 normal(Direction face) {
        return new Vec3(face.getStepX(), face.getStepY(), face.getStepZ());
    }

    private static Vec3 faceCentre(BlockPos min, BlockPos max, Direction face) {
        double cx = (min.getX() + max.getX() + 1) / 2.0;
        double cy = (min.getY() + max.getY() + 1) / 2.0;
        double cz = (min.getZ() + max.getZ() + 1) / 2.0;
        return switch (face) {
            case EAST -> new Vec3(max.getX() + 1, cy, cz);
            case WEST -> new Vec3(min.getX(), cy, cz);
            case UP -> new Vec3(cx, max.getY() + 1, cz);
            case DOWN -> new Vec3(cx, min.getY(), cz);
            case SOUTH -> new Vec3(cx, cy, max.getZ() + 1);
            default -> new Vec3(cx, cy, min.getZ());
        };
    }

    /** The face of the selection box the view ray touches first; from inside the box, the far wall. */
    static @Nullable Direction faceUnderCrosshair(WorldEditSelection selection) {
        Minecraft client = Minecraft.getInstance();
        Vec3 eye = WorldEditGizmo.eye();
        Vec3 look = WorldEditGizmo.look();
        double[] o = {eye.x, eye.y, eye.z};
        double[] d = {look.x, look.y, look.z};
        double[] lo = {selection.min().getX(), selection.min().getY(), selection.min().getZ()};
        double[] hi = {selection.max().getX() + 1.0, selection.max().getY() + 1.0, selection.max().getZ() + 1.0};
        Direction[] negative = {Direction.WEST, Direction.DOWN, Direction.NORTH};
        Direction[] positive = {Direction.EAST, Direction.UP, Direction.SOUTH};
        double near = -Double.MAX_VALUE;
        double far = Double.MAX_VALUE;
        Direction nearFace = null;
        Direction farFace = null;
        for (int axis = 0; axis < 3; axis++) {
            if (Math.abs(d[axis]) < 1.0e-9) {
                if (o[axis] < lo[axis] || o[axis] > hi[axis]) {
                    return null;
                }
                continue;
            }
            double t1 = (lo[axis] - o[axis]) / d[axis];
            double t2 = (hi[axis] - o[axis]) / d[axis];
            Direction f1 = negative[axis];
            Direction f2 = positive[axis];
            if (t1 > t2) {
                double t = t1;
                t1 = t2;
                t2 = t;
                Direction f = f1;
                f1 = f2;
                f2 = f;
            }
            if (t1 > near) {
                near = t1;
                nearFace = f1;
            }
            if (t2 < far) {
                far = t2;
                farFace = f2;
            }
        }
        if (near > far || far < 0) {
            return null;
        }
        double t = near >= 0 ? near : far;
        Direction face = near >= 0 ? nearFace : farFace;
        if (t > 128 || face == null) {
            return null;
        }
        // A wall in front of the face hides it.
        HitResult block = client.player.pick(128, 1.0f, false);
        if (block.getType() == HitResult.Type.BLOCK && eye.distanceTo(block.getLocation()) < t - 1.5) {
            return null;
        }
        return face;
    }

    private static void tick(Minecraft client) {
        WorldEditSelection selection = selection();
        if (selection == null || client.gui.screen() != null) {
            hovered = null;
            end(false);
            return;
        }
        if (dragging != null) {
            if (!client.options.keyPickItem.isDown()) {
                end(true);
                return;
            }
            double param = WorldEditGizmo.axisParam(normal(dragging), startCentre);
            if (Double.isNaN(param)) {
                return;
            }
            int amount = (int) Math.round(param - startParam);
            int sign = dragging.getAxisDirection() == Direction.AxisDirection.POSITIVE ? 1 : -1;
            int axis = dragging.getAxis().ordinal();
            int[] min = {startMin.getX(), startMin.getY(), startMin.getZ()};
            int[] max = {startMax.getX(), startMax.getY(), startMax.getZ()};
            if (sign > 0) {
                max[axis] = Math.max(min[axis], max[axis] + amount);
            } else {
                min[axis] = Math.min(max[axis], min[axis] - amount);
            }
            delta = sign > 0 ? max[axis] - startMax.get(dragging.getAxis()) : startMin.get(dragging.getAxis()) - min[axis];
            DebugDrawManager.setSelectionBounds(new BlockPos(min[0], min[1], min[2]), new BlockPos(max[0], max[1], max[2]));
            return;
        }
        hovered = WorldEditGizmo.isHovered() ? null : faceUnderCrosshair(selection);
    }

    private static void end(boolean save) {
        if (dragging != null && save) {
            DebugDrawManager.saveSelection();
        }
        dragging = null;
    }

    /** What the action bar says, or null when no face is hovered. */
    static @Nullable String label() {
        Direction face = hovered();
        WorldEditSelection selection = selection();
        if (face == null || selection == null) {
            return null;
        }
        String size = (selection.max().getX() - selection.min().getX() + 1) + " x "
                + (selection.max().getY() - selection.min().getY() + 1) + " x "
                + (selection.max().getZ() - selection.min().getZ() + 1);
        String name = face.getName().toUpperCase(java.util.Locale.ROOT);
        return dragging != null
                ? "Resizing " + name + " face: " + (delta > 0 ? "+" : "") + delta + " (" + size + ")"
                : "Selection " + name + " face (" + size + ") - hold middle mouse and drag: out grows, in shrinks";
    }

    // ---- rendering ------------------------------------------------------------------------------------------

    private static void render(OverlayBufferSource consumers, Vec3 camera, WorldEditSelection selection) {
        VertexConsumer visible = consumers.getBuffer(RenderTypes.LINES);
        VertexConsumer through = consumers.getBuffer(CustomRenderLayers.LINES_NO_DEPTH);
        BlockPos min = selection.min();
        BlockPos max = selection.max();
        Direction face = hovered();
        for (Direction each : Direction.values()) {
            Vec3 c = faceCentre(min, max, each);
            boolean on = each == face;
            // A small grip on every face, so it is clear they can be grabbed.
            double g = on ? 0.45 : 0.22;
            Vec3 u = each.getAxis() == Direction.Axis.X ? new Vec3(0, g, 0) : new Vec3(g, 0, 0);
            Vec3 v = each.getAxis() == Direction.Axis.Y ? new Vec3(0, 0, g) : each.getAxis() == Direction.Axis.X
                    ? new Vec3(0, 0, g) : new Vec3(0, g, 0);
            int color = on ? (dragging != null ? DRAG_COLOR : COLOR) : 0xBBBBBB;
            float alpha = on ? 1.0f : 0.55f;
            WorldEditGizmo.line(visible, through, camera, c.subtract(u), c.add(u), color, on ? 6.0f : 2.5f, alpha);
            WorldEditGizmo.line(visible, through, camera, c.subtract(v), c.add(v), color, on ? 6.0f : 2.5f, alpha);
        }
        if (face == null) {
            return;
        }
        int color = dragging != null ? DRAG_COLOR : COLOR;
        double x1 = min.getX();
        double y1 = min.getY();
        double z1 = min.getZ();
        double x2 = max.getX() + 1.0;
        double y2 = max.getY() + 1.0;
        double z2 = max.getZ() + 1.0;
        // The face: a thick glowing outline with both diagonals.
        Vec3[] corners = switch (face) {
            case EAST -> new Vec3[]{new Vec3(x2, y1, z1), new Vec3(x2, y1, z2), new Vec3(x2, y2, z2), new Vec3(x2, y2, z1)};
            case WEST -> new Vec3[]{new Vec3(x1, y1, z1), new Vec3(x1, y1, z2), new Vec3(x1, y2, z2), new Vec3(x1, y2, z1)};
            case UP -> new Vec3[]{new Vec3(x1, y2, z1), new Vec3(x2, y2, z1), new Vec3(x2, y2, z2), new Vec3(x1, y2, z2)};
            case DOWN -> new Vec3[]{new Vec3(x1, y1, z1), new Vec3(x2, y1, z1), new Vec3(x2, y1, z2), new Vec3(x1, y1, z2)};
            case SOUTH -> new Vec3[]{new Vec3(x1, y1, z2), new Vec3(x2, y1, z2), new Vec3(x2, y2, z2), new Vec3(x1, y2, z2)};
            default -> new Vec3[]{new Vec3(x1, y1, z1), new Vec3(x2, y1, z1), new Vec3(x2, y2, z1), new Vec3(x1, y2, z1)};
        };
        for (int i = 0; i < 4; i++) {
            Vec3 a = corners[i];
            Vec3 b = corners[(i + 1) % 4];
            WorldEditGizmo.line(visible, through, camera, a, b, color, 14.0f, 0.3f);
            WorldEditGizmo.line(visible, through, camera, a, b, color, 7.0f, 1.0f);
        }
        WorldEditGizmo.line(visible, through, camera, corners[0], corners[2], color, 2.0f, 0.5f);
        WorldEditGizmo.line(visible, through, camera, corners[1], corners[3], color, 2.0f, 0.5f);
        // An arrow out of the face, and a shorter one into it, to say both directions work.
        Vec3 c = faceCentre(min, max, face);
        Vec3 n = normal(face);
        Vec3 out = c.add(n.scale(1.6));
        Vec3 in = c.subtract(n.scale(1.0));
        Vec3 side = face.getAxis() == Direction.Axis.Y ? new Vec3(1, 0, 0) : new Vec3(0, 1, 0);
        WorldEditGizmo.line(visible, through, camera, in, out, color, 6.0f, 1.0f);
        for (double s : new double[]{-0.3, 0.3}) {
            WorldEditGizmo.line(visible, through, camera, out, out.subtract(n.scale(0.5)).add(side.scale(s)), color, 6.0f, 1.0f);
        }
    }
}
