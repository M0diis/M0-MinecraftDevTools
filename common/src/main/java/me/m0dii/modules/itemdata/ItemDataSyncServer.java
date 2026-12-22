package me.m0dii.modules.itemdata;

import me.m0dii.modules.optin.ServerAccess;
import me.m0dii.platform.network.ServerPlayNetworking;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;

public final class ItemDataSyncServer {
    private static boolean registered = false;

    private ItemDataSyncServer() {
    }

    public static void registerReceivers() {
        if (registered) {
            return;
        }
        registered = true;

        ServerPlayNetworking.registerGlobalReceiver(ItemDataPayloads.ItemStackRequestPayload.ID, (payload, context) ->
                context.server().execute(() -> handleRequest(context.player(), payload.requestId(), payload.slotIndex())));
        ServerPlayNetworking.registerGlobalReceiver(ItemDataPayloads.ItemStackSavePayload.ID, (payload, context) ->
                context.server().execute(() -> handleSave(context.player(), payload)));
    }

    private static void handleRequest(ServerPlayer player, long requestId, int slotIndex) {
        if (!isValidInventorySlot(slotIndex)) {
            ServerPlayNetworking.send(player, new ItemDataPayloads.ItemStackResponsePayload(requestId, slotIndex, false, new CompoundTag()));
            return;
        }

        ItemStack stack = player.getInventory().getItem(slotIndex);
        if (stack == null || stack.isEmpty()) {
            ServerPlayNetworking.send(player, new ItemDataPayloads.ItemStackResponsePayload(requestId, slotIndex, false, new CompoundTag()));
            return;
        }

        CompoundTag itemData = ItemDataCodec.encodeOrEmpty(stack, player.level().registryAccess());
        ServerPlayNetworking.send(player, new ItemDataPayloads.ItemStackResponsePayload(requestId, slotIndex, true, itemData));
    }

    /** What happened to a save request: the answer that goes back to the player. */
    public record SaveOutcome(boolean success, String message, CompoundTag data) {
    }

    private static void handleSave(ServerPlayer player, ItemDataPayloads.ItemStackSavePayload payload) {
        SaveOutcome outcome = applySave(player, payload);
        ServerPlayNetworking.send(player, new ItemDataPayloads.ItemStackSaveResultPayload(payload.requestId(),
                outcome.success(), outcome.message(), outcome.data()));
    }

    /** Writes the sent item into the slot, when this player is allowed to make items. */
    public static SaveOutcome applySave(ServerPlayer player, ItemDataPayloads.ItemStackSavePayload payload) {
        // Saving can turn any item into any other one, so it needs what making items needs.
        if (!player.isCreative() && !ServerAccess.allowed(player.level().getServer(), player)) {
            return new SaveOutcome(false, "You need creative mode or permission level 2 to edit item data.",
                    new CompoundTag());
        }
        int slotIndex = payload.slotIndex();
        CompoundTag itemData = payload.itemData();
        if (!isValidInventorySlot(slotIndex)) {
            return new SaveOutcome(false, "Invalid inventory slot.", new CompoundTag());
        }
        if (itemData == null || itemData.isEmpty()) {
            return new SaveOutcome(false, "Item data cannot be empty.", new CompoundTag());
        }

        ItemStack current = player.getInventory().getItem(slotIndex);
        if (current == null || current.isEmpty()) {
            return new SaveOutcome(false, "The target slot is empty. Reopen the editor.", new CompoundTag());
        }

        CompoundTag currentData = ItemDataCodec.encodeOrEmpty(current, player.level().registryAccess());
        if (!matchesExpected(payload.expectedData(), currentData)) {
            return new SaveOutcome(false, "The item changed while editing. Reopen the editor before saving.", currentData);
        }

        ItemStack decoded = ItemDataCodec.decode(itemData, player.level().registryAccess()).orElse(ItemStack.EMPTY);
        if (decoded.isEmpty()) {
            return new SaveOutcome(false, "Invalid item data.", currentData);
        }

        player.getInventory().setItem(slotIndex, decoded);
        player.inventoryMenu.broadcastChanges();
        if (player.containerMenu != player.inventoryMenu) {
            player.containerMenu.broadcastChanges();
        }
        return new SaveOutcome(true, "Saved item data for " + describeSlot(slotIndex) + ".",
                ItemDataCodec.encodeOrEmpty(decoded, player.level().registryAccess()));
    }

    static boolean matchesExpected(CompoundTag expected, CompoundTag current) {
        return expected != null && !expected.isEmpty() && expected.equals(current);
    }

    private static boolean isValidInventorySlot(int slotIndex) {
        return slotIndex >= 0 && slotIndex <= Inventory.SLOT_OFFHAND;
    }

    private static String describeSlot(int slotIndex) {
        if (slotIndex == Inventory.SLOT_OFFHAND) {
            return "offhand";
        }
        if (slotIndex < Inventory.SELECTION_SIZE) {
            return "hotbar slot " + (slotIndex + 1);
        }
        if (slotIndex < Inventory.INVENTORY_SIZE) {
            return "inventory slot " + (slotIndex - Inventory.SELECTION_SIZE + 1);
        }
        return "slot " + slotIndex;
    }
}
