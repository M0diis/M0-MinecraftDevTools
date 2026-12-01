package me.m0dii.modules.clickgui;

import me.m0dii.M0DevTools;
import me.m0dii.modules.Module;
import me.m0dii.modules.bridging.BridgingTweaksModule;
import me.m0dii.modules.chat.SecondaryChatModule;
import me.m0dii.modules.commandblockui.BetterCommandBlockUiModule;
import me.m0dii.modules.commandhistory.CommandHistoryModule;
import me.m0dii.modules.entityradar.EntityRadarModule;
import me.m0dii.modules.fastblockplacement.FastBlockPlacementModule;
import me.m0dii.modules.freecam.FreecamModule;
import me.m0dii.modules.fullbright.FullbrightModule;
import me.m0dii.modules.healthbars.EntityHealthBarsModule;
import me.m0dii.modules.heldlight.HeldLightModule;
import me.m0dii.modules.hudtweaks.HudTweaksModule;
import me.m0dii.modules.hungertweaks.HungerTweaksModule;
import me.m0dii.modules.instantbreak.InstantBreakModule;
import me.m0dii.modules.inventorymove.InventoryMoveModule;
import me.m0dii.modules.macros.gui.MacroKeybindHudModule;
import me.m0dii.modules.macros.hud.MacroHudModule;
import me.m0dii.modules.macros.hud.PendingMacrosHudModule;
import me.m0dii.modules.messagehistory.MessageHistoryModule;
import me.m0dii.modules.mobai.MobAiVisualizerModule;
import me.m0dii.modules.mousetweaks.MouseTweaksModule;
import me.m0dii.modules.nbthud.NBTInfoHudModule;
import me.m0dii.modules.nbttooltip.NBTTooltipModule;
import me.m0dii.modules.nbttooltip.ShulkerTooltipModule;
import me.m0dii.modules.overlays.*;
import me.m0dii.modules.pickup.ItemPickupNotifierModule;
import me.m0dii.modules.reach.ReachModule;
import me.m0dii.modules.tweaks.TweaksModule;
import me.m0dii.modules.uiutilities.UiUtilitiesModule;
import me.m0dii.modules.watson.WatsonCoreProtectModule;
import me.m0dii.modules.waypoints.WaypointModule;
import me.m0dii.modules.worldedit.WorldEditModule;
import me.m0dii.modules.xray.XrayModule;
import me.m0dii.modules.zoom.ZoomModule;
import org.jetbrains.annotations.Nullable;

import java.util.*;

/**
 * Central registry for organizing modules into categories for the ClickGUI.
 */
public class ModuleRegistry {
    private static final List<ModuleCategory> categories = new ArrayList<>();
    private static final Map<String, Module> modulesById = new LinkedHashMap<>();

    private ModuleRegistry() {
        // Utility class
    }

    private static void safeAdd(ModuleCategory cat, Module mod) {
        try {
            if (mod != null) {
                cat.addModule(mod);
                modulesById.putIfAbsent(mod.getId().toLowerCase(Locale.ROOT), mod);
            }
        } catch (Exception t) {
            M0DevTools.LOGGER.error("ModuleRegistry: failed to add module to category '{}': {}", cat.getName(), t);
        }
    }

    public static synchronized void initializeCategories() {
        if (!categories.isEmpty()) {
            return;
        }

        ModuleCategory overlays = new ModuleCategory("Overlays");
        safeAdd(overlays, RedstonePowerOverlayModule.INSTANCE);
        safeAdd(overlays, RedstoneBlockUpdateViewModule.INSTANCE);
        safeAdd(overlays, SlimeChunkOverlayModule.INSTANCE);
        safeAdd(overlays, LightLevelOverlayModule.INSTANCE);
        safeAdd(overlays, ChunkBorderOverlayModule.INSTANCE);
        safeAdd(overlays, BiomeBorderOverlayModule.INSTANCE);
        safeAdd(overlays, StructureBoundingBoxOverlay.INSTANCE);
        safeAdd(overlays, CommandBlockOverlayModule.INSTANCE);
        safeAdd(overlays, MobAiVisualizerModule.INSTANCE);
        safeAdd(overlays, me.m0dii.modules.debugviews.DebugViewsModule.INSTANCE);
        safeAdd(overlays, EntityHealthBarsModule.INSTANCE);
        safeAdd(overlays, me.m0dii.modules.portals.PortalLinkerModule.INSTANCE);
        safeAdd(overlays, me.m0dii.modules.ranges.RangeOverlaysModule.INSTANCE);
        categories.add(overlays);

        ModuleCategory hud = new ModuleCategory("HUD");
        safeAdd(hud, MacroKeybindHudModule.INSTANCE);
        safeAdd(hud, PendingMacrosHudModule.INSTANCE);
        safeAdd(hud, MacroHudModule.INSTANCE);
        safeAdd(hud, me.m0dii.modules.map.MinimapModule.INSTANCE);
        safeAdd(hud, NBTInfoHudModule.INSTANCE);
        safeAdd(hud, ItemPickupNotifierModule.INSTANCE);
        safeAdd(hud, EntityRadarModule.INSTANCE);
        safeAdd(hud, HudTweaksModule.INSTANCE);
        safeAdd(hud, ClickHudModule.INSTANCE);
        categories.add(hud);

        ModuleCategory ui = new ModuleCategory("UI");
        safeAdd(ui, UiUtilitiesModule.INSTANCE);
        safeAdd(ui, BetterCommandBlockUiModule.INSTANCE);
        categories.add(ui);

        ModuleCategory utilities = new ModuleCategory("Utilities");
        safeAdd(utilities, XrayModule.INSTANCE);
        safeAdd(utilities, InstantBreakModule.INSTANCE);
        safeAdd(utilities, FastBlockPlacementModule.INSTANCE);
        safeAdd(utilities, ReachModule.INSTANCE);
        safeAdd(utilities, NBTTooltipModule.INSTANCE);
        safeAdd(utilities, ShulkerTooltipModule.INSTANCE);
        safeAdd(utilities, FullbrightModule.INSTANCE);
        safeAdd(utilities, HeldLightModule.INSTANCE);
        safeAdd(utilities, TweaksModule.INSTANCE);
        safeAdd(utilities, WatsonCoreProtectModule.INSTANCE);
        safeAdd(utilities, WorldEditModule.INSTANCE);
        safeAdd(utilities, me.m0dii.modules.schematics.SchematicModule.INSTANCE);
        safeAdd(utilities, me.m0dii.modules.schematics.EasyPlaceModule.INSTANCE);
        safeAdd(utilities, me.m0dii.modules.schematics.PrinterModule.INSTANCE);
        safeAdd(utilities, MouseTweaksModule.INSTANCE);
        safeAdd(utilities, HungerTweaksModule.INSTANCE);
        safeAdd(utilities, BridgingTweaksModule.INSTANCE);
        safeAdd(utilities, me.m0dii.modules.ruler.RulerModule.INSTANCE);
        safeAdd(utilities, me.m0dii.modules.packets.PacketInspectorModule.INSTANCE);
        safeAdd(utilities, me.m0dii.modules.redstonetimeline.RedstoneTimelineModule.INSTANCE);
        safeAdd(utilities, me.m0dii.modules.placement.PlacementRestrictionModule.INSTANCE);
        safeAdd(utilities, me.m0dii.modules.farmrate.FarmRateModule.INSTANCE);
        safeAdd(utilities, me.m0dii.modules.tickcontrol.TickControlModule.INSTANCE);
        safeAdd(utilities, me.m0dii.modules.chestfinder.ChestFinderModule.INSTANCE);
        categories.add(utilities);

        ModuleCategory movement = new ModuleCategory("Movement");
        safeAdd(movement, InventoryMoveModule.INSTANCE);
        safeAdd(movement, ZoomModule.INSTANCE);
        safeAdd(movement, WaypointModule.INSTANCE);
        safeAdd(movement, me.m0dii.modules.map.WorldMapModule.INSTANCE);
        safeAdd(movement, FreecamModule.INSTANCE);
        safeAdd(movement, me.m0dii.modules.freelook.FreelookModule.INSTANCE);
        safeAdd(movement, me.m0dii.modules.tweaks.CreativeNoClipModule.INSTANCE);
        categories.add(movement);

        ModuleCategory chat = new ModuleCategory("Chat");
        safeAdd(chat, CommandHistoryModule.INSTANCE);
        safeAdd(chat, MessageHistoryModule.INSTANCE);
        safeAdd(chat, SecondaryChatModule.INSTANCE);
        safeAdd(chat, me.m0dii.modules.chathighlight.ChatHighlightModule.INSTANCE);
        categories.add(chat);
    }

    public static ModuleCategory[] getCategories() {
        if (categories.isEmpty()) {
            initializeCategories();
        }
        return categories.toArray(new ModuleCategory[0]);
    }

    /** Every module shown in ClickHUD, in category order. */
    public static List<Module> allModules() {
        if (categories.isEmpty()) {
            initializeCategories();
        }
        return List.copyOf(modulesById.values());
    }

    public static @Nullable Module findModuleById(String id) {
        if (id == null || id.isBlank()) {
            return null;
        }
        if (categories.isEmpty()) {
            initializeCategories();
        }
        return modulesById.get(id.trim().toLowerCase(Locale.ROOT));
    }

}
