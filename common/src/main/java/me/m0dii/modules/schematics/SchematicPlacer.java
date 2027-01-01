package me.m0dii.modules.schematics;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import org.jetbrains.annotations.Nullable;

/** Places one block of the schematic the way a player would: pick the item, look, and click. Client thread only. */
final class SchematicPlacer {
    enum Result {
        PLACED,
        /** The item was moved into the hand from the inventory; place on the next tick. */
        FETCHED,
        NO_ITEM,
        /** No click would give the wanted block here: nothing to build against, or it is out of reach. */
        IMPOSSIBLE
    }

    private SchematicPlacer() {
    }

    /** The block the placement wants at a position, if it is on a shown layer and not there yet. */
    static @Nullable BlockState wanted(Minecraft client, BlockPos pos) {
        SchematicSession.Placement placement = SchematicSession.placement();
        if (placement == null || client.level == null || !placement.dimension().equals(client.level.dimension())) {
            return null;
        }
        BlockPos at = pos.subtract(placement.origin());
        int layer = SchematicSession.layer();
        BlockState expected = layer >= 0 && at.getY() != layer ? null
                : placement.schematic().get(at.getX(), at.getY(), at.getZ());
        // Second halves of doors and beds come with the first one.
        if (expected == null || SchematicSession.itemCount(expected) == 0
                || !(expected.getBlock().asItem() instanceof BlockItem)) {
            return null;
        }
        BlockState actual = client.level.getBlockState(pos);
        return actual.canBeReplaced() && actual.getBlock() != expected.getBlock()
                || PlacementSolver.needsSecondSlab(expected, actual) ? expected : null;
    }

    static boolean inReach(LocalPlayer player, BlockPos pos) {
        double reach = player.blockInteractionRange();
        return new AABB(pos).distanceToSqr(player.getEyePosition()) <= reach * reach;
    }

    static Result place(Minecraft client, BlockPos pos, BlockState expected) {
        LocalPlayer player = client.player;
        if (player == null || client.gameMode == null || client.level == null || !inReach(player, pos)
                || player.isSpectator() || !player.mayBuild()) {
            return Result.IMPOSSIBLE;
        }
        Item item = expected.getBlock().asItem();
        // Solved first, so that the inventory is only touched for blocks that can be placed.
        PlacementSolver.Click click = PlacementSolver.solve(client.level, player, new ItemStack(item), pos, expected);
        if (click == null) {
            return Result.IMPOSSIBLE;
        }
        Result held = hold(client, player, item);
        if (held != Result.PLACED) {
            return held;
        }
        float yaw = player.getYRot();
        float pitch = player.getXRot();
        boolean turned = yaw != click.yaw() || pitch != click.pitch();
        try {
            if (turned) {
                // The server decides the direction of the block from the rotation it last received.
                look(client, player, click.yaw(), click.pitch());
            }
            if (client.gameMode.useItemOn(player, InteractionHand.MAIN_HAND, click.hit()).consumesAction()) {
                player.swing(InteractionHand.MAIN_HAND, player.getMainHandItem().getInteractAnimation(), false);
                return Result.PLACED;
            }
            return Result.IMPOSSIBLE;
        } finally {
            if (turned) {
                look(client, player, yaw, pitch);
            }
        }
    }

    private static void look(Minecraft client, LocalPlayer player, float yaw, float pitch) {
        player.setYRot(yaw);
        player.setXRot(pitch);
        if (client.getConnection() != null) {
            client.getConnection().send(new ServerboundMovePlayerPacket.Rot(yaw, pitch, player.onGround(),
                    player.horizontalCollision));
        }
    }

    /** Gets the item into the main hand; {@link Result#PLACED} means it is there now. */
    private static Result hold(Minecraft client, LocalPlayer player, Item item) {
        Inventory inventory = player.getInventory();
        if (player.getMainHandItem().is(item)) {
            return Result.PLACED;
        }
        for (int slot = 0; slot < Inventory.getSelectionSize(); slot++) {
            if (inventory.getItem(slot).is(item)) {
                inventory.setSelectedSlot(slot);
                return Result.PLACED;
            }
        }
        int selected = inventory.getSelectedSlot();
        if (player.hasInfiniteMaterials()) {
            // As when picking a block: an empty slot first, else what is held moves into the inventory if there is room.
            int slot = selected;
            int free = inventory.getFreeSlot();
            if (free >= 0 && free < Inventory.getSelectionSize()) {
                slot = free;
            } else if (free >= 0) {
                ItemStack held = inventory.getItem(selected);
                inventory.setItem(free, held);
                client.gameMode.handleCreativeModeItemAdd(held, free);
            }
            ItemStack stack = new ItemStack(item);
            inventory.setItem(slot, stack);
            inventory.setSelectedSlot(slot);
            // Hotbar slots are 36 to 44 in the inventory menu.
            client.gameMode.handleCreativeModeItemAdd(stack, 36 + slot);
            return Result.PLACED;
        }
        // Menu slots 9 to 35 are the main inventory and match the inventory's own numbering.
        for (int slot = Inventory.getSelectionSize(); slot < 36; slot++) {
            if (inventory.getItem(slot).is(item) && player.containerMenu == player.inventoryMenu) {
                client.gameMode.handleContainerInput(player.inventoryMenu.containerId, slot, selected,
                        ContainerInput.SWAP, player);
                return Result.FETCHED;
            }
        }
        return Result.NO_ITEM;
    }
}
