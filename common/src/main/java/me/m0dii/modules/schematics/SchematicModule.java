package me.m0dii.modules.schematics;

import com.mojang.blaze3d.platform.InputConstants;
import me.m0dii.modules.Module;
import me.m0dii.platform.event.ClientTickEvents;
import me.m0dii.M0DevToolsClient;
import me.m0dii.platform.client.HudElementRegistry;
import me.m0dii.platform.client.VanillaHudElements;
import net.minecraft.resources.Identifier;
import me.m0dii.utils.KeybindCatalog;
import me.m0dii.utils.ModConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Supplier;

/** Schematics: save WorldEdit selections as {@code .litematic} files, preview them in the world and paste them. */
public final class SchematicModule extends Module {
    public static final SchematicModule INSTANCE = new SchematicModule();

    /** One ClickHUD row. */
    private record Row(String label, Runnable action) {
    }

    /** Set by commands: the chat closes after them, which would close a screen opened right away. */
    private boolean adjustRequested;
    private boolean toolsRequested;

    private SchematicModule() {
        super("schematics", "Schematics", ModConfig.schematicsModuleEnabled);
    }

    @Override
    public void register() {
        SchematicCommands.register();
        SchematicRenderer.register();
        HudElementRegistry.attachElementBefore(VanillaHudElements.CHAT,
                Identifier.fromNamespaceAndPath(M0DevToolsClient.MOD_ID, "schematic_tracker_hud"),
                SchematicTrackerHud::render);
        registerPressedKeybind(KeybindCatalog.SCHEMATIC_ADJUST.translationKey(), InputConstants.Type.KEYBOARD,
                KeybindCatalog.SCHEMATIC_ADJUST.defaultKey(), client -> overlay(openAdjustScreen()));
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            // A placement belongs to the world it was made in.
            if (client.level == null) {
                SchematicSession.clear();
            }
            if (adjustRequested && client.gui.screen() == null) {
                adjustRequested = false;
                overlay(openAdjustScreen());
            }
            if (toolsRequested && client.gui.screen() == null) {
                toolsRequested = false;
                client.gui.setScreen(new SchematicToolsScreen(null));
            }
            SchematicRenderer.tickClipboard(client);
            if (isEnabled()) {
                SchematicRenderer.tick(client);
                SchematicSession.tickVerify(client);
            } else {
                SchematicRenderer.reset();
            }
        });
    }

    /** Opens the in-world adjust screen; returns why it could not, or an empty string. */
    public String openAdjustScreen() {
        if (!isEnabled()) {
            return "The Schematics module is off.";
        }
        if (SchematicSession.placement() == null) {
            return "Load a schematic first.";
        }
        Minecraft.getInstance().gui.setScreen(new SchematicPlacementScreen());
        return "";
    }

    /** Opens the tools screen once the chat has closed. */
    void requestToolsScreen() {
        toolsRequested = true;
    }

    String requestAdjustScreen() {
        if (SchematicSession.placement() == null) {
            return "Load a schematic first.";
        }
        adjustRequested = true;
        return "Opening the adjust screen.";
    }

    private static void overlay(String message) {
        Minecraft client = Minecraft.getInstance();
        if (!message.isEmpty() && client.player != null) {
            client.player.sendOverlayMessage(Component.literal(message));
        }
    }

    @Override
    public void setEnabled(boolean enabled) {
        if (this.enabled == enabled) {
            return;
        }

        super.setEnabled(enabled);
        ModConfig.updateAndSave(() -> ModConfig.schematicsModuleEnabled = this.enabled);
    }

    @Override
    public List<String> getSettingsDisplay() {
        return rows().stream().map(Row::label).toList();
    }

    @Override
    public void onSettingSelected(int settingIndex) {
        List<Row> rows = rows();
        if (settingIndex >= 0 && settingIndex < rows.size()) {
            rows.get(settingIndex).action().run();
        }
    }

    private List<Row> rows() {
        SchematicSession.Placement placement = SchematicSession.placement();
        int layer = SchematicSession.layer();
        List<Row> rows = new ArrayList<>();
        rows.add(new Row("Toggle: " + onOff(isEnabled()), this::toggleEnabled));
        // Enter steps through the files in the schematics folder.
        rows.add(new Row("File: " + (placement == null ? "none" : placement.file()), this::loadNextFile));
        rows.add(action("Adjust in world", this::openAdjustScreen));
        rows.add(action("Tools: materials, check, edit", () -> {
            Minecraft.getInstance().gui.setScreen(new SchematicToolsScreen(Minecraft.getInstance().gui.screen()));
            return "";
        }));
        for (SchematicSession.Nudge nudge : SchematicSession.Nudge.values()) {
            String name = nudge.name().charAt(0) + nudge.name().substring(1).toLowerCase(Locale.ROOT);
            rows.add(action("Nudge " + name, () -> SchematicSession.nudge(nudge)));
        }
        rows.add(new Row("Step: " + SchematicSession.step(), SchematicSession::cycleStep));
        rows.add(new Row("Rotation: " + (placement == null ? "-"
                : SchematicSession.degrees(placement.rotation()) + "°"), () -> overlay(SchematicSession.rotate())));
        rows.add(new Row("Mirror: " + (placement == null ? "-" : placement.mirror().name().toLowerCase(Locale.ROOT)),
                () -> overlay(SchematicSession.mirror())));
        rows.add(new Row("Layer: " + (layer < 0 ? "all" : String.valueOf(layer + 1)),
                () -> overlay(SchematicSession.stepLayer(1))));
        rows.add(action("Move in front of me", SchematicSession::moveInFront));
        rows.add(action("Move to crosshair", SchematicSession::moveToCrosshair));
        rows.add(action("Paste", () -> SchematicSession.paste(false)));
        rows.add(action("Paste with air", () -> SchematicSession.paste(true)));
        rows.add(action("Unload", SchematicSession::unload));
        rows.add(action("Undo", SchematicSession::undo));
        rows.add(action("Redo", SchematicSession::redo));
        rows.add(action("Check build", SchematicSession::startVerify));
        rows.add(new Row("Build Tracker: " + onOff(ModConfig.schematicShowTracker),
                () -> ModConfig.updateAndSave(() -> ModConfig.schematicShowTracker = !ModConfig.schematicShowTracker)));
        rows.add(new Row("Ghost Blocks: " + onOff(ModConfig.schematicShowGhost),
                () -> ModConfig.updateAndSave(() -> ModConfig.schematicShowGhost = !ModConfig.schematicShowGhost)));
        rows.add(new Row("Mistake Outlines: " + onOff(ModConfig.schematicShowErrors),
                () -> ModConfig.updateAndSave(() -> ModConfig.schematicShowErrors = !ModConfig.schematicShowErrors)));
        return rows;
    }

    private Row action(String label, Supplier<String> action) {
        return new Row(label, () -> overlay(isEnabled() ? action.get() : "The Schematics module is off."));
    }

    private void loadNextFile() {
        if (!isEnabled()) {
            overlay("The Schematics module is off.");
            return;
        }
        List<String> names = SchematicFiles.list();
        if (names.isEmpty()) {
            overlay("No .litematic or .schem files in the schematics folder.");
            return;
        }
        SchematicSession.Placement placement = SchematicSession.placement();
        int current = placement == null ? -1 : names.indexOf(placement.file());
        overlay(SchematicSession.load(names.get((current + 1) % names.size())));
    }

    private static String onOff(boolean value) {
        return value ? "ON" : "OFF";
    }
}
