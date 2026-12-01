package me.m0dii.selftest;

import me.m0dii.modules.macros.hud.MacroHudDataHandler;
import me.m0dii.modules.macros.hud.MacroHudDataHandler.Anchor;
import me.m0dii.modules.macros.hud.MacroHudDataHandler.ElementType;
import me.m0dii.modules.macros.hud.MacroHudDataHandler.HorizontalAlign;
import me.m0dii.modules.macros.hud.MacroHudDataHandler.HudConfig;
import me.m0dii.modules.macros.hud.MacroHudDataHandler.HudElement;
import me.m0dii.modules.macros.hud.MacroHudDataHandler.VerticalAlign;
import me.m0dii.modules.macros.hud.MacroHudDataHandler.VisibilityMode;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * Two HUD canvas presets for the debug map: "builder" for placing and checking blocks, "technical" for numbers about
 * the game and the server. Applied on every start, so they are always up to date.
 */
final class DebugHudPresets {
    static final String BUILDER = "builder";
    static final String TECHNICAL = "technical";

    private static final int PANEL = 0xB0101419;
    private static final int LINE = 0xFF3A4250;
    private static final int TEXT = 0xFFE7EAF0;
    private static final int ACCENT = 0xFF7FB0FF;

    private DebugHudPresets() {
    }

    /** Replaces the two presets, keeps others, and makes {@code active} the shown one. */
    static void install(String active) {
        HudConfig config = MacroHudDataHandler.getConfigCopy();
        config.presetElements.put(BUILDER, builder());
        config.presetElements.put(TECHNICAL, technical());
        config.activePresetId = active;
        config.elements = new ArrayList<>(config.presetElements.get(active));
        MacroHudDataHandler.setConfig(config);
    }

    private static List<HudElement> builder() {
        List<HudElement> out = new ArrayList<>();
        out.add(text("Where you are", Anchor.TOP_LEFT, 6, 6, 132, 46, e -> e.text =
                "XYZ  {pos.x} {pos.y} {pos.z}\n{dir.compass.short_arrow}  {pos.biome.pretty}\n"
                        + "Light {pos.light}  Chunk {player.chunk.x} {player.chunk.z}"));
        out.add(text("Hand", Anchor.TOP_LEFT, 6, 56, 132, 24, e -> e.text =
                "Holding {hand.item}\nx{hand.count}  {hand.durability}"));
        out.add(text("Target", Anchor.TOP_LEFT, 6, 84, 132, 24, e -> e.text =
                "Target {look.block.xyz}\nLight {look.block.light}"));
        HudElement armor = HudElementTemplates.status("ARMOR", Anchor.BOTTOM_RIGHT, 6, 22, 24, 64);
        out.add(armor);
        // Quick buttons, shown while the chat or an inventory is open and the mouse is free.
        String[][] buttons = {{"Pos1", "//pos1 here"}, {"Pos2", "//pos2 here"}, {"Copy", "//copy"},
                {"Paste", "//paste"}, {"Undo", "//undo"}, {"Adjust", "//litematic adjust"}};
        for (int i = 0; i < buttons.length; i++) {
            int index = i;
            out.add(button(buttons[i][0], buttons[i][1], Anchor.BOTTOM_LEFT, 6 + (index % 3) * 44,
                    42 - (index / 3) * 20, 40, 16));
        }
        out.add(text("Hint", Anchor.BOTTOM_LEFT, 6, 62, 132, 12, e -> {
            e.text = "Open chat to use the buttons";
            e.textColor = 0xFF98A1B3;
            e.drawBackground = false;
            e.drawBorder = false;
        }));
        return out;
    }

    private static List<HudElement> technical() {
        List<HudElement> out = new ArrayList<>();
        out.add(text("Performance", Anchor.TOP_LEFT, 6, 6, 150, 46, e -> e.text =
                "FPS {client.fps}   TPS {server.tps}\nMSPT {server.mspt}\n"
                        + "Packets in {client.packets_in}  out {client.packets_out}"));
        out.add(bar("TPS", "server.tps", "20", 0, 20, Anchor.TOP_LEFT, 6, 56, 150, 12, 0xFF62D26F));
        out.add(bar("Health", "hp", "max_hp", 0, 20, Anchor.TOP_LEFT, 6, 72, 150, 12, 0xFFFF7B72));
        out.add(bar("Food", "food", "20", 0, 20, Anchor.TOP_LEFT, 6, 88, 150, 12, 0xFFF2CC60));
        out.add(text("Mob caps", Anchor.TOP_LEFT, 6, 106, 150, 36, e -> e.text =
                "Monsters {server.mobcap.monster}\nCreatures {server.mobcap.creature}\n"
                        + "Ambient {server.mobcap.ambient}"));
        out.add(text("Clicks", Anchor.BOTTOM_LEFT, 6, 22, 130, 24, e -> e.text =
                "CPS  left {cps.left}  right {cps.right}\nSpeed {player.speed}  Chunk {player.chunk}"));
        HudElement timeline = HudElementTemplates.timeline(Anchor.BOTTOM_RIGHT, 6, 22, 112, 60);
        out.add(timeline);
        HudElement list = HudElementTemplates.list("entities.nearby.5.with_distance", Anchor.MIDDLE_RIGHT, 6, 0, 112, 60);
        out.add(list);
        return out;
    }

    private static HudElement text(String label, Anchor anchor, int x, int y, int width, int height,
                                   Consumer<HudElement> more) {
        HudElement e = MacroHudDataHandler.createElement(ElementType.TEXT);
        e.label = label;
        e.anchor = anchor;
        e.x = x;
        e.y = y;
        e.width = width;
        e.height = height;
        e.lineHeight = 11;
        e.drawBackground = true;
        e.backgroundColor = PANEL;
        e.backgroundAlpha = 0xB0;
        e.drawBorder = true;
        e.borderColor = LINE;
        e.textColor = TEXT;
        e.horizontalAlign = HorizontalAlign.LEFT;
        e.verticalAlign = VerticalAlign.CENTER;
        more.accept(e);
        return e;
    }

    private static HudElement button(String label, String action, Anchor anchor, int x, int y, int width, int height) {
        HudElement e = MacroHudDataHandler.createElement(ElementType.BUTTON);
        e.label = label;
        e.buttonAction = action;
        e.anchor = anchor;
        e.x = x;
        e.y = y;
        e.width = width;
        e.height = height;
        e.visibilityMode = VisibilityMode.CHAT;
        e.backgroundColor = PANEL;
        e.borderColor = ACCENT;
        return e;
    }

    private static HudElement bar(String label, String source, String max, double min, double top, Anchor anchor,
                                  int x, int y, int width, int height, int color) {
        HudElement e = MacroHudDataHandler.createElement(ElementType.BAR);
        e.label = label;
        e.sourceToken = source;
        e.sourceTokenMax = max;
        e.minValue = min;
        e.maxValue = top;
        e.colorStart = color;
        e.colorEnd = color;
        e.anchor = anchor;
        e.x = x;
        e.y = y;
        e.width = width;
        e.height = height;
        return e;
    }

    /** Elements whose defaults live in the data handler. */
    private static final class HudElementTemplates {
        static HudElement status(String kind, Anchor anchor, int x, int y, int width, int height) {
            HudElement e = MacroHudDataHandler.createElement(ElementType.STATUS);
            e.statusKind = kind;
            place(e, anchor, x, y, width, height);
            return e;
        }

        static HudElement timeline(Anchor anchor, int x, int y, int width, int height) {
            HudElement e = MacroHudDataHandler.createElement(ElementType.REDSTONE_TIMELINE);
            place(e, anchor, x, y, width, height);
            return e;
        }

        static HudElement list(String source, Anchor anchor, int x, int y, int width, int height) {
            HudElement e = MacroHudDataHandler.createElement(ElementType.LIST);
            e.sourceToken = source;
            e.maxLines = 5;
            place(e, anchor, x, y, width, height);
            return e;
        }

        private static void place(HudElement e, Anchor anchor, int x, int y, int width, int height) {
            e.anchor = anchor;
            e.x = x;
            e.y = y;
            e.width = width;
            e.height = height;
        }
    }
}
