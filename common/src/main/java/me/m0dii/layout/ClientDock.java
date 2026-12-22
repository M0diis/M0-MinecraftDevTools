package me.m0dii.layout;

import me.m0dii.gui.theme.NavIcons;
import me.m0dii.gui.theme.Theme;
import me.m0dii.gui.theme.ThemeDraw;
import me.m0dii.modules.macros.gui.MacroWorkbenchScreen;
import me.m0dii.utils.ModConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;

import java.util.ArrayList;
import java.util.List;

/**
 * The frame around the game view: filled margins on every side that has one, and on the left and/or right a RuneLite-style dock
 * with a strip of icon buttons beside the selected panel. Panels show live data and act on click; the dock can be
 * used from the chat screen, where the cursor is free.
 *
 * <p>All coordinates are GUI pixels. The same geometry drives drawing and hit testing, so they cannot drift apart.
 */
public final class ClientDock {
    static final int STRIP_W = 24;
    private static final int ICON_BOX = 20;
    private static final int PAD = 6;
    private static final int FOOTER_H = 16;

    /** The two docks. Each page lives in one of them; a side without room hands its pages to the other. */
    public enum Side {
        LEFT, RIGHT;

        Side other() {
            return this == LEFT ? RIGHT : LEFT;
        }
    }

    private static List<DockPanel> ALL = DockPanels.all();
    private static final String[] SELECTED = new String[2];
    private static boolean newPageLeft;

    /** An inner edge of the frame that can be dragged to resize its margin. */
    private enum Edge {
        LEFT(400), RIGHT(400), TOP(200), BOTTOM(200);

        final int max;

        Edge(int max) {
            this.max = max;
        }
    }

    private static final int GRAB_IN = 3;
    private static final int GRAB_OUT = 2;
    private static final int MIN_DRAGGED = 10;
    private static Edge dragging;
    /** Edge position minus pointer position when the drag began, so the edge does not jump to the pointer. */
    private static double dragOffset;

    /** Where an edge currently sits, in GUI pixels, or -1 when it has no margin to drag. */
    private static int edgePos(Edge edge) {
        return switch (edge) {
            case LEFT -> ModConfig.dockCollapsedLeft || width(Side.LEFT) <= 0 ? -1 : width(Side.LEFT);
            case RIGHT -> ModConfig.dockCollapsed || width(Side.RIGHT) <= 0 ? -1 : guiW() - width(Side.RIGHT);
            case TOP -> ModConfig.viewportMarginTop <= 0 ? -1 : ModConfig.viewportMarginTop;
            case BOTTOM -> ModConfig.viewportMarginBottom <= 0 ? -1 : guiH() - ModConfig.viewportMarginBottom;
        };
    }

    private static boolean horizontal(Edge edge) {
        return edge == Edge.LEFT || edge == Edge.RIGHT;
    }

    /** The edge under the pointer, or null. */
    private static Edge edgeAt(double mouseX, double mouseY) {
        Edge best = null;
        double bestDistance = Double.MAX_VALUE;
        for (Edge edge : Edge.values()) {
            int pos = edgePos(edge);
            if (pos < 0) {
                continue;
            }
            double along = horizontal(edge) ? mouseX : mouseY;
            // The band reaches GRAB_IN into the margin and GRAB_OUT into the game view.
            boolean inside = edge == Edge.LEFT || edge == Edge.TOP ? along <= pos : along >= pos;
            double distance = Math.abs(along - pos);
            if (distance <= (inside ? GRAB_IN : GRAB_OUT) && distance < bestDistance) {
                best = edge;
                bestDistance = distance;
            }
        }
        return best;
    }

    private static void dragEdge(double mouseX, double mouseY) {
        Edge edge = dragging;
        double pointer = (horizontal(edge) ? mouseX : mouseY) + dragOffset;
        double size = switch (edge) {
            case LEFT, TOP -> pointer;
            case RIGHT -> guiW() - pointer;
            case BOTTOM -> guiH() - pointer;
        };
        int step = Minecraft.getInstance().hasShiftDown() ? 5 : 1;
        int value = (int) (Math.round(size / step) * step);
        value = Math.clamp(value, MIN_DRAGGED, edge.max);
        int before = switch (edge) {
            case LEFT -> ModConfig.viewportMarginLeft;
            case RIGHT -> ModConfig.viewportMarginRight;
            case TOP -> ModConfig.viewportMarginTop;
            case BOTTOM -> ModConfig.viewportMarginBottom;
        };
        if (value == before) {
            return;
        }
        switch (edge) {
            case LEFT -> ModConfig.viewportMarginLeft = value;
            case RIGHT -> ModConfig.viewportMarginRight = value;
            case TOP -> ModConfig.viewportMarginTop = value;
            case BOTTOM -> ModConfig.viewportMarginBottom = value;
        }
        relayout();
    }

    /** Lays the open screen out again for the new game view (the chat input line is placed from its size). */
    public static void relayout() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.gui.screen() != null) {
            mc.gui.screen().resize(mc.getWindow().getGuiScaledWidth(), mc.getWindow().getGuiScaledHeight());
        }
    }

    private static void drawEdgeHandle(GuiGraphicsExtractor g, int mouseX, int mouseY) {
        // The grab handle only shows while Ctrl is held (or an edge is being dragged); the edge can always be grabbed.
        boolean ctrl = Minecraft.getInstance().hasControlDown();
        Edge edge = dragging != null ? dragging : mouseX < 0 || !ctrl ? null : edgeAt(mouseX, mouseY);
        if (edge == null) {
            return;
        }
        int pos = edgePos(edge);
        if (pos < 0) {
            return;
        }
        int color = dragging != null ? Theme.ACCENT_PRESSED : Theme.ACCENT;
        switch (edge) {
            case LEFT -> ThemeDraw.box(g, pos - 2, 0, 2, guiH(), color);
            case RIGHT -> ThemeDraw.box(g, pos, 0, 2, guiH(), color);
            case TOP -> ThemeDraw.box(g, 0, pos - 2, guiW(), 2, color);
            case BOTTOM -> ThemeDraw.box(g, 0, pos, guiW(), 2, color);
        }
    }

    private ClientDock() {
    }

    /** Whether the frame should be drawn at all. */
    public static boolean visible() {
        return ClientViewport.enabled() && Minecraft.getInstance().level != null;
    }

    private static int guiW() {
        return Minecraft.getInstance().getWindow().getGuiScaledWidth();
    }

    private static int guiH() {
        return Minecraft.getInstance().getWindow().getGuiScaledHeight();
    }

    /** Width of a dock in GUI pixels (0 when that side has none). */
    private static int width(Side side) {
        return side == Side.LEFT ? ClientViewport.marginLeft() : ClientViewport.marginRight();
    }

    /** The panels shown in one dock, in page order. */
    private static List<DockPanel> panels(Side side) {
        List<DockPanel> out = new ArrayList<>();
        for (DockPanel panel : ALL) {
            Side wanted = DockPanels.sideOf(panel);
            Side actual = width(wanted) > 0 || width(wanted.other()) <= 0 ? wanted : wanted.other();
            if (actual == side) {
                out.add(panel);
            }
        }
        return out;
    }

    private static int dockX(Side side) {
        return side == Side.LEFT ? 0 : guiW() - width(side);
    }

    private static int stripW(Side side) {
        return width(side) >= STRIP_W ? STRIP_W : 0;
    }

    private static int stripX(Side side) {
        return side == Side.LEFT ? 0 : guiW() - STRIP_W;
    }

    private static int panelX(Side side) {
        return side == Side.LEFT ? stripW(side) + PAD : dockX(side) + PAD;
    }

    private static int panelW(Side side) {
        return width(side) - stripW(side) - PAD * 2 - 1;
    }

    private static int iconStep(List<DockPanel> list) {
        int fit = (guiH() - PAD * 2) / (list.size() + 1);
        return Math.max(12, Math.min(ICON_BOX + 2, fit));
    }

    private static int iconY(List<DockPanel> list, int index) {
        return PAD + index * iconStep(list);
    }

    /** Index of the panel whose strip icon is under the pointer, or -1. */
    private static int iconAt(Side side, List<DockPanel> list, double mouseX, double mouseY) {
        int stripX = stripX(side);
        if (stripW(side) == 0 || mouseX < stripX || mouseX >= stripX + STRIP_W) {
            return -1;
        }
        int box = Math.min(ICON_BOX, iconStep(list) - 2);
        for (int i = 0; i <= list.size(); i++) {
            int y = iconY(list, i);
            if (mouseY >= y && mouseY < y + box) {
                return i;
            }
        }
        return -1;
    }

    /** The dock the pointer is over, or null for the top and bottom margins and the game view. */
    private static Side sideAt(double mouseX) {
        if (width(Side.LEFT) > 0 && mouseX < width(Side.LEFT)) {
            return Side.LEFT;
        }
        if (width(Side.RIGHT) > 0 && mouseX >= guiW() - width(Side.RIGHT)) {
            return Side.RIGHT;
        }
        return null;
    }

    /** True when the pointer is over any part of the frame (margins or docks). */
    public static boolean contains(double mouseX, double mouseY) {
        if (!visible()) {
            return false;
        }
        return mouseX < width(Side.LEFT) || mouseY < ModConfig.viewportMarginTop
                || mouseX >= guiW() - width(Side.RIGHT) || mouseY >= guiH() - ModConfig.viewportMarginBottom;
    }

    // The panel is laid out in its own scaled space (origin at the panel's top left, one unit = one scaled GUI pixel),
    // so the font size setting scales text, rows and buttons together.

    private static float scale() {
        return Math.clamp(ModConfig.dockFontPercent, 50, 300) / 100f;
    }

    private static double panelMouseX(Side side, double mouseX) {
        return (mouseX - panelX(side)) / scale();
    }

    private static double panelMouseY(double mouseY) {
        return mouseY / scale();
    }

    private static int panelSpaceW(Side side) {
        return (int) (panelW(side) / scale());
    }

    private static int panelSpaceH() {
        return (int) (guiH() / scale());
    }

    /** Top of the panel's list, below the header. */
    private static int listY() {
        return PAD + 2 + 12 + 14;
    }

    private static int listH() {
        return Math.max(0, panelSpaceH() - listY() - FOOTER_H - PAD - 2);
    }

    private static int footerY() {
        return panelSpaceH() - FOOTER_H - PAD;
    }

    private static int selectedIndex(Side side, List<DockPanel> list) {
        String id = SELECTED[side.ordinal()];
        for (int i = 0; i < list.size(); i++) {
            if (list.get(i).id().equals(id)) {
                return i;
            }
        }
        return 0;
    }

    private static DockPanel current(Side side) {
        List<DockPanel> list = panels(side);
        return list.isEmpty() ? null : list.get(selectedIndex(side, list));
    }

    private static boolean collapsed(Side side) {
        return side == Side.LEFT ? ModConfig.dockCollapsedLeft : ModConfig.dockCollapsed;
    }

    private static void setCollapsed(Side side, boolean value) {
        ModConfig.updateAndSave(() -> {
            if (side == Side.LEFT) {
                ModConfig.dockCollapsedLeft = value;
            } else {
                ModConfig.dockCollapsed = value;
            }
        });
        relayout();
    }

    /** Draws the frame. Pass a negative pointer position for a passive draw with no hover. */
    public static void draw(GuiGraphicsExtractor g, int mouseX, int mouseY) {
        if (!visible()) {
            return;
        }
        if (mouseY >= 0) {
            if (dragging != null) {
                dragEdge(mouseX, mouseY);
            }
            followScrollbar(mouseY);
        }
        Font font = Minecraft.getInstance().font;
        int w = guiW();
        int h = guiH();
        int top = Math.max(0, ModConfig.viewportMarginTop);
        int bottom = Math.max(0, ModConfig.viewportMarginBottom);

        if (top > 0) {
            ThemeDraw.box(g, 0, 0, w, top, Theme.SIDEBAR);
            ThemeDraw.hDivider(g, 0, top - 1, w);
        }
        if (bottom > 0) {
            ThemeDraw.box(g, 0, h - bottom, w, bottom, Theme.SIDEBAR);
            ThemeDraw.hDivider(g, 0, h - bottom, w);
            ChatDock.draw(g, width(Side.LEFT), h - bottom, w - width(Side.LEFT) - width(Side.RIGHT), bottom);
        }
        for (Side side : Side.values()) {
            drawDock(g, font, side, mouseX, mouseY);
        }
        drawEdgeHandle(g, mouseX, mouseY);
    }

    private static void drawDock(GuiGraphicsExtractor g, Font font, Side side, int mouseX, int mouseY) {
        int width = width(side);
        if (width <= 0) {
            return;
        }
        int h = guiH();
        List<DockPanel> list = panels(side);
        if (list.isEmpty()) {
            // Nothing lives here: an empty margin.
            ThemeDraw.box(g, dockX(side), 0, width, h, Theme.SIDEBAR);
            ThemeDraw.vDivider(g, side == Side.LEFT ? width - 1 : dockX(side), 0, h);
            return;
        }
        ThemeDraw.box(g, dockX(side), 0, width, h, Theme.SURFACE);
        ThemeDraw.vDivider(g, side == Side.LEFT ? width - 1 : dockX(side), 0, h);

        int hoveredIcon = mouseX < 0 ? -1 : iconAt(side, list, mouseX, mouseY);
        if (stripW(side) > 0) {
            drawStrip(g, side, list, hoveredIcon);
        }
        if (panelW(side) > 40) {
            drawPanel(g, font, side, list, mouseX, mouseY);
        }
    }

    private static void drawStrip(GuiGraphicsExtractor g, Side side, List<DockPanel> list, int hoveredIcon) {
        int x = stripX(side);
        int selected = selectedIndex(side, list);
        ThemeDraw.box(g, x, 0, STRIP_W, guiH(), Theme.SIDEBAR);
        ThemeDraw.vDivider(g, side == Side.LEFT ? x + STRIP_W - 1 : x, 0, guiH());
        int tabX = side == Side.LEFT ? x + 1 : x + 2;
        int box = Math.min(ICON_BOX, iconStep(list) - 2);
        for (int i = 0; i < list.size(); i++) {
            boolean active = i == selected;
            boolean hot = i == hoveredIcon;
            int y = iconY(list, i);
            ThemeDraw.tab(g, tabX, y, STRIP_W - 3, box, active, hot);
            NavIcons.drawCentered(g, list.get(i).icon(), tabX, y, STRIP_W - 3, box,
                    active ? Theme.ON_ACCENT : hot ? Theme.TEXT : Theme.TEXT_MUTED);
        }
        boolean plusHot = hoveredIcon == list.size();
        int y = iconY(list, list.size());
        ThemeDraw.tab(g, tabX, y, STRIP_W - 3, box, false, plusHot);
        NavIcons.drawCentered(g, "plus", tabX, y, STRIP_W - 3, box, plusHot ? Theme.TEXT : Theme.TEXT_DIM);
    }

    private static void drawPanel(GuiGraphicsExtractor g, Font font, Side side, List<DockPanel> list, int mouseX, int mouseY) {
        DockPanel panel = list.get(selectedIndex(side, list));
        int w = panelSpaceW(side);
        int mx = mouseX < 0 ? -1 : (int) panelMouseX(side, mouseX);
        int my = mouseX < 0 ? -1 : (int) panelMouseY(mouseY);
        g.pose().pushMatrix();
        g.pose().translate(panelX(side), 0);
        g.pose().scale(scale(), scale());
        ThemeDraw.header(g, font, "M0 DevTools", panel.title(), null, 0, PAD + 2);
        ThemeDraw.hDivider(g, 0, listY() - 4, w);
        panel.render(g, font, 0, listY(), w, listH(), mx, my);

        if (panel.footerLabel() != null) {
            int fy = footerY();
            boolean hover = mx >= 0 && mx < w && my >= fy && my < fy + FOOTER_H;
            ThemeDraw.buttonFace(g, 0, fy, w, FOOTER_H, hover ? Theme.SURFACE_HOVER : Theme.SURFACE_RAISED,
                    hover ? Theme.BORDER_STRONG : Theme.BORDER);
            ThemeDraw.textCentered(g, font, panel.footerLabel(), 0, fy, w, FOOTER_H, hover ? Theme.TEXT : Theme.TEXT_MUTED);
        }
        g.pose().popMatrix();
    }

    /**
     * Handles a left click. Returns true when a dock or a margin took it, so the caller should not pass it on.
     *
     * @param chat where a row may send text; {@link DockPanel.ChatSink#NONE} when chat is not open
     */
    public static boolean click(double mouseX, double mouseY, DockPanel.ChatSink chat) {
        if (visible()) {
            Edge edge = edgeAt(mouseX, mouseY);
            if (edge != null) {
                dragging = edge;
                dragOffset = edgePos(edge) - (horizontal(edge) ? mouseX : mouseY);
                return true;
            }
        }
        if (!contains(mouseX, mouseY)) {
            return false;
        }
        if (ChatDock.click(mouseX, mouseY, chat)) {
            return true;
        }
        Side side = sideAt(mouseX);
        if (side == null) {
            return true;
        }
        List<DockPanel> list = panels(side);
        if (list.isEmpty()) {
            return true;
        }
        int icon = iconAt(side, list, mouseX, mouseY);
        if (icon >= 0) {
            if (icon == list.size()) {
                setCollapsed(side, false);
                newPageLeft = side == Side.LEFT;
                addPage();
            } else {
                boolean collapse = icon == selectedIndex(side, list) && !collapsed(side);
                setCollapsed(side, collapse);
                SELECTED[side.ordinal()] = list.get(icon).id();
            }
            return true;
        }
        if (mouseX >= stripX(side) && mouseX < stripX(side) + stripW(side)) {
            return true;
        }
        DockPanel panel = list.get(selectedIndex(side, list));
        double px = panelMouseX(side, mouseX);
        double py = panelMouseY(mouseY);
        if (panel.click(px, py, chat)) {
            return true;
        }
        if (panel.footerLabel() != null && px >= 0 && px < panelSpaceW(side) && py >= footerY() && py < footerY() + FOOTER_H) {
            panel.footerClick();
        }
        return true;
    }

    /** Scrolls the selected panel when the pointer is over it. */
    public static boolean scroll(double mouseX, double mouseY, double amount) {
        if (visible() && ChatDock.scroll(mouseX, mouseY, amount)) {
            return true;
        }
        Side side = visible() ? sideAt(mouseX) : null;
        DockPanel panel = side == null ? null : current(side);
        return panel != null && panel.scroll(panelMouseX(side, mouseX), panelMouseY(mouseY), amount);
    }

    /** Keeps a held scrollbar or dragged row following the pointer; called every frame the dock is drawn with chat open. */
    private static void followScrollbar(int mouseY) {
        for (Side side : Side.values()) {
            DockPanel panel = current(side);
            if (panel != null) {
                panel.dragScrollbar(panelMouseY(mouseY));
                panel.dragRow(panelMouseY(mouseY));
            }
        }
    }

    /** The left button was let go: finish a scrollbar drag, and click or drop a held row. */
    public static void releaseMouse() {
        if (dragging != null) {
            dragging = null;
            ModConfig.updateAndSave(() -> {
            });
        }
        if (!visible()) {
            return;
        }
        for (Side side : Side.values()) {
            DockPanel panel = current(side);
            if (panel != null) {
                panel.endScrollbarDrag();
                panel.releaseRow();
            }
        }
    }

    /** Rebuilds the pages after the editor changed them; each dock keeps its page when it still exists. */
    public static void reload() {
        ALL = DockPanels.all();
    }

    /** Whether the page being created should go into the left dock (the one whose plus button was pressed). */
    static boolean newPageLeft() {
        return newPageLeft;
    }

    /** Opens the new page form; nothing is created until it is confirmed. */
    private static void addPage() {
        Minecraft.getInstance().gui.setScreen(new DockPageScreen(null));
    }

    /** Selects the page with this id, optionally switching it to edit mode. */
    public static void select(String id, boolean edit) {
        for (Side side : Side.values()) {
            for (DockPanel panel : panels(side)) {
                if (panel.id().equals(id)) {
                    SELECTED[side.ordinal()] = id;
                    if (edit && panel instanceof CustomDockPanel custom) {
                        custom.setEditing(true);
                    }
                }
            }
        }
    }
}
