package me.m0dii.modules.map;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.level.levelgen.Heightmap;

import java.util.HashSet;
import java.util.Set;

/**
 * A camera that flies: WASD along the view, Space and Shift up and down, drag to look, right drag to pan, scroll to
 * move forward and back. Speed follows the height above the ground, so it feels the same at a cliff and in the clouds,
 * and movement eases in and out.
 */
final class FlyCamera {
    private static final double LOOK_SPEED = 0.18;
    private static final double MIN_SPEED = 8.0;
    private static final double MAX_SPEED = 600.0;

    double x;
    double y;
    double z;
    float yaw;
    float pitch;
    private double velocityX;
    private double velocityY;
    private double velocityZ;
    private double impulseX;
    private double impulseY;
    private double impulseZ;
    private double ground = Double.NaN;
    private double lastGround = Double.NaN;
    private final Set<Integer> held = new HashSet<>();

    void place(double x, double y, double z, float yaw, float pitch) {
        this.x = x;
        this.y = y;
        this.z = z;
        this.yaw = yaw;
        this.pitch = pitch;
        velocityX = velocityY = velocityZ = 0;
    }

    void press(int key) {
        held.add(key);
    }

    void release(int key) {
        held.remove(key);
    }

    void releaseAll() {
        held.clear();
    }

    static boolean isFlightKey(int key) {
        return key == InputConstants.KEY_W || key == InputConstants.KEY_A || key == InputConstants.KEY_S
                || key == InputConstants.KEY_D || key == InputConstants.KEY_Q || key == InputConstants.KEY_E
                || key == InputConstants.KEY_SPACE || key == InputConstants.KEY_LSHIFT
                || key == InputConstants.KEY_LCONTROL || key == InputConstants.KEY_LALT;
    }

    /** Mouse look, as in the game: moving right turns right and moving down looks down. */
    void look(double dx, double dy) {
        yaw += (float) (dx * LOOK_SPEED);
        pitch = (float) Math.clamp(pitch + dy * LOOK_SPEED, -89.0, 89.0);
    }

    /** Right drag: slides the view sideways and up or down. */
    void pan(double dx, double dy) {
        double scale = speed() * 0.012;
        double yawRad = Math.toRadians(yaw);
        impulseX += Math.cos(yawRad) * dx * scale;
        impulseZ += Math.sin(yawRad) * dx * scale;
        impulseY += dy * scale;
    }

    /** Scroll: a step forward or back along the view. */
    void dolly(double notches) {
        double[] forward = forward();
        double step = speed() * 0.35 * notches;
        impulseX += forward[0] * step;
        impulseY += forward[1] * step;
        impulseZ += forward[2] * step;
    }

    private double[] forward() {
        double yawRad = Math.toRadians(yaw);
        double pitchRad = Math.toRadians(pitch);
        return new double[]{-Math.sin(yawRad) * Math.cos(pitchRad), -Math.sin(pitchRad), Math.cos(yawRad) * Math.cos(pitchRad)};
    }

    /** Blocks per second: faster the higher up, so that a whole region can be crossed from the air. */
    private double speed() {
        double base = Double.isNaN(ground) ? 30.0 : Math.clamp((y - ground) * 0.9, MIN_SPEED, MAX_SPEED);
        if (held.contains(InputConstants.KEY_LCONTROL)) {
            base *= 4;
        }
        if (held.contains(InputConstants.KEY_LALT)) {
            base *= 0.2;
        }
        return base;
    }

    /**
     * @param anchorX the chunk the camera may not leave far from, or NaN to roam freely
     */
    void update(float seconds, ClientLevel level, double anchorX, double anchorZ) {
        seconds = Math.min(seconds, 0.1f);
        int bx = (int) Math.floor(x);
        int bz = (int) Math.floor(z);
        ground = level.getChunkSource().getChunk(bx >> 4, bz >> 4, net.minecraft.world.level.chunk.status.ChunkStatus.FULL, false) == null
                ? Double.NaN : level.getHeight(Heightmap.Types.WORLD_SURFACE, bx, bz);

        double forwardInput = (held.contains(InputConstants.KEY_W) ? 1 : 0) - (held.contains(InputConstants.KEY_S) ? 1 : 0);
        double strafeInput = (held.contains(InputConstants.KEY_D) ? 1 : 0) - (held.contains(InputConstants.KEY_A) ? 1 : 0);
        double riseInput = (held.contains(InputConstants.KEY_SPACE) || held.contains(InputConstants.KEY_E) ? 1 : 0)
                - (held.contains(InputConstants.KEY_LSHIFT) || held.contains(InputConstants.KEY_Q) ? 1 : 0);
        double speed = speed();
        double[] forward = forward();
        double yawRad = Math.toRadians(yaw);
        double wantX = (forward[0] * forwardInput - Math.cos(yawRad) * strafeInput) * speed;
        double wantY = (forward[1] * forwardInput + riseInput) * speed;
        double wantZ = (forward[2] * forwardInput - Math.sin(yawRad) * strafeInput) * speed;

        double ease = 1.0 - Math.exp(-seconds * 9.0);
        velocityX += (wantX - velocityX) * ease;
        velocityY += (wantY - velocityY) * ease;
        velocityZ += (wantZ - velocityZ) * ease;
        x += velocityX * seconds + impulseX;
        y += velocityY * seconds + impulseY;
        z += velocityZ * seconds + impulseZ;
        impulseX = impulseY = impulseZ = 0;

        if (!Double.isNaN(ground)) {
            lastGround = ground;
            y = Math.max(y, ground + 2.0);
        } else if (!Double.isNaN(lastGround)) {
            // Over a chunk that has not arrived: do not sink below the last ground that was known.
            y = Math.max(y, lastGround + 2.0);
        }
        y = Math.clamp(y, level.getMinY() + 2.0, level.getMaxY() + 600.0);
        if (!Double.isNaN(anchorX)) {
            double limit = (MapWorldView.MAX_FLIGHT_RADIUS) * 16.0;
            x = Math.clamp(x, anchorX * 16 - limit, anchorX * 16 + 16 + limit);
            z = Math.clamp(z, anchorZ * 16 - limit, anchorZ * 16 + 16 + limit);
        }
    }

    boolean moving() {
        return Math.abs(velocityX) + Math.abs(velocityY) + Math.abs(velocityZ) > 0.5;
    }
}
