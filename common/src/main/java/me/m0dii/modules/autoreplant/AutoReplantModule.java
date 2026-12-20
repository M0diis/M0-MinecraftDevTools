package me.m0dii.modules.autoreplant;

import com.mojang.blaze3d.platform.InputConstants;
import me.m0dii.modules.Module;
import me.m0dii.platform.event.ClientTickEvents;
import me.m0dii.utils.KeybindCatalog;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.NetherWartBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;

/** Plants a new seed from the hotbar where you have just harvested a grown crop. */
public class AutoReplantModule extends Module {
    public static final AutoReplantModule INSTANCE = new AutoReplantModule();
    private static final int WAIT_TICKS = 20;

    private record Harvest(Item seed, int until) {
    }

    /** Grown crops being broken, until they are gone or given up on. */
    private final Map<BlockPos, Harvest> harvests = new HashMap<>();
    /** Sprouts planted while attack is still held, which must not be broken straight away. */
    private final Set<BlockPos> sprouts = new HashSet<>();
    private int ticks;

    private AutoReplantModule() {
        super("auto_replant", "Auto Replant", false);
    }

    @Override
    public void register() {
        registerPressedKeybind(KeybindCatalog.AUTO_REPLANT.translationKey(),
                InputConstants.Type.KEYBOARD,
                KeybindCatalog.AUTO_REPLANT.defaultKey(),
                client -> toggleEnabled());
        ClientTickEvents.END_CLIENT_TICK.register(this::tick);
    }

    /** Called before a block is broken: a grown crop is gone at once, so this is the last chance to see it. */
    public void beforeBreak(BlockPos pos) {
        Minecraft client = Minecraft.getInstance();
        if (!isEnabled() || client.level == null) {
            return;
        }
        BlockState state = client.level.getBlockState(pos);
        if (isGrown(state)) {
            Item seed = state.getCloneItemStack(client.level, pos, false).getItem();
            harvests.put(pos.immutable(), new Harvest(seed, ticks + WAIT_TICKS));
        }
    }

    public boolean isProtected(BlockPos pos) {
        return isEnabled() && sprouts.contains(pos);
    }

    private static boolean isGrown(BlockState state) {
        return state.getBlock() instanceof CropBlock crop && crop.isMaxAge(state)
                || state.getBlock() instanceof NetherWartBlock && state.getValue(NetherWartBlock.AGE) == 3;
    }

    private void tick(Minecraft client) {
        ticks++;
        if (!client.options.keyAttack.isDown()) {
            sprouts.clear();
        }
        if (!isEnabled() || client.player == null || client.level == null || client.gameMode == null) {
            harvests.clear();
            return;
        }
        for (Iterator<Map.Entry<BlockPos, Harvest>> entries = harvests.entrySet().iterator(); entries.hasNext(); ) {
            var entry = entries.next();
            if (ticks > entry.getValue().until()) {
                entries.remove();
            } else if (client.level.getBlockState(entry.getKey()).isAir() && client.gui.screen() == null) {
                plant(client, entry.getKey(), entry.getValue().seed());
                if (client.options.keyAttack.isDown()) {
                    sprouts.add(entry.getKey());
                }
                entries.remove();
            }
        }
    }

    private void plant(Minecraft client, BlockPos crop, Item seed) {
        Inventory inventory = client.player.getInventory();
        int selected = inventory.getSelectedSlot();
        for (int slot = 0; slot < Inventory.getSelectionSize(); slot++) {
            if (inventory.getItem(slot).is(seed)) {
                inventory.setSelectedSlot(slot);
                BlockPos ground = crop.below();
                BlockHitResult hit = new BlockHitResult(Vec3.atCenterOf(ground).add(0, 0.5, 0), Direction.UP,
                        ground, false);
                client.gameMode.useItemOn(client.player, InteractionHand.MAIN_HAND, hit);
                inventory.setSelectedSlot(selected);
                return;
            }
        }
    }
}
