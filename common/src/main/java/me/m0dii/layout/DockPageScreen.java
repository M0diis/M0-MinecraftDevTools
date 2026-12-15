package me.m0dii.layout;

import com.mojang.blaze3d.platform.InputConstants;
import me.m0dii.gui.theme.NavIcons;
import me.m0dii.gui.theme.Theme;
import me.m0dii.gui.theme.ThemeDraw;
import me.m0dii.gui.theme.ThemedScreen;
import me.m0dii.gui.theme.ThemedWidgets;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

/** Creates a dock page, or renames one, picks its icon and deletes it. A new page only exists once you press Create. */
public final class DockPageScreen extends Screen implements ThemedScreen {
    private static final int FORM_W = 240;
    private static final int CELL_W = 28;
    private static final int CELL_H = 22;
    private static final int COLUMNS = 8;

    private final DockData.Page page;
    private String icon;
    private String name;
    private EditBox nameBox;
    private Button deleteButton;
    private long deleteArmedUntil;

    /** @param page the page to change, or null to create a new one */
    public DockPageScreen(DockData.Page page) {
        super(Component.literal("Page settings"));
        this.page = page;
        this.icon = page == null ? DockData.ICONS.get(0) : page.icon;
        this.name = page == null ? "New page" : page.name;
    }

    private int formX() {
        return ClientViewport.centerX(this.width) - FORM_W / 2;
    }

    private int top() {
        return Math.max(30, ClientViewport.centerY(this.height) - 70);
    }

    private int gridY() {
        return top() + 14 + Theme.CONTROL_H + 12;
    }

    private int gridX() {
        return formX() + (FORM_W - COLUMNS * CELL_W) / 2;
    }

    private int gridRows() {
        return (DockData.ICONS.size() + COLUMNS - 1) / COLUMNS;
    }

    @Override
    protected void init() {
        int x = formX();
        this.nameBox = new EditBox(this.font, x, top() + 14, FORM_W, Theme.CONTROL_H, Component.literal("Name"));
        this.nameBox.setMaxLength(24);
        this.nameBox.setValue(this.name);
        addRenderableWidget(this.nameBox);
        setInitialFocus(this.nameBox);
        int y = gridY() + gridRows() * CELL_H + 12;
        int bw = (FORM_W - 8) / 3;
        addRenderableWidget(ThemedWidgets.primary(Button.builder(Component.literal(this.page == null ? "Create" : "Save"), b -> save())
                .bounds(x, y, bw, Theme.CONTROL_H).build()));
        addRenderableWidget(Button.builder(Component.literal("Cancel"), b -> cancel())
                .bounds(x + bw + 4, y, bw, Theme.CONTROL_H).build());
        this.deleteButton = ThemedWidgets.danger(Button.builder(Component.literal("Delete page"), b -> delete())
                .bounds(x + (bw + 4) * 2, y, bw, Theme.CONTROL_H).build());
        this.deleteButton.active = this.page != null;
        addRenderableWidget(this.deleteButton);
    }

    private void save() {
        String typed = this.nameBox.getValue().trim();
        if (this.page == null) {
            DockData.Page created = DockData.add(typed.isEmpty() ? "New page" : typed);
            if (created != null) {
                created.icon = this.icon;
                created.left = ClientDock.newPageLeft();
                DockData.save();
                ClientDock.reload();
                ClientDock.select(created.id, true);
            }
        } else {
            this.page.name = typed.isEmpty() ? this.page.name : typed;
            this.page.icon = this.icon;
            DockData.save();
            ClientDock.reload();
        }
        CustomDockPanel.backToChat();
    }

    private void cancel() {
        CustomDockPanel.backToChat();
    }

    private void delete() {
        if (System.currentTimeMillis() < this.deleteArmedUntil) {
            DockData.remove(this.page);
            ClientDock.reload();
            CustomDockPanel.backToChat();
        } else {
            this.deleteArmedUntil = System.currentTimeMillis() + 2500;
        }
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor context, int mouseX, int mouseY, float delta) {
        int x = formX();
        int bottom = this.deleteButton.getY() + Theme.CONTROL_H + 12;
        ThemeDraw.window(context, x - 12, top() - 12, FORM_W + 24, bottom - top() + 12);
        context.text(this.font, this.page == null ? "New page" : "Page settings", x, top() + 2, Theme.TEXT, false);
        int gx = gridX();
        int gy = gridY();
        for (int i = 0; i < DockData.ICONS.size(); i++) {
            int cx = gx + (i % COLUMNS) * CELL_W;
            int cy = gy + (i / COLUMNS) * CELL_H;
            String id = DockData.ICONS.get(i);
            boolean selected = id.equals(this.icon);
            boolean hover = mouseX >= cx && mouseX < cx + CELL_W - 2 && mouseY >= cy && mouseY < cy + CELL_H - 2;
            ThemeDraw.tab(context, cx, cy, CELL_W - 2, CELL_H - 2, selected, hover);
            NavIcons.drawCentered(context, id, cx, cy, CELL_W - 2, CELL_H - 2,
                    selected ? Theme.ON_ACCENT : hover ? Theme.TEXT : Theme.TEXT_MUTED);
        }
        this.deleteButton.setMessage(Component.literal(System.currentTimeMillis() < this.deleteArmedUntil ? "Sure?" : "Delete page"));
        super.extractRenderState(context, mouseX, mouseY, delta);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent click, boolean doubled) {
        if (click.button() == InputConstants.MOUSE_BUTTON_LEFT) {
            int col = (int) Math.floor((click.x() - gridX()) / CELL_W);
            int row = (int) Math.floor((click.y() - gridY()) / CELL_H);
            int i = row * COLUMNS + col;
            if (col >= 0 && col < COLUMNS && row >= 0 && i < DockData.ICONS.size()) {
                this.icon = DockData.ICONS.get(i);
                return true;
            }
        }
        return super.mouseClicked(click, doubled);
    }

    @Override
    public boolean keyPressed(KeyEvent input) {
        if (input.input() == InputConstants.KEY_ESCAPE) {
            cancel();
            return true;
        }
        if (input.input() == InputConstants.KEY_RETURN && this.nameBox.isFocused()) {
            save();
            return true;
        }
        return super.keyPressed(input);
    }

    @Override
    public void onClose() {
        cancel();
    }
}
