package me.m0dii.modules.schematics;

import com.mojang.blaze3d.platform.InputConstants;
import me.m0dii.modules.Module;
import me.m0dii.modules.optin.RestrictedModuleOptInNetworking;
import me.m0dii.platform.event.ClientTickEvents;
import me.m0dii.utils.KeybindCatalog;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/**
 * Right-clicking a ghost block places the right block, turned the right way, picking it from the inventory. Clicks that
 * do not point at a ghost block behave as usual.
 */
public final class EasyPlaceModule extends Module {
    public static final EasyPlaceModule INSTANCE = new EasyPlaceModule();
    /** Vanilla's own pause between placements while the button is held. */
    private static final int COOLDOWN_TICKS = 4;
    private static final double RAY_STEP = 0.05;

    private int cooldown;

    private EasyPlaceModule() {
        super("easy_place", "Schematic Easy Place", false);
    }

    @Override
    public void register() {
        registerPressedKeybind(KeybindCatalog.EASY_PLACE_TOGGLE.translationKey(), InputConstants.Type.KEYBOARD,
                KeybindCatalog.EASY_PLACE_TOGGLE.defaultKey(), client -> toggleEnabled());
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            if (cooldown > 0) {
                cooldown--;
            }
        });
    }

    @Override
    public boolean requiresServerSideOptIn() {
        return true;
    }

    @Override
    protected Identifier getRequiredServerOptInChannel() {
        return RestrictedModuleOptInNetworking.PRINTER_CHANNEL_ID;
    }

    /** Called when vanilla is about to use the item in hand. {@code true} means vanilla must not act. */
    public boolean handleUse() {
        Minecraft client = Minecraft.getInstance();
        if (!isEnabled() || !SchematicModule.INSTANCE.isEnabled() || !hasRequiredServerSideOptIn()
                || SchematicSession.placement() == null || client.player == null || client.level == null) {
            return false;
        }
        Vec3 eye = client.player.getEyePosition();
        Vec3 look = client.player.getViewVector(1.0f);
        double reach = client.player.blockInteractionRange();
        BlockPos previous = null;
        for (double distance = 0; distance <= reach; distance += RAY_STEP) {
            BlockPos pos = BlockPos.containing(eye.add(look.scale(distance)));
            if (pos.equals(previous)) {
                continue;
            }
            previous = pos;
            BlockState wanted = SchematicPlacer.wanted(client, pos);
            if (wanted != null && SchematicPlacer.inReach(client.player, pos)) {
                if (cooldown == 0) {
                    cooldown = COOLDOWN_TICKS;
                    report(client, wanted, SchematicPlacer.place(client, pos, wanted));
                }
                return true;
            }
            // A real block ends the view.
            BlockState actual = client.level.getBlockState(pos);
            if (!actual.getShape(client.level, pos).isEmpty() && !actual.canBeReplaced()) {
                return false;
            }
        }
        return false;
    }

    private static void report(Minecraft client, BlockState wanted, SchematicPlacer.Result result) {
        String name = wanted.getBlock().getName().getString();
        if (result == SchematicPlacer.Result.NO_ITEM) {
            client.player.sendOverlayMessage(Component.literal("No " + name + " in your inventory"));
        } else if (result == SchematicPlacer.Result.IMPOSSIBLE) {
            client.player.sendOverlayMessage(Component.literal("Cannot place " + name + " here yet"));
        }
    }
}
