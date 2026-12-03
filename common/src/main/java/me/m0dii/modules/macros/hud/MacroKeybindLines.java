package me.m0dii.modules.macros.hud;

import com.mojang.blaze3d.platform.InputConstants;
import me.m0dii.modules.macros.CommandMacros;
import me.m0dii.modules.macros.MacroDataHandler;
import me.m0dii.modules.macros.hud.MacroHudDataHandler.HudElement;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The lines of a Macro Keybinds element: a title, then one line per macro made from the element's format. The
 * format may use {name}, {id}, {key}, {delay}, {pending}, {wait} and {commands}, and the usual colour codes. {pending}
 * ("waiting 1.5s") and {wait} (just "1.5s") are filled while the macro is waiting to run (its delay, or a wait
 * step), and are empty otherwise.
 */
public final class MacroKeybindLines {
    public static final String DEFAULT_FORMAT = "{name} - [{key}] {pending}";
    public static final String[] PRESET_FORMATS = {
            DEFAULT_FORMAT,
            "[{key}] {name} {pending}",
            "{key}: {name} {pending}",
            "{name} ({delay}) {pending}",
            "{name} {pending}",
            "{name} - [{key}] {wait}"
    };
    public static final List<String> PRESET_LABELS = List.of("Name - [Key]", "[Key] Name", "Key: Name",
            "Name (delay)", "Name only", "Name - [Key] 1.5s");

    private MacroKeybindLines() {
    }

    /** @param preview in the editor: shows a made-up pending macro when nothing is waiting */
    public static List<String> build(HudElement e, boolean preview) {
        List<String> lines = new ArrayList<>();
        if (e.mkShowTitle) {
            String title = e.text == null || e.text.isBlank() ? "Macro Keybinds" : e.text;
            lines.add(title);
        }

        Map<String, MacroDataHandler.MacroEntry> all = MacroDataHandler.getAllMacros();
        boolean explicit = all.values().stream().anyMatch(m -> m != null && m.showInOverlay);
        List<Map.Entry<String, MacroDataHandler.MacroEntry>> macros = new ArrayList<>();
        for (Map.Entry<String, MacroDataHandler.MacroEntry> entry : all.entrySet()) {
            MacroDataHandler.MacroEntry macro = entry.getValue();
            if (macro == null || (explicit && !macro.showInOverlay) || (e.mkHideUnbound && macro.keyCode < 0)) {
                continue;
            }
            macros.add(entry);
        }
        String sort = e.mkSort == null ? "created" : e.mkSort;
        if (sort.equals("name")) {
            macros.sort(Comparator.comparing(m -> nameOf(m.getValue()).toLowerCase(Locale.ROOT)));
        } else if (sort.equals("key")) {
            macros.sort(Comparator.comparing(m -> m.getValue().keyCode < 0 ? "~" : keyName(m.getValue()).toLowerCase(Locale.ROOT)));
        }

        Map<String, List<Integer>> pending = CommandMacros.pendingRunsByName();
        String format = e.mkFormat == null || e.mkFormat.isBlank() ? DEFAULT_FORMAT : e.mkFormat;
        String keyColor = hex(e.mkKeyColor);
        String pendingColor = hex(e.mkPendingColor);
        boolean stacked = !"inline".equals(e.mkRunsStyle);
        boolean first = true;
        for (Map.Entry<String, MacroDataHandler.MacroEntry> entry : macros) {
            MacroDataHandler.MacroEntry macro = entry.getValue();
            List<Integer> runs = pending.getOrDefault(macro.name, List.of());
            if (runs.isEmpty() && preview && first && macro.keyCode >= 0) {
                runs = List.of(30, 150);
            }
            first = false;
            // The next run to start leads; with several running the count is shown ("2x") and, stacked, each is listed.
            String next = runs.isEmpty() ? "" : String.format(Locale.ROOT, "%.1fs", runs.get(0) / 20.0);
            String count = runs.size() > 1 ? runs.size() + "x " : "";
            String pendingText = runs.isEmpty() ? "" : "<#" + pendingColor + ">" + count + "waiting " + next + "&r";
            String waitText = runs.isEmpty() ? "" : "<#" + pendingColor + ">" + next
                    + (runs.size() > 1 ? " +" + (runs.size() - 1) : "") + "&r";
            String delay = macro.delayTicks > 0 ? String.format(Locale.ROOT, "%.1fs", macro.delayTicks / 20.0) : "0s";
            String key = (macro.modifierKey != null && !macro.modifierKey.isEmpty() ? macro.modifierKey + "+" : "")
                    + (macro.keyCode >= 0 ? keyName(macro) : "None");
            String line = format
                    .replace("{name}", nameOf(macro))
                    .replace("{id}", entry.getKey())
                    .replace("{key}", "<#" + keyColor + ">" + key + "&r")
                    .replace("{delay}", delay)
                    .replace("{pending}", pendingText)
                    .replace("{wait}", waitText)
                    .replace("{runs}", runs.isEmpty() ? "" : Integer.toString(runs.size()))
                    .replace("{commands}", Integer.toString(macro.commands == null ? 0 : macro.commands.size()))
                    .stripTrailing();
            lines.add(line);
            if (stacked && runs.size() > 1) {
                for (int run = 0; run < runs.size(); run++) {
                    lines.add("<#" + pendingColor + ">  " + (run + 1) + ". starts in "
                            + String.format(Locale.ROOT, "%.1fs", runs.get(run) / 20.0) + "&r");
                }
            }
        }
        if (macros.isEmpty()) {
            lines.add("(none)");
        }
        return lines;
    }

    private static String nameOf(MacroDataHandler.MacroEntry macro) {
        return macro.name == null || macro.name.isBlank() ? "Unnamed macro" : macro.name;
    }

    private static String keyName(MacroDataHandler.MacroEntry macro) {
        try {
            return InputConstants.Type.KEYBOARD.getOrCreate(macro.keyCode).getDisplayName().getString();
        } catch (Exception e) {
            return "Unknown";
        }
    }

    private static String hex(int argb) {
        return String.format(Locale.ROOT, "%06x", argb & 0xFFFFFF);
    }
}
