package me.m0dii.gui;

import me.m0dii.gui.theme.Theme;
import me.m0dii.gui.theme.ThemeDraw;
import me.m0dii.gui.theme.ThemedScreen;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** Asks what to do with unsaved edits before an editor closes. Esc keeps editing. */
public class UnsavedChangesScreen extends Screen implements ThemedScreen {
    private final Screen editor;
    private final Runnable save;
    private final Runnable discard;

    public UnsavedChangesScreen(Screen editor, Runnable save, Runnable discard) {
        super(Component.literal("Unsaved changes"));
        this.editor = editor;
        this.save = save;
        this.discard = discard;
    }

    @Override
    protected void init() {
        int x = this.width / 2 - 122;
        int y = this.height / 2 + 4;
        button("Save", x, y, save);
        button("Discard", x + 84, y, discard);
        button("Keep editing", x + 168, y, this::onClose);
    }

    private void button(String label, int x, int y, Runnable action) {
        this.addRenderableWidget(Button.builder(Component.literal(label), pressed -> action.run())
                .bounds(x, y, 76, 20)
                .build());
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor context, int mouseX, int mouseY, float delta) {
        context.fill(0, 0, this.width, this.height, Theme.SCRIM);
        ThemeDraw.card(context, this.width / 2 - 134, this.height / 2 - 34, 268, 68);
        context.centeredText(this.font, "Save your changes to the canvas?", this.width / 2, this.height / 2 - 20,
                Theme.TEXT);
        super.extractRenderState(context, mouseX, mouseY, delta);
    }

    @Override
    public void onClose() {
        this.minecraft.gui.setScreen(editor);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
