package me.m0dii.modules.baritone;

import me.m0dii.M0DevTools;

/**
 * The only door to Baritone. Baritone is a separate mod, so nothing outside this class (and {@link Impl}, which is only
 * loaded once it is known to be there) touches its classes; with Baritone missing every call is a harmless no-op.
 */
public final class BaritoneBridge {
    /** The jar to install is the baritone-api-<loader> one: the "standalone" jar is minified and hides the API. */
    public static final String DOWNLOAD = "github.com/cabaletta/baritone/releases (baritone-api-fabric or -neoforge)";

    /** Settings offered as switches in the panel: Baritone's own name and a label. */
    public static final String[][] TOGGLES = {
            {"allowBreak", "Break"}, {"allowPlace", "Place"}, {"allowSprint", "Sprint"},
            {"allowParkour", "Parkour"}, {"allowInventory", "Items"}, {"bigDrops", "Drops"}, {"chatDebug", "Debug"}
    };

    private static final boolean PRESENT = detect();

    private BaritoneBridge() {
    }

    private static boolean detect() {
        try {
            Class.forName("baritone.api.BaritoneAPI", false, BaritoneBridge.class.getClassLoader());
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    public static boolean available() {
        return PRESENT;
    }

    /** Runs a Baritone command without its prefix, such as {@code goto 1 64 1}. */
    public static boolean run(String command) {
        if (!PRESENT) {
            return false;
        }
        try {
            return Impl.run(command);
        } catch (Throwable t) {
            M0DevTools.LOGGER.warn("Baritone command '{}' failed: {}", command, t.toString());
            return false;
        }
    }

    public static void cancel() {
        run("cancel");
    }

    /** True while Baritone is walking somewhere or running one of its processes. */
    public static boolean busy() {
        if (!PRESENT) {
            return false;
        }
        try {
            return Impl.busy();
        } catch (Throwable t) {
            return false;
        }
    }

    public static String status() {
        if (!PRESENT) {
            return "Not installed";
        }
        try {
            return Impl.status();
        } catch (Throwable t) {
            return "Unavailable";
        }
    }

    /**
     * Baritone's worker threads are not daemons and it never stops them, so the game cannot exit once it has started
     * and Minecraft's shutdown watchdog has to halt it (a crash report and exit code -8). Called as the client stops.
     */
    public static void shutdown() {
        if (!PRESENT) {
            return;
        }
        try {
            Impl.shutdown();
        } catch (Throwable t) {
            M0DevTools.LOGGER.warn("Could not stop Baritone's threads: {}", t.toString());
        }
    }

    /** Baritone refuses drops over 3 blocks by default, so it cannot come down from a spot a few blocks up. */
    public static final int BIG_DROP = 8;

    /** Raises the drop limit for a walk that has to come down, such as the recorder going back to its start. */
    public static void allowDrops() {
        if (PRESENT) {
            try {
                Impl.setInt("maxFallHeightNoWater", Math.max(BIG_DROP, Impl.getInt("maxFallHeightNoWater")));
            } catch (Throwable ignored) {
            }
        }
    }

    public static boolean setting(String name) {
        if (!PRESENT) {
            return false;
        }
        try {
            if (name.equals("bigDrops")) {
                return Impl.getInt("maxFallHeightNoWater") > 3;
            }
            return Impl.setting(name, null);
        } catch (Throwable t) {
            return false;
        }
    }

    public static void toggleSetting(String name) {
        if (PRESENT) {
            try {
                if (name.equals("bigDrops")) {
                    Impl.setInt("maxFallHeightNoWater", Impl.getInt("maxFallHeightNoWater") > 3 ? 3 : BIG_DROP);
                    return;
                }
                boolean now = !Impl.setting(name, null);
                Impl.setting(name, now);
                if (name.equals("allowParkour")) {
                    // Climbing from one pillar to a higher one is a separate Baritone setting that parkour needs.
                    Impl.setting("allowParkourAscend", now);
                }
            } catch (Throwable t) {
                M0DevTools.LOGGER.warn("Baritone setting '{}' failed: {}", name, t.toString());
            }
        }
    }

    private static final class Impl {
        private static baritone.api.IBaritone baritone() {
            return baritone.api.BaritoneAPI.getProvider().getPrimaryBaritone();
        }

        static boolean run(String command) {
            command = command.trim();
            if (command.startsWith("#")) {
                command = command.substring(1).trim();
            }
            boolean ok = baritone().getCommandManager().execute(command);
            // thisway and goal only set a goal; Baritone does not move until told to path to it.
            String[] words = command.toLowerCase(java.util.Locale.ROOT).split("\\s+");
            boolean setsGoal = words[0].equals("thisway") || words[0].equals("forward")
                    || words[0].equals("goal") && words.length > 1
                    && !java.util.List.of("clear", "reset", "none", "cancel").contains(words[1]);
            if (ok && setsGoal) {
                ok = baritone().getCommandManager().execute("path");
            }
            return ok;
        }

        static void shutdown() throws ReflectiveOperationException {
            var b = baritone();
            b.getPathingBehavior().cancelEverything();
            // Its pools are static fields on the implementation class (names are minified, so found by type).
            for (java.lang.reflect.Field field : b.getClass().getDeclaredFields()) {
                if (java.lang.reflect.Modifier.isStatic(field.getModifiers())
                        && java.util.concurrent.ExecutorService.class.isAssignableFrom(field.getType())) {
                    field.setAccessible(true);
                    ((java.util.concurrent.ExecutorService) field.get(null)).shutdownNow();
                }
            }
        }

        static boolean busy() {
            var b = baritone();
            return b.getPathingBehavior().isPathing()
                    || b.getPathingControlManager().mostRecentInControl().map(p -> p.isActive()).orElse(false);
        }

        static String status() {
            var b = baritone();
            var pathing = b.getPathingBehavior();
            if (pathing.isPathing()) {
                String eta = pathing.estimatedTicksToGoal()
                        .map(ticks -> String.format(java.util.Locale.ROOT, ", about %.0fs left", ticks / 20.0)).orElse("");
                return "Pathing to " + pathing.getGoal() + eta;
            }
            return b.getPathingControlManager().mostRecentInControl()
                    .filter(p -> p.isActive())
                    .map(p -> "Running: " + p.displayName())
                    .orElse("Idle");
        }

        static int getInt(String name) {
            var found = baritone.api.BaritoneAPI.getSettings().byLowerName.get(name.toLowerCase(java.util.Locale.ROOT));
            return found != null && found.value instanceof Integer i ? i : 3;
        }

        @SuppressWarnings("unchecked")
        static void setInt(String name, int value) {
            var found = baritone.api.BaritoneAPI.getSettings().byLowerName.get(name.toLowerCase(java.util.Locale.ROOT));
            if (found != null && found.getValueClass() == Integer.class) {
                ((baritone.api.Settings.Setting<Integer>) found).value = value;
            }
        }

        @SuppressWarnings("unchecked")
        static boolean setting(String name, Boolean set) {
            var found = baritone.api.BaritoneAPI.getSettings().byLowerName.get(name.toLowerCase(java.util.Locale.ROOT));
            if (!(found instanceof baritone.api.Settings.Setting<?> setting) || setting.getValueClass() != Boolean.class) {
                return false;
            }
            var bool = (baritone.api.Settings.Setting<Boolean>) setting;
            if (set != null) {
                bool.value = set;
            }
            return Boolean.TRUE.equals(bool.value);
        }
    }
}
