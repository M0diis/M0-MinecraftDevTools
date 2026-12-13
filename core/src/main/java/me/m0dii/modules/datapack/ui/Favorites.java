package me.m0dii.modules.datapack.ui;

import java.util.Set;
import java.util.TreeSet;
import java.util.prefs.BackingStoreException;
import java.util.prefs.Preferences;

/** Starred ids per list (templates, registries, game files), kept between sessions in the user's preferences. */
final class Favorites {
    private static final String NODE = "m0-dev-tools/datapack-editor/favorites";

    private Favorites() {
    }

    private static Preferences node(String category) {
        return Preferences.userRoot().node(NODE).node(category);
    }

    static Set<String> all(String category) {
        try {
            return new TreeSet<>(java.util.List.of(node(category).keys()));
        } catch (BackingStoreException | RuntimeException e) {
            return new TreeSet<>();
        }
    }

    /** @return whether the id is a favourite afterwards */
    static boolean toggle(String category, String id) {
        if (id.length() > Preferences.MAX_KEY_LENGTH) {
            return false;
        }
        try {
            Preferences node = node(category);
            if (node.get(id, null) != null) {
                node.remove(id);
                node.flush();
                return false;
            }
            node.put(id, "1");
            node.flush();
            return true;
        } catch (BackingStoreException | RuntimeException e) {
            return false;
        }
    }
}
