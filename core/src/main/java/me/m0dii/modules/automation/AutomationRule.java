package me.m0dii.modules.automation;

import org.jetbrains.annotations.NotNull;

import java.util.*;

public final class AutomationRule {
    public String id = newId();
    public String name = "New Rule";
    public boolean enabled = true;
    public AutomationEventType eventType = AutomationEventType.TICK_INTERVAL;
    public List<EventFilter> eventFilters = new ArrayList<>();
    /** How the top-level {@link #eventFilters} combine. */
    public GroupMode filterMode = GroupMode.ALL;
    /** Cron-style schedule (5 fields, or 6 with leading seconds) used by {@link AutomationEventType#AT_TIME} rules. */
    public String schedule = "";
    public List<Condition> conditions = new ArrayList<>();
    /** How the top-level {@link #conditions} combine. Null (old files) means ALL. */
    public GroupMode conditionMode = GroupMode.ALL;
    public List<Action> actions = new ArrayList<>();
    public long cooldownMs = 0L;
    public long debounceMs = 0L;
    public int rateLimitCount = 0;
    public long rateLimitWindowMs = 0L;
    public int priority = 0;
    /** Optional folder name used to organise rules ("" = no folder). */
    public String group = "";

    public static String newId() {
        return "rule_" + UUID.randomUUID().toString().substring(0, 8);
    }

    public static AutomationRule createDefault() {
        AutomationRule rule = new AutomationRule();
        rule.actions.add(Action.command("/say automation rule fired"));
        return rule;
    }

    public AutomationRule copy() {
        AutomationRule copy = new AutomationRule();
        copy.id = id;
        copy.name = name;
        copy.enabled = enabled;
        copy.eventType = eventType;
        copy.cooldownMs = cooldownMs;
        copy.debounceMs = debounceMs;
        copy.rateLimitCount = rateLimitCount;
        copy.rateLimitWindowMs = rateLimitWindowMs;
        copy.priority = priority;
        copy.group = group;
        copy.conditionMode = conditionMode;
        copy.filterMode = filterMode;
        copy.schedule = schedule;
        copy.eventFilters = eventFilters == null ? new ArrayList<>() : eventFilters.stream().filter(Objects::nonNull).map(EventFilter::copy).collect(ArrayList::new, ArrayList::add, ArrayList::addAll);
        copy.conditions = conditions == null ? new ArrayList<>() : conditions.stream().map(Condition::copy).collect(ArrayList::new, ArrayList::add, ArrayList::addAll);
        copy.actions = actions == null ? new ArrayList<>() : actions.stream().map(Action::copy).collect(ArrayList::new, ArrayList::add, ArrayList::addAll);
        return copy;
    }

    public String displayName() {
        return (name == null || name.isBlank()) ? id : name;
    }

    public enum Operator {
        EQUALS,
        NOT_EQUALS,
        CONTAINS,
        STARTS_WITH,
        ENDS_WITH,
        REGEX,
        GREATER_THAN,
        GREATER_OR_EQUAL,
        LESS_THAN,
        LESS_OR_EQUAL,
        EXISTS,
        NOT_EXISTS,
        IN_LIST
    }

    /** How the members of a condition list or group combine. */
    public enum GroupMode {
        /** Every member must be true (AND). */
        ALL,
        /** At least one member must be true (OR). */
        ANY,
        /** No member may be true (NOT / NOR). */
        NONE
    }

    public enum ConditionSource {
        EVENT,
        CLIENT,
        PLAYER,
        WORLD,
        PLACEHOLDER
    }

    /** A filter on the event's own fields, or (when {@link #children} is non-null) a group of filters. */
    public static final class EventFilter {
        public GroupMode mode = GroupMode.ALL;
        public List<EventFilter> children = null;
        public String field = "";
        public Operator operator = Operator.EQUALS;
        public String value = "";
        public boolean ignoreCase = true;

        public boolean isGroup() {
            return children != null;
        }

        public static EventFilter group(@NotNull GroupMode mode) {
            EventFilter group = new EventFilter();
            group.mode = mode;
            group.children = new ArrayList<>();
            return group;
        }

        public EventFilter copy() {
            EventFilter copy = new EventFilter();
            copy.mode = mode;
            if (children != null) {
                copy.children = new ArrayList<>();
                for (EventFilter child : children) {
                    if (child != null) {
                        copy.children.add(child.copy());
                    }
                }
            }
            copy.field = field;
            copy.operator = operator;
            copy.value = value;
            copy.ignoreCase = ignoreCase;
            return copy;
        }

        public static EventFilter regex(@NotNull String field, @NotNull String pattern) {
            EventFilter filter = new EventFilter();
            filter.field = field;
            filter.operator = Operator.REGEX;
            filter.value = pattern;
            return filter;
        }
    }

    /**
     * A leaf test (source/field/operator/value) or, when {@link #children} is non-null, a group that combines
     * its children with {@link #mode}. Groups nest, so ((a AND b) OR c) is a root ANY holding an ALL group and c.
     */
    public static final class Condition {
        public GroupMode mode = GroupMode.ALL;
        public List<Condition> children = null;
        public ConditionSource source = ConditionSource.EVENT;
        public String field = "";
        public Operator operator = Operator.EQUALS;
        public String value = "";
        public boolean ignoreCase = true;

        public boolean isGroup() {
            return children != null;
        }

        public static Condition group(@NotNull GroupMode mode) {
            Condition group = new Condition();
            group.mode = mode;
            group.children = new ArrayList<>();
            return group;
        }

        public Condition copy() {
            Condition copy = new Condition();
            copy.mode = mode;
            if (children != null) {
                copy.children = new ArrayList<>();
                for (Condition child : children) {
                    if (child != null) {
                        copy.children.add(child.copy());
                    }
                }
            }
            copy.source = source;
            copy.field = field;
            copy.operator = operator;
            copy.value = value;
            copy.ignoreCase = ignoreCase;
            return copy;
        }
    }

    public static final class Action {
        public AutomationActionType type = AutomationActionType.SEND_CLIENT_COMMAND;
        public String target = "";
        public String argument = "";
        public boolean enabled = true;
        /** Optional guard: the action only runs when these conditions hold (combined with {@link #onlyIfMode}). */
        public List<Condition> onlyIf = null;
        public GroupMode onlyIfMode = GroupMode.ALL;
        public Map<String, String> parameters = new LinkedHashMap<>();

        public Action copy() {
            Action copy = new Action();
            copy.type = type;
            copy.target = target;
            copy.argument = argument;
            copy.enabled = enabled;
            copy.onlyIfMode = onlyIfMode;
            if (onlyIf != null) {
                copy.onlyIf = new ArrayList<>();
                for (Condition c : onlyIf) {
                    if (c != null) {
                        copy.onlyIf.add(c.copy());
                    }
                }
            }
            copy.parameters = parameters == null ? new LinkedHashMap<>() : new LinkedHashMap<>(parameters);
            return copy;
        }

        public static Action command(@NotNull String command) {
            Action action = new Action();
            action.type = AutomationActionType.SEND_CLIENT_COMMAND;
            action.target = command;
            return action;
        }

        public static Action macro(@NotNull String macroId) {
            Action action = new Action();
            action.type = AutomationActionType.RUN_MACRO;
            action.target = macroId;
            return action;
        }

        public static Action script(@NotNull String file) {
            Action action = new Action();
            action.type = AutomationActionType.RUN_SCRIPT;
            action.target = file;
            return action;
        }

        /** Local message; {@code argument} may contain "actionbar" and/or "ping". */
        public static Action message(@NotNull String text, @NotNull String options) {
            Action action = new Action();
            action.type = AutomationActionType.SHOW_MESSAGE;
            action.target = text;
            action.argument = options;
            return action;
        }

        public static Action toggleModule(@NotNull String moduleId) {
            Action action = new Action();
            action.type = AutomationActionType.TOGGLE_MODULE;
            action.target = moduleId;
            return action;
        }

        public String summary() {
            String base = (type == null ? AutomationActionType.SEND_CLIENT_COMMAND : type).name() + ":" + (target == null ? "" : target.trim());
            if (argument == null || argument.isBlank()) {
                return base;
            }
            return base + " (" + argument.trim() + ")";
        }
    }

    public static Operator parseOperator(String raw, Operator fallback) {
        if (raw == null || raw.isBlank()) {
            return fallback;
        }
        try {
            return Operator.valueOf(raw.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ignored) {
            return fallback;
        }
    }
}
