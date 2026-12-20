package me.m0dii.modules.autotool;

import com.google.gson.JsonObject;
import com.mojang.blaze3d.platform.InputConstants;
import me.m0dii.modules.Module;
import me.m0dii.modules.PersistentSettings;
import me.m0dii.platform.event.ClientTickEvents;
import me.m0dii.utils.KeybindCatalog;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

import java.util.List;

/** Holds the fastest hotbar tool while a block is being mined, then goes back to what was held before. */
public class AutoToolModule extends Module implements PersistentSettings {
    public static final AutoToolModule INSTANCE = new AutoToolModule();
    /** A tool with this many uses left or fewer is left alone so it does not break. */
    private static final int NEARLY_BROKEN = 10;

    private boolean switchBack = true;
    private boolean saveTools = true;
    private int previousSlot = -1;
    private int chosenSlot = -1;

    private AutoToolModule() {
        super("auto_tool", "Auto Tool", false);
    }

    @Override
    public void register() {
        registerPressedKeybind(KeybindCatalog.AUTO_TOOL.translationKey(),
                InputConstants.Type.KEYBOARD,
                KeybindCatalog.AUTO_TOOL.defaultKey(),
                client -> toggleEnabled());
        ClientTickEvents.END_CLIENT_TICK.register(this::tick);
    }

    private void tick(Minecraft client) {
        if (client.player == null || client.level == null || client.gameMode == null) {
            previousSlot = -1;
            return;
        }
        boolean mining = isEnabled()
                && client.gui.screen() == null
                && client.options.keyAttack.isDown()
                && client.gameMode.getPlayerMode() == GameType.SURVIVAL
                && client.hitResult instanceof BlockHitResult hit
                && hit.getType() == HitResult.Type.BLOCK
                && !client.player.isUsingItem();
        Inventory inventory = client.player.getInventory();
        if (!mining) {
            restore(inventory);
            return;
        }
        BlockState state = client.level.getBlockState(((BlockHitResult) client.hitResult).getBlockPos());
        int held = inventory.getSelectedSlot();
        int best = held;
        float bestScore = score(inventory.getItem(held), state);
        for (int slot = 0; slot < Inventory.getSelectionSize(); slot++) {
            float score = score(inventory.getItem(slot), state);
            if (score > bestScore) {
                best = slot;
                bestScore = score;
            }
        }
        if (best != held) {
            if (previousSlot < 0) {
                previousSlot = held;
            }
            chosenSlot = best;
            inventory.setSelectedSlot(best);
        }
    }

    /** Goes back to the slot held before mining, unless the player has picked another one since. */
    private void restore(Inventory inventory) {
        if (previousSlot >= 0 && switchBack && inventory.getSelectedSlot() == chosenSlot) {
            inventory.setSelectedSlot(previousSlot);
        }
        previousSlot = -1;
    }

    /** Higher is better: getting the drops matters more than mining speed. */
    private float score(ItemStack stack, BlockState state) {
        if (saveTools && stack.isDamageableItem() && stack.getMaxDamage() - stack.getDamageValue() <= NEARLY_BROKEN) {
            return 0;
        }
        boolean getsDrops = state.requiresCorrectToolForDrops() && stack.isCorrectToolForDrops(state);
        return stack.getDestroySpeed(state) + (getsDrops ? 1000 : 0);
    }

    @Override
    public List<String> getSettingsDisplay() {
        List<String> settings = super.getSettingsDisplay();
        settings.add("Switch back afterwards: " + (switchBack ? "ON" : "OFF"));
        settings.add("Spare nearly broken tools: " + (saveTools ? "ON" : "OFF"));
        return settings;
    }

    @Override
    public void onSettingSelected(int settingIndex) {
        switch (settingIndex) {
            case 2 -> switchBack = !switchBack;
            case 3 -> saveTools = !saveTools;
            default -> super.onSettingSelected(settingIndex);
        }
    }

    @Override
    public JsonObject saveSettings() {
        JsonObject json = new JsonObject();
        json.addProperty("switchBack", switchBack);
        json.addProperty("saveTools", saveTools);
        return json;
    }

    @Override
    public void loadSettings(JsonObject settings) {
        switchBack = PersistentSettings.readBoolean(settings, "switchBack", true);
        saveTools = PersistentSettings.readBoolean(settings, "saveTools", true);
    }
}
