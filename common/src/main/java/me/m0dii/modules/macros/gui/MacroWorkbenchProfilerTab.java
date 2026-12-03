package me.m0dii.modules.macros.gui;

import com.mojang.blaze3d.platform.InputConstants;
import me.m0dii.gui.local.ToolbarFlow;
import me.m0dii.gui.theme.Theme;
import me.m0dii.gui.theme.ThemeDraw;
import me.m0dii.gui.theme.ThemedWidgets;
import me.m0dii.modules.profiler.ProfilerModule;
import me.m0dii.modules.profiler.ProfilerView;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * Workbench "Profiler" tab: start and stop the tick profiler, pick where its numbers come from, show the overlay,
 * and read who spends the tick without leaving the Canvas.
 */
final class MacroWorkbenchProfilerTab {
    private static final int GAP = Theme.GAP_S;

    private final MacroWorkbenchScreen owner;
    private final List<AbstractWidget> widgets;
    private final ProfilerView view = new ProfilerView();
    private final List<Button> tabButtons = new ArrayList<>();

    private Button startButton;
    private Button sourceButton;
    private Button overlayButton;
    private int labelY;
    private int viewTop;
    private int left;
    private int right;
    private String note = "";

    MacroWorkbenchProfilerTab(MacroWorkbenchScreen owner, List<AbstractWidget> widgets) {
        this.owner = owner;
        this.widgets = widgets;
    }

    private Button button(ToolbarFlow flow, String label, int width, Runnable action, String tip) {
        Button button = Button.builder(Component.literal(label), b -> action.run())
                .bounds(0, 0, width, Theme.CONTROL_H).build();
        this.widgets.add(button);
        this.owner.addRenderableWidget(button);
        button.setTooltip(Tooltip.create(Component.literal(tip)));
        return flow.place(button, width);
    }

    void initWidgets() {
        this.left = this.owner.contentLeft();
        this.right = this.owner.contentRight();
        this.tabButtons.clear();
        this.labelY = this.owner.contentTop();
        ProfilerModule module = ProfilerModule.INSTANCE;

        ToolbarFlow control = new ToolbarFlow(left, right, labelY + 16, Theme.CONTROL_H, GAP);
        this.startButton = button(control, "Start", 70, () -> {
            if (module.isEnabled()) {
                module.setEnabled(false);
            } else {
                module.setEnabled(true);
            }
        }, "Start or stop measuring. While stopped nothing is timed, so it costs nothing");
        this.sourceButton = button(control, "Source", 120, () -> module.setSource(module.source().other()),
                "Server: what the server spends (needs operator rights and the mod on the server). "
                        + "Client: what your game spends");
        this.overlayButton = button(control, "Overlay", 100, () -> module.setOverlayVisible(!module.overlayVisible()),
                "Show the small numbers on the game screen while the profiler runs");
        button(control, "Export", 64, () -> this.note = module.export(), "Writes the current numbers to a file");

        ToolbarFlow tabs = new ToolbarFlow(left, right, control.bottom() + GAP, Theme.CONTROL_H, GAP);
        for (ProfilerView.Tab each : ProfilerView.Tab.values()) {
            Font font = this.owner.workbenchTextRenderer();
            int width = font.width(each.label) + 16;
            this.tabButtons.add(button(tabs, each.label, width, () -> ProfilerView.setTab(each), "Group by " + each.label));
        }
        this.viewTop = tabs.bottom() + Theme.GAP_M;
    }

    void refresh() {
        this.note = "";
    }

    void extractRenderState(GuiGraphicsExtractor context, int mouseX, int mouseY) {
        Font font = this.owner.workbenchTextRenderer();
        ProfilerModule module = ProfilerModule.INSTANCE;
        boolean running = module.isEnabled();

        ThemeDraw.sectionLabel(context, font, "Tick profiler", this.left, this.labelY, this.right - this.left);
        String status = running ? module.statusLine() : "Stopped, showing the last results";
        String shown = ThemeDraw.fit(font, status, (this.right - this.left) / 2 + 80);
        context.text(font, shown, this.right - font.width(shown), this.labelY,
                running ? Theme.TEXT_DIM : Theme.TEXT_MUTED, false);

        this.startButton.setMessage(Component.literal(running ? "Stop" : "Start"));
        ThemedWidgets.selected(this.startButton, running);
        this.sourceButton.setMessage(Component.literal("Source: " + module.source().label()));
        this.overlayButton.setMessage(Component.literal("Overlay: " + (module.overlayVisible() ? "on" : "off")));
        ThemedWidgets.selected(this.overlayButton, module.overlayVisible());
        ProfilerView.Tab[] tabs = ProfilerView.Tab.values();
        for (int i = 0; i < this.tabButtons.size(); i++) {
            ThemedWidgets.selected(this.tabButtons.get(i), tabs[i] == ProfilerView.tab());
        }

        int bottom = this.owner.contentBottom() - 14;
        // Stopping keeps the last numbers on screen; they only go when the profiler is started again.
        this.view.draw(context, font, this.left, this.right, this.viewTop, bottom, mouseX, mouseY,
                running ? null : "Press Start to measure who spends the tick.");
        String hint = !this.note.isEmpty() ? this.note
                : ProfilerView.clickable() ? "Click a row to copy a /tp command." : "";
        if (!hint.isEmpty() && bottom + 4 > this.viewTop) {
            context.text(font, ThemeDraw.fit(font, hint, this.right - this.left), this.left,
                    this.owner.contentBottom() - 10, Theme.TEXT_DIM, false);
        }
    }

    boolean handleMouseClick(double mouseX, double mouseY, int button) {
        if (button != InputConstants.MOUSE_BUTTON_LEFT) {
            return false;
        }
        String command = this.view.click(mouseX, mouseY);
        if (command != null) {
            Minecraft.getInstance().keyboardHandler.setClipboard(command);
            this.note = "Copied " + command;
            return true;
        }
        return false;
    }
}
