package me.m0dii.modules.chat;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.serialization.JsonOps;
import me.m0dii.mixin.ScreenClickEventInvoker;
import me.m0dii.modules.hudcanvas.HudCanvasDataHandler;
import me.m0dii.platform.event.ClientTickEvents;
import me.m0dii.platform.event.ScreenInputEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.core.HolderLookup;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.chat.Style;
import java.util.List;
import java.util.Locale;

public final class SecondaryChatInteraction {
    private static final double WHEEL_LINES_PER_NOTCH = 3.0;
    private static final Gson PRETTY_GSON = new GsonBuilder().setPrettyPrinting().create();

    private SecondaryChatInteraction() {
    }

    private enum DragMode {
        NONE,
        MOVE,
        RESIZE,
        SCROLLBAR
    }

    private static DragMode dragMode = DragMode.NONE;
    private static String activeWindowId = "";
    private static boolean activeUsesHudCanvas = false;
    private static int dragStartX;
    private static int dragStartY;
    private static int dragStartWindowX;
    private static int dragStartWindowY;
    private static int dragStartWindowWidth;
    private static int dragStartWindowHeight;
    private static String openMenuWindowId = "";
    private static int lastMouseX;
    private static int lastMouseY;
    private static String selectedWindowId = "";
    private static String selectedTabId = "";
    private static long selectedMessageId = -1L;

    private static boolean hudCanvasDirty = false;
    private static boolean settingsDirty = false;
    private static Screen lastScreen = null;

    public static void register() {
        ScreenInputEvents.ALLOW_MOUSE_CLICK.register(SecondaryChatInteraction::allowMouseClick);
        ScreenInputEvents.BEFORE_MOUSE_RELEASE.register(SecondaryChatInteraction::handleMouseRelease);
        ScreenInputEvents.ALLOW_MOUSE_SCROLL.register(SecondaryChatInteraction::allowMouseScroll);
        ScreenInputEvents.ALLOW_KEY_PRESS.register(SecondaryChatInteraction::allowKeyPress);

        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            if (client.gui.screen() != lastScreen) {
                saveIfDirty();

                if (client.gui.screen() == null) {
                    stopDragging();
                }

                lastScreen = client.gui.screen();
            }
        });
    }

    /** Screens that draw their own panels: a chat window behind one must not take its clicks or scrolling. */
    static boolean ownsItsInput(Screen screen) {
        return screen instanceof SecondaryChatConfigScreen
                || screen instanceof me.m0dii.modules.macros.gui.MacroWorkbenchScreen
                || screen instanceof me.m0dii.modules.map.WorldMapScreen
                || screen instanceof me.m0dii.gui.theme.ThemedScreen;
    }

    private static boolean allowMouseClick(Screen screen, MouseButtonEvent click) {
        if (ownsItsInput(screen)) {
            return true;
        }

        SecondaryChatSettings.Data settings = SecondaryChatSettings.get();
        if (!settings.enabled || !settings.showOverlay) {
            return true;
        }

        boolean leftClick = click.button() == InputConstants.MOUSE_BUTTON_LEFT;
        boolean rightClick = click.button() == InputConstants.MOUSE_BUTTON_RIGHT;
        if (!leftClick && !rightClick) {
            return true;
        }

        Minecraft client = Minecraft.getInstance();
        if (client == null) {
            return true;
        }

        double mouseX = click.x();
        double mouseY = click.y();
        lastMouseX = (int) mouseX;
        lastMouseY = (int) mouseY;

        // A button or field of the screen under the pointer (such as Save and Quit) wins over a chat window behind it.
        if (openMenuFrame() == null && screen.getChildAt(mouseX, mouseY).isPresent()) {
            return true;
        }

        SecondaryChatWindowLayout.Frame menuFrame = openMenuFrame();
        if (menuFrame != null && SecondaryChatWindowLayout.containsMenu(menuFrame, mouseX, mouseY)) {
            if (leftClick) {
                handleMenuClick(menuFrame, mouseX, mouseY);
            }
            return false;
        }

        for (SecondaryChatWindowLayout.Frame frame : SecondaryChatWindowLayout.framesTopFirst()) {
            if (!frame.contains(mouseX, mouseY)) {
                continue;
            }

            if (SecondaryChatWindowLayout.containsSettingsButton(frame, mouseX, mouseY)) {
                if (leftClick) {
                    toggleMenu(frame.window.id);
                }
                return false;
            }

            openMenuWindowId = "";

            if (leftClick) {
                SecondaryChatWindowLayout.TabHit tabHit = SecondaryChatWindowLayout.tabAt(frame, mouseX, mouseY, client.font);
                if (tabHit != null) {
                    SecondaryChatManager.selectTab(tabHit.window.id, tabHit.tab.id);
                    clearSelectionForWindow(tabHit.window.id);
                    return false;
                }
            }

            if (leftClick && overScrollbar(frame, client.font, mouseX, mouseY)) {
                activeWindowId = frame.window.id;
                dragMode = DragMode.SCROLLBAR;
                scrollTo(frame, client.font, mouseY);
                return false;
            }

            SecondaryChatTextLayout.Hit hit = SecondaryChatTextLayout.hitAt(frame, client.font, mouseX, mouseY);
            if (hit != null) {
                selectMessage(frame, hit);
                if (rightClick) {
                    copyMessage(hit.line().message());
                } else {
                    handleStyledClick(screen, hit.style());
                }
                return false;
            }

            if (rightClick) {
                copySelectedMessage();
                return false;
            }

            activeWindowId = frame.window.id;
            activeUsesHudCanvas = frame.hudCanvasBacked;
            dragStartX = (int) mouseX;
            dragStartY = (int) mouseY;
            dragStartWindowX = frame.x;
            dragStartWindowY = frame.y;
            dragStartWindowWidth = frame.width;
            dragStartWindowHeight = frame.height;

            dragMode = frame.containsResize(mouseX, mouseY) ? DragMode.RESIZE : DragMode.MOVE;
            return false;
        }

        openMenuWindowId = "";
        return true;
    }

    public static void handleMouseMove(double mouseX, double mouseY) {
        lastMouseX = (int) mouseX;
        lastMouseY = (int) mouseY;

        if (dragMode == DragMode.NONE) {
            maybeResetTransparency(mouseX, mouseY);
            return;
        }

        SecondaryChatSettings.WindowConfig window = SecondaryChatManager.findWindow(activeWindowId);
        if (window == null) {
            stopDragging();
            return;
        }

        SecondaryChatWindowLayout.Frame frame = SecondaryChatWindowLayout.frame(window);
        if (dragMode == DragMode.SCROLLBAR) {
            scrollTo(frame, Minecraft.getInstance().font, mouseY);
            return;
        }
        int dx = (int) mouseX - dragStartX;
        int dy = (int) mouseY - dragStartY;

        int newX = dragStartWindowX;
        int newY = dragStartWindowY;
        int newWidth = dragStartWindowWidth;
        int newHeight = dragStartWindowHeight;
        if (dragMode == DragMode.MOVE) {
            newX += dx;
            newY += dy;
        } else if (dragMode == DragMode.RESIZE) {
            newWidth = Math.max(120, dragStartWindowWidth + dx);
            newHeight = Math.max(60, dragStartWindowHeight + dy);
        }

        SecondaryChatWindowLayout.writeFrameBounds(frame, newX, newY, newWidth, newHeight);
        if (activeUsesHudCanvas) {
            hudCanvasDirty = true;
        } else {
            settingsDirty = true;
        }
    }

    private static void handleMouseRelease(Screen screen, MouseButtonEvent click) {
        if (click.button() != InputConstants.MOUSE_BUTTON_LEFT || dragMode == DragMode.NONE) {
            return;
        }

        stopDragging();
        saveIfDirty();
    }

    private static boolean allowMouseScroll(Screen screen,
                                          double mouseX,
                                          double mouseY,
                                          double horizontalAmount,
                                          double verticalAmount) {
        if (ownsItsInput(screen)) {
            return true;
        }

        SecondaryChatSettings.Data settings = SecondaryChatSettings.get();
        if (!settings.enabled || !settings.showOverlay) {
            return true;
        }

        lastMouseX = (int) mouseX;
        lastMouseY = (int) mouseY;

        if (screen.getChildAt(mouseX, mouseY).isPresent()) {
            return true;
        }

        for (SecondaryChatWindowLayout.Frame frame : SecondaryChatWindowLayout.framesTopFirst()) {
            if (!frame.contains(mouseX, mouseY)) {
                continue;
            }

            SecondaryChatSettings.TabConfig tab = SecondaryChatManager.selectedTab(frame.window);
            if (tab == null) {
                return false;
            }
            double scrollAmount = verticalAmount * WHEEL_LINES_PER_NOTCH;
            SecondaryChatManager.scroll(frame.window.id, tab.id, scrollAmount);
            return false;
        }
        return true;
    }

    private static boolean allowKeyPress(Screen screen, KeyEvent key) {
        if (screen instanceof SecondaryChatConfigScreen) {
            return true;
        }

        if (!SecondaryChatSettings.get().enabled || selectedMessageId < 0) {
            return true;
        }

        boolean copyShortcut = key.key() == InputConstants.KEY_C
                && (key.modifiers() & (InputConstants.MOD_CONTROL | InputConstants.MOD_SUPER)) != 0;
        if (!copyShortcut || !isMouseOverSelectedWindow()) {
            return true;
        }

        return !copySelectedMessage();
    }

    static boolean isDraggingScrollbar(String windowId) {
        return dragMode == DragMode.SCROLLBAR && activeWindowId.equals(windowId);
    }

    /** The slim track at the right edge of the text, when there is something to scroll. */
    private static boolean overScrollbar(SecondaryChatWindowLayout.Frame frame, net.minecraft.client.gui.Font font,
                                         double mouseX, double mouseY) {
        SecondaryChatTextLayout.Layout layout = SecondaryChatTextLayout.layout(frame, font);
        if (layout.totalLines() <= layout.maxVisible() || layout.maxScroll() <= 0) {
            return false;
        }
        return mouseX >= frame.x + frame.width - 10 && mouseX <= frame.x + frame.width
                && mouseY >= frame.contentY() && mouseY <= frame.contentY() + frame.contentHeight();
    }

    /** Puts the thumb under the mouse; the newest lines are at the bottom, so the top of the track is the oldest. */
    private static void scrollTo(SecondaryChatWindowLayout.Frame frame, net.minecraft.client.gui.Font font, double mouseY) {
        SecondaryChatSettings.TabConfig tab = SecondaryChatManager.selectedTab(frame.window);
        if (tab == null) {
            return;
        }
        SecondaryChatTextLayout.Layout layout = SecondaryChatTextLayout.layout(frame, font);
        if (layout.maxScroll() <= 0) {
            return;
        }
        double trackH = Math.max(12, frame.contentHeight() - 10);
        double thumb = Math.max(8 * frame.scale, trackH * layout.maxVisible() / layout.totalLines());
        double room = Math.max(1, trackH - thumb);
        double fraction = Math.clamp((mouseY - frame.contentY() - thumb / 2) / room, 0.0, 1.0);
        double target = (1.0 - fraction) * layout.maxScroll();
        SecondaryChatManager.scroll(frame.window.id, tab.id, target - layout.scroll());
    }

    public static boolean isDraggingOrResizing() {
        return dragMode != DragMode.NONE;
    }

    public static boolean isDraggingOrResizing(String windowId) {
        return (dragMode == DragMode.MOVE || dragMode == DragMode.RESIZE) && activeWindowId.equals(windowId);
    }

    static boolean isMenuOpen(String windowId) {
        return openMenuWindowId.equals(windowId);
    }

    static int lastMouseX() {
        return lastMouseX;
    }

    static int lastMouseY() {
        return lastMouseY;
    }

    static boolean isSelected(String windowId, String tabId, SecondaryChatManager.ChatMessage message) {
        return message != null
                && selectedMessageId == message.id()
                && selectedWindowId.equals(windowId)
                && selectedTabId.equals(tabId);
    }

    static SecondaryChatTextLayout.Hit hoveredMessageHit(SecondaryChatWindowLayout.Frame frame,
                                                         net.minecraft.client.gui.Font textRenderer) {
        if (frame == null || !isTopmostWindowAtMouse(frame.window.id)) {
            return null;
        }
        if (isMenuOpen(frame.window.id) && SecondaryChatWindowLayout.containsMenu(frame, lastMouseX, lastMouseY)) {
            return null;
        }
        if (SecondaryChatWindowLayout.containsSettingsButton(frame, lastMouseX, lastMouseY)) {
            return null;
        }
        return SecondaryChatTextLayout.hitAt(frame, textRenderer, lastMouseX, lastMouseY);
    }

    static String menuLabel(int row) {
        return switch (row) {
            case 0 -> "New Tab";
            case 1 -> "Delete Tab";
            case 2 -> "Copy JSON";
            case 3 -> "Clear Tab";
            case 4 -> "Clear Window";
            case 5 -> "Editor";
            default -> "";
        };
    }

    static boolean menuItemEnabled(SecondaryChatWindowLayout.Frame frame, int row) {
        if (frame == null || frame.window == null) {
            return false;
        }
        SecondaryChatSettings.TabConfig selected = SecondaryChatManager.selectedTab(frame.window);
        return switch (row) {
            case 0 -> true;
            case 1 -> frame.window.tabs.size() > 1 && selected != null;
            case 2 -> selectedMessage(frame.window.id) != null;
            case 3 -> selected != null;
            case 4 -> true;
            case 5 -> true;
            default -> false;
        };
    }

    private static void maybeResetTransparency(double mouseX, double mouseY) {
        if (!SecondaryChatSettings.get().resetTransparencyWhenHovered) {
            return;
        }
        for (SecondaryChatWindowLayout.Frame frame : SecondaryChatWindowLayout.framesTopFirst()) {
            if (frame.contains(mouseX, mouseY)) {
                SecondaryChatManager.setLastAlphaReset(System.currentTimeMillis());
                return;
            }
        }
    }

    private static void stopDragging() {
        dragMode = DragMode.NONE;
        activeWindowId = "";
        activeUsesHudCanvas = false;
    }

    private static void toggleMenu(String windowId) {
        openMenuWindowId = openMenuWindowId.equals(windowId) ? "" : windowId;
    }

    private static SecondaryChatWindowLayout.Frame openMenuFrame() {
        if (openMenuWindowId.isEmpty()) {
            return null;
        }
        for (SecondaryChatWindowLayout.Frame frame : SecondaryChatWindowLayout.framesTopFirst()) {
            if (frame.window.id.equals(openMenuWindowId)) {
                return frame;
            }
        }
        openMenuWindowId = "";
        return null;
    }

    private static void handleMenuClick(SecondaryChatWindowLayout.Frame frame, double mouseX, double mouseY) {
        int row = (int) ((mouseY - SecondaryChatWindowLayout.menuY(frame)) / SecondaryChatWindowLayout.MENU_ROW_HEIGHT);
        if (!menuItemEnabled(frame, row)) {
            return;
        }

        switch (row) {
            case 0 -> addTab(frame.window.id);
            case 1 -> removeSelectedTab(frame.window.id);
            case 2 -> copySelectedMessageJson(frame.window.id);
            case 3 -> clearSelectedTab(frame.window);
            case 4 -> {
                SecondaryChatManager.clearWindow(frame.window.id);
                clearSelectionForWindow(frame.window.id);
            }
            case 5 -> openEditor();
            default -> {
                return;
            }
        }

        if (row != 5) {
            openMenuWindowId = "";
        }
    }

    private static void addTab(String windowId) {
        final String[] addedTabId = {null};
        SecondaryChatSettings.updateAndSave(() -> {
            SecondaryChatSettings.WindowConfig window = findWindow(windowId, SecondaryChatSettings.get().windows);
            if (window == null) {
                return;
            }
            int next = window.tabs.size() + 1;
            SecondaryChatSettings.TabConfig tab = new SecondaryChatSettings.TabConfig();
            tab.id = uniqueTabId("tab_" + next, window.tabs);
            tab.name = "Tab " + next;
            tab.catchAll = false;
            window.tabs.add(tab);
            window.selectedTabId = tab.id;
            addedTabId[0] = tab.id;
        });
        if (addedTabId[0] != null) {
            SecondaryChatManager.clearUnread(windowId, addedTabId[0]);
            SecondaryChatManager.resetScroll(windowId, addedTabId[0]);
        }
    }

    private static void removeSelectedTab(String windowId) {
        SecondaryChatSettings.WindowConfig currentWindow = SecondaryChatManager.findWindow(windowId);
        SecondaryChatSettings.TabConfig currentTab = currentWindow == null ? null : SecondaryChatManager.selectedTab(currentWindow);
        if (currentWindow == null || currentTab == null || currentWindow.tabs.size() <= 1) {
            return;
        }

        String removedTabId = currentTab.id;
        SecondaryChatSettings.updateAndSave(() -> {
            SecondaryChatSettings.WindowConfig window = findWindow(windowId, SecondaryChatSettings.get().windows);
            if (window == null || window.tabs.size() <= 1) {
                return;
            }
            window.tabs.removeIf(tab -> tab.id.equals(removedTabId));
            if (window.tabs.isEmpty()) {
                SecondaryChatSettings.TabConfig tab = new SecondaryChatSettings.TabConfig();
                tab.id = "all";
                tab.name = "All";
                tab.catchAll = true;
                window.tabs.add(tab);
            }
            window.selectedTabId = window.tabs.getFirst().id;
        });
        SecondaryChatManager.clear(windowId, removedTabId);
        clearSelectionForTab(windowId, removedTabId);
    }

    private static void clearSelectedTab(SecondaryChatSettings.WindowConfig window) {
        SecondaryChatSettings.TabConfig tab = SecondaryChatManager.selectedTab(window);
        if (tab != null) {
            SecondaryChatManager.clear(window.id, tab.id);
            clearSelectionForTab(window.id, tab.id);
        }
    }

    private static void openEditor() {
        Minecraft client = Minecraft.getInstance();
        if (client != null) {
            openMenuWindowId = "";
            client.gui.setScreen(new SecondaryChatConfigScreen(client.gui.screen()));
        }
    }

    private static SecondaryChatSettings.WindowConfig findWindow(String windowId,
                                                                 List<SecondaryChatSettings.WindowConfig> windows) {
        if (windows == null) {
            return null;
        }
        for (SecondaryChatSettings.WindowConfig window : windows) {
            if (window != null && window.id.equals(windowId)) {
                return window;
            }
        }
        return null;
    }

    private static String uniqueTabId(String base, List<SecondaryChatSettings.TabConfig> tabs) {
        String root = sanitizeId(base);
        String candidate = root;
        int suffix = 2;
        while (containsTabId(tabs, candidate)) {
            candidate = root + "_" + suffix++;
        }
        return candidate;
    }

    private static boolean containsTabId(List<SecondaryChatSettings.TabConfig> tabs, String id) {
        if (tabs == null) {
            return false;
        }
        for (SecondaryChatSettings.TabConfig tab : tabs) {
            if (tab != null && tab.id.equals(id)) {
                return true;
            }
        }
        return false;
    }

    private static String sanitizeId(String raw) {
        String value = raw == null ? "" : raw.trim().toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9_.-]", "_");
        return value.isEmpty() ? "tab" : value;
    }

    private static void selectMessage(SecondaryChatWindowLayout.Frame frame, SecondaryChatTextLayout.Hit hit) {
        SecondaryChatSettings.TabConfig tab = SecondaryChatManager.selectedTab(frame.window);
        if (tab == null || hit == null || hit.line() == null) {
            clearSelection();
            return;
        }

        selectedWindowId = frame.window.id;
        selectedTabId = tab.id;
        selectedMessageId = hit.line().message().id();
    }

    private static void handleStyledClick(Screen screen, Style style) {
        if (style == null) {
            return;
        }

        ClickEvent clickEvent = style.getClickEvent();
        if (clickEvent == null) {
            return;
        }

        Minecraft client = Minecraft.getInstance();
        if (client != null) {
            ScreenClickEventInvoker.invokeHandleClickEvent(clickEvent, client, screen);
        }
    }

    private static boolean copySelectedMessage() {
        SecondaryChatManager.ChatMessage selected = selectedMessage();
        if (selected == null) {
            clearSelection();
            return false;
        }
        copyMessage(selected);
        return true;
    }

    private static void copyMessage(SecondaryChatManager.ChatMessage message) {
        Minecraft client = Minecraft.getInstance();
        if (client == null || message == null) {
            return;
        }

        client.keyboardHandler.setClipboard(message.plainText());
        if (client.player != null) {
            client.player.sendOverlayMessage(Component.literal("Copied chat message").withStyle(ChatFormatting.GRAY));
        }
    }

    private static SecondaryChatManager.ChatMessage selectedMessage() {
        if (selectedMessageId < 0 || selectedWindowId.isEmpty() || selectedTabId.isEmpty()) {
            return null;
        }
        return selectedMessage(selectedWindowId);
    }

    private static SecondaryChatManager.ChatMessage selectedMessage(String windowId) {
        if (selectedMessageId < 0 || selectedTabId.isEmpty() || !selectedWindowId.equals(windowId)) {
            return null;
        }
        for (SecondaryChatManager.ChatMessage message : SecondaryChatManager.snapshot(selectedWindowId, selectedTabId)) {
            if (message.id() == selectedMessageId) {
                return message;
            }
        }
        return null;
    }

    private static void copySelectedMessageJson(String windowId) {
        SecondaryChatManager.ChatMessage selected = selectedMessage(windowId);
        if (selected == null) {
            return;
        }

        Minecraft client = Minecraft.getInstance();
        if (client == null) {
            return;
        }

        client.keyboardHandler.setClipboard(toComponentJson(selected.text()));
        if (client.player != null) {
            client.player.sendOverlayMessage(Component.literal("Copied chat component JSON").withStyle(ChatFormatting.GRAY));
        }
    }

    private static String toComponentJson(Component text) {
        Minecraft client = Minecraft.getInstance();
        HolderLookup.Provider registryLookup = client == null || client.level == null
                ? null
                : client.level.registryAccess();

        return ComponentSerialization.CODEC.encodeStart(
                        registryLookup == null ? JsonOps.INSTANCE : registryLookup.createSerializationContext(JsonOps.INSTANCE),
                        text
                )
                .result()
                .map(SecondaryChatInteraction::prettyJson)
                .orElseGet(() -> PRETTY_GSON.toJson(text.getString()));
    }

    private static String prettyJson(JsonElement element) {
        return PRETTY_GSON.toJson(element);
    }

    private static boolean isMouseOverSelectedWindow() {
        if (selectedWindowId.isEmpty()) {
            return false;
        }
        for (SecondaryChatWindowLayout.Frame frame : SecondaryChatWindowLayout.framesTopFirst()) {
            if (frame.window.id.equals(selectedWindowId) && frame.contains(lastMouseX, lastMouseY)) {
                return true;
            }
        }
        return false;
    }

    private static boolean isTopmostWindowAtMouse(String windowId) {
        for (SecondaryChatWindowLayout.Frame frame : SecondaryChatWindowLayout.framesTopFirst()) {
            if (frame.contains(lastMouseX, lastMouseY)) {
                return frame.window.id.equals(windowId);
            }
        }
        return false;
    }

    private static void clearSelectionForWindow(String windowId) {
        if (selectedWindowId.equals(windowId)) {
            clearSelection();
        }
    }

    private static void clearSelectionForTab(String windowId, String tabId) {
        if (selectedWindowId.equals(windowId) && selectedTabId.equals(tabId)) {
            clearSelection();
        }
    }

    private static void clearSelection() {
        selectedWindowId = "";
        selectedTabId = "";
        selectedMessageId = -1L;
    }

    private static void saveIfDirty() {
        if (hudCanvasDirty) {
            HudCanvasDataHandler.save();
            hudCanvasDirty = false;
        }
        if (settingsDirty) {
            SecondaryChatSettings.save();
            settingsDirty = false;
        }
    }
}
