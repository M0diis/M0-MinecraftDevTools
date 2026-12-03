package me.m0dii.modules.worldedit;

import me.m0dii.modules.Module;
import me.m0dii.modules.debugdraw.DebugDrawManager;
import me.m0dii.modules.debugdraw.DebugDrawScreen;
import me.m0dii.modules.debugdraw.RegionSelection;
import me.m0dii.modules.debugdraw.SelectionStyle;
import me.m0dii.utils.ModConfig;

import java.util.ArrayList;
import java.util.List;

public final class WorldEditModule extends Module {
    public static final WorldEditModule INSTANCE = new WorldEditModule();

    private WorldEditModule() {
        super("worldedit", "WorldEdit", ModConfig.worldEditModuleEnabled);
    }

    @Override
    public void register() {
        WorldEditClientCommands.register();
        MaterialsCommand.register();
        WorldEditClipboardCommands.register();
        WorldEditClipboard.register();
        WorldEditClientOps.register();
        WorldEditGizmo.register();
    }

    @Override
    public void setEnabled(boolean enabled) {
        if (this.enabled == enabled) {
            return;
        }

        super.setEnabled(enabled);
        ModConfig.updateAndSave(() -> ModConfig.worldEditModuleEnabled = this.enabled);
    }

    @Override
    public List<String> getSettingsDisplay() {
        List<String> settings = new ArrayList<>();
        settings.add("Toggle: " + (isEnabled() ? "ON" : "OFF"));
        settings.add("Selection Type: " + DebugDrawManager.getSelectionMode().id());
        SelectionStyle.Theme theme = DebugDrawManager.currentSelectionTheme();
        settings.add("Colours: " + (theme == null ? "custom" : theme.name()));
        for (DebugDrawManager.Detail detail : DebugDrawManager.Detail.values()) {
            settings.add(detail.label() + ": " + (DebugDrawManager.isDetailShown(detail) ? "ON" : "OFF"));
        }
        settings.add("Edit selection style");
        settings.add("Always show gizmo: " + (ModConfig.worldEditAlwaysShowGizmo ? "ON" : "OFF (use /gizmo)"));
        settings.add("Gizmo rotation snap: " + ModConfig.worldEditGizmoSnapDegrees + " degrees");
        return settings;
    }

    @Override
    public void onSettingSelected(int settingIndex) {
        DebugDrawManager.Detail[] details = DebugDrawManager.Detail.values();
        if (settingIndex == 0) {
            toggleEnabled();
            return;
        }
        if (settingIndex == 1) {
            RegionSelection.Mode[] modes = RegionSelection.Mode.values();
            DebugDrawManager.setSelectionMode(modes[(DebugDrawManager.getSelectionMode().ordinal() + 1) % modes.length]);
        } else if (settingIndex == 2) {
            int next = SelectionStyle.THEMES.indexOf(DebugDrawManager.currentSelectionTheme()) + 1;
            DebugDrawManager.applySelectionTheme(SelectionStyle.THEMES.get(next % SelectionStyle.THEMES.size()));
        } else if (settingIndex - 3 < details.length) {
            DebugDrawManager.Detail detail = details[settingIndex - 3];
            DebugDrawManager.setDetailShown(detail, !DebugDrawManager.isDetailShown(detail));
        } else if (settingIndex == details.length + 3) {
            getClient().gui.setScreen(DebugDrawScreen.selection(getClient().gui.screen()));
            return;
        } else if (settingIndex == details.length + 4) {
            ModConfig.updateAndSave(() -> ModConfig.worldEditAlwaysShowGizmo = !ModConfig.worldEditAlwaysShowGizmo);
            return;
        } else if (settingIndex == details.length + 5) {
            int[] steps = {1, 5, 15, 45};
            int next = steps[0];
            for (int step : steps) {
                if (step > ModConfig.worldEditGizmoSnapDegrees) {
                    next = step;
                    break;
                }
            }
            int chosen = next;
            ModConfig.updateAndSave(() -> ModConfig.worldEditGizmoSnapDegrees = chosen);
            return;
        }
        DebugDrawManager.saveSelection();
    }
}
