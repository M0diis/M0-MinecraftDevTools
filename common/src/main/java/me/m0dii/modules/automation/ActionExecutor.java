package me.m0dii.modules.automation;

import me.m0dii.modules.macros.MacroPlaceholders;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.*;
import java.util.function.Predicate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class ActionExecutor {
    private static final Pattern PLACEHOLDER = Pattern.compile("\\{([^}]+)}");

    public interface Bridge {
        boolean runMacro(@NotNull String macroId);

        ActionResult runScript(@NotNull String scriptFile, @NotNull Map<String, Object> context);

        boolean sendClientCommand(@NotNull String command);

        boolean toggleModule(@NotNull String moduleId, @Nullable Boolean enabledState);

        @Nullable Minecraft client();

        @Nullable LocalPlayer player();

        @Nullable ClientLevel world();

        /** Runs {@code task} after {@code ticks} game ticks; false when the bridge cannot schedule. */
        default boolean runLater(int ticks, @NotNull Runnable task) {
            return false;
        }

        default boolean playSound(@NotNull String soundId, float volume, float pitch) {
            return false;
        }

        default boolean showTitle(@NotNull String title, @NotNull String subtitle) {
            return false;
        }

        /** Runs another rule's actions with {@code event}; null means it was run, otherwise the reason it was not. */
        default @Nullable String runRule(@NotNull String ruleId, @NotNull AutomationEvent event) {
            return "Running other rules is not available here.";
        }

        /** Sends {@code text} to a webhook in the background; null means it was queued, otherwise the reason it was not. */
        default @Nullable String sendWebhook(@NotNull String url, @NotNull String text, @NotNull String username) {
            return "Webhooks are not available here.";
        }

        default boolean appendLog(@NotNull String fileName, @NotNull String text) {
            return false;
        }

        /** Shows a message only to the local player. */
        default boolean showMessage(@NotNull String text, boolean actionbar, boolean ping) {
            return false;
        }
    }

    /** What an action would do, with placeholders expanded, without running it. */
    public record ActionPreview(AutomationActionType type, String target, String argument) {
        public String describe() {
            return type.name() + " " + target + (argument == null || argument.isBlank() ? "" : "  [" + argument + "]");
        }
    }

    public ActionPreview preview(@NotNull AutomationRule.Action action, @NotNull AutomationEvent event) {
        AutomationActionType type = action.type == null ? AutomationActionType.SEND_CLIENT_COMMAND : action.type;
        return new ActionPreview(type, expandActionText(action.target, event).trim(), expandActionText(action.argument, event).trim());
    }

    public record ActionResult(boolean success, String message) {
        public static ActionResult ok(String message) {
            return new ActionResult(true, message);
        }

        public static ActionResult error(String message) {
            return new ActionResult(false, message);
        }
    }

    /** Decides whether an action's "only if" guard holds; set by the engine. */
    public interface GuardEvaluator {
        boolean holds(@NotNull List<AutomationRule.Condition> conditions, @Nullable AutomationRule.GroupMode mode,
                      @NotNull AutomationEvent event);
    }

    private final Bridge bridge;
    private volatile @Nullable GuardEvaluator guardEvaluator;
    private volatile Predicate<String> ruleActive = ruleId -> true;

    /** Tells whether a rule still exists and is on, so that disabling it also stops what waits in it. */
    public void setRuleActive(@NotNull Predicate<String> active) {
        this.ruleActive = active;
    }

    public void setGuardEvaluator(@Nullable GuardEvaluator evaluator) {
        this.guardEvaluator = evaluator;
    }

    public ActionExecutor(@NotNull Bridge bridge) {
        this.bridge = Objects.requireNonNull(bridge);
    }

    public ActionResult execute(@NotNull AutomationRule rule, @NotNull AutomationEvent event) {
        if (rule.actions == null || rule.actions.isEmpty()) {
            return ActionResult.error("Rule has no actions.");
        }

        return runActions(rule, event, 0);
    }

    /** Runs {@code rule.actions} from {@code start}; a wait action schedules the rest for later and stops here. */
    private ActionResult runActions(AutomationRule rule, AutomationEvent event, int start) {
        List<String> failures = new ArrayList<>();
        int executed = 0;
        int skipped = 0;
        String waiting = null;
        for (int i = start; i < rule.actions.size(); i++) {
            AutomationRule.Action action = rule.actions.get(i);
            if (action == null || !action.enabled) {
                continue;
            }
            if (!guardHolds(action, event)) {
                skipped++;
                continue;
            }
            if (action.type == AutomationActionType.WAIT_TICKS) {
                int ticks = (int) Math.clamp(parseTicks(expandActionText(action.target, event)), 0L, 72_000L);
                int next = i + 1;
                if (ticks > 0 && next < rule.actions.size()) {
                    if (!bridge.runLater(ticks, () -> {
                        // A rule that was off to begin with was run by hand and finishes.
                        if (!rule.enabled || ruleActive.test(rule.id)) {
                            runActions(rule, event, next);
                        }
                    })) {
                        failures.add("Waiting is not available here.");
                    } else {
                        waiting = "then " + (rule.actions.size() - next) + " more after " + ticks + " tick(s)";
                    }
                }
                executed++;
                break;
            }
            ActionResult result = executeAction(action, event);
            if (!result.success()) {
                failures.add(result.message());
            } else {
                executed++;
            }
        }
        String extra = (skipped > 0 ? ", " + skipped + " skipped by their condition" : "") + (waiting == null ? "" : ", " + waiting);
        if (executed <= 0 && failures.isEmpty()) {
            return skipped > 0 ? ActionResult.ok("No action ran: " + skipped + " skipped by their condition.")
                    : ActionResult.error("Rule has no enabled actions.");
        }
        if (failures.isEmpty()) {
            return ActionResult.ok("Executed " + executed + " action(s)" + extra + ".");
        }
        if (executed > 0) {
            return ActionResult.error("Executed " + executed + " action(s), " + failures.size() + " failed: " + String.join(" | ", failures));
        }
        return ActionResult.error(String.join(" | ", failures));
    }

    private boolean guardHolds(AutomationRule.Action action, AutomationEvent event) {
        if (action.onlyIf == null || action.onlyIf.isEmpty()) {
            return true;
        }
        GuardEvaluator evaluator = guardEvaluator;
        return evaluator == null || evaluator.holds(action.onlyIf, action.onlyIfMode, event);
    }

    private static long parseTicks(String text) {
        try {
            return (long) Double.parseDouble(text.trim());
        } catch (NumberFormatException e) {
            return 0L;
        }
    }

    public ActionResult executeAction(@NotNull AutomationRule.Action action, @NotNull AutomationEvent event) {
        AutomationActionType type = action.type == null ? AutomationActionType.SEND_CLIENT_COMMAND : action.type;
        String target = expandActionText(action.target, event).trim();
        if (target.isEmpty()) {
            return ActionResult.error("Action target is empty for " + type.name());
        }
        String argument = expandActionText(action.argument, event).trim();
        Map<String, String> parameters = expandParameters(action.parameters, event);

        return switch (type) {
            case RUN_MACRO -> bridge.runMacro(target)
                    ? ActionResult.ok("Ran macro '" + target + "'.")
                    : ActionResult.error("Macro '" + target + "' not found or failed.");
            case RUN_SCRIPT -> bridge.runScript(target, buildScriptContext(event));
            case SEND_CLIENT_COMMAND -> bridge.sendClientCommand(target)
                    ? ActionResult.ok("Sent client command '" + target + "'.")
                    : ActionResult.error("Failed to send client command '" + target + "'.");
            case TOGGLE_MODULE -> {
                Boolean state = parseState(argument, parameters);
                boolean changed = bridge.toggleModule(target, state);
                String suffix = state == null ? "toggle" : (state ? "enable" : "disable");
                yield changed
                        ? ActionResult.ok("Module '" + target + "' " + suffix + " dispatched.")
                        : ActionResult.error("Module '" + target + "' was not found.");
            }
            case WAIT_TICKS -> ActionResult.ok("Wait " + target + " tick(s).");
            case SET_VARIABLE -> {
                String done = me.m0dii.modules.variables.UserVariables.apply(target, argument);
                yield done != null ? ActionResult.ok("Variable " + done + ".")
                        : ActionResult.error("'" + target + "' is not a valid variable name (letters, digits, _ . -).");
            }
            case PLAY_SOUND -> {
                String[] parts = argument.isBlank() ? new String[0] : argument.trim().split("\s+");
                float volume = 1.0F;
                float pitch = 1.0F;
                try {
                    if (parts.length > 0) {
                        volume = Float.parseFloat(parts[0]);
                    }
                    if (parts.length > 1) {
                        pitch = Float.parseFloat(parts[1]);
                    }
                } catch (NumberFormatException ignored) {
                    // keep the defaults
                }
                yield bridge.playSound(target, volume, pitch) ? ActionResult.ok("Played sound '" + target + "'.")
                        : ActionResult.error("Sound '" + target + "' was not found.");
            }
            case SHOW_TITLE -> bridge.showTitle(target, argument) ? ActionResult.ok("Showed title.")
                    : ActionResult.error("Could not show the title (not in a world?).");
            case RUN_RULE -> {
                String problem = bridge.runRule(target, event);
                yield problem == null ? ActionResult.ok("Ran rule '" + target + "'.") : ActionResult.error(problem);
            }
            case WEBHOOK -> {
                String problem = bridge.sendWebhook(target, argument, parameters.getOrDefault("username", ""));
                yield problem == null ? ActionResult.ok("Webhook queued.") : ActionResult.error(problem);
            }
            case LOG_FILE -> bridge.appendLog(target, argument) ? ActionResult.ok("Logged to '" + target + "'.")
                    : ActionResult.error("Could not write the log file '" + target + "'.");
            case SHOW_MESSAGE -> {
                String options = (argument + " " + parameters.getOrDefault("options", "")).toLowerCase(Locale.ROOT);
                yield bridge.showMessage(target, options.contains("actionbar"), options.contains("ping"))
                        ? ActionResult.ok("Showed message.")
                        : ActionResult.error("Could not show message (not in a world?).");
            }
        };
    }

    protected Map<String, Object> buildScriptContext(@NotNull AutomationEvent event) {
        Map<String, Object> context = new LinkedHashMap<>();
        try {
            // Same bindings as every other script entry point (server, options, ...).
            context.putAll(me.m0dii.modules.scripting.ScriptEnvironment.defaultContext());
        } catch (RuntimeException ignored) {
            // no client available (tests); fall through to the bridge values
        }
        context.put("event", event);
        context.put("client", bridge.client());
        context.put("player", bridge.player());
        context.put("world", bridge.world());
        context.put("source", bridge.player());
        return context;
    }

    private String expandActionText(@Nullable String raw, @NotNull AutomationEvent event) {
        String input = raw == null ? "" : raw;
        if (input.isEmpty()) {
            return "";
        }
        return expandPlaceholders(input, event);
    }

    /** One pass over the rule's own text: values such as a chat message are never expanded again. */
    private String expandPlaceholders(@NotNull String input, @NotNull AutomationEvent event) {
        Minecraft client = bridge.client();
        Matcher matcher = PLACEHOLDER.matcher(input);
        StringBuilder builder = new StringBuilder();
        while (matcher.find()) {
            String token = matcher.group(1).trim();
            String replacement = resolveAutomationPlaceholder(token, event);
            if (replacement == null) {
                replacement = token.startsWith("event.") && client != null ? ""
                        : MacroPlaceholders.expandForCommand(client, matcher.group());
            }
            matcher.appendReplacement(builder, Matcher.quoteReplacement(replacement));
        }
        matcher.appendTail(builder);
        return builder.toString();
    }

    private @Nullable String resolveAutomationPlaceholder(@Nullable String token, @NotNull AutomationEvent event) {
        if (token == null || token.isBlank()) {
            return null;
        }
        String normalized = token.trim();
        if (normalized.startsWith("event.")) {
            return stringify(event.attribute(normalized.substring("event.".length())));
        }
        if (normalized.startsWith("client.")) {
            return stringify(clientValue(normalized.substring("client.".length())));
        }
        if (normalized.startsWith("player.")) {
            return stringify(playerValue(normalized.substring("player.".length())));
        }
        if (normalized.startsWith("world.")) {
            return stringify(worldValue(normalized.substring("world.".length())));
        }
        return null;
    }

    private @Nullable Object clientValue(@NotNull String key) {
        Minecraft client = bridge.client();
        if (client == null) {
            return null;
        }
        return switch (key) {
            case "connected" -> bridge.player() != null && bridge.world() != null;
            case "screen" -> client.gui.screen() == null ? "" : client.gui.screen().getClass().getSimpleName();
            case "screenPresent" -> client.gui.screen() != null;
            case "paused" -> client.isPaused();
            case "worldLoaded" -> bridge.world() != null;
            case "playerLoaded" -> bridge.player() != null;
            default -> null;
        };
    }

    private @Nullable Object playerValue(@NotNull String key) {
        LocalPlayer player = bridge.player();
        ClientLevel world = bridge.world();
        if (player == null) {
            return null;
        }
        return switch (key) {
            case "name" -> player.getName().getString();
            case "x" -> player.getX();
            case "y" -> player.getY();
            case "z" -> player.getZ();
            case "health" -> player.getHealth();
            case "maxHealth" -> player.getMaxHealth();
            case "food" -> player.getFoodData().getFoodLevel();
            case "sneaking" -> player.isShiftKeyDown();
            case "sprinting" -> player.isSprinting();
            case "dimension" -> world == null ? "" : world.dimension().identifier().toString();
            case "hotbarSlot" -> player.getInventory().getSelectedSlot();
            case "mainHandItemId" -> player.getMainHandItem().isEmpty() ? "" : net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(player.getMainHandItem().getItem()).toString();
            case "mainHandItemName" -> player.getMainHandItem().isEmpty() ? "" : player.getMainHandItem().getHoverName().getString();
            default -> null;
        };
    }

    private @Nullable Object worldValue(@NotNull String key) {
        ClientLevel world = bridge.world();
        if (world == null) {
            return null;
        }
        return switch (key) {
            case "dimension" -> world.dimension().identifier().toString();
            case "time" -> world.getGameTime();
            case "raining" -> world.isRaining();
            case "thundering" -> world.isThundering();
            default -> null;
        };
    }

    private Map<String, String> expandParameters(@Nullable Map<String, String> parameters, @NotNull AutomationEvent event) {
        if (parameters == null || parameters.isEmpty()) {
            return Map.of();
        }
        Map<String, String> expanded = new LinkedHashMap<>();
        parameters.forEach((key, value) -> expanded.put(key, expandActionText(value, event)));
        return expanded;
    }

    private static @Nullable Boolean parseState(@Nullable String argument, @NotNull Map<String, String> parameters) {
        if (!parameters.isEmpty()) {
            String state = parameters.get("state");
            if (state != null && !state.isBlank()) {
                return parseBoolean(state);
            }
        }
        if (argument != null && !argument.isBlank()) {
            return parseBoolean(argument);
        }
        return null;
    }

    private static String stringify(@Nullable Object value) {
        return value == null ? null : String.valueOf(value);
    }

    private static @Nullable Boolean parseBoolean(String raw) {
        String normalized = raw.trim().toLowerCase(Locale.ROOT);
        return switch (normalized) {
            case "true", "on", "enable", "enabled", "1" -> true;
            case "false", "off", "disable", "disabled", "0" -> false;
            default -> null;
        };
    }
}
