package me.m0dii.selftest;

import me.m0dii.modules.macros.hud.MacroHudDataHandler;
import me.m0dii.modules.macros.hud.MacroHudDataHandler.Anchor;
import me.m0dii.modules.macros.hud.MacroHudDataHandler.BorderMode;
import me.m0dii.modules.macros.hud.MacroHudDataHandler.ElementStyle;
import me.m0dii.modules.macros.hud.MacroHudDataHandler.ElementType;
import me.m0dii.modules.macros.hud.MacroHudDataHandler.InventoryDisplayMode;
import me.m0dii.modules.macros.hud.MacroHudDataHandler.InventorySlotStyle;
import me.m0dii.modules.macros.hud.MacroHudDataHandler.HorizontalAlign;
import me.m0dii.modules.macros.hud.MacroHudDataHandler.HudConfig;
import me.m0dii.modules.macros.hud.MacroHudDataHandler.HudElement;
import me.m0dii.modules.macros.hud.MacroHudDataHandler.VerticalAlign;
import me.m0dii.modules.macros.hud.MacroHudDataHandler.VisibilityMode;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import me.m0dii.modules.macros.hud.HudShapeInfo;

/**
 * Three HUD canvas presets for the debug map: "builder" for placing and checking blocks, "technical" for numbers about
 * the game and the server, and "showcase" with every element type and every look. Applied on every start, so they are always up to date.
 */
final class DebugHudPresets {
    static final String BUILDER = "builder";
    static final String TECHNICAL = "technical";
    static final String SHOWCASE = "showcase";

    private static final int PANEL = 0xB0101419;
    private static final int LINE = 0xFF3A4250;
    private static final int TEXT = 0xFFE7EAF0;
    private static final int ACCENT = 0xFF7FB0FF;

    private DebugHudPresets() {
    }

    /** Replaces the three presets, keeps others, and makes {@code active} the shown one. */
    static void install(String active) {
        HudConfig config = MacroHudDataHandler.getConfigCopy();
        config.presetElements.put(BUILDER, builder());
        config.presetElements.put(TECHNICAL, technical());
        config.presetElements.put(SHOWCASE, showcase());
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

    /** One of every element type, and the styles on text boxes, buttons, bars, slots and badges. */
    private static List<HudElement> showcase() {
        List<HudElement> out = new ArrayList<>();
        // Left column: the same text box in every look.
        ElementStyle[] styles = ElementStyle.values();
        for (int i = 0; i < styles.length; i++) {
            ElementStyle style = styles[i];
            boolean light = style == ElementStyle.VANILLA_PANEL;
            out.add(text("Style " + style, Anchor.TOP_LEFT, 6, 6 + i * 26, 104, 22, e -> {
                e.style = style;
                e.cornerRadius = 5;
                e.text = style.name().toLowerCase().replace('_', ' ') + "\nHP {hp}/{max_hp}";
                e.textColor = light ? 0xFF303030 : TEXT;
            }));
        }
        out.add(text("Border side", Anchor.TOP_LEFT, 6, 164, 104, 14, e -> {
            e.borderMode = BorderMode.BOTTOM;
            e.borderColor = ACCENT;
            e.text = "Bottom border only";
            e.horizontalAlign = HorizontalAlign.CENTER;
        }));
        // Buttons in three looks, shown while chat is open.
        ElementStyle[] buttonStyles = {ElementStyle.FLAT, ElementStyle.ROUNDED, ElementStyle.VANILLA_BUTTON};
        for (int i = 0; i < buttonStyles.length; i++) {
            ElementStyle style = buttonStyles[i];
            HudElement b = button(style.name().toLowerCase().replace('_', ' '), "/say " + style, Anchor.TOP_LEFT,
                    6 + i * 36, 182, 34, 14);
            b.style = style;
            b.fontScale = 0.7f;
            out.add(b);
        }

        // Middle column: data elements.
        out.add(text("Values", Anchor.TOP_LEFT, 116, 6, 122, 34, e -> {
            e.style = ElementStyle.VANILLA_TOOLTIP;
            e.text = "§eFormatted§r text\nFPS {client.fps}  XYZ {pos.x} {pos.z}\n{dir.compass.short_arrow}";
        }));
        out.add(bar("Flat bar", "hp", "max_hp", 0, 20, Anchor.TOP_LEFT, 116, 44, 122, 10, 0xFFFF7B72));
        HudElement slotBar = bar("Slot bar", "food", "20", 0, 20, Anchor.TOP_LEFT, 116, 58, 122, 10, 0xFFF2CC60);
        slotBar.style = ElementStyle.VANILLA_INSET;
        out.add(slotBar);
        HudElement segBar = bar("Segmented", "server.tps", "20", 0, 20, Anchor.TOP_LEFT, 116, 72, 122, 10, 0xFF62D26F);
        segBar.segmented = true;
        segBar.segments = 20;
        segBar.style = ElementStyle.ROUNDED;
        out.add(segBar);
        HudElement value = MacroHudDataHandler.createElement(ElementType.VALUE);
        value.label = "Speed";
        value.sourceToken = "player.speed";
        value.prefix = "Speed ";
        value.suffix = " b/s";
        value.style = ElementStyle.VANILLA_PANEL;
        value.textColor = 0xFF303030;
        out.add(place(value, Anchor.TOP_LEFT, 116, 86, 122, 16));
        HudElement badge = MacroHudDataHandler.createElement(ElementType.STATE_BADGE);
        badge.label = "Sprint";
        badge.sourceToken = "player.sprinting";
        badge.style = ElementStyle.VANILLA_PANEL;
        out.add(place(badge, Anchor.TOP_LEFT, 116, 106, 58, 16));
        HudElement badge2 = MacroHudDataHandler.createElement(ElementType.STATE_BADGE);
        badge2.label = "Sneak";
        badge2.sourceToken = "player.sneaking";
        badge2.style = ElementStyle.ROUNDED;
        out.add(place(badge2, Anchor.TOP_LEFT, 180, 106, 58, 16));
        HudElement list = HudElementTemplates.list("entities.nearby.4.with_distance", Anchor.TOP_LEFT, 116, 126, 122, 52);
        list.style = ElementStyle.VANILLA_INSET;
        out.add(list);
        HudElement keybinds = MacroHudDataHandler.createElement(ElementType.MACRO_KEYBINDS);
        keybinds.text = "Macro keys";
        out.add(place(keybinds, Anchor.TOP_LEFT, 116, 182, 122, 40));

        // Icons and shapes.
        HudElement item = MacroHudDataHandler.createElement(ElementType.ICON);
        item.iconKind = "item";
        item.iconId = "minecraft:diamond_pickaxe";
        item.style = ElementStyle.VANILLA_INSET;
        out.add(place(item, Anchor.TOP_LEFT, 244, 6, 28, 28));
        HudElement model = MacroHudDataHandler.createElement(ElementType.ICON);
        model.iconKind = "entity_model";
        model.iconId = "minecraft:creeper";
        out.add(place(model, Anchor.TOP_LEFT, 276, 6, 40, 52));
        // Every shape; odd ones are outlined only, every third has a gradient, some are rotated.
        String[] shapes = HudShapeInfo.TYPES;
        for (int i = 0; i < shapes.length; i++) {
            HudElement shape = MacroHudDataHandler.createElement(ElementType.SHAPE);
            shape.shapeType = shapes[i];
            shape.shapeFilled = i % 2 == 0;
            shape.backgroundColor = ACCENT;
            shape.borderColor = 0xFFFFFFFF;
            shape.shapeRadius = 4;
            if (i % 3 == 0) {
                shape.shapeGradient = MacroHudDataHandler.ShapeGradient.VERTICAL;
                shape.shapeFillEnd = 0xFFB07FFF;
            }
            if (i % 5 == 4) {
                shape.shapeRotation = 30;
            }
            out.add(place(shape, Anchor.TOP_LEFT, 244 + (i % 4) * 22, 62 + (i / 4) * 22, 18, 18));
        }

        // Gauges, graph, crosshair and group boxes.
        HudElement gauge = MacroHudDataHandler.createElement(ElementType.RADIAL_GAUGE);
        gauge.label = "HP";
        out.add(place(gauge, Anchor.TOP_LEFT, 322, 6, 56, 56));
        HudElement ring = MacroHudDataHandler.createElement(ElementType.RADIAL_GAUGE);
        ring.label = "Food";
        ring.sourceToken = "food";
        ring.sourceTokenMax = "20";
        ring.gaugeStart = 0;
        ring.gaugeSweep = 360;
        ring.shapeThickness = 4;
        ring.colorStart = 0xFFF2CC60;
        ring.colorEnd = 0xFFF2CC60;
        out.add(place(ring, Anchor.TOP_LEFT, 322, 66, 40, 40));
        HudElement graph = MacroHudDataHandler.createElement(ElementType.SPARKLINE);
        out.add(place(graph, Anchor.TOP_LEFT, 244, 186, 120, 40));
        HudElement crosshair = MacroHudDataHandler.createElement(ElementType.CROSSHAIR);
        crosshair.crosshairStyle = "plus_dot";
        out.add(crosshair);
        HudElement group = MacroHudDataHandler.createElement(ElementType.GROUP_BOX);
        group.label = "Group box";
        out.add(place(group, Anchor.BOTTOM_RIGHT, 6, 40, 110, 40));
        // Members of the group box sit relative to it and follow it around.
        HudElement member = text("In group", Anchor.TOP_LEFT, 6, 14, 98, 22, e -> {
            e.text = "Moves with\nits group";
            e.textOutline = true;
            e.textShadow = false;
            e.drawBackground = false;
            e.drawBorder = false;
        });
        member.parentId = group.id;
        out.add(member);
        HudElement image = MacroHudDataHandler.createElement(ElementType.IMAGE);
        image.imageSource = "minecraft:textures/item/diamond_sword.png";
        image.animType = MacroHudDataHandler.AnimType.BOUNCE;
        image.animAmount = 4;
        out.add(place(image, Anchor.TOP_LEFT, 368, 6, 24, 24));
        HudElement lowFps = text("Low FPS", Anchor.TOP_LEFT, 368, 34, 52, 14, e -> {
            e.text = "LOW FPS";
            e.textColor = 0xFFFF5555;
            e.horizontalAlign = HorizontalAlign.CENTER;
        });
        lowFps.visibilityCondition = "{client.fps} < 60 || {client.fps} > 0";
        lowFps.animType = MacroHudDataHandler.AnimType.BLINK;
        out.add(lowFps);
        HudElement divider = MacroHudDataHandler.createElement(ElementType.GROUP_BOX);
        divider.label = "Shapes";
        divider.groupKind = "divider";
        out.add(place(divider, Anchor.TOP_LEFT, 244, 46, 72, 12));

        // Right column: widgets.
        HudElement armor = HudElementTemplates.status("ARMOR", Anchor.TOP_RIGHT, 6, 6, 24, 64);
        armor.style = ElementStyle.ROUNDED;
        out.add(armor);
        HudElement hotbar = MacroHudDataHandler.createElement(ElementType.INVENTORY);
        hotbar.inventoryDisplayMode = InventoryDisplayMode.HOTBAR;
        hotbar.inventorySlotStyle = InventorySlotStyle.MINECRAFT;
        out.add(place(hotbar, Anchor.TOP_RIGHT, 6, 76, 120, 24));
        HudElement timeline = HudElementTemplates.timeline(Anchor.TOP_RIGHT, 6, 106, 120, 60);
        timeline.style = ElementStyle.VANILLA_TOOLTIP;
        out.add(timeline);
        return out;
    }

    private static HudElement place(HudElement e, Anchor anchor, int x, int y, int width, int height) {
        e.anchor = anchor;
        e.x = x;
        e.y = y;
        e.width = width;
        e.height = height;
        return e;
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
