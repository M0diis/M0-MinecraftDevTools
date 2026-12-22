package me.m0dii.modules.macros.gui;

import com.mojang.blaze3d.platform.InputConstants;
import me.m0dii.gui.local.ToolbarFlow;
import me.m0dii.gui.local.UiSelectionList;
import me.m0dii.gui.theme.Theme;
import me.m0dii.gui.theme.ThemeDraw;
import me.m0dii.gui.theme.ThemedWidgets;
import me.m0dii.modules.baritone.BaritoneBridge;
import me.m0dii.modules.recorder.Recording;
import me.m0dii.modules.recorder.RecorderModule;
import me.m0dii.utils.ModConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Workbench "Autopilot" tab: Baritone (walk, mine, follow, farm, explore, any command) and the action recorder
 * (record, replay, loop, saved recordings).
 */
final class MacroWorkbenchAutopilotTab {
    private static final int GAP = Theme.GAP_S;

    private static String selectedName;

    private final MacroWorkbenchScreen owner;
    private final List<AbstractWidget> widgets;
    private final UiSelectionList list = new UiSelectionList(0, 0, 1, 1);
    private final List<Recording> rows = new ArrayList<>();
    private final List<Button> baritoneButtons = new ArrayList<>();
    private final List<Button> toggleButtons = new ArrayList<>();

    private EditBox gotoField;
    private EditBox mineField;
    private EditBox commandField;
    private Button pauseButton;
    private Button recordButton;
    private Button replayButton;
    private Button loopButton;
    private Button travelButton;
    private Button deleteButton;
    private int baritoneLabelY;
    private int recorderLabelY;
    private int listTop;
    private int left;
    private int right;
    private boolean paused;
    private String note = "";
    private String armedDeleteName;

    MacroWorkbenchAutopilotTab(MacroWorkbenchScreen owner, List<AbstractWidget> widgets) {
        this.owner = owner;
        this.widgets = widgets;
        this.list.setRowHeight(20);
        this.list.setAllowNoSelection(true);
        this.list.setEmptyText("No recordings yet. Press Record, do something, then press Stop.");
        this.list.setRowPainter(this::paintRow);
    }

    private <T extends AbstractWidget> T register(T widget) {
        this.widgets.add(widget);
        this.owner.addRenderableWidget(widget);
        return widget;
    }

    private Button button(String label, Runnable action, int width) {
        return register(Button.builder(Component.literal(label), b -> action.run())
                .bounds(0, 0, width, Theme.CONTROL_H).build());
    }

    private Button baritoneButton(ToolbarFlow flow, String label, int width, Runnable action, String tip) {
        Button button = flow.place(button(label, action, width), width);
        button.setTooltip(Tooltip.create(Component.literal(tip)));
        this.baritoneButtons.add(button);
        return button;
    }

    private EditBox field(ToolbarFlow flow, int width, String name, String hint, int max) {
        EditBox box = flow.place(register(new EditBox(this.owner.workbenchTextRenderer(), 0, 0, width,
                Theme.CONTROL_H, Component.literal(name))), width);
        box.setHint(Component.literal(hint));
        box.setMaxLength(max);
        this.baritoneButtons.add(null);
        return box;
    }

    void initWidgets() {
        Font font = this.owner.workbenchTextRenderer();
        this.left = this.owner.contentLeft();
        this.right = this.owner.contentRight();
        this.baritoneButtons.clear();
        this.toggleButtons.clear();
        int top = this.owner.contentTop();

        this.baritoneLabelY = top;
        // A short window drops the Baritone setting switches so that the recorder below still fits.
        boolean compact = this.owner.contentBottom() - top < 230;
        int rowTop = top + 16;
        ToolbarFlow control = new ToolbarFlow(left, right, rowTop, Theme.CONTROL_H, GAP);
        Button cancel = baritoneButton(control, "Cancel", 62, BaritoneBridge::cancel, "Stops whatever Baritone is doing");
        ThemedWidgets.danger(cancel);
        this.pauseButton = baritoneButton(control, "Pause", 62, this::togglePause, "Pause or resume Baritone");
        for (String[] toggle : compact ? new String[0][] : BaritoneBridge.TOGGLES) {
            Button button = control.place(button(toggle[1], () -> BaritoneBridge.toggleSetting(toggle[0]), 66), 66);
            button.setTooltip(Tooltip.create(Component.literal("Baritone setting " + toggle[0])));
            this.toggleButtons.add(button);
        }

        ToolbarFlow go = new ToolbarFlow(left, right, control.bottom() + GAP, Theme.CONTROL_H, GAP);
        this.gotoField = field(go, 140, "Coordinates", "x y z", 40);
        baritoneButton(go, "Go there", 64, this::goTo, "Walks to the coordinates (y is optional)");
        Button here = baritoneButton(go, "To my target", 90, this::goToWaypoint,
                "Walks to the waypoint you are tracking, if any");
        this.mineField = field(go, 120, "Block", "diamond_ore", 60);
        baritoneButton(go, "Mine", 50, this::mine, "Mines that block: type a name such as diamond_ore");
        baritoneButton(go, "Follow", 56, () -> BaritoneBridge.run("follow players"), "Follows the nearest player");
        baritoneButton(go, "Farm", 50, () -> BaritoneBridge.run("farm"), "Harvests and replants crops nearby");
        baritoneButton(go, "Explore", 60, () -> BaritoneBridge.run("explore"), "Explores new chunks");

        ToolbarFlow raw = new ToolbarFlow(left, right, go.bottom() + GAP, Theme.CONTROL_H, GAP);
        this.commandField = field(raw, Math.min(300, right - left - 70), "Command", "Any Baritone command, e.g. thisway 100", 120);
        if (compact) {
            // Parked off screen: switching tabs shows every widget of a tab again.
            this.commandField.setX(-10000);
        } else {
            baritoneButton(raw, "Run", 50, this::runCommand, "Runs a Baritone command without its prefix");
        }

        this.recorderLabelY = (compact ? go.bottom() : raw.bottom()) + (compact ? GAP : Theme.GAP_M);
        ToolbarFlow rec = new ToolbarFlow(left, right, this.recorderLabelY + 16, Theme.CONTROL_H, GAP);
        this.recordButton = rec.place(button("Record", this::toggleRecord, 86), 86);
        this.replayButton = rec.place(button("Replay", this::toggleReplay, 86), 86);
        this.loopButton = rec.place(button("Loop", () ->
                ModConfig.updateAndSave(() -> ModConfig.recorderLoop = !ModConfig.recorderLoop), 80), 80);
        this.travelButton = rec.place(button("Walk to start", () ->
                ModConfig.updateAndSave(() -> ModConfig.recorderTravelToStart = !ModConfig.recorderTravelToStart), 120), 120);
        this.deleteButton = ThemedWidgets.danger(rec.place(button("Delete", this::delete, 70), 70));
        this.loopButton.setTooltip(Tooltip.create(Component.literal("Start over when the replay ends")));
        this.travelButton.setTooltip(Tooltip.create(Component.literal(
                "Before a replay, walk to where it was recorded with Baritone")));

        this.listTop = rec.bottom() + GAP;
        this.list.setBounds(left, listTop, right - left, Math.max(24, this.owner.contentBottom() - listTop - 16));
        this.armedDeleteName = null;
        refresh();
    }

    void refresh() {
        RecorderModule.INSTANCE.loadAll();
        this.rows.clear();
        this.rows.addAll(RecorderModule.INSTANCE.all());
        if (selectedName == null || RecorderModule.INSTANCE.find(selectedName) == null) {
            selectedName = this.rows.isEmpty() ? null : this.rows.getFirst().name;
        }
        List<String> names = new ArrayList<>();
        int selected = -1;
        for (int i = 0; i < this.rows.size(); i++) {
            names.add(this.rows.get(i).name);
            if (this.rows.get(i).name.equals(selectedName)) {
                selected = i;
            }
        }
        this.list.setRows(names);
        this.list.setSelectedIndex(selected);
    }

    private Recording selected() {
        return selectedName == null ? null : RecorderModule.INSTANCE.find(selectedName);
    }

    // ---- actions --------------------------------------------------------------------------------------------------

    private void togglePause() {
        this.paused = !this.paused;
        BaritoneBridge.run(this.paused ? "pause" : "resume");
    }

    private void goTo() {
        String text = this.gotoField.getValue().trim().replace(',', ' ').replaceAll("\\s+", " ");
        if (text.isEmpty() || !text.matches("-?\\d+( -?\\d+){1,2}")) {
            this.note = "Type coordinates like: 100 64 -200";
            return;
        }
        this.note = text.split(" ").length == 2 ? "No y given: Baritone goes to that x z at any height. Add y to reach an exact spot." : "";
        BaritoneBridge.run("goto " + text);
    }

    private void goToWaypoint() {
        var waypoint = me.m0dii.modules.waypoints.WaypointHandler.getTracked();
        if (waypoint == null) {
            this.note = "No waypoint is being tracked";
            return;
        }
        this.note = "";
        BaritoneBridge.run(String.format(Locale.ROOT, "goto %d %d %d", (int) Math.floor(waypoint.position.x), (int) Math.floor(waypoint.position.y),
                (int) Math.floor(waypoint.position.z)));
    }

    private void mine() {
        String block = this.mineField.getValue().trim().toLowerCase(Locale.ROOT);
        if (block.isEmpty()) {
            this.note = "Type a block name such as diamond_ore";
            return;
        }
        this.note = "";
        BaritoneBridge.run("mine " + block);
    }

    private void runCommand() {
        String command = this.commandField.getValue().trim();
        if (command.startsWith("#")) {
            command = command.substring(1);
        }
        if (!command.isEmpty()) {
            BaritoneBridge.run(command);
        }
    }

    private void toggleRecord() {
        RecorderModule.INSTANCE.toggleRecording();
        if (RecorderModule.INSTANCE.state() == RecorderModule.State.IDLE) {
            refresh();
            if (!this.rows.isEmpty()) {
                selectedName = this.rows.getFirst().name;
                refresh();
            }
        }
        closeScreenForAction();
    }

    private void toggleReplay() {
        RecorderModule.State state = RecorderModule.INSTANCE.state();
        if (state == RecorderModule.State.REPLAYING || state == RecorderModule.State.TRAVELLING) {
            RecorderModule.INSTANCE.stop();
            return;
        }
        Recording picked = selected();
        if (picked == null) {
            this.note = "Select a recording first";
            return;
        }
        this.note = "";
        RecorderModule.INSTANCE.replay(picked);
        closeScreenForAction();
    }

    /** Recording and replaying need the game, not a menu: leave the screen when one starts. */
    private void closeScreenForAction() {
        RecorderModule.State state = RecorderModule.INSTANCE.state();
        if (state == RecorderModule.State.RECORDING || state == RecorderModule.State.REPLAYING
                || state == RecorderModule.State.TRAVELLING) {
            Minecraft.getInstance().gui.setScreen(null);
        }
    }

    private void delete() {
        if (selectedName == null) {
            return;
        }
        if (!selectedName.equals(this.armedDeleteName)) {
            this.armedDeleteName = selectedName;
            return;
        }
        RecorderModule.INSTANCE.delete(selectedName);
        this.armedDeleteName = null;
        selectedName = null;
        refresh();
    }

    // ---- rendering and input --------------------------------------------------------------------------------------

    private void paintRow(GuiGraphicsExtractor context, Font font, int row, int x, int y, int width, int height,
                          boolean selected, boolean hovered) {
        if (row < 0 || row >= this.rows.size()) {
            return;
        }
        Recording recording = this.rows.get(row);
        String detail = RecorderModule.clock(recording.frames.size()) + "  ·  " + recording.frames.size() + " ticks";
        int detailW = font.width(detail);
        context.text(font, ThemeDraw.fit(font, recording.name, width - detailW - 24), x + 8, y + (height - 8) / 2,
                selected ? Theme.TEXT : Theme.TEXT_MUTED, false);
        context.text(font, detail, x + width - detailW - 8, y + (height - 8) / 2, Theme.TEXT_DIM, false);
    }

    void extractRenderState(GuiGraphicsExtractor context, int mouseX, int mouseY) {
        Font font = this.owner.workbenchTextRenderer();
        boolean present = BaritoneBridge.available();
        for (Button button : this.baritoneButtons) {
            if (button != null) {
                button.active = present;
            }
        }
        for (Button button : this.toggleButtons) {
            button.active = present;
        }
        this.gotoField.active = present;
        this.mineField.active = present;
        this.commandField.active = present;

        int width = this.right - this.left;
        ThemeDraw.sectionLabel(context, font, "Baritone", this.left, this.baritoneLabelY, width);
        String status = present ? BaritoneBridge.status() : "Not installed: get it from " + BaritoneBridge.DOWNLOAD
                + " and put it in your mods folder";
        int statusW = font.width(ThemeDraw.fit(font, status, width / 2 + 80));
        context.text(font, ThemeDraw.fit(font, status, width / 2 + 80), this.right - statusW, this.baritoneLabelY,
                present ? Theme.TEXT_DIM : Theme.TEXT_MUTED, false);
        if (present) {
            for (int i = 0; i < this.toggleButtons.size(); i++) {
                String[] toggle = BaritoneBridge.TOGGLES[i];
                boolean on = BaritoneBridge.setting(toggle[0]);
                this.toggleButtons.get(i).setMessage(Component.literal(toggle[1] + ": " + (on ? "ON" : "OFF")));
                ThemedWidgets.selected(this.toggleButtons.get(i), on);
            }
            this.pauseButton.setMessage(Component.literal(this.paused ? "Resume" : "Pause"));
        }

        ThemeDraw.sectionLabel(context, font, "Action recorder", this.left, this.recorderLabelY, width);
        RecorderModule.State state = RecorderModule.INSTANCE.state();
        String recorderStatus = RecorderModule.INSTANCE.describe();
        context.text(font, recorderStatus, this.right - font.width(recorderStatus), this.recorderLabelY,
                state == RecorderModule.State.RECORDING ? 0xFFFF5555 : Theme.TEXT_DIM, false);
        this.recordButton.setMessage(Component.literal(state == RecorderModule.State.RECORDING ? "Stop" : "Record"));
        ThemedWidgets.selected(this.recordButton, state == RecorderModule.State.RECORDING);
        boolean replaying = state == RecorderModule.State.REPLAYING || state == RecorderModule.State.TRAVELLING;
        this.replayButton.setMessage(Component.literal(replaying ? "Stop replay" : "Replay"));
        ThemedWidgets.selected(this.replayButton, replaying);
        this.replayButton.active = replaying || selected() != null;
        this.loopButton.setMessage(Component.literal("Loop: " + (ModConfig.recorderLoop ? "ON" : "OFF")));
        ThemedWidgets.selected(this.loopButton, ModConfig.recorderLoop);
        this.travelButton.setMessage(Component.literal("Walk to start: " + (ModConfig.recorderTravelToStart ? "ON" : "OFF")));
        ThemedWidgets.selected(this.travelButton, ModConfig.recorderTravelToStart);
        this.travelButton.active = BaritoneBridge.available();
        this.deleteButton.active = selected() != null;
        this.deleteButton.setMessage(Component.literal(selectedName != null && selectedName.equals(this.armedDeleteName)
                ? "Confirm?" : "Delete"));

        this.list.extractRenderState(context, font, mouseX, mouseY);
        if (this.owner.contentBottom() - 10 < this.listTop + 30) {
            return;
        }
        String hint = this.note.isEmpty()
                ? "Recording keeps movement, looking, attack, use and the hotbar slot. Open any menu to stop a replay."
                : this.note;
        context.text(font, ThemeDraw.fit(font, hint, width), this.left, this.owner.contentBottom() - 10,
                this.note.isEmpty() ? Theme.TEXT_DIM : Theme.TEXT_MUTED, false);
    }

    boolean handleMouseClick(double mouseX, double mouseY, int button) {
        if (button != InputConstants.MOUSE_BUTTON_LEFT) {
            return false;
        }
        if (this.list.handleMouseClick(mouseX, mouseY)) {
            if (this.list.lastClickWasScrollbar()) {
                return true;
            }
            int index = this.list.selectedIndex();
            if (index >= 0 && index < this.rows.size()) {
                selectedName = this.rows.get(index).name;
                this.armedDeleteName = null;
                this.note = "";
            }
            return true;
        }
        return false;
    }

    boolean handleMouseScroll(double mouseX, double mouseY, double verticalAmount) {
        return this.list.handleMouseScroll(mouseX, mouseY, verticalAmount);
    }
}
