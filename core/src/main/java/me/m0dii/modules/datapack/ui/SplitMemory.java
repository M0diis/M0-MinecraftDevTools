package me.m0dii.modules.datapack.ui;

import javax.swing.*;
import java.util.prefs.Preferences;

/**
 * Remembers where the divider of a split pane was left, per kind of pane, so every dialog (or model, font...) you open
 * gets the widths you set last time, also after a restart. The key names the kind ("dialog.editor"), not the file.
 */
final class SplitMemory {
    private static final Preferences PREFS = Preferences.userRoot().node("m0devtools/datapack-editor/splits");

    private SplitMemory() {
    }

    /** Puts the divider where it was last left (if ever) and keeps the key up to date from now on. Call it after the defaults. */
    static void remember(JSplitPane split, String key) {
        if (Boolean.getBoolean("m0dev.packide.dev")) {
            // The stand-alone editor (runPackIde) must not read or overwrite the divider positions of the real one.
            return;
        }
        try {
            int saved = PREFS.getInt(key, -1);
            if (saved > 0) {
                split.setDividerLocation(saved);
            }
        } catch (RuntimeException e) {
            // No stored value: the default stays.
        }
        split.addPropertyChangeListener(JSplitPane.DIVIDER_LOCATION_PROPERTY, e -> {
            // Only a divider that is really on screen: layout passes while a pane is being built give meaningless numbers.
            int at = split.getDividerLocation();
            int room = split.getOrientation() == JSplitPane.HORIZONTAL_SPLIT ? split.getWidth() : split.getHeight();
            if (split.isShowing() && room > 200 && at > 20 && at < room - 20) {
                try {
                    PREFS.putInt(key, at);
                } catch (RuntimeException ex) {
                    // Not remembered; nothing else is affected.
                }
            }
        });
    }
}
