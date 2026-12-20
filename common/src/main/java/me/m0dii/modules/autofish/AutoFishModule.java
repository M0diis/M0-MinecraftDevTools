package me.m0dii.modules.autofish;

import com.mojang.blaze3d.platform.InputConstants;
import me.m0dii.mixin.FishingHookAccessor;
import me.m0dii.modules.Module;
import me.m0dii.platform.event.ClientTickEvents;
import me.m0dii.utils.KeybindCatalog;
import net.minecraft.client.Minecraft;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** Reels in when a fish bites and casts again. The first cast is yours. */
public class AutoFishModule extends Module {
    public static final AutoFishModule INSTANCE = new AutoFishModule();
    private static final int RECAST_TICKS = 20;
    /** A rod with this many uses left or fewer is not cast again. */
    private static final int NEARLY_BROKEN = 5;

    private int recastIn;
    private InteractionHand hand;

    private AutoFishModule() {
        super("auto_fish", "Auto Fish", false);
    }

    @Override
    public void register() {
        registerPressedKeybind(KeybindCatalog.AUTO_FISH.translationKey(),
                InputConstants.Type.KEYBOARD,
                KeybindCatalog.AUTO_FISH.defaultKey(),
                client -> toggleEnabled());
        ClientTickEvents.END_CLIENT_TICK.register(this::tick);
    }

    private void tick(Minecraft client) {
        if (!isEnabled() || client.player == null || client.gameMode == null || client.gui.screen() != null) {
            recastIn = 0;
            return;
        }
        if (recastIn > 0) {
            if (--recastIn == 0 && client.player.fishing == null) {
                ItemStack rod = client.player.getItemInHand(hand);
                if (rod.is(Items.FISHING_ROD) && rod.getMaxDamage() - rod.getDamageValue() > NEARLY_BROKEN) {
                    use(client);
                }
            }
            return;
        }
        if (client.player.fishing instanceof FishingHookAccessor hook && hook.m0dev$isBiting()) {
            hand = client.player.getMainHandItem().is(Items.FISHING_ROD)
                    ? InteractionHand.MAIN_HAND : InteractionHand.OFF_HAND;
            if (client.player.getItemInHand(hand).is(Items.FISHING_ROD)) {
                use(client);
                recastIn = RECAST_TICKS;
            }
        }
    }

    private void use(Minecraft client) {
        client.gameMode.useItem(client.player, hand);
        client.player.swing(hand, client.player.getItemInHand(hand).getInteractAnimation(), false);
    }
}
