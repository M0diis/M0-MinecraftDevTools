package me.m0dii.modules;

import lombok.Getter;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * The part of a module that needs no game: identity, the enabled flag and its lifecycle, and the settings list the
 * ClickGUI shows. {@link Module} adds the client, keybinds and the server opt-in on top, and overrides the small
 * hooks here ({@link #canEnable()}, {@link #showStatus(String)}, {@link #keyLabel()}, {@link #onToggled()}).
 */
public abstract class ModuleBase {
    @Getter
    protected final String id;
    @Getter
    protected final String displayName;
    @Getter
    protected boolean enabled;

    protected ModuleBase(@NotNull String id, @NotNull String displayName, boolean defaultEnabled) {
        this.id = Objects.requireNonNull(id);
        this.displayName = Objects.requireNonNull(displayName);
        this.enabled = defaultEnabled;
    }

    /** Whether the module may be switched on right now. When it may not, {@link #onEnableRefused()} is called. */
    protected boolean canEnable() {
        return true;
    }

    protected void onEnableRefused() {
    }

    /** Shows a short status line to the player (an overlay message in the game); nothing by default. */
    protected void showStatus(String message) {
    }

    /** The module's key as shown in the settings list. */
    protected String keyLabel() {
        return "None";
    }

    /** Called after the enabled flag changed and onEnable/onDisable ran, so state can be remembered. */
    protected void onToggled() {
    }

    public void setEnabled(boolean enabled) {
        if (this.enabled == enabled) {
            return;
        }

        if (enabled && !canEnable()) {
            onEnableRefused();
            return;
        }

        this.enabled = enabled;

        if (enabled) {
            onEnable();
        } else {
            onDisable();
        }

        // onEnable may refuse (e.g. no world yet) and reset the flag; remember what actually happened.
        onToggled();
    }

    public void toggleEnabled() {
        boolean wasEnabled = isEnabled();
        setEnabled(!wasEnabled);
        if (!wasEnabled && isEnabled()) {
            onUserEnabled();
        }

        if (wasEnabled != isEnabled()) {
            showStatus(displayName + " " + (isEnabled() ? "enabled" : "disabled"));
        }
    }

    /**
     * Called when the module is enabled. Override to start listeners/overlays/etc.
     */
    protected void onEnable() {
    }

    /**
     * Called when the player switches the module on (not when its saved state is restored). Modules that draw an
     * element of the HUD canvas put it back on the canvas here.
     */
    protected void onUserEnabled() {
    }

    /**
     * Called when the module is disabled. Override to stop listeners/overlays/etc.
     */
    protected void onDisable() {
    }

    /**
     * Called at mod initialization so modules can register things (keybinds, screens, etc.).
     */
    public void register() {
    }

    /**
     * Check if this module has configurable settings that can be shown in the ClickGUI.
     * Override this to return true if your module has settings.
     */
    public boolean hasSettings() {
        return true;
    }

    /**
     * Get a list of setting names and values for display in the ClickGUI.
     * Override this to provide your module's settings.
     * Format: ["Setting Name: value", "Another Setting: value"]
     */
    public List<String> getSettingsDisplay() {
        List<String> settings = new ArrayList<>();
        settings.add("Key: " + keyLabel());
        settings.add("Toggle: " + (isEnabled() ? "ON" : "OFF"));
        return settings;
    }

    /**
     * Called when a setting is selected in the ClickGUI (Enter pressed).
     * Override this to handle setting changes.
     *
     * @param settingIndex The index of the selected setting
     */
    public void onSettingSelected(int settingIndex) {
        if (settingIndex == 1) {
            toggleEnabled();
        }
    }
}
