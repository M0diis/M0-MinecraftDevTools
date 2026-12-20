package me.m0dii.modules.containersearch;

import com.mojang.blaze3d.platform.InputConstants;
import me.m0dii.modules.Module;
import me.m0dii.utils.KeybindCatalog;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemContainerContents;

import java.util.Locale;

/** Ctrl+F in a container darkens every slot that does not match what was typed. */
public class ContainerSearchModule extends Module {
    public static final ContainerSearchModule INSTANCE = new ContainerSearchModule();

    private ContainerSearchModule() {
        super("container_search", "Container Search", true);
    }

    @Override
    public void register() {
        registerPressedKeybind(KeybindCatalog.CONTAINER_SEARCH.translationKey(),
                InputConstants.Type.KEYBOARD,
                KeybindCatalog.CONTAINER_SEARCH.defaultKey(),
                client -> toggleEnabled());
    }

    /**
     * Whether the item's name or id contains every word of the query, or, for shulker boxes and the like, an item
     * inside it does.
     */
    public static boolean matches(ItemStack stack, String query) {
        if (stack.isEmpty()) {
            return false;
        }
        String text = (stack.getHoverName().getString() + " " + BuiltInRegistries.ITEM.getKey(stack.getItem()))
                .toLowerCase(Locale.ROOT).replace('_', ' ');
        boolean all = true;
        for (String word : query.strip().toLowerCase(Locale.ROOT).split("\\s+")) {
            all &= text.contains(word);
        }
        if (all) {
            return true;
        }
        ItemContainerContents contents = stack.get(DataComponents.CONTAINER);
        return contents != null && contents.nonEmptyItemCopyStream().anyMatch(inner -> matches(inner, query));
    }
}
