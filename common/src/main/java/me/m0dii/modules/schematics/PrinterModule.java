package me.m0dii.modules.schematics;

import com.mojang.blaze3d.platform.InputConstants;
import me.m0dii.modules.Module;
import me.m0dii.modules.optin.RestrictedModuleOptInNetworking;
import me.m0dii.platform.event.ClientTickEvents;
import me.m0dii.utils.KeybindCatalog;
import me.m0dii.utils.ModConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Builds the placed schematic around the player, lowest and nearest blocks first, within normal reach. */
public final class PrinterModule extends Module {
    public static final PrinterModule INSTANCE = new PrinterModule();
    /** How long a position is left alone after an attempt, so the server has time to answer. */
    private static final int RETRY_TICKS = 20;

    private final Map<BlockPos, Long> waiting = new HashMap<>();
    private long ticks;

    private PrinterModule() {
        super("schematic_printer", "Schematic Printer", false);
    }

    @Override
    public void register() {
        registerPressedKeybind(KeybindCatalog.PRINTER_TOGGLE.translationKey(), InputConstants.Type.KEYBOARD,
                KeybindCatalog.PRINTER_TOGGLE.defaultKey(), client -> {
                    toggleEnabled();
                    if (client.player != null) {
                        client.player.sendOverlayMessage(Component.literal("Printer " + (isEnabled() ? "ON" : "OFF")));
                    }
                });
        ClientTickEvents.END_CLIENT_TICK.register(this::tick);
    }

    @Override
    public boolean requiresServerSideOptIn() {
        return true;
    }

    @Override
    protected Identifier getRequiredServerOptInChannel() {
        return RestrictedModuleOptInNetworking.PRINTER_CHANNEL_ID;
    }

    private void tick(Minecraft client) {
        ticks++;
        // Not while a screen is open: the player's hands and inventory are in use.
        if (!isEnabled() || !SchematicModule.INSTANCE.isEnabled() || SchematicSession.placement() == null
                || client.player == null || client.level == null || client.gui.screen() != null
                || client.player.isUsingItem() || !hasRequiredServerSideOptIn()) {
            waiting.clear();
            return;
        }
        waiting.values().removeIf(until -> until <= ticks);
        int reach = (int) Math.ceil(client.player.blockInteractionRange());
        BlockPos center = BlockPos.containing(client.player.getEyePosition());
        List<BlockPos> candidates = new ArrayList<>();
        for (BlockPos pos : BlockPos.betweenClosed(center.offset(-reach, -reach, -reach),
                center.offset(reach, reach, reach))) {
            if (!waiting.containsKey(pos) && SchematicPlacer.inReach(client.player, pos)
                    && SchematicPlacer.wanted(client, pos) != null) {
                candidates.add(pos.immutable());
            }
        }
        Vec3 eye = client.player.getEyePosition();
        candidates.sort(Comparator.<BlockPos>comparingInt(BlockPos::getY)
                .thenComparingDouble(pos -> pos.distToCenterSqr(eye)));

        int left = ModConfig.printerBlocksPerTick;

        for (BlockPos pos : candidates) {
            BlockState wanted = SchematicPlacer.wanted(client, pos);
            if (wanted == null) {
                continue;
            }
            SchematicPlacer.Result result = SchematicPlacer.place(client, pos, wanted);
            if (result == SchematicPlacer.Result.FETCHED) {
                return;
            }
            if (result == SchematicPlacer.Result.PLACED) {
                waiting.put(pos, ticks + RETRY_TICKS);
                if (--left <= 0) {
                    return;
                }
            }
        }
    }
}
