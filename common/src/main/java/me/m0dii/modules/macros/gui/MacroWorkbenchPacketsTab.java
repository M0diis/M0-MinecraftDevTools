package me.m0dii.modules.macros.gui;

import com.mojang.blaze3d.platform.InputConstants;
import me.m0dii.modules.packets.PacketInspectorPanel;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;

import java.util.List;

/** Workbench "Packets" tab: hosts the packet inspector inside the Canvas sidebar layout. */
final class MacroWorkbenchPacketsTab {
    private final MacroWorkbenchScreen owner;
    private final List<AbstractWidget> widgets;
    private PacketInspectorPanel panel;

    MacroWorkbenchPacketsTab(MacroWorkbenchScreen owner, List<AbstractWidget> widgets) {
        this.owner = owner;
        this.widgets = widgets;
    }

    void initWidgets() {
        this.panel = new PacketInspectorPanel(this.owner.workbenchTextRenderer(),
                this.owner.contentLeft(), this.owner.contentTop(), this.owner.contentRight(), this.owner.contentBottom(),
                widget -> {
                    this.widgets.add(widget);
                    this.owner.addRenderableWidget(widget);
                },
                listener -> this.owner.setFocused(listener));
    }

    void extractRenderState(GuiGraphicsExtractor context, int mouseX, int mouseY) {
        if (this.panel != null) {
            this.panel.extractRenderState(context, mouseX, mouseY);
        }
    }

    boolean handleMouseClick(double mouseX, double mouseY, int button) {
        return button == InputConstants.MOUSE_BUTTON_LEFT && this.panel != null && this.panel.mouseClicked(mouseX, mouseY);
    }

    boolean handleMouseScroll(double mouseX, double mouseY, double verticalAmount) {
        return this.panel != null && this.panel.mouseScrolled(mouseX, mouseY, verticalAmount);
    }
}
