package me.m0dii.modules.macros;

import me.m0dii.platform.event.ClientTickEvents;
import me.m0dii.platform.event.ClientPlayConnectionEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import com.mojang.blaze3d.platform.InputConstants;
import java.util.*;
import java.util.function.BiConsumer;

public class CommandMacros {

    private CommandMacros() {
    }

    private static final Map<String, Integer> macroKeycodes = new HashMap<>();
    private static final Map<String, Integer> macroModifierKeycodes = new HashMap<>();
    private static final Map<Integer, Boolean> keyPrevPressed = new HashMap<>();
    private static final List<PendingRun> pendingRuns = new ArrayList<>();

    private record PendingRun(@NotNull String name, @NotNull List<String> commands, int ticksRemaining, Object connection) {
        PendingRun tick() {
            return new PendingRun(name, commands, Math.max(0, ticksRemaining - 1), connection);
        }

        boolean due() {
            return ticksRemaining <= 0;
        }
    }

    public static void register() {
        MacroDataHandler.loadMacros();

        refreshKeybindings();

        ClientTickEvents.END_CLIENT_TICK.register(getEndTick());
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
            clearPendingRuns();
            keyPrevPressed.clear();
        });
    }

    private static ClientTickEvents.@NotNull EndTick getEndTick() {
        return client -> {
            if (client.player == null) {
                return;
            }

            tickPendingRuns(client.getConnection(), CommandMacros::executeMacro);

            if (client.gui.screen() != null) {
                return;
            }

            final var window = client.getWindow();

            Map<Integer, Boolean> currentStates = new HashMap<>();

            for (Map.Entry<String, Integer> entry : macroKeycodes.entrySet()) {
                String macroId = entry.getKey();
                int keyCode = entry.getValue();
                if (keyCode < 0) {
                    continue;
                }

                boolean isPressed = InputConstants.isKeyDown(keyCode);
                boolean modifierPressed = true;
                int modCode = macroModifierKeycodes.getOrDefault(macroId, -1);
                if (modCode >= 0) {
                    modifierPressed = InputConstants.isKeyDown(modCode);
                }

                boolean wasPressed = keyPrevPressed.getOrDefault(keyCode, false);
                currentStates.put(keyCode, isPressed);

                if (isPressed && modifierPressed && !wasPressed) {
                    MacroDataHandler.MacroEntry macro = MacroDataHandler.getMacro(macroId);
                    if (macro != null && !(macro.blockOverlap && isPending(macro.name))) {
                        int delay = macro.delayTicks;
                        if (delay > 0) {
                            queuePendingRun(macro.name, macro.commands, delay, client.getConnection());
                        } else {
                            executeMacro(macro.name, macro.commands);
                        }
                    }
                }
            }

            keyPrevPressed.clear();
            keyPrevPressed.putAll(currentStates);
        };
    }

    public static void refreshKeybindings() {
        macroKeycodes.clear();
        macroModifierKeycodes.clear();
        for (Map.Entry<String, MacroDataHandler.MacroEntry> entry : MacroDataHandler.getAllMacros().entrySet()) {
            String macroId = entry.getKey();
            MacroDataHandler.MacroEntry macro = entry.getValue();
            macroKeycodes.put(macroId, macro.keyCode);
            macroModifierKeycodes.put(macroId, toKeyCodeFromTranslation(macro.modifierKey));
        }
        keyPrevPressed.keySet().removeIf(key -> !macroKeycodes.containsValue(key));
    }

    static boolean queuePendingRun(String name, List<String> commands, int delay, Object connection) {
        if (connection == null) return false;
        pendingRuns.add(new PendingRun(name, new ArrayList<>(commands), delay, connection));
        return true;
    }

    static void clearPendingRuns() {
        pendingRuns.clear();
    }

    static void tickPendingRuns(Object connection, BiConsumer<String, List<String>> execute) {
        for (int i = pendingRuns.size() - 1; i >= 0; i--) {
            PendingRun run = pendingRuns.get(i).tick();
            if (run.connection() != connection) {
                pendingRuns.remove(i);
            } else if (run.due()) {
                pendingRuns.remove(i);
                execute.accept(run.name(), run.commands());
            } else {
                pendingRuns.set(i, run);
            }
        }
    }

    private static int toKeyCodeFromTranslation(String translationKey) {
        if (translationKey == null || translationKey.isBlank()) {
            return -1;
        }
        var key = InputConstants.getKey(translationKey.toLowerCase(Locale.ROOT));
        return key != null ? key.getValue() : -1;
    }

    public static boolean addMacro(@NotNull String id,
                                   @NotNull String name,
                                   @NotNull List<String> commands,
                                   int keyCode,
                                   @Nullable String modifierKey,
                                   int delayTicks,
                                   boolean showInOverlay) {
        if (MacroDataHandler.hasMacro(id)) {
            return false;
        }

        MacroDataHandler.addMacro(id, name, commands, keyCode, modifierKey, delayTicks, showInOverlay);
        refreshKeybindings();
        return true;
    }

    public static boolean removeMacro(String id) {
        if (!MacroDataHandler.hasMacro(id)) {
            return false;
        }

        MacroDataHandler.removeMacro(id);
        refreshKeybindings();
        return true;
    }

    public static boolean updateMacro(String id, String name, List<String> commands, int keyCode, String modifierKey) {
        if (!MacroDataHandler.hasMacro(id)) {
            return false;
        }

        MacroDataHandler.MacroEntry existing = MacroDataHandler.getMacro(id);
        int delayTicks = existing != null ? existing.delayTicks : 0;
        boolean showInOverlay = existing != null && existing.showInOverlay;

        MacroDataHandler.updateMacro(id, name, commands, keyCode, modifierKey, delayTicks, showInOverlay);
        refreshKeybindings();
        return true;
    }

    /** Whether a run of the macro is still waiting (its delay or a wait step). */
    public static boolean isPending(String name) {
        for (PendingRun run : pendingRuns) {
            if (run.name.equals(name)) {
                return true;
            }
        }
        return false;
    }

    /** Waiting runs (a delay or a wait step) by macro name: the ticks that remain for each, soonest first. */
    public static Map<String, List<Integer>> pendingRunsByName() {
        if (pendingRuns.isEmpty()) {
            return Map.of();
        }
        Map<String, List<Integer>> pending = new HashMap<>();
        for (PendingRun pr : pendingRuns) {
            pending.computeIfAbsent(pr.name, k -> new ArrayList<>()).add(pr.ticksRemaining);
        }
        pending.values().forEach(Collections::sort);
        return pending;
    }

    public static boolean runMacroById(@NotNull String macroId) {
        MacroDataHandler.MacroEntry macro = MacroDataHandler.getMacro(macroId);
        if (macro == null) {
            return false;
        }

        if (macro.blockOverlap && isPending(macro.name)) {
            return false;
        }
        int delay = Math.max(0, macro.delayTicks);
        List<String> commands = macro.commands == null ? List.of() : new ArrayList<>(macro.commands);
        if (delay > 0) {
            return queuePendingRun(macro.name, commands, delay, Minecraft.getInstance().getConnection());
        }

        executeMacro(macro.name, commands);
        return true;
    }

    public static boolean runInlineAction(@NotNull String actionName, @Nullable String action) {
        String raw = action == null ? "" : action.trim();
        if (raw.isEmpty()) {
            return false;
        }
        executeMacro(actionName, List.of(raw));
        return true;
    }

    private static void executeMacro(@NotNull String macroName, @Nullable List<String> commands) {
        Minecraft client = Minecraft.getInstance();
        if (client.player == null) {
            return;
        }

        if (commands == null || commands.isEmpty()) {
            client.player.sendSystemMessage(
                    Component.literal("§cMacro '" + macroName + "' has no commands configured!"));
            return;
        }

        for (int index = 0; index < commands.size(); index++) {
            String raw = commands.get(index);
            if (raw == null) {
                continue;
            }
            // Expand placeholders first
            String expanded = MacroPlaceholders.expandForCommand(client, raw).trim();
            if (expanded.isEmpty()) {
                continue;
            }

            // wait:<ticks> pauses the rest of the macro.
            if (expanded.regionMatches(true, 0, "wait:", 0, 5)) {
                int ticks;
                try {
                    ticks = Math.max(1, Integer.parseInt(expanded.substring(5).trim()));
                } catch (NumberFormatException e) {
                    ticks = 1;
                }
                List<String> rest = new ArrayList<>(commands.subList(index + 1, commands.size()));
                if (!rest.isEmpty()) {
                    queuePendingRun(macroName, rest, ticks, client.getConnection());
                }
                return;
            }

            // Conditional syntax support (safer separators):
            // if:<cond>::<commandIfTrue>:else:<commandIfFalse?>
            // Example: if:{player.gamemode}==creative::cmd:/give @s diamond_sword:else:cmd:/say not creative
            if (expanded.startsWith("if:")) {
                try {
                    String rest = expanded.substring(3).trim();
                    // Find the first '::' which separates condition and command(s)
                    int sepIdx = rest.indexOf("::");
                    if (sepIdx > 0) {
                        String cond = rest.substring(0, sepIdx).trim();
                        String cmds = rest.substring(sepIdx + 2);
                        String trueCmd = cmds;
                        String falseCmd = null;
                        // Use ':else:' inside the commands to split true/false branches (optional)
                        int elseIdx = cmds.indexOf(":else:");
                        if (elseIdx >= 0) {
                            trueCmd = cmds.substring(0, elseIdx);
                            falseCmd = cmds.substring(elseIdx + 6);
                        }

                        // Only support equality '==' and inequality '!=' for now
                        boolean neg = false;
                        String left = null;
                        String right = null;
                        if (cond.contains("==")) {
                            String[] parts = cond.split("==", 2);
                            left = parts[0].trim();
                            right = parts[1].trim();
                        } else if (cond.contains("!=")) {
                            String[] parts = cond.split("!=", 2);
                            left = parts[0].trim();
                            right = parts[1].trim();
                            neg = true;
                        }

                        boolean complex = cond.contains("&&") || cond.contains("||") || cond.contains("<")
                                || cond.contains(">") || cond.contains("contains");
                        if (complex) {
                            String toRun = me.m0dii.modules.macros.hud.HudConditions.holds(cond) ? trueCmd : falseCmd;
                            if (toRun != null && !toRun.isBlank()) {
                                executeMacro(macroName, List.of(toRun.trim()));
                            }
                        } else if (left != null && right != null) {
                            // Expand placeholders inside left and right if present
                            String leftVal = MacroPlaceholders.expand(client, left);
                            String rightVal = MacroPlaceholders.expand(client, right);
                            boolean matches = leftVal.equalsIgnoreCase(rightVal);
                            if (neg) {
                                matches = !matches;
                            }

                            String toRun = matches ? trueCmd : falseCmd;
                            if (toRun != null && !toRun.isBlank()) {
                                List<String> single = List.of(toRun.trim());
                                executeMacro(macroName, single);
                            }
                        }
                    }
                } catch (Exception ignored) {
                }
                continue;
            }

            try {
                // Typed prefixes: 'msg:'|'say:' for chat, 'cmd:' or leading '/' for commands
                if (expanded.startsWith("msg:") || expanded.startsWith("say:")) {
                    String msg = expanded.substring(expanded.indexOf(':') + 1).trim();
                    if (!msg.isEmpty()) {
                        client.player.connection.sendChat(msg);
                    }
                    continue;
                }

                if (expanded.startsWith("bar:")) {
                    String msg = expanded.substring(4).trim();
                    if (!msg.isEmpty()) {
                        client.player.sendOverlayMessage(Component.literal(msg));
                    }
                    continue;
                }

                if (expanded.startsWith("copy:")) {
                    String msg = expanded.substring(5).trim();
                    if (!msg.isEmpty()) {
                        client.keyboardHandler.setClipboard(msg);
                        client.player.sendOverlayMessage(Component.literal("§7Copied to clipboard"));
                    }
                    continue;
                }

                if (expanded.startsWith("cmd:")) {
                    expanded = expanded.substring(4).trim();
                }

                if (expanded.startsWith("/")) {
                    client.player.connection.sendCommand(expanded.substring(1));
                } else {
                    // Plain chat message
                    client.player.connection.sendChat(expanded);
                }
            } catch (Exception e) {
                client.player.sendSystemMessage(
                        Component.literal("§cMacro '" + macroName + "' failed: " + e.getMessage()));
            }
        }
    }
}
