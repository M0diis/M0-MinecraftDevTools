package me.m0dii.modules.macros.gui.inspector;

import me.m0dii.modules.macros.hud.MacroHudDataHandler;
import me.m0dii.modules.macros.hud.MacroHudDataHandler.HudElement;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The settings of one canvas element. Changes show on the canvas right away; "Revert" brings back how the element
 * was when the panel opened.
 */
public final class InspectorPanel extends SidePanel {
    private final ElementInspectorModel.Host host;
    private final Runnable delete;

    private HudElement element;
    private HudElement snapshot;
    /** Undo steps for values that live outside the element (settings of other modules), by row id. */
    private final Map<String, Runnable> restores = new LinkedHashMap<>();

    public InspectorPanel(ElementInspectorModel.Host host, Runnable close, Runnable delete) {
        super(close);
        this.host = host;
        this.delete = delete;
    }

    /** Shows an element; the panel opens on the side away from it. */
    public void open(HudElement target, int elementCenterX, int screenWidth) {
        retarget(target);
        dock(elementCenterX > screenWidth / 2, screenWidth);
    }

    /** Switches to another element, keeping the changes made so far. */
    public void retarget(HudElement target) {
        reset();
        element = target;
        snapshot = MacroHudDataHandler.copyElement(target);
        restores.clear();
    }

    public HudElement element() {
        return element;
    }

    @Override
    protected String title() {
        return ElementInspectorModel.title(element, host.external(element));
    }

    @Override
    protected String subtitle() {
        return "Live preview - Save keeps it";
    }

    @Override
    protected List<ElementInspectorModel.Tab> tabs() {
        return ElementInspectorModel.tabs(element, host);
    }

    @Override
    protected boolean canRevert() {
        return true;
    }

    @Override
    protected void revert() {
        restores.values().forEach(Runnable::run);
        restores.clear();
        copyFields(snapshot, element);
    }

    @Override
    protected boolean canDelete() {
        return host.external(element) == ElementInspectorModel.External.NONE;
    }

    @Override
    protected void delete() {
        delete.run();
    }

    @Override
    protected void changing(String id, Runnable undo) {
        if (host.external(element) != ElementInspectorModel.External.NONE) {
            restores.putIfAbsent(id, undo);
        }
    }

    private static void copyFields(HudElement from, HudElement to) {
        for (Field field : HudElement.class.getFields()) {
            if (Modifier.isStatic(field.getModifiers()) || Modifier.isFinal(field.getModifiers())) {
                continue;
            }
            try {
                field.set(to, field.get(from));
            } catch (IllegalAccessException e) {
                throw new IllegalStateException(e);
            }
        }
    }
}
