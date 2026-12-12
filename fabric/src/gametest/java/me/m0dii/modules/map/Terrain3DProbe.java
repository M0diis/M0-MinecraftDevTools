package me.m0dii.modules.map;

import net.minecraft.client.Minecraft;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.chunk.status.ChunkStatus;

/** Lets the game tests read and drive the 3D view. */
public final class Terrain3DProbe {
    private static int targetX;
    private static int targetZ;

    private Terrain3DProbe() {
    }

    public static void setStage(int stage) {
        MapWorldView view = MapWorldView.current;
        if (view != null) {
            view.setStage(stage);
        }
    }

    /** What the timeline knows: the passes with their time and what they added. */
    public static String timeline() {
        StringBuilder text = new StringBuilder("decorated " + GenerationMonitor.decoratedChunks() + " chunks, "
                + String.format("%.0f", GenerationMonitor.averageDecorationMillis()) + " ms each\n");
        for (int step = 0; step < GenerationMonitor.STEPS.length; step++) {
            if (GenerationMonitor.stepChunks(step) == 0) {
                continue;
            }
            text.append(String.format("  %-28s %5d chunks %6.1f ms  added %s%n", GenerationMonitor.STEPS[step],
                    GenerationMonitor.stepChunks(step), GenerationMonitor.stepMillis(step),
                    GenerationMonitor.stepAdded(step, 3).stream().map(e -> e.getValue() + " " + GenerationMonitor.name(e.getKey()))
                            .toList()));
        }
        MapWorldView view = MapWorldView.current;
        if (view != null) {
            text.append("  stages: ").append(view.interestingStages());
        }
        return text.toString();
    }

    /** How many leaves the client really holds in a chunk now. */
    public static int clientLeaves(int cx, int cz) {
        var level = Minecraft.getInstance().level;
        var chunk = level.getChunkSource().getChunk(cx, cz, ChunkStatus.FULL, false);
        if (chunk == null) {
            return -1;
        }
        int[] total = new int[1];
        for (var section : chunk.getSections()) {
            section.getStates().count((state, count) -> {
                if (state.is(BlockTags.LEAVES)) {
                    total[0] += count;
                }
            });
        }
        return total[0];
    }

    /** Puts the camera over the finished chunk with most leaves that is far from the player, looking at it. */
    public static String lookAtTrees() {
        MapWorldView view = MapWorldView.current;
        if (view == null) {
            return "no view";
        }
        int most = -1;
        long best = 0;
        for (long key : view.finalKeys()) {
            if (Math.hypot((int) (key >> 32) - 375, (int) key - 375) < 22) {
                continue;
            }
            int leaves = clientLeaves((int) (key >> 32), (int) key);
            if (leaves > most) {
                most = leaves;
                best = key;
            }
        }
        if (most < 0) {
            return "none";
        }
        targetX = (int) (best >> 32);
        targetZ = (int) best;
        view.camera.place(targetX * 16 + 8, 120, targetZ * 16 - 22, 0f, 40f);
        return "chunk " + targetX + "," + targetZ + " with " + most + " leaves";
    }

    /** Moves the camera over the finished chunk where a pass wrote the most; returns its position or null. */
    public static int[] lookAtPass(int step) {
        MapWorldView view = MapWorldView.current;
        if (view == null) {
            return null;
        }
        long key = view.chunkWithMostFrom(step, 22, 375);
        if (key == 0) {
            return null;
        }
        targetX = (int) (key >> 32);
        targetZ = (int) key;
        view.camera.place(targetX * 16 + 8, 110, targetZ * 16 - 20, 0f, 40f);
        return new int[]{targetX, targetZ};
    }

    public static String describeTarget() {
        MapWorldView view = MapWorldView.current;
        return view == null ? "no view" : view.describeForTest(targetX, targetZ);
    }

    public static void togglePass(int step) {
        MapWorldView view = MapWorldView.current;
        if (view != null) {
            view.togglePassForTest(step);
        }
    }

    /** Blocks of the client's chunk that are not air, or of one kind. */
    public static int solidBlocks() {
        return count(null);
    }

    public static int lava() {
        return count(net.minecraft.world.level.block.Blocks.LAVA);
    }

    private static int count(net.minecraft.world.level.block.Block only) {
        var chunk = Minecraft.getInstance().level.getChunkSource().getChunk(targetX, targetZ, ChunkStatus.FULL, false);
        if (chunk == null) {
            return -1;
        }
        int[] total = new int[1];
        for (var section : chunk.getSections()) {
            section.getStates().count((state, count) -> {
                if (only == null ? !state.isAir() : state.is(only)) {
                    total[0] += count;
                }
            });
        }
        return total[0];
    }

    public static int targetX() {
        return targetX;
    }

    public static int targetZ() {
        return targetZ;
    }

    /** Puts the camera somewhere far from the player, where only the 3D map makes chunks. */
    public static void jumpCamera(double x, double z) {
        MapWorldView view = MapWorldView.current;
        if (view != null) {
            view.camera.place(x, 150, z, 0f, 30f);
        }
    }

    public static int holes() {
        return MapWorldView.lastHoles;
    }

    public static String stats() {
        return MapWorldView.lastStats;
    }
}
