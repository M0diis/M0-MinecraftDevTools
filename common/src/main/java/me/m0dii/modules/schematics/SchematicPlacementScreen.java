package me.m0dii.modules.schematics;

import com.mojang.blaze3d.platform.InputConstants;
import me.m0dii.gui.theme.Theme;
import me.m0dii.gui.theme.ThemeDraw;
import me.m0dii.gui.theme.ThemedWidgets;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Options;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.Rotation;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/**
 * Moves the placed schematic while looking at it: the world stays fully visible behind a small side panel. Dragging
 * turns the view and the movement keys still move the player, so the placement can be checked from every side.
 */
public final class SchematicPlacementScreen extends Screen implements me.m0dii.gui.theme.ThemedScreen {
    private static final int PANEL_W = 150;
    private static final int MARGIN = 6;
    private static final int PADDING = 5;
    private static final int GAP = 2;
    private static final int HEADER_H = 36;
    private static final int ROWS = 10;
    /** Mouse look per GUI pixel dragged, before vanilla's own 0.15 factor. */
    private static final double LOOK_SPEED = 4.0;

    private SchematicSession.Snapshot before;
    private String status = "";
    private Button stepButton;
    private Button layerDownButton;
    private int panelX;
    private int panelY;
    private int panelH;
    private boolean looking;

    public SchematicPlacementScreen() {
        super(Component.literal("Adjust schematic"));
    }

    @Override
    protected void init() {
        if (before == null) {
            before = SchematicSession.snapshot();
        }
        int rowH = Math.clamp((height - HEADER_H - MARGIN * 2 - PADDING) / ROWS, 13, 20);
        panelH = HEADER_H + rowH * ROWS + PADDING;
        // On the left, because toasts cover the top right.
        panelX = MARGIN;
        panelY = Math.max(MARGIN, (height - panelH) / 2);
        int y = panelY + HEADER_H;

        row(y, rowH, button("▲ Forward", () -> SchematicSession.nudge(SchematicSession.Nudge.FORWARD)));
        row(y += rowH, rowH, button("◀ Left", () -> SchematicSession.nudge(SchematicSession.Nudge.LEFT)),
                button("Right ▶", () -> SchematicSession.nudge(SchematicSession.Nudge.RIGHT)));
        row(y += rowH, rowH, button("▼ Back", () -> SchematicSession.nudge(SchematicSession.Nudge.BACK)));
        row(y += rowH, rowH, button("Down", () -> SchematicSession.nudge(SchematicSession.Nudge.DOWN)),
                button("Up", () -> SchematicSession.nudge(SchematicSession.Nudge.UP)));
        List<Button> step = row(y += rowH, rowH, button(stepLabel(), SchematicSession::cycleStep),
                button("Mirror", SchematicSession::mirror));
        stepButton = step.getFirst();
        row(y += rowH, rowH, button("Turn left", () -> SchematicSession.rotate(Rotation.COUNTERCLOCKWISE_90)),
                button("Turn right", () -> SchematicSession.rotate(Rotation.CLOCKWISE_90)));
        layerDownButton = row(y += rowH, rowH, button("Layer -", () -> SchematicSession.stepLayer(-1)),
                button("Layer +", () -> SchematicSession.stepLayer(1))).getFirst();
        row(y += rowH, rowH, button("To me", SchematicSession::moveInFront),
                button("To target", SchematicSession::moveToCrosshair));
        row(y += rowH, rowH, button("Paste", () -> SchematicSession.paste(false)),
                button("Paste + air", () -> SchematicSession.paste(true)));
        List<Button> last = row(y + rowH, rowH, button("Revert", () -> SchematicSession.restore(before)),
                button("Done", () -> {
                    onClose();
                    return "";
                }));
        ThemedWidgets.primary(last.getLast());
    }

    private record Entry(String label, Supplier<String> action) {
    }

    private static Entry button(String label, Supplier<String> action) {
        return new Entry(label, action);
    }

    private List<Button> row(int y, int rowH, Entry... entries) {
        int inner = PANEL_W - PADDING * 2;
        int each = (inner - GAP * (entries.length - 1)) / entries.length;
        List<Button> buttons = new ArrayList<>();
        for (int i = 0; i < entries.length; i++) {
            Entry entry = entries[i];
            int x = panelX + PADDING + i * (each + GAP);
            int w = i == entries.length - 1 ? panelX + PADDING + inner - x : each;
            buttons.add(addRenderableWidget(Button.builder(Component.literal(entry.label()), b -> run(entry.action()))
                    .bounds(x, y, w, rowH - GAP).build()));
        }
        return buttons;
    }

    private void run(Supplier<String> action) {
        status = action.get();
        if (stepButton != null) {
            stepButton.setMessage(Component.literal(stepLabel()));
        }
        // A focused button would be pressed again by Space, which is also the jump key.
        setFocused(null);
    }

    private static String stepLabel() {
        return "Step: " + SchematicSession.step();
    }

    /** Kept empty: no dimming and no blur, the world is what matters here. */
    @Override
    public void extractBackground(@NotNull GuiGraphicsExtractor context, int mouseX, int mouseY, float delta) {
    }

    @Override
    public void extractRenderState(@NotNull GuiGraphicsExtractor context, int mouseX, int mouseY, float delta) {
        SchematicSession.Placement placement = SchematicSession.placement();
        ThemeDraw.window(context, panelX, panelY, PANEL_W, panelH);
        int textW = PANEL_W - PADDING * 2;
        int x = panelX + PADDING;
        String name = placement == null ? "Nothing loaded" : placement.file();
        context.text(font, ThemeDraw.fit(font, name, textW), x, panelY + 4, Theme.TEXT, false);
        if (placement != null) {
            Schematic schematic = placement.schematic();
            int layer = SchematicSession.layer();
            String where = placement.origin().toShortString() + "  " + schematic.sizeX() + "x" + schematic.sizeY()
                    + "x" + schematic.sizeZ();
            Direction facing = SchematicSession.facing();
            String how = SchematicSession.degrees(placement.rotation()) + "°  "
                    + (layer < 0 ? "all layers" : "layer " + (layer + 1)) + "  facing " + facing.getName();
            context.text(font, ThemeDraw.fit(font, where, textW), x, panelY + 15, Theme.TEXT_MUTED, false);
            context.text(font, ThemeDraw.fit(font, how, textW), x, panelY + 25, Theme.TEXT_MUTED, false);
        }
        if (layerDownButton != null) {
            layerDownButton.active = placement != null;
        }

        List<String> hints = new ArrayList<>(List.of(
                "Drag to look, movement keys to move",
                "Arrows / PgUp / PgDn nudge, scroll pushes",
                "R turn, M mirror, Tab step, Enter done"));
        if (!status.isEmpty()) {
            hints.add(status);
        }
        int hintX = panelX + PANEL_W + MARGIN * 2;
        int hintW = Math.max(40, width - hintX - MARGIN);
        int hintY = MARGIN;
        for (String hint : hints) {
            String line = ThemeDraw.fit(font, hint, hintW);
            context.fill(hintX - 2, hintY - 2, hintX + font.width(line) + 2, hintY + 9, 0x90000000);
            context.text(font, line, hintX, hintY, Theme.TEXT, false);
            hintY += 12;
        }
        super.extractRenderState(context, mouseX, mouseY, delta);
    }

    private boolean overPanel(double x, double y) {
        return x >= panelX && x < panelX + PANEL_W && y >= panelY && y < panelY + panelH;
    }

    @Override
    public boolean mouseClicked(@NotNull MouseButtonEvent click, boolean doubled) {
        looking = !overPanel(click.x(), click.y());
        return super.mouseClicked(click, doubled) || looking;
    }

    @Override
    public boolean mouseDragged(@NotNull MouseButtonEvent click, double dx, double dy) {
        if (looking && minecraft.player != null) {
            // Freecam and freelook redirect this to their own cameras.
            minecraft.player.turn(dx * LOOK_SPEED, dy * LOOK_SPEED);
            return true;
        }
        return super.mouseDragged(click, dx, dy);
    }

    @Override
    public boolean mouseReleased(@NotNull MouseButtonEvent click) {
        looking = false;
        return super.mouseReleased(click);
    }

    /** Pushes the placement along the view, including up and down, or pulls it back. */
    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (scrollY == 0 || minecraft.getCameraEntity() == null) {
            return false;
        }
        float pitch = minecraft.getCameraEntity().getXRot();
        Direction look = Mth.abs(pitch) > 45 ? (pitch > 0 ? Direction.DOWN : Direction.UP) : SchematicSession.facing();
        run(() -> SchematicSession.move(scrollY > 0 ? look : look.getOpposite(), SchematicSession.step()));
        return true;
    }

    @Override
    public boolean keyPressed(@NotNull KeyEvent event) {
        for (KeyMapping mapping : movementKeys()) {
            if (mapping.matches(event)) {
                mapping.setDown(true);
                return true;
            }
        }
        int key = event.key();
        Supplier<String> action = null;
        if (key == InputConstants.KEY_UP) {
            action = () -> SchematicSession.nudge(SchematicSession.Nudge.FORWARD);
        } else if (key == InputConstants.KEY_DOWN) {
            action = () -> SchematicSession.nudge(SchematicSession.Nudge.BACK);
        } else if (key == InputConstants.KEY_LEFT) {
            action = () -> SchematicSession.nudge(SchematicSession.Nudge.LEFT);
        } else if (key == InputConstants.KEY_RIGHT) {
            action = () -> SchematicSession.nudge(SchematicSession.Nudge.RIGHT);
        } else if (key == InputConstants.KEY_PAGEUP) {
            action = () -> SchematicSession.nudge(SchematicSession.Nudge.UP);
        } else if (key == InputConstants.KEY_PAGEDOWN) {
            action = () -> SchematicSession.nudge(SchematicSession.Nudge.DOWN);
        } else if (key == InputConstants.KEY_R) {
            action = SchematicSession::rotate;
        } else if (key == InputConstants.KEY_M) {
            action = SchematicSession::mirror;
        } else if (key == InputConstants.KEY_TAB) {
            action = SchematicSession::cycleStep;
        } else if (key == InputConstants.KEY_RETURN || key == InputConstants.KEY_NUMPADENTER) {
            onClose();
            return true;
        }
        if (action != null) {
            run(action);
            return true;
        }
        return super.keyPressed(event);
    }

    @Override
    public boolean keyReleased(@NotNull KeyEvent event) {
        for (KeyMapping mapping : movementKeys()) {
            if (mapping.matches(event)) {
                mapping.setDown(false);
                return true;
            }
        }
        return super.keyReleased(event);
    }

    private List<KeyMapping> movementKeys() {
        Options options = minecraft.options;
        return List.of(options.keyUp, options.keyDown, options.keyLeft, options.keyRight, options.keyJump,
                options.keyShift, options.keySprint);
    }

    @Override
    public void removed() {
        movementKeys().forEach(mapping -> mapping.setDown(false));
        super.removed();
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
