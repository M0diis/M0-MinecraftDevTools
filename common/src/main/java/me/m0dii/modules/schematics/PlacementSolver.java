package me.m0dii.modules.schematics;

import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.StandingAndWallBlockItem;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Finds the click and look direction that make vanilla place a wanted block state, by asking the block what it would
 * place for each candidate.
 */
final class PlacementSolver {
    /**
     * Properties the player decides while placing. Others (connections, power, water) follow from the surroundings and
     * are not compared.
     */
    private static final Set<String> CHOSEN_PROPERTIES = Set.of("facing", "axis", "half", "type", "face", "rotation",
            "orientation", "hanging", "vertical_direction", "attachment");
    private static final Map<Class<?>, Boolean> INTERACTIVE = new ConcurrentHashMap<>();

    record Click(BlockHitResult hit, float yaw, float pitch) {
    }

    private record Look(float yaw, float pitch) {
    }

    private PlacementSolver() {
    }

    /** Whether the second slab of a double slab still has to be added to the single one in the world. */
    static boolean needsSecondSlab(BlockState expected, BlockState actual) {
        return expected.getBlock() == actual.getBlock() && expected.hasProperty(BlockStateProperties.SLAB_TYPE)
                && expected.getValue(BlockStateProperties.SLAB_TYPE) == SlabType.DOUBLE
                && actual.getValue(BlockStateProperties.SLAB_TYPE) != SlabType.DOUBLE;
    }

    static boolean matches(BlockState placed, BlockState expected) {
        if (placed.getBlock() != expected.getBlock()) {
            return false;
        }
        for (Property<?> property : expected.getProperties()) {
            // The first half of a double slab may be either one.
            if (property == BlockStateProperties.SLAB_TYPE
                    && expected.getValue(BlockStateProperties.SLAB_TYPE) == SlabType.DOUBLE) {
                continue;
            }
            if (CHOSEN_PROPERTIES.contains(property.getName())
                    && !placed.getValue(property).equals(expected.getValue(property))) {
                return false;
            }
        }
        return true;
    }

    static @Nullable Click solve(Level level, LocalPlayer player, ItemStack stack, BlockPos pos, BlockState expected) {
        if (!(stack.getItem() instanceof BlockItem item)) {
            return null;
        }
        float yaw = player.getYRot();
        float pitch = player.getXRot();
        try {
            List<Look> looks = looks(expected, yaw, pitch);
            for (BlockHitResult hit : hits(level, pos, expected)) {
                if (item instanceof StandingAndWallBlockItem && !fitsWallVariant(expected, hit.getDirection())) {
                    continue;
                }
                for (Look look : looks) {
                    player.setYRot(look.yaw());
                    player.setXRot(look.pitch());
                    BlockPlaceContext context = new BlockPlaceContext(player, InteractionHand.MAIN_HAND, stack, hit);
                    if (!context.canPlace() || !context.getClickedPos().equals(pos)) {
                        continue;
                    }
                    Block block = expected.getBlock();
                    BlockState placed = block.getStateForPlacement(context);
                    if (placed != null && matches(placed, expected) && placed.canSurvive(level, pos)) {
                        return new Click(hit, look.yaw(), look.pitch());
                    }
                }
            }
            return null;
        } finally {
            player.setYRot(yaw);
            player.setXRot(pitch);
        }
    }

    /** Torches, signs and the like turn into their wall variant when a side face is clicked. */
    private static boolean fitsWallVariant(BlockState expected, Direction face) {
        boolean wall = expected.hasProperty(BlockStateProperties.HORIZONTAL_FACING);
        return wall ? face.getAxis().isHorizontal() : !face.getAxis().isHorizontal();
    }

    private static List<Look> looks(BlockState expected, float yaw, float pitch) {
        List<Look> looks = new ArrayList<>();
        // The current look comes first, so that blocks without a direction do not turn the player.
        looks.add(new Look(yaw, pitch));
        if (expected.hasProperty(BlockStateProperties.ROTATION_16)) {
            for (int i = 0; i < 16; i++) {
                looks.add(new Look(i * 22.5f, 0));
            }
        }
        for (float candidatePitch : new float[]{0, 90, -90}) {
            for (int quarter = 0; quarter < 4; quarter++) {
                looks.add(new Look(quarter * 90, candidatePitch));
            }
        }
        return looks;
    }

    private static List<BlockHitResult> hits(Level level, BlockPos pos, BlockState expected) {
        List<BlockHitResult> hits = new ArrayList<>();
        BlockState current = level.getBlockState(pos);
        if (needsSecondSlab(expected, current)) {
            boolean bottom = current.getValue(BlockStateProperties.SLAB_TYPE) == SlabType.BOTTOM;
            Direction face = bottom ? Direction.UP : Direction.DOWN;
            hits.add(new BlockHitResult(Vec3.atCenterOf(pos), face, pos, false));
            return hits;
        }
        for (Direction side : Direction.values()) {
            BlockPos neighbor = pos.relative(side);
            BlockState support = level.getBlockState(neighbor);
            // Clicking a block that reacts to clicks would open or toggle it instead.
            if (support.canBeReplaced() || isInteractive(support.getBlock())) {
                continue;
            }
            Direction face = side.getOpposite();
            Vec3 center = Vec3.atCenterOf(neighbor).add(face.getStepX() * 0.5, face.getStepY() * 0.5,
                    face.getStepZ() * 0.5);
            if (face.getAxis().isHorizontal()) {
                // The upper and lower half of a side decide between top and bottom slabs and stairs.
                hits.add(new BlockHitResult(center.add(0, -0.25, 0), face, neighbor, false));
                hits.add(new BlockHitResult(center.add(0, 0.25, 0), face, neighbor, false));
            } else {
                hits.add(new BlockHitResult(center, face, neighbor, false));
            }
        }
        // Grass, water and other replaceable blocks can be clicked directly.
        if (!current.isAir() && current.canBeReplaced()) {
            hits.add(new BlockHitResult(Vec3.atCenterOf(pos), Direction.UP, pos, false));
        }
        return hits;
    }

    private static boolean isInteractive(Block block) {
        return INTERACTIVE.computeIfAbsent(block.getClass(), type -> {
            for (Class<?> current = type; current != null && current != Block.class && current != BlockBehaviour.class;
                 current = current.getSuperclass()) {
                for (var method : current.getDeclaredMethods()) {
                    if (method.getName().equals("useWithoutItem") || method.getName().equals("useItemOn")) {
                        return true;
                    }
                }
            }
            return false;
        });
    }
}
