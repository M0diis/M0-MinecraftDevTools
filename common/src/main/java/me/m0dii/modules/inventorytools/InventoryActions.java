package me.m0dii.modules.inventorytools;

import net.minecraft.client.Minecraft;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.*;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.Predicate;

/** Inventory moves made with the same clicks a player would use, so they work on any server. */
public final class InventoryActions {
    private InventoryActions() {
    }

    /** Containers that only hold items: sorting a furnace or a crafting grid would move ingredients around. */
    public static boolean isStorage(AbstractContainerMenu menu) {
        return menu instanceof ChestMenu || menu instanceof ShulkerBoxMenu || menu instanceof DispenserMenu
                || menu instanceof HopperMenu;
    }

    private static boolean isPlayerSlot(Slot slot) {
        return slot.container instanceof Inventory;
    }

    /** The main inventory, without the hotbar, or the container's own slots. */
    private static List<Slot> area(AbstractContainerMenu menu, boolean playerSide) {
        return menu.slots.stream()
                .filter(slot -> playerSide
                        ? isPlayerSlot(slot) && slot.getContainerSlot() >= 9 && slot.getContainerSlot() < 36
                        : !isPlayerSlot(slot) && isStorage(menu))
                .toList();
    }

    /** Merges part stacks and orders one side of the menu by item. */
    public static void sort(AbstractContainerMenu menu, boolean playerSide) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || !menu.getCarried().isEmpty()) {
            return;
        }
        // A click with something on a bundle puts it inside, so bundles stay where they are.
        List<Slot> slots = area(menu, playerSide).stream()
                .filter(slot -> !InventoryToolsModule.isLocked(slot) && slot.mayPickup(mc.player)
                        && !slot.getItem().has(DataComponents.BUNDLE_CONTENTS))
                .toList();
        merge(menu, slots);
        List<ItemStack> wanted = new ArrayList<>(slots.stream()
                .map(slot -> slot.getItem().copy())
                .filter(stack -> !stack.isEmpty())
                .toList());
        wanted.sort(Comparator.<ItemStack>comparingInt(stack -> BuiltInRegistries.ITEM.getId(stack.getItem()))
                .thenComparing(stack -> stack.getHoverName().getString())
                .thenComparingInt(ItemStack::getDamageValue)
                .thenComparing(Comparator.comparingInt(ItemStack::getCount).reversed()));
        for (int target = 0; target < wanted.size(); target++) {
            ItemStack want = wanted.get(target);
            if (ItemStack.matches(slots.get(target).getItem(), want)) {
                continue;
            }
            for (int source = target + 1; source < slots.size(); source++) {
                if (ItemStack.matches(slots.get(source).getItem(), want)) {
                    click(menu, slots.get(source));
                    click(menu, slots.get(target));
                    if (!menu.getCarried().isEmpty()) {
                        click(menu, slots.get(source));
                    }
                    break;
                }
            }
        }
    }

    private static void merge(AbstractContainerMenu menu, List<Slot> slots) {
        for (int i = 0; i < slots.size(); i++) {
            for (int j = slots.size() - 1; j > i; j--) {
                ItemStack into = slots.get(i).getItem();
                if (into.isEmpty() || into.getCount() >= into.getMaxStackSize()) {
                    break;
                }
                if (ItemStack.isSameItemSameComponents(into, slots.get(j).getItem())) {
                    click(menu, slots.get(j));
                    click(menu, slots.get(i));
                    if (!menu.getCarried().isEmpty()) {
                        click(menu, slots.get(j));
                    }
                }
            }
        }
    }

    /** Moves every unlocked stack of yours whose item the container already holds into the container. */
    public static void store(AbstractContainerMenu menu) {
        List<ItemStack> present = area(menu, false).stream().map(Slot::getItem).filter(stack -> !stack.isEmpty())
                .map(ItemStack::copy).toList();
        quickMove(menu, slot -> isPlayerSlot(slot) && !InventoryToolsModule.isLocked(slot)
                && present.stream().anyMatch(stack -> ItemStack.isSameItemSameComponents(stack, slot.getItem())));
    }

    public static void takeAll(AbstractContainerMenu menu) {
        quickMove(menu, slot -> !isPlayerSlot(slot));
    }

    private static void quickMove(AbstractContainerMenu menu, Predicate<Slot> which) {
        for (Slot slot : menu.slots) {
            if (slot.hasItem() && which.test(slot)) {
                input(menu, slot.index, 0, ContainerInput.QUICK_MOVE);
            }
        }
    }

    private static void click(AbstractContainerMenu menu, Slot slot) {
        input(menu, slot.index, 0, ContainerInput.PICKUP);
    }

    static void input(AbstractContainerMenu menu, int slot, int button, ContainerInput type) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.gameMode != null && mc.player != null) {
            mc.gameMode.handleContainerInput(menu.containerId, slot, button, type, mc.player);
        }
    }
}
