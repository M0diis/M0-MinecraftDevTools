package me.m0dii.modules.inventorytools;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.blaze3d.platform.InputConstants;
import me.m0dii.modules.Module;
import me.m0dii.modules.PersistentSettings;
import me.m0dii.modules.state.ModuleStateStore;
import me.m0dii.utils.KeybindCatalog;
import net.minecraft.world.inventory.Slot;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

/** Sort, store and take-all buttons in containers, and slot locks that all of them (and dropping) leave alone. */
public class InventoryToolsModule extends Module implements PersistentSettings {
    public static final InventoryToolsModule INSTANCE = new InventoryToolsModule();

    private boolean buttons = true;
    private boolean middleClickSort = true;
    /** Locked places in the player's inventory: 0-8 hotbar, 9-35 main, 40 offhand. */
    private final Set<Integer> locked = new TreeSet<>();

    private InventoryToolsModule() {
        super("inventory_tools", "Inventory Tools", true);
    }

    @Override
    public void register() {
        registerPressedKeybind(KeybindCatalog.INVENTORY_TOOLS.translationKey(),
                InputConstants.Type.KEYBOARD,
                KeybindCatalog.INVENTORY_TOOLS.defaultKey(),
                client -> toggleEnabled());
    }

    public boolean buttons() {
        return buttons;
    }

    public boolean middleClickSort() {
        return middleClickSort;
    }

    /** Whether the slot with this index in the player's inventory is locked; never while the module is off. */
    public static boolean isLocked(int inventorySlot) {
        return INSTANCE.isEnabled() && INSTANCE.locked.contains(inventorySlot);
    }

    public static boolean isLocked(Slot slot) {
        return slot.container instanceof net.minecraft.world.entity.player.Inventory && isLocked(slot.getContainerSlot());
    }

    public void toggleLock(Slot slot) {
        int index = slot.getContainerSlot();
        if (!locked.remove(index)) {
            locked.add(index);
        }
        ModuleStateStore.onSettingsChanged(this);
    }

    @Override
    public List<String> getSettingsDisplay() {
        List<String> settings = new ArrayList<>(super.getSettingsDisplay());
        settings.add("Container buttons: " + (buttons ? "ON" : "OFF"));
        settings.add("Middle click sorts: " + (middleClickSort ? "ON" : "OFF"));
        settings.add("Unlock all slots (" + locked.size() + " locked, Alt+click to lock)");
        return settings;
    }

    @Override
    public void onSettingSelected(int settingIndex) {
        switch (settingIndex) {
            case 2 -> buttons = !buttons;
            case 3 -> middleClickSort = !middleClickSort;
            case 4 -> locked.clear();
            default -> super.onSettingSelected(settingIndex);
        }
    }

    @Override
    public JsonObject saveSettings() {
        JsonObject json = new JsonObject();
        json.addProperty("buttons", buttons);
        json.addProperty("middleClickSort", middleClickSort);
        JsonArray slots = new JsonArray();
        locked.forEach(slots::add);
        json.add("locked", slots);
        return json;
    }

    @Override
    public void loadSettings(JsonObject settings) {
        buttons = PersistentSettings.readBoolean(settings, "buttons", true);
        middleClickSort = PersistentSettings.readBoolean(settings, "middleClickSort", true);
        locked.clear();
        if (settings.get("locked") instanceof JsonArray slots) {
            for (JsonElement slot : slots) {
                locked.add(slot.getAsInt());
            }
        }
    }
}
