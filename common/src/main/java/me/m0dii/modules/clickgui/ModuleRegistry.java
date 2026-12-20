package me.m0dii.modules.clickgui;

import me.m0dii.ModInfo;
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
            ModInfo.LOGGER.error("ModuleRegistry: failed to add module to category '{}': {}", cat.getName(), t);
        }
    }

    public static synchronized void initializeCategories() {
        if (!categories.isEmpty()) {
            return;
        }

        ModuleCategory building = new ModuleCategory("Building");
        safeAdd(building, WorldEditModule.INSTANCE);
        safeAdd(building, me.m0dii.modules.schematics.SchematicModule.INSTANCE);
        safeAdd(building, me.m0dii.modules.schematics.EasyPlaceModule.INSTANCE);
        safeAdd(building, me.m0dii.modules.schematics.PrinterModule.INSTANCE);
        safeAdd(building, FastBlockPlacementModule.INSTANCE);
        safeAdd(building, me.m0dii.modules.placement.PlacementRestrictionModule.INSTANCE);
        safeAdd(building, BridgingTweaksModule.INSTANCE);
        safeAdd(building, me.m0dii.modules.ruler.RulerModule.INSTANCE);
        categories.add(building);

        ModuleCategory overlays = new ModuleCategory("World Overlays");
        safeAdd(overlays, LightLevelOverlayModule.INSTANCE);
        safeAdd(overlays, ChunkBorderOverlayModule.INSTANCE);
        safeAdd(overlays, BiomeBorderOverlayModule.INSTANCE);
        safeAdd(overlays, SlimeChunkOverlayModule.INSTANCE);
        safeAdd(overlays, StructureBoundingBoxOverlay.INSTANCE);
        safeAdd(overlays, CommandBlockOverlayModule.INSTANCE);
        safeAdd(overlays, RedstonePowerOverlayModule.INSTANCE);
        safeAdd(overlays, RedstoneBlockUpdateViewModule.INSTANCE);
        safeAdd(overlays, me.m0dii.modules.ranges.RangeOverlaysModule.INSTANCE);
        safeAdd(overlays, me.m0dii.modules.portals.PortalLinkerModule.INSTANCE);
        safeAdd(overlays, MobAiVisualizerModule.INSTANCE);
        safeAdd(overlays, EntityHealthBarsModule.INSTANCE);
        safeAdd(overlays, me.m0dii.modules.debugviews.DebugViewsModule.INSTANCE);
        safeAdd(overlays, me.m0dii.modules.selectorxray.SelectorXrayModule.INSTANCE);
        categories.add(overlays);

        ModuleCategory vision = new ModuleCategory("Vision");
        safeAdd(vision, XrayModule.INSTANCE);
        safeAdd(vision, me.m0dii.modules.cavefinder.CaveFinderModule.INSTANCE);
        safeAdd(vision, FullbrightModule.INSTANCE);
        safeAdd(vision, HeldLightModule.INSTANCE);
        safeAdd(vision, ZoomModule.INSTANCE);
        categories.add(vision);

        ModuleCategory navigation = new ModuleCategory("Navigation");
        safeAdd(navigation, me.m0dii.modules.map.MinimapModule.INSTANCE);
        safeAdd(navigation, me.m0dii.modules.map.WorldMapModule.INSTANCE);
        safeAdd(navigation, WaypointModule.INSTANCE);
        safeAdd(navigation, EntityRadarModule.INSTANCE);
        safeAdd(navigation, me.m0dii.modules.baritone.BaritoneModule.INSTANCE);
        safeAdd(navigation, me.m0dii.modules.recorder.RecorderModule.INSTANCE);
        categories.add(navigation);

        ModuleCategory inventory = new ModuleCategory("Inventory & Items");
        safeAdd(inventory, MouseTweaksModule.INSTANCE);
        safeAdd(inventory, ShulkerTooltipModule.INSTANCE);
        safeAdd(inventory, NBTTooltipModule.INSTANCE);
        safeAdd(inventory, me.m0dii.modules.chestfinder.ChestFinderModule.INSTANCE);
        safeAdd(inventory, me.m0dii.modules.containersearch.ContainerSearchModule.INSTANCE);
        safeAdd(inventory, me.m0dii.modules.inventorytools.InventoryToolsModule.INSTANCE);
        safeAdd(inventory, me.m0dii.modules.autoreplenish.AutoReplenishModule.INSTANCE);
        safeAdd(inventory, me.m0dii.modules.recipes.RecipeLookupModule.INSTANCE);
        safeAdd(inventory, me.m0dii.modules.loot.LootModule.INSTANCE);
        categories.add(inventory);

        ModuleCategory movement = new ModuleCategory("Movement");
        safeAdd(movement, FreecamModule.INSTANCE);
        safeAdd(movement, me.m0dii.modules.freelook.FreelookModule.INSTANCE);
        safeAdd(movement, me.m0dii.modules.quicktp.QuickTeleportModule.INSTANCE);
        safeAdd(movement, InventoryMoveModule.INSTANCE);
        safeAdd(movement, me.m0dii.modules.tweaks.CreativeNoClipModule.INSTANCE);
        categories.add(movement);

        ModuleCategory gameplay = new ModuleCategory("Gameplay");
        safeAdd(gameplay, me.m0dii.modules.autotool.AutoToolModule.INSTANCE);
        safeAdd(gameplay, me.m0dii.modules.autofish.AutoFishModule.INSTANCE);
        safeAdd(gameplay, me.m0dii.modules.autoreplant.AutoReplantModule.INSTANCE);
        safeAdd(gameplay, TweaksModule.INSTANCE);
        safeAdd(gameplay, InstantBreakModule.INSTANCE);
        safeAdd(gameplay, ReachModule.INSTANCE);
        safeAdd(gameplay, HungerTweaksModule.INSTANCE);
        categories.add(gameplay);

        ModuleCategory technical = new ModuleCategory("Technical");
        safeAdd(technical, me.m0dii.modules.tickcontrol.TickControlModule.INSTANCE);
        safeAdd(technical, me.m0dii.modules.redstonetimeline.RedstoneTimelineModule.INSTANCE);
        safeAdd(technical, me.m0dii.modules.farmrate.FarmRateModule.INSTANCE);
        safeAdd(technical, me.m0dii.modules.packets.PacketInspectorModule.INSTANCE);
        safeAdd(technical, me.m0dii.modules.profiler.ProfilerModule.INSTANCE);
        safeAdd(technical, me.m0dii.modules.performance.DynamicFpsModule.INSTANCE);
        safeAdd(technical, me.m0dii.modules.fastquit.FastQuitModule.INSTANCE);
        safeAdd(technical, me.m0dii.modules.fastjoin.FastJoinModule.INSTANCE);
        safeAdd(technical, me.m0dii.modules.updatecheck.UpdateNotifierModule.INSTANCE);
        safeAdd(technical, me.m0dii.modules.pregen.PregenModule.INSTANCE);
        safeAdd(technical, me.m0dii.modules.worlddl.WorldDownloaderModule.INSTANCE);
        safeAdd(technical, me.m0dii.modules.chunkkeep.KeepChunksModule.INSTANCE);
        safeAdd(technical, WatsonCoreProtectModule.INSTANCE);
        categories.add(technical);

        ModuleCategory hud = new ModuleCategory("HUD");
        safeAdd(hud, HudTweaksModule.INSTANCE);
        safeAdd(hud, NBTInfoHudModule.INSTANCE);
        safeAdd(hud, ItemPickupNotifierModule.INSTANCE);
        safeAdd(hud, MacroHudModule.INSTANCE);
        safeAdd(hud, MacroKeybindHudModule.INSTANCE);
        safeAdd(hud, ClickHudModule.INSTANCE);
        categories.add(hud);

        ModuleCategory chat = new ModuleCategory("Chat & UI");
        safeAdd(chat, me.m0dii.modules.screenshots.ScreenshotsModule.INSTANCE);
        safeAdd(chat, SecondaryChatModule.INSTANCE);
        safeAdd(chat, me.m0dii.modules.chathighlight.ChatHighlightModule.INSTANCE);
        safeAdd(chat, CommandHistoryModule.INSTANCE);
        safeAdd(chat, MessageHistoryModule.INSTANCE);
        safeAdd(chat, UiUtilitiesModule.INSTANCE);
        safeAdd(chat, BetterCommandBlockUiModule.INSTANCE);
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
