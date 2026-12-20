package me.m0dii.modules.autoreplenish;

import com.mojang.blaze3d.platform.InputConstants;
import me.m0dii.modules.Module;
import me.m0dii.modules.inventorytools.InventoryToolsModule;
import me.m0dii.platform.event.ClientTickEvents;
import me.m0dii.utils.KeybindCatalog;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;

/** When the stack or tool in a hand runs out through use, brings the next one from the inventory. */
public class AutoReplenishModule extends Module {
    public static final AutoReplenishModule INSTANCE = new AutoReplenishModule();
    private static final int OFFHAND = 40;
    /** A stack only counts as used up this soon after the use or attack key; not after dropping or moving it. */
    private static final int USE_MEMORY_TICKS = 10;

    private final Item[] held = {Items.AIR, Items.AIR};
    private int heldSlot = -1;
    private int recentlyUsed;

    private AutoReplenishModule() {
        super("auto_replenish", "Auto Replenish", false);
    }

    @Override
    public void register() {
        registerPressedKeybind(KeybindCatalog.AUTO_REPLENISH.translationKey(),
                InputConstants.Type.KEYBOARD,
                KeybindCatalog.AUTO_REPLENISH.defaultKey(),
                client -> toggleEnabled());
        ClientTickEvents.END_CLIENT_TICK.register(this::tick);
    }

    private void tick(Minecraft client) {
        if (!isEnabled() || client.player == null || client.gameMode == null || client.gui.screen() != null
                || client.player.hasInfiniteMaterials()) {
            heldSlot = -1;
            return;
        }
        Inventory inventory = client.player.getInventory();
        int selected = inventory.getSelectedSlot();
        if (client.options.keyUse.isDown() || client.options.keyAttack.isDown()) {
            recentlyUsed = USE_MEMORY_TICKS;
        } else if (recentlyUsed > 0) {
            recentlyUsed--;
        }
        if (client.options.keyDrop.isDown()) {
            recentlyUsed = 0;
        }
        int[] hands = {selected, OFFHAND};
        for (int hand = 0; hand < hands.length; hand++) {
            var stack = inventory.getItem(hands[hand]);
            // Switching the hotbar slot is not the same as using up what was held.
            boolean sameSlot = heldSlot == selected || hand == 1 && heldSlot >= 0;
            if (stack.isEmpty() && held[hand] != Items.AIR && sameSlot && recentlyUsed > 0) {
                refill(client, inventory, hands[hand], held[hand]);
            }
            held[hand] = inventory.getItem(hands[hand]).getItem();
        }
        heldSlot = selected;
    }

    private void refill(Minecraft client, Inventory inventory, int hand, Item item) {
        for (int slot = 9; slot < 36; slot++) {
            if (inventory.getItem(slot).is(item) && !InventoryToolsModule.isLocked(slot)) {
                client.gameMode.handleContainerInput(client.player.inventoryMenu.containerId, slot, hand,
                        ContainerInput.SWAP, client.player);
                return;
            }
        }
    }
}
