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
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Builds the placed schematic around the player, lowest and nearest blocks first, within normal reach. */
public final class PrinterModule extends Module implements me.m0dii.modules.NumericSetting.Provider {
    public static final PrinterModule INSTANCE = new PrinterModule();
    private final Map<BlockPos, Long> waiting = new HashMap<>();
    private long ticks;
    private long nextRound;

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

    /** Rows after the ones every module has (key, toggle, server opt-in). */
    private int firstSettingRow() {
        return super.getSettingsDisplay().size();
    }

    @Override
    public List<String> getSettingsDisplay() {
        List<String> settings = super.getSettingsDisplay();
        settings.add("Blocks per Tick: " + ModConfig.printerBlocksPerTick);
        settings.add("Delay (ticks): " + ModConfig.printerDelayTicks);
        settings.add("Retry (ticks): " + ModConfig.printerRetryTicks);
        settings.add("Reach: " + ModConfig.printerReach);
        settings.add("Order: " + ModConfig.printerOrder.name().toLowerCase(java.util.Locale.ROOT).replace('_', ' '));
        return settings;
    }

    @Override
    public List<me.m0dii.modules.NumericSetting> numericSettings() {
        int row = firstSettingRow();
        return List.of(
                me.m0dii.modules.NumericSetting.of(row, "Blocks per Tick", 1, 8, 1, 0,
                        () -> ModConfig.printerBlocksPerTick,
                        v -> ModConfig.updateAndSave(() -> ModConfig.printerBlocksPerTick = (int) Math.round(v))),
                me.m0dii.modules.NumericSetting.of(row + 1, "Delay (ticks)", 0, 40, 1, 0,
                        () -> ModConfig.printerDelayTicks,
                        v -> ModConfig.updateAndSave(() -> ModConfig.printerDelayTicks = (int) Math.round(v))),
                me.m0dii.modules.NumericSetting.of(row + 2, "Retry (ticks)", 5, 100, 5, 0,
                        () -> ModConfig.printerRetryTicks,
                        v -> ModConfig.updateAndSave(() -> ModConfig.printerRetryTicks = (int) Math.round(v))),
                me.m0dii.modules.NumericSetting.of(row + 3, "Reach", 1, 6, 0.5, 1,
                        () -> ModConfig.printerReach,
                        v -> ModConfig.updateAndSave(() -> ModConfig.printerReach = v)));
    }

    @Override
    public void onSettingSelected(int settingIndex) {
        if (settingIndex == firstSettingRow() + 4) {
            ModConfig.updateAndSave(() -> ModConfig.printerOrder = ModConfig.PrinterOrder.values()[
                    (ModConfig.printerOrder.ordinal() + 1) % ModConfig.PrinterOrder.values().length]);
            return;
        }
        super.onSettingSelected(settingIndex);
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
        if (ticks < nextRound) {
            return;
        }
        // Never further than the player could click, however high the setting is.
        double reachLimit = Math.min(client.player.blockInteractionRange(), ModConfig.printerReach);
        int reach = (int) Math.ceil(reachLimit);
        BlockPos center = BlockPos.containing(client.player.getEyePosition());
        Vec3 eye = client.player.getEyePosition();
        List<BlockPos> candidates = new ArrayList<>();
        for (BlockPos pos : BlockPos.betweenClosed(center.offset(-reach, -reach, -reach),
                center.offset(reach, reach, reach))) {
            if (!waiting.containsKey(pos) && new AABB(pos).distanceToSqr(eye) <= reachLimit * reachLimit
                    && SchematicPlacer.wanted(client, pos) != null) {
                candidates.add(pos.immutable());
            }
        }
        Comparator<BlockPos> byDistance = Comparator.comparingDouble(pos -> pos.distToCenterSqr(eye));
        candidates.sort(switch (ModConfig.printerOrder) {
            case BOTTOM_UP -> Comparator.<BlockPos>comparingInt(BlockPos::getY).thenComparing(byDistance);
            case TOP_DOWN -> Comparator.<BlockPos>comparingInt(BlockPos::getY).reversed().thenComparing(byDistance);
            case NEAREST -> byDistance;
        });

        int left = ModConfig.printerBlocksPerTick;
        int retry = Math.max(1, ModConfig.printerRetryTicks);
        boolean placedAny = false;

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
                waiting.put(pos, ticks + retry);
                placedAny = true;
                if (--left <= 0) {
                    break;
                }
            } else {
                // Nothing to build against or no item: do not solve the same position again every tick.
                waiting.put(pos, ticks + (result == SchematicPlacer.Result.NO_ITEM ? 40 : 10));
            }
        }
        if (placedAny) {
            nextRound = ticks + 1 + Math.max(0, ModConfig.printerDelayTicks);
        }
    }
}
