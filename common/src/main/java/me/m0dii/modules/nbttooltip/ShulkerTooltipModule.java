package me.m0dii.modules.nbttooltip;

import me.m0dii.modules.Module;
import me.m0dii.platform.client.ClientTooltipComponents;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.level.block.ShulkerBoxBlock;
import java.util.ArrayList;
import java.util.List;

public class ShulkerTooltipModule extends Module {

    public static final ShulkerTooltipModule INSTANCE = new ShulkerTooltipModule();

    private ShulkerTooltipModule() {
        super("shulker_tooltip", "Shulker Preview Tooltip", true);
    }

    @Override
    public void register() {
        // The data is only attached while the module is enabled (see ItemStackTooltipDataMixin).
        ClientTooltipComponents.register(ShulkerPreviewTooltipData.class,
                data -> new ShulkerPreviewTooltipComponent(data.stacks()));
    }

    public static boolean canPreview(ItemStack stack) {
        return stack != null
                && stack.getItem() instanceof BlockItem blockItem
                && blockItem.getBlock() instanceof ShulkerBoxBlock;
    }

    public static List<ItemStack> readContainerStacks(ItemStack stack) {
        List<ItemStack> out = new ArrayList<>();
        try {
            ItemContainerContents container = stack.getComponents().get(DataComponents.CONTAINER);
            if (container != null) {
                container.nonEmptyItemCopyStream().forEach(out::add);
            }
        } catch (Throwable ignored) {
            // Keep tooltip path safe if a modded container component misbehaves.
        }
        return out;
    }
}

