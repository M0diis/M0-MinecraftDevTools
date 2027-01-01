package me.m0dii.modules.inventorymove;

import me.m0dii.mixin.RecipeBookComponentAccessor;
import me.m0dii.modules.Module;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.recipebook.RecipeBookComponent;

public class InventoryMoveModule extends Module {

    public static final InventoryMoveModule INSTANCE = new InventoryMoveModule();

    private InventoryMoveModule() {
        super("inventory_move", "Inventory Move", true);
    }

    /** Whether letters go into a text field of the screen, the recipe book's search included. */
    public static boolean typing(Screen screen) {
        GuiEventListener focused = screen.getFocused();
        if (focused instanceof RecipeBookComponent<?> book) {
            EditBox search = ((RecipeBookComponentAccessor) book).m0dev$searchBox();
            return search != null && search.isFocused();
        }
        return focused instanceof EditBox;
    }
}
