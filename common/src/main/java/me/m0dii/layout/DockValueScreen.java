package me.m0dii.layout;

import com.mojang.blaze3d.platform.InputConstants;
import me.m0dii.gui.theme.Theme;
import me.m0dii.gui.theme.ThemeDraw;
import me.m0dii.gui.theme.ThemedScreen;
import me.m0dii.gui.theme.ThemedWidgets;
import me.m0dii.modules.variables.UserVariables;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;

/** Sets the variable behind an input row of a dock page. Anything can read it as {var.name}. */
public final class DockValueScreen extends Screen implements ThemedScreen {
    private static final int FORM_W = 260;

    private final DockData.Entry entry;
    private EditBox box;

    public DockValueScreen(DockData.Entry entry) {
        super(Component.literal(entry.label));
        this.entry = entry;
    }

    @Override
    protected void init() {
        int x = ClientViewport.centerX(this.width) - FORM_W / 2;
        int y = ClientViewport.centerY(this.height) - 20;
        this.box = new EditBox(this.font, x, y, FORM_W, Theme.CONTROL_H, Component.literal("Value"));
        this.box.setMaxLength(UserVariables.MAX_VALUE_LENGTH);
        this.box.setValue(UserVariables.get(this.entry.value, ""));
        addRenderableWidget(this.box);
        setInitialFocus(this.box);
        addRenderableWidget(ThemedWidgets.primary(Button.builder(Component.literal("Save"), b -> save())
                .bounds(x, y + Theme.CONTROL_H + 8, 80, Theme.CONTROL_H).build()));
        addRenderableWidget(Button.builder(Component.literal("Cancel"), b -> onClose())
                .bounds(x + 84, y + Theme.CONTROL_H + 8, 80, Theme.CONTROL_H).build());
    }

    private void save() {
        UserVariables.set(this.entry.value, this.box.getValue());
        onClose();
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor context, int mouseX, int mouseY, float delta) {
        int cardX = ClientViewport.centerX(this.width) - FORM_W / 2 - 12;
        int cardY = ClientViewport.centerY(this.height) - 46;
        ThemeDraw.window(context, cardX, cardY, FORM_W + 24, 46 + Theme.CONTROL_H * 2 + 8 + 20);
        int x = ClientViewport.centerX(this.width) - FORM_W / 2;
        context.text(this.font, this.entry.label + "  ({var." + this.entry.value + "})", x, ClientViewport.centerY(this.height) - 34, Theme.TEXT, false);
        super.extractRenderState(context, mouseX, mouseY, delta);
    }

    @Override
    public boolean keyPressed(KeyEvent input) {
        if (input.input() == InputConstants.KEY_RETURN || input.input() == InputConstants.KEY_NUMPADENTER) {
            save();
            return true;
        }
        if (input.input() == InputConstants.KEY_ESCAPE) {
            onClose();
            return true;
        }
        return super.keyPressed(input);
    }

    @Override
    public void onClose() {
        CustomDockPanel.backToChat();
    }
}
