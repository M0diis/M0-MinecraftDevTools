package me.m0dii.modules.macros.gui;

import net.minecraft.client.Minecraft;
import me.m0dii.utils.ModConfig;
import com.mojang.blaze3d.platform.InputConstants;
import me.m0dii.gui.GuiSystem;
import me.m0dii.gui.local.FormPanels;
import me.m0dii.gui.local.GuiTextEditingUtils;
import me.m0dii.gui.local.UiFlexLayout;
import me.m0dii.gui.local.UiRect;
import me.m0dii.gui.theme.*;
import me.m0dii.mixin.InGameHudAccessor;
import me.m0dii.mixin.PlayerListHudAccessor;
import me.m0dii.modules.chat.SecondaryChatSettings;
import me.m0dii.modules.commandhistory.CommandHistoryManager;
import me.m0dii.modules.entityradar.EntityRadarModule;
import me.m0dii.modules.hudcanvas.HudCanvasDataHandler;
import me.m0dii.modules.hudtweaks.HudTweaksSettings;
import me.m0dii.modules.hungertweaks.HungerTweaksTextureHelper;
import me.m0dii.modules.macros.CommandMacros;
import me.m0dii.modules.macros.MacroDataHandler;
import me.m0dii.modules.macros.MacroPlaceholders;
import me.m0dii.modules.macros.gui.MacroWorkbenchModels.*;
import me.m0dii.modules.macros.hud.HudEntityModelRenderer;
import me.m0dii.modules.macros.hud.HudElementUtils;
import me.m0dii.modules.macros.hud.MacroHudDataHandler;
import me.m0dii.modules.macros.hud.MacroHudRuntime;
import me.m0dii.modules.macros.hud.MacroInventoryWidgetSupport;
import me.m0dii.modules.messagehistory.MessageHistoryManager;
import me.m0dii.modules.nbthud.NBTInfoHudModule;
import me.m0dii.M0DevToolsClient;
import me.m0dii.modules.macros.gui.inspector.ElementInspectorModel;
import me.m0dii.modules.macros.gui.inspector.InspectorPanel;
import me.m0dii.modules.map.MapTracker;
import me.m0dii.modules.map.MinimapModule;
import me.m0dii.modules.map.MinimapRenderer;
import me.m0dii.modules.pickup.ItemPickupNotifierModule;
import me.m0dii.utils.*;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.numbers.StyledFormat;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.AgeableMob;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.scores.*;
import net.minecraft.world.scores.criteria.ObjectiveCriteria;

import java.util.*;
import java.util.function.Consumer;

import static me.m0dii.modules.macros.gui.MacroWorkbenchExternalProxies.*;
import static me.m0dii.modules.macros.gui.MacroWorkbenchVanillaHud.*;
import me.m0dii.utils.NumberText;

/** Split out of {@link MacroWorkbenchScreen}. */
final class MacroWorkbenchCanvasEditing {
    private final MacroWorkbenchScreen owner;

    MacroWorkbenchCanvasEditing(MacroWorkbenchScreen owner) {
        this.owner = owner;
    }

    private int dragOffsetX = 0;
    private int dragOffsetY = 0;
    private int resizeStartMouseX = 0;
    private int resizeStartMouseY = 0;
    private int resizeStartWidth = 0;
    private int resizeStartHeight = 0;
    private String dragPrimaryElementId;
    private final Map<String, int[]> dragStartScreenPositions = new LinkedHashMap<>();
    private List<ElementSnapshot> activeMoveSnapshot;
    private final Deque<List<ElementSnapshot>> moveUndoStack = new ArrayDeque<>();
    private final List<MacroHudDataHandler.HudElement> elementClipboard = new ArrayList<>();
    private int clipboardWidth = -1;
    private int clipboardHeight = -1;

    boolean onCanvasClick(double mouseX, double mouseY) {
        if (mouseY < owner.canvasTopBound()) {
            owner.dragging = false;
            owner.resizing = false;
            return false;
        }

        boolean ctrl = owner.isCtrlDown();

        List<MacroHudDataHandler.HudElement> layeredElements = HudElementUtils.sortedByLayer(owner.proxies.activeCanvasElements());
        for (int i = layeredElements.size() - 1; i >= 0; i--) {
            MacroHudDataHandler.HudElement e = layeredElements.get(i);
            int ex = resolveElementX(e);
            int ey = resolveElementY(e);
            if (contains(ex, ey, e, mouseX, mouseY)) {
                if (ctrl) {
                    owner.selected = e;
                    if (!owner.selectedElementIds.add(e.id)) {
                        owner.selectedElementIds.remove(e.id);
                    }
                    owner.dragging = false;
                    owner.resizing = false;
                    owner.syncCanvasFields();
                    return true;
                }

                owner.selected = e;
                if (!owner.selectedElementIds.contains(e.id)) {
                    owner.selectedElementIds.clear();
                    owner.selectedElementIds.add(e.id);
                }

                if (canResize(e, mouseX, mouseY)) {
                    owner.resizing = true;
                    owner.dragging = false;
                    this.resizeStartMouseX = (int) mouseX;
                    this.resizeStartMouseY = (int) mouseY;
                    this.resizeStartWidth = e.width;
                    this.resizeStartHeight = e.height;
                    this.activeMoveSnapshot = captureSnapshots(List.of(e));
                } else {
                    this.activeMoveSnapshot = captureSnapshots(getSelectedElements());
                    this.dragStartScreenPositions.clear();
                    for (MacroHudDataHandler.HudElement selectedElement : getSelectedElements()) {
                        this.dragStartScreenPositions.put(selectedElement.id, new int[]{resolveElementX(selectedElement), resolveElementY(selectedElement)});
                    }
                    this.dragPrimaryElementId = e.id;
                    this.dragOffsetX = (int) mouseX - ex;
                    this.dragOffsetY = (int) mouseY - ey;
                    owner.dragging = true;
                    owner.resizing = false;
                }
                owner.syncCanvasFields();
                return true;
            }
        }

        owner.selected = null;
        owner.selectedElementIds.clear();
        owner.resizing = false;
        owner.dragging = false;
        owner.syncCanvasFields();
        return false;
    }

    void updateDragging(int mouseX, int mouseY) {
        if ((!owner.dragging && !owner.resizing) || owner.selected == null || Minecraft.getInstance() == null) {
            return;
        }

        long window = Minecraft.getInstance().getWindow().handle();
        if (!owner.leftMouseDown) {
            if (activeMoveSnapshot != null && hasSnapshotChanges(activeMoveSnapshot)) {
                moveUndoStack.push(activeMoveSnapshot);
                while (moveUndoStack.size() > 25) {
                    moveUndoStack.removeLast();
                }
            }
            activeMoveSnapshot = null;
            dragStartScreenPositions.clear();
            dragPrimaryElementId = null;
            owner.dragging = false;
            owner.resizing = false;
            owner.snapGuideX = Integer.MIN_VALUE;
            owner.snapGuideY = Integer.MIN_VALUE;
            return;
        }

        if (owner.resizing) {
            int nextWidth = Math.clamp(resizeStartWidth + (mouseX - resizeStartMouseX), 1, 2000);
            int nextHeight = Math.clamp(resizeStartHeight + (mouseY - resizeStartMouseY), 1, 1200);
            int baseX = resolveElementX(owner.selected);
            int baseY = resolveElementY(owner.selected);
            if (owner.proxies.isVanillaHudProxy(owner.selected)) {
                owner.snapGuideX = Integer.MIN_VALUE;
                owner.snapGuideY = Integer.MIN_VALUE;
                owner.proxies.applyVanillaProxyResize(owner.selected, nextWidth, nextHeight);
                owner.proxies.clampElementToCanvas(owner.selected);
                return;
            }
            if (owner.isShiftDown()) {
                int[] snapped = snapResizeToNeighbors(owner.selected, baseX, baseY, nextWidth, nextHeight);
                nextWidth = snapped[0];
                nextHeight = snapped[1];
                owner.snapGuideX = snapped[2];
                owner.snapGuideY = snapped[3];
            } else {
                owner.snapGuideX = Integer.MIN_VALUE;
                owner.snapGuideY = Integer.MIN_VALUE;
            }
            owner.selected.width = nextWidth;
            owner.selected.height = nextHeight;

            int clampedX = Math.clamp(resolveElementX(owner.selected), 0, Math.max(0, owner.width - owner.selected.width));
            int clampedY = Math.clamp(resolveElementY(owner.selected), owner.canvasTopBound(),
                    Math.max(owner.canvasTopBound(), owner.canvasBottomBound() - owner.selected.height));
            setElementScreenPosition(owner.selected, clampedX, clampedY);
            return;
        }

        int maxX = owner.width - owner.selected.width;
        int maxY = owner.canvasBottomBound() - owner.selected.height;
        int screenX = Math.clamp(mouseX - dragOffsetX, 0, Math.max(0, maxX));
        int screenY = Math.clamp(mouseY - dragOffsetY, owner.canvasTopBound(), Math.max(owner.canvasTopBound(), maxY));

        if (owner.gridEnabled) {
            int[] snapped = snapToGrid(screenX, screenY);
            screenX = snapped[0];
            screenY = snapped[1];
            if (owner.selectedElementIds.size() <= 1) {
                owner.selected.width = snapped[2];
                owner.selected.height = snapped[3];
            }
        }

        if (owner.isShiftDown()) {
            MacroHudDataHandler.HudElement snapTarget = dragPrimaryElementId == null ? owner.selected : findElementById(dragPrimaryElementId);
            if (snapTarget == null) {
                snapTarget = owner.selected;
            }
            Set<String> excludedIds = owner.selectedElementIds.size() > 1 ? new HashSet<>(owner.selectedElementIds) : Set.of();
            int[] snappedToElements = snapElementToNeighbors(snapTarget, screenX, screenY, excludedIds);
            screenX = snappedToElements[0];
            screenY = snappedToElements[1];
        } else {
            owner.snapGuideX = Integer.MIN_VALUE;
            owner.snapGuideY = Integer.MIN_VALUE;
        }

        if (owner.selectedElementIds.size() <= 1 || dragPrimaryElementId == null || !dragStartScreenPositions.containsKey(dragPrimaryElementId)) {
            setElementScreenPosition(owner.selected, screenX, screenY);
            owner.proxies.syncVanillaProxyConfigFromProxy(owner.selected);
            owner.proxies.refreshVanillaProxyPreview(owner.selected);
            return;
        }

        int[] primaryStart = dragStartScreenPositions.get(dragPrimaryElementId);
        int dx = screenX - primaryStart[0];
        int dy = screenY - primaryStart[1];

        int boundedDx = dx;
        int boundedDy = dy;
        int canvasBottom = owner.canvasBottomBound();
        for (MacroHudDataHandler.HudElement e : getSelectedElements()) {
            int[] start = dragStartScreenPositions.get(e.id);
            if (start == null) {
                continue;
            }
            int minDx = -start[0];
            int maxDx = owner.width - e.width - start[0];
            int minDy = owner.canvasTopBound() - start[1];
            int maxDy = canvasBottom - e.height - start[1];
            boundedDx = Math.clamp(boundedDx, minDx, maxDx);
            boundedDy = Math.clamp(boundedDy, minDy, maxDy);
        }

        for (MacroHudDataHandler.HudElement e : getSelectedElements()) {
            int[] start = dragStartScreenPositions.get(e.id);
            if (start == null || hasAncestorIn(e, owner.selectedElementIds)) {
                // Members of a selected group move with the group.
                continue;
            }
            setElementScreenPosition(e, start[0] + boundedDx, start[1] + boundedDy);
            owner.proxies.syncVanillaProxyConfigFromProxy(e);
            owner.proxies.refreshVanillaProxyPreview(e);
        }
    }

    private int[] snapToGrid(int x, int y) {
        int canvasW = owner.width;
        int canvasH = owner.canvasHeightBound();
        int cols = Math.max(1, owner.gridCols);
        int rows = Math.max(1, owner.gridRows);
        double cellW = canvasW / (double) cols;
        double cellH = canvasH / (double) rows;

        int col = Math.clamp((int) Math.round(x / cellW), 0, cols - 1);
        int row = Math.clamp((int) Math.round(y / cellH), 0, rows - 1);

        int snappedX = Math.clamp((int) Math.round(col * cellW), 0, Math.max(0, canvasW - 1));
        int snappedY = Math.clamp((int) Math.round(row * cellH), 0, Math.max(0, canvasH - 1));
        int snappedW = Math.clamp((int) Math.round(cellW), 1, 2000);
        int snappedH = Math.clamp((int) Math.round(cellH), 1, 1200);

        snappedX = Math.clamp(snappedX, 0, Math.max(0, canvasW - snappedW));
        snappedY = Math.clamp(snappedY, 0, Math.max(0, canvasH - snappedH));
        return new int[]{snappedX, snappedY + owner.canvasTopBound(), snappedW, snappedH};
    }

    private int[] snapElementToNeighbors(MacroHudDataHandler.HudElement moving, int screenX, int screenY, Set<String> excludedIds) {
        int[] snapped = MacroWorkbenchSnapHelper.snapElementToNeighbors(
                moving,
                screenX,
                screenY,
                excludedIds,
                owner.proxies.activeCanvasElements(),
                this::resolveElementX,
                this::resolveElementY,
                owner.width,
                owner.canvasTopBound(),
                owner.canvasBottomBound()
        );
        owner.snapGuideX = snapped[2];
        owner.snapGuideY = snapped[3];
        return new int[]{snapped[0], snapped[1]};
    }

    private int[] snapResizeToNeighbors(MacroHudDataHandler.HudElement resizingElement, int baseX, int baseY, int width, int height) {
        return MacroWorkbenchSnapHelper.snapResizeToNeighbors(
                resizingElement,
                baseX,
                baseY,
                width,
                height,
                owner.proxies.activeCanvasElements(),
                this::resolveElementX,
                this::resolveElementY,
                owner.width,
                owner.canvasBottomBound()
        );
    }

    boolean isAnyCanvasTextFieldFocused() {
        return (owner.quickField != null && owner.quickField.isFocused())
                || (owner.macroField != null && owner.macroField.isFocused())
                || (owner.actionField != null && owner.actionField.isFocused())
                || (!owner.proxies.isVanillaCanvasMode() && owner.presetNameField != null && owner.presetNameField.isFocused());
    }

    private List<MacroHudDataHandler.HudElement> getSelectedElements() {
        if (owner.selectedElementIds.isEmpty() && owner.selected != null) {
            owner.selectedElementIds.add(owner.selected.id);
        }
        List<MacroHudDataHandler.HudElement> out = new ArrayList<>();
        for (MacroHudDataHandler.HudElement e : owner.proxies.activeCanvasElements()) {
            if (e != null && owner.selectedElementIds.contains(e.id)) {
                out.add(e);
            }
        }
        return out;
    }

    private MacroHudDataHandler.HudElement findElementById(String id) {
        if (id == null || owner.working == null) {
            return null;
        }
        for (MacroHudDataHandler.HudElement e : owner.proxies.activeCanvasElements()) {
            if (e != null && id.equals(e.id)) {
                return e;
            }
        }
        return null;
    }

    private List<ElementSnapshot> captureSnapshots(List<MacroHudDataHandler.HudElement> elements) {
        List<ElementSnapshot> snapshots = new ArrayList<>();
        for (MacroHudDataHandler.HudElement e : elements) {
            snapshots.add(new ElementSnapshot(e.id, e.x, e.y, e.width, e.height));
        }
        return snapshots;
    }

    private boolean hasSnapshotChanges(List<ElementSnapshot> snapshots) {
        for (ElementSnapshot snapshot : snapshots) {
            MacroHudDataHandler.HudElement e = findElementById(snapshot.id());
            if (e == null) {
                continue;
            }
            if (e.x != snapshot.x() || e.y != snapshot.y() || e.width != snapshot.width() || e.height != snapshot.height()) {
                return true;
            }
        }
        return false;
    }

    void undoLastMove() {
        if (moveUndoStack.isEmpty()) {
            return;
        }
        List<ElementSnapshot> snapshots = moveUndoStack.pop();
        for (ElementSnapshot snapshot : snapshots) {
            MacroHudDataHandler.HudElement e = findElementById(snapshot.id());
            if (e == null) {
                continue;
            }
            e.x = snapshot.x();
            e.y = snapshot.y();
            e.width = snapshot.width();
            e.height = snapshot.height();
            owner.proxies.clampElementToCanvas(e);
            owner.proxies.refreshVanillaProxyPreview(e);
        }
        owner.syncCanvasFields();
    }

    void copySelectedElements() {
        if (owner.proxies.isVanillaCanvasMode()) {
            return;
        }
        elementClipboard.clear();
        for (MacroHudDataHandler.HudElement e : getSelectedElements()) {
            elementClipboard.add(HudElementUtils.cloneElement(e));
        }
    }

    void pasteElementsFromClipboard() {
        if (owner.proxies.isVanillaCanvasMode()) {
            return;
        }
        if (elementClipboard.isEmpty()) {
            return;
        }
        List<MacroHudDataHandler.HudElement> pasted = new ArrayList<>();
        for (int i = 0; i < elementClipboard.size(); i++) {
            MacroHudDataHandler.HudElement clone = HudElementUtils.cloneElement(elementClipboard.get(i));
            clone.id = UUID.randomUUID().toString().substring(0, 8);
            int offset = 12 + i * 4;
            clone.x += offset;
            clone.y += offset;
            owner.proxies.clampElementToCanvas(clone);
            owner.working.elements.add(clone);
            pasted.add(clone);
        }
        owner.selectedElementIds.clear();
        for (MacroHudDataHandler.HudElement e : pasted) {
            owner.selectedElementIds.add(e.id);
        }
        owner.selected = pasted.getLast();
        owner.syncCanvasFields();
    }

    void copySelectedDimensions() {
        if (owner.selected == null || owner.proxies.isVanillaCanvasMode()) {
            return;
        }
        clipboardWidth = Math.max(1, owner.selected.width);
        clipboardHeight = Math.max(1, owner.selected.height);
    }

    void pasteDimensionsToSelection() {
        if (clipboardWidth <= 0 || clipboardHeight <= 0 || owner.proxies.isVanillaCanvasMode()) {
            return;
        }
        for (MacroHudDataHandler.HudElement e : getSelectedElements()) {
            e.width = clipboardWidth;
            e.height = clipboardHeight;
            owner.proxies.clampElementToCanvas(e);
        }
        owner.syncCanvasFields();
    }

    int alignedStartX(int x, MacroHudDataHandler.HudElement e, int textWidth, boolean insideBox) {
        int pad = insideBox ? e.paddingX : 0;
        return switch (e.horizontalAlign) {
            case LEFT -> x + pad;
            case RIGHT -> x + Math.max(pad, e.width - textWidth - pad);
            case CENTER -> x + (e.width - textWidth) / 2;
        };
    }

    int alignedStartY(MacroHudDataHandler.HudElement e, int totalTextHeight, boolean insideBox) {
        int pad = insideBox ? e.paddingY : 0;
        int y = resolveElementY(e);
        return switch (e.verticalAlign) {
            case TOP -> y + pad;
            case BOTTOM -> y + Math.max(pad, e.height - totalTextHeight - pad);
            case CENTER -> y + Math.max(0, (e.height - totalTextHeight) / 2);
        };
    }

    String expandForCanvas(String raw) {
        try {
            String out = MacroPlaceholders.expandForCanvas(Minecraft.getInstance(), raw);
            return out == null ? "" : out;
        } catch (Exception ignored) {
            return raw == null ? "" : raw;
        }
    }

    private static boolean contains(int x, int y, MacroHudDataHandler.HudElement e, double mouseX, double mouseY) {
        return mouseX >= x && mouseX <= x + e.width && mouseY >= y && mouseY <= y + e.height;
    }

    private static boolean isResizeHandleHit(int x, int y, MacroHudDataHandler.HudElement e, double mouseX, double mouseY) {
        int handleSize = 8;
        int hx = x + e.width - handleSize;
        int hy = y + e.height - handleSize;
        return MacroWorkbenchScreen.containsBox(mouseX, mouseY, hx, hy, handleSize, handleSize);
    }

    private boolean canResize(MacroHudDataHandler.HudElement e, double mouseX, double mouseY) {
        int ex = resolveElementX(e);
        int ey = resolveElementY(e);
        return isResizeHandleHit(ex, ey, e, mouseX, mouseY);
    }

    private MacroHudDataHandler.HudElement parentOf(MacroHudDataHandler.HudElement e) {
        if (e.parentId == null || e.parentId.isEmpty()) {
            return null;
        }
        MacroHudDataHandler.HudElement parent = findElementById(e.parentId);
        return parent == e ? null : parent;
    }

    /** True when {@code e} sits, at any depth, in a group whose id is in {@code ids}. */
    boolean hasAncestorIn(MacroHudDataHandler.HudElement e, Set<String> ids) {
        MacroHudDataHandler.HudElement current = parentOf(e);
        for (int depth = 0; current != null && depth < 6; depth++) {
            if (ids.contains(current.id)) {
                return true;
            }
            current = parentOf(current);
        }
        return false;
    }

    int resolveElementX(MacroHudDataHandler.HudElement e) {
        return resolveElementX(e, 0);
    }

    int resolveElementY(MacroHudDataHandler.HudElement e) {
        return resolveElementY(e, 0);
    }

    private int resolveElementX(MacroHudDataHandler.HudElement e, int depth) {
        MacroHudDataHandler.HudElement parent = depth < 6 ? parentOf(e) : null;
        if (parent != null) {
            return resolveElementX(parent, depth + 1) + e.x;
        }
        return switch (e.anchor) {
            case TOP_LEFT, MIDDLE_LEFT, BOTTOM_LEFT -> e.x;
            case TOP_RIGHT, MIDDLE_RIGHT, BOTTOM_RIGHT -> owner.width - e.width - e.x;
            case TOP_CENTER, BOTTOM_CENTER, MIDDLE_CENTER, CENTER -> (owner.width - e.width) / 2 + e.x;
        };
    }

    private int resolveElementY(MacroHudDataHandler.HudElement e, int depth) {
        MacroHudDataHandler.HudElement parent = depth < 6 ? parentOf(e) : null;
        if (parent != null) {
            return resolveElementY(parent, depth + 1) + e.y;
        }
        int canvasBottom = owner.canvasBottomBound();
        int canvasHeight = owner.canvasHeightBound();
        return switch (e.anchor) {
            case TOP_LEFT, TOP_CENTER, TOP_RIGHT -> e.y;
            case MIDDLE_LEFT, MIDDLE_CENTER, MIDDLE_RIGHT, CENTER ->
                    owner.canvasTopBound() + (canvasHeight - e.height) / 2 + e.y;
            case BOTTOM_LEFT, BOTTOM_CENTER, BOTTOM_RIGHT -> canvasBottom - e.height - e.y;
        };
    }

    void setElementScreenPosition(MacroHudDataHandler.HudElement e, int screenX, int screenY) {
        MacroHudDataHandler.HudElement parent = parentOf(e);
        if (parent != null) {
            e.x = screenX - resolveElementX(parent);
            e.y = screenY - resolveElementY(parent);
            return;
        }
        int canvasBottom = owner.canvasBottomBound();
        int canvasHeight = owner.canvasHeightBound();
        e.x = switch (e.anchor) {
            case TOP_LEFT, MIDDLE_LEFT, BOTTOM_LEFT -> screenX;
            case TOP_RIGHT, MIDDLE_RIGHT, BOTTOM_RIGHT -> owner.width - e.width - screenX;
            case TOP_CENTER, BOTTOM_CENTER, MIDDLE_CENTER, CENTER -> screenX - (owner.width - e.width) / 2;
        };
        e.y = switch (e.anchor) {
            case TOP_LEFT, TOP_CENTER, TOP_RIGHT -> screenY;
            case MIDDLE_LEFT, MIDDLE_CENTER, MIDDLE_RIGHT, CENTER ->
                    screenY - (owner.canvasTopBound() + (canvasHeight - e.height) / 2);
            case BOTTOM_LEFT, BOTTOM_CENTER, BOTTOM_RIGHT -> canvasBottom - e.height - screenY;
        };
    }
}
