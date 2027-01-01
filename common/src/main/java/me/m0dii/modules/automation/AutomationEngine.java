package me.m0dii.modules.automation;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.*;

public final class AutomationEngine implements EventBus.Listener {
    public interface ContextSnapshotProvider {
        @NotNull Map<String, Object> snapshot(@NotNull AutomationRule.ConditionSource source, @NotNull AutomationEvent event);

        default @Nullable Object resolve(@NotNull AutomationRule.ConditionSource source,
                                         @NotNull String field,
                                         @NotNull AutomationEvent event) {
            return AutomationEngine.resolvePath(snapshot(source, event), field);
        }
    }

    public record RuleRuntimeSnapshot(@Nullable ExecutionRecord lastExecution,
                                      boolean pendingDebounce,
                                      long pendingDebounceDueAtMs) {
    }

    public record ExecutionRecord(boolean success,
                                  String message,
                                  long timestampMs,
                                  String eventSummary,
                                  long durationMs) {
    }

    public record LogEntry(long timestampMs, @Nullable String ruleId, String level, String message) {
    }

    private record PendingExecution(String ruleId, AutomationEvent event, long dueAtMs) {
    }

    private static final Comparator<AutomationRule> RULE_ORDER = Comparator
            .comparingInt((AutomationRule rule) -> rule.priority)
            .reversed()
            .thenComparing(rule -> rule.id == null ? "" : rule.id);

    private static final int DIAGNOSTIC_LIMIT = 200;
    private static final DateTimeFormatter TIME_FORMAT = DateTimeFormatter.ofPattern("HH:mm:ss")
            .withZone(ZoneId.systemDefault());

    private final EventBus eventBus;
    private final ActionExecutor actionExecutor;
    private final ContextSnapshotProvider contextSnapshotProvider;

    private DataHandler.AutomationConfig config = new DataHandler.AutomationConfig();
    private List<AutomationRule> rules = new ArrayList<>();
    private final Map<String, RuleState> stateByRule = new HashMap<>();
    private final Map<String, PendingExecution> pendingDebounce = new HashMap<>();
    private final Deque<Long> globalExecutionTimes = new ArrayDeque<>();
    private final Deque<LogEntry> diagnostics = new ArrayDeque<>();
    private final Set<String> executingRuleIds = new HashSet<>();

    private static final int HISTORY_LIMIT = 50;
    private int runRuleDepth;

    /** The last runs of a rule, newest first (at most 50), for the history view. */
    public synchronized @NotNull List<ExecutionRecord> history(@NotNull String ruleId) {
        RuleState state = stateByRule.get(ruleId);
        return state == null ? List.of() : List.copyOf(state.history);
    }

    /**
     * Runs another rule's actions now, skipping its event, filters and limits. Returns null when it ran, otherwise
     * why it did not. Chains of rules calling each other stop after three levels.
     */
    public @Nullable String runRuleNow(@NotNull String ruleId, @NotNull AutomationEvent event) {
        AutomationRule rule = lookupRule(ruleId.trim());
        if (rule == null) {
            return "Rule '" + ruleId + "' was not found.";
        }
        synchronized (this) {
            if (runRuleDepth >= 3 || executingRuleIds.contains(rule.id)) {
                return "Rule '" + ruleId + "' is already running (rules calling each other are limited).";
            }
            runRuleDepth++;
        }
        try {
            ActionExecutor.ActionResult result = actionExecutor.execute(rule, event);
            return result.success() ? null : result.message();
        } finally {
            synchronized (this) {
                runRuleDepth--;
            }
        }
    }

    public AutomationEngine(@NotNull EventBus eventBus,
                            @NotNull ActionExecutor actionExecutor,
                            @NotNull ContextSnapshotProvider contextSnapshotProvider) {
        this.eventBus = Objects.requireNonNull(eventBus);
        this.actionExecutor = Objects.requireNonNull(actionExecutor);
        this.contextSnapshotProvider = Objects.requireNonNull(contextSnapshotProvider);
        this.actionExecutor.setGuardEvaluator(this::evaluateGuard);
        this.actionExecutor.setRuleActive(ruleId -> {
            AutomationRule rule = lookupRule(ruleId);
            return rule != null && rule.enabled;
        });
    }

    /** Whether {@code conditions} hold right now; used by actions that carry an "only if" guard. */
    public boolean evaluateGuard(@NotNull List<AutomationRule.Condition> conditions,
                                 @Nullable AutomationRule.GroupMode mode,
                                 @NotNull AutomationEvent event) {
        try {
            return evalGroup(mode, conditions, event, new MatchContext("guard"), null, 0);
        } catch (RuntimeException e) {
            return false;
        }
    }

    public void start() {
        DataHandler.load();
        setConfig(DataHandler.getConfigCopy(), false);
        eventBus.register(this);
    }

    public void stop() {
        eventBus.unregister(this);
    }

    public synchronized void reload() {
        DataHandler.load();
        setConfig(DataHandler.getConfigCopy(), false);
    }

    public synchronized void save() {
        DataHandler.AutomationConfig snapshot = DataHandler.getConfigCopy();
        snapshot.rules = copyRules(rules);
        snapshot.globalRateLimit = config.globalRateLimit;
        snapshot.loopPreventionBurstCount = config.loopPreventionBurstCount;
        snapshot.loopPreventionWindowMs = config.loopPreventionWindowMs;
        DataHandler.setConfig(snapshot);
        setConfig(snapshot, false);
    }

    public synchronized void setRules(@NotNull Collection<AutomationRule> nextRules) {
        DataHandler.AutomationConfig snapshot = DataHandler.getConfigCopy();
        snapshot.rules = copyRules(nextRules);
        DataHandler.setConfig(snapshot);
        setConfig(snapshot, false);
    }

    public synchronized void setRulesInMemory(@NotNull Collection<AutomationRule> nextRules) {
        this.rules = copyRules(nextRules);
        this.rules.sort(RULE_ORDER);
        this.stateByRule.keySet().retainAll(ruleIds(this.rules));
        this.pendingDebounce.keySet().retainAll(ruleIds(this.rules));
    }

    public synchronized void configureInMemory(int globalMaxExecutions,
                                               long globalWindowMs,
                                               int loopBurstCount,
                                               long loopWindowMs) {
        DataHandler.GlobalRateLimit limit = new DataHandler.GlobalRateLimit();
        limit.maxExecutions = Math.max(1, globalMaxExecutions);
        limit.windowMs = Math.max(250L, globalWindowMs);
        config.globalRateLimit = limit;
        config.loopPreventionBurstCount = Math.max(1, loopBurstCount);
        config.loopPreventionWindowMs = Math.max(250L, loopWindowMs);
    }

    public synchronized void upsertRule(@NotNull AutomationRule rule) {
        List<AutomationRule> nextRules = copyRules(rules);
        boolean replaced = false;
        for (int i = 0; i < nextRules.size(); i++) {
            if (Objects.equals(nextRules.get(i).id, rule.id)) {
                nextRules.set(i, rule.copy());
                replaced = true;
                break;
            }
        }
        if (!replaced) {
            nextRules.add(rule.copy());
        }
        setRules(nextRules);
    }

    public synchronized boolean removeRule(@NotNull String ruleId) {
        List<AutomationRule> nextRules = copyRules(rules);
        boolean removed = nextRules.removeIf(rule -> Objects.equals(rule.id, ruleId));
        if (removed) {
            setRules(nextRules);
            stateByRule.remove(ruleId);
            pendingDebounce.remove(ruleId);
        }
        return removed;
    }

    public synchronized @Nullable AutomationRule findRule(String ruleId) {
        for (AutomationRule rule : rules) {
            if (Objects.equals(rule.id, ruleId)) {
                return rule.copy();
            }
        }
        return null;
    }

    public synchronized List<AutomationRule> getRules() {
        return copyRules(rules);
    }

    public synchronized RuleRuntimeSnapshot getRuntimeSnapshot(String ruleId) {
        RuleState state = stateByRule.computeIfAbsent(ruleId, ignored -> new RuleState());
        PendingExecution pending = pendingDebounce.get(ruleId);
        return new RuleRuntimeSnapshot(state.lastExecution, pending != null, pending == null ? 0L : pending.dueAtMs);
    }

    public synchronized List<LogEntry> getDiagnostics(int limit) {
        int max = Math.max(1, limit);
        List<LogEntry> entries = new ArrayList<>();
        int skipped = Math.max(0, diagnostics.size() - max);
        int index = 0;
        for (LogEntry entry : diagnostics) {
            if (index++ < skipped) {
                continue;
            }
            entries.add(entry);
        }
        return entries;
    }

    @Override
    public synchronized void onAutomationEvent(@NotNull AutomationEvent event) {
        flushDebounced(event.timestampMs());

        List<AutomationRule> activeRules = matchingRulesFor(event.type());
        for (AutomationRule rule : activeRules) {
            AutomationEvent ruleEvent;
            try {
                MatchContext match = new MatchContext(rule.id);
                if (!matchesEventFilters(rule, event, match)) {
                    continue;
                }
                if (!matchesConditions(rule, event, match)) {
                    continue;
                }
                ruleEvent = match.captures.isEmpty() ? event : event.withExtraAttributes(match.captures);
            } catch (RuntimeException e) {
                // Never let a broken rule escape into the caller (chat handling, ticks, ...).
                log(rule.id, "ERROR", "Rule evaluation failed: " + e);
                continue;
            }
            if (rule.debounceMs > 0L) {
                pendingDebounce.put(rule.id, new PendingExecution(rule.id, ruleEvent, event.timestampMs() + rule.debounceMs));
                log(rule.id, "DEBUG", "Debounced until " + formatTime(event.timestampMs() + rule.debounceMs));
                continue;
            }
            executeRule(rule, ruleEvent);
        }

        if (event.type() == AutomationEventType.TICK_INTERVAL) {
            flushDebounced(event.timestampMs());
        }
    }

    /**
     * Dry run: explains how {@code rule} would treat {@code event}, step by step, without executing anything.
     * Cooldowns and rate limits are reported but not applied.
     */
    public synchronized List<String> explain(@NotNull AutomationRule rule, @NotNull AutomationEvent event) {
        List<String> lines = new ArrayList<>();
        lines.add("Rule '" + rule.displayName() + "' (" + rule.id + ")" + (rule.enabled ? "" : " — DISABLED, would not run"));
        lines.add("Event: " + event.summary());
        if (rule.eventType != event.type()) {
            lines.add("✘ Rule listens for " + rule.eventType + ", not " + event.type());
            return lines;
        }

        MatchContext match = new MatchContext(rule.id);
        boolean passed = true;
        if (rule.eventType == AutomationEventType.AT_TIME && !scheduleMatches(rule, event)) {
            lines.add("✘ schedule '" + rule.schedule + "' does not fire at this moment");
            passed = false;
        }
        if (rule.eventFilters != null && !rule.eventFilters.isEmpty()) {
            boolean ok = evalFilterGroup(rule.filterMode, rule.eventFilters, event, match, lines, 0);
            passed &= ok;
        }
        if (rule.conditions != null && !rule.conditions.isEmpty()) {
            boolean ok = evalGroup(rule.conditionMode, rule.conditions, event, match, lines, 0);
            passed &= ok;
        }
        if (!match.captures.isEmpty()) {
            lines.add("Regex groups: " + match.captures);
        }
        if (!passed) {
            lines.add("Result: would NOT run.");
            return lines;
        }

        AutomationEvent ruleEvent = match.captures.isEmpty() ? event : event.withExtraAttributes(match.captures);
        lines.add("Result: would run" + (rule.debounceMs > 0 ? " after " + rule.debounceMs + " ms debounce" : "") + ":");
        if (rule.actions == null || rule.actions.isEmpty()) {
            lines.add("  (no actions)");
        } else {
            for (AutomationRule.Action action : rule.actions) {
                if (action == null) {
                    continue;
                }
                String preview;
                try {
                    preview = actionExecutor.preview(action, ruleEvent).describe();
                } catch (RuntimeException e) {
                    preview = action.summary() + " (preview failed: " + e.getMessage() + ")";
                }
                lines.add("  " + (action.enabled ? "• " : "◦ (disabled) ") + preview);
            }
        }
        RuleState state = stateByRule.get(rule.id);
        if (rule.cooldownMs > 0 && state != null && state.lastExecution != null
                && event.timestampMs() - state.lastExecution.timestampMs() < rule.cooldownMs) {
            lines.add("Note: the rule is in its cooldown right now, so a real event would be skipped.");
        }
        return lines;
    }

    private static String shorten(Object value) {
        String text = String.valueOf(value);
        return text.length() > 80 ? text.substring(0, 80) + "…" : text;
    }

    private void setConfig(DataHandler.AutomationConfig nextConfig, boolean persist) {
        this.config = nextConfig;
        this.rules = copyRules(nextConfig.rules);
        this.rules.sort(RULE_ORDER);
        this.stateByRule.keySet().retainAll(ruleIds(this.rules));
        this.pendingDebounce.keySet().retainAll(ruleIds(this.rules));
        if (persist) {
            save();
        }
    }

    private Set<String> ruleIds(List<AutomationRule> rules) {
        Set<String> ids = new HashSet<>();
        for (AutomationRule rule : rules) {
            ids.add(rule.id);
        }
        return ids;
    }

    /** True when some enabled rule listens for {@code type}; lets hot paths skip building events nobody wants. */
    private static final java.util.Map<AutomationEventType, java.util.concurrent.atomic.AtomicInteger> WATCHED = new java.util.concurrent.ConcurrentHashMap<>();

    /** Makes the engine produce {@code type} events even without a rule, for script hooks that listen to them. */
    public static void watch(AutomationEventType type) {
        WATCHED.computeIfAbsent(type, t -> new java.util.concurrent.atomic.AtomicInteger()).incrementAndGet();
    }

    public static void unwatch(AutomationEventType type) {
        java.util.concurrent.atomic.AtomicInteger count = WATCHED.get(type);
        if (count != null) {
            count.updateAndGet(v -> Math.max(0, v - 1));
        }
    }

    public synchronized boolean hasEnabledRules(AutomationEventType type) {
        java.util.concurrent.atomic.AtomicInteger watched = WATCHED.get(type);
        if (watched != null && watched.get() > 0) {
            return true;
        }
        for (AutomationRule rule : rules) {
            if (rule.enabled && rule.eventType == type) {
                return true;
            }
        }
        return !pendingDebounce.isEmpty();
    }

    private List<AutomationRule> matchingRulesFor(AutomationEventType type) {
        List<AutomationRule> matches = new ArrayList<>();
        for (AutomationRule rule : rules) {
            if (!rule.enabled || rule.eventType != type) {
                continue;
            }
            matches.add(rule);
        }
        matches.sort(RULE_ORDER);
        return matches;
    }

    private void flushDebounced(long nowMs) {
        if (pendingDebounce.isEmpty()) {
            return;
        }

        List<PendingExecution> due = pendingDebounce.values().stream()
                .filter(entry -> entry.dueAtMs <= nowMs)
                .sorted((left, right) -> {
                    AutomationRule leftRule = lookupRule(left.ruleId);
                    AutomationRule rightRule = lookupRule(right.ruleId);
                    int leftPriority = leftRule == null ? 0 : leftRule.priority;
                    int rightPriority = rightRule == null ? 0 : rightRule.priority;
                    return Integer.compare(rightPriority, leftPriority);
                })
                .toList();

        for (PendingExecution pending : due) {
            // A rule run earlier in this loop can raise an event that already flushed this one.
            if (!pendingDebounce.remove(pending.ruleId, pending)) {
                continue;
            }
            AutomationRule rule = lookupRule(pending.ruleId);
            if (rule == null || !rule.enabled) {
                continue;
            }
            executeRule(rule, pending.event);
        }
    }

    private @Nullable AutomationRule lookupRule(String ruleId) {
        for (AutomationRule rule : rules) {
            if (Objects.equals(rule.id, ruleId)) {
                return rule;
            }
        }
        return null;
    }

    /** Per-rule evaluation state: regex capture groups and which invalid patterns were already reported. */
    private static final class MatchContext {
        final String ruleId;
        final Map<String, Object> captures = new LinkedHashMap<>();

        MatchContext(String ruleId) {
            this.ruleId = ruleId;
        }
    }

    private boolean scheduleMatches(AutomationRule rule, AutomationEvent event) {
        if (Boolean.TRUE.equals(event.attribute("synthetic"))) {
            return true;
        }
        try {
            return AutomationCron.parse(rule.schedule).matches(event.timestampMs(), java.time.ZoneId.systemDefault());
        } catch (IllegalArgumentException e) {
            logOnce(rule.id, "Invalid schedule '" + rule.schedule + "': " + e.getMessage());
            return false;
        }
    }

    private boolean matchesEventFilters(AutomationRule rule, AutomationEvent event, MatchContext match) {
        if (rule.eventType == AutomationEventType.AT_TIME && !scheduleMatches(rule, event)) {
            return false;
        }
        if (rule.eventFilters == null || rule.eventFilters.isEmpty()) {
            return true;
        }
        return evalFilterGroup(rule.filterMode, rule.eventFilters, event, match, null, 0);
    }

    /** Same combining rules as {@link #evalGroup}, for event filters. */
    private boolean evalFilterGroup(@Nullable AutomationRule.GroupMode mode,
                                    List<AutomationRule.EventFilter> members,
                                    AutomationEvent event,
                                    MatchContext match,
                                    @Nullable List<String> lines,
                                    int depth) {
        AutomationRule.GroupMode m = mode == null ? AutomationRule.GroupMode.ALL : mode;
        int considered = 0;
        int trueCount = 0;
        boolean decided = false;
        for (AutomationRule.EventFilter member : members) {
            if (member == null || (!member.isGroup() && (member.field == null || member.field.isBlank()))) {
                continue;
            }
            if (decided && lines == null) {
                break;
            }
            considered++;
            boolean ok;
            if (member.isGroup()) {
                ok = evalFilterGroup(member.mode, member.children, event, match, lines, depth + 1);
            } else {
                try {
                    ok = matchesFilter(member, event, match);
                } catch (RuntimeException e) {
                    if (lines == null) {
                        throw e;
                    }
                    ok = false;
                }
                if (lines != null) {
                    lines.add("  ".repeat(depth) + (ok ? "✔ " : "✘ ") + "filter " + member.field + " " + member.operator + " '"
                            + member.value + "' (actual: " + shorten(event.attribute(member.field.trim())) + ")");
                }
            }
            if (ok) {
                trueCount++;
            }
            if (m == AutomationRule.GroupMode.ALL && !ok || m != AutomationRule.GroupMode.ALL && ok) {
                decided = true;
            }
        }
        if (considered == 0) {
            return true;
        }
        boolean result = switch (m) {
            case ALL -> trueCount == considered;
            case ANY -> trueCount > 0;
            case NONE -> trueCount == 0;
        };
        if (lines != null && depth > 0) {
            lines.add("  ".repeat(depth) + (result ? "✔ " : "✘ ") + "group " + m + " (" + trueCount + "/" + considered + " true)");
        }
        return result;
    }

    private boolean matchesFilter(AutomationRule.EventFilter filter, AutomationEvent event, MatchContext match) {
        if (filter == null || filter.field == null || filter.field.isBlank()) {
            return true;
        }

        String field = filter.field.trim();
        if (event.type() == AutomationEventType.TICK_INTERVAL
                && (field.equalsIgnoreCase("intervalTicks") || field.equalsIgnoreCase("everyTicks"))) {
            long everyTicks = parseLong(filter.value, 0L);
            if (everyTicks <= 0L) {
                return false;
            }
            return event.clientTick() > 0L && event.clientTick() % everyTicks == 0L;
        }

        Object actual = event.attribute(field);
        return compareValues(actual, filter.operator, filter.value, filter.ignoreCase, match);
    }

    private boolean matchesConditions(AutomationRule rule, AutomationEvent event, MatchContext match) {
        if (rule.conditions == null || rule.conditions.isEmpty()) {
            return true;
        }
        return evalGroup(rule.conditionMode, rule.conditions, event, match, null, 0);
    }

    /**
     * Combines {@code members} with {@code mode}. When {@code lines} is non-null (dry run) every member is evaluated
     * and explained; otherwise evaluation stops as soon as the result is known.
     */
    private boolean evalGroup(@Nullable AutomationRule.GroupMode mode,
                              List<AutomationRule.Condition> members,
                              AutomationEvent event,
                              MatchContext match,
                              @Nullable List<String> lines,
                              int depth) {
        AutomationRule.GroupMode m = mode == null ? AutomationRule.GroupMode.ALL : mode;
        String indent = "  ".repeat(depth);
        int considered = 0;
        int trueCount = 0;
        boolean decided = false;
        for (AutomationRule.Condition member : members) {
            if (member == null) {
                continue;
            }
            if (decided && lines == null) {
                break;
            }
            considered++;
            boolean ok = evalCondition(member, event, match, lines, depth);
            if (ok) {
                trueCount++;
            }
            if (m == AutomationRule.GroupMode.ALL && !ok || m != AutomationRule.GroupMode.ALL && ok) {
                decided = true;
            }
        }
        if (considered == 0) {
            return true;
        }
        boolean result = switch (m) {
            case ALL -> trueCount == considered;
            case ANY -> trueCount > 0;
            case NONE -> trueCount == 0;
        };
        if (lines != null && depth > 0) {
            lines.add(indent + (result ? "✔ " : "✘ ") + "group " + m + " (" + trueCount + "/" + considered + " true)");
        }
        return result;
    }

    private boolean evalCondition(AutomationRule.Condition condition,
                                  AutomationEvent event,
                                  MatchContext match,
                                  @Nullable List<String> lines,
                                  int depth) {
        if (condition.isGroup()) {
            return evalGroup(condition.mode, condition.children, event, match, lines, depth + 1);
        }
        AutomationRule.ConditionSource source = condition.source == null ? AutomationRule.ConditionSource.EVENT : condition.source;
        Object actual;
        boolean ok;
        try {
            actual = contextSnapshotProvider.resolve(source, safeField(condition.field), event);
            ok = compareValues(actual, condition.operator, condition.value, condition.ignoreCase, match);
        } catch (RuntimeException e) {
            if (lines == null) {
                throw e;
            }
            actual = "error: " + e.getMessage();
            ok = false;
        }
        if (lines != null) {
            lines.add("  ".repeat(depth) + (ok ? "✔ " : "✘ ") + "condition " + source + "." + condition.field + " "
                    + condition.operator + " '" + condition.value + "' (actual: " + shorten(actual) + ")");
        }
        return ok;
    }

    private boolean compareValues(@Nullable Object actual,
                                  @Nullable AutomationRule.Operator operator,
                                  @Nullable String expectedRaw,
                                  boolean ignoreCase,
                                  MatchContext match) {
        AutomationRule.Operator op = operator == null ? AutomationRule.Operator.EQUALS : operator;
        String expected = expectedRaw == null ? "" : expectedRaw;

        return switch (op) {
            case EXISTS -> actual != null;
            case NOT_EXISTS -> actual == null;
            case EQUALS -> compareString(actual, expected, ignoreCase) == 0;
            case NOT_EQUALS -> compareString(actual, expected, ignoreCase) != 0;
            case CONTAINS -> stringValue(actual, ignoreCase).contains(normalize(expected, ignoreCase));
            case STARTS_WITH -> stringValue(actual, ignoreCase).startsWith(normalize(expected, ignoreCase));
            case ENDS_WITH -> stringValue(actual, ignoreCase).endsWith(normalize(expected, ignoreCase));
            case REGEX -> matchRegex(actual, expected, ignoreCase, match);
            case GREATER_THAN -> compareNumbers(actual, expected) > 0;
            case GREATER_OR_EQUAL -> compareNumbers(actual, expected) >= 0;
            case LESS_THAN -> compareNumbers(actual, expected) < 0;
            case LESS_OR_EQUAL -> compareNumbers(actual, expected) <= 0;
            case IN_LIST -> {
                String actualString = stringValue(actual, ignoreCase);
                boolean found = false;
                for (String part : expected.split(",")) {
                    if (actualString.equals(normalize(part.trim(), ignoreCase))) {
                        found = true;
                        break;
                    }
                }
                yield found;
            }
        };
    }

    private boolean matchRegex(@Nullable Object actual, String expected, boolean ignoreCase, MatchContext match) {
        AutomationRegex.Result result = AutomationRegex.match(expected, stringValue(actual, false), ignoreCase);
        if (result.error() != null) {
            logOnce(match.ruleId, result.error());
        }
        if (result.matched()) {
            match.captures.putAll(result.groups());
        }
        return result.matched();
    }

    private final Set<String> reportedErrors = new HashSet<>();

    private void logOnce(@Nullable String ruleId, String message) {
        if (reportedErrors.size() < 500 && reportedErrors.add(ruleId + "|" + message)) {
            log(ruleId, "ERROR", message);
        }
    }

    private int compareString(@Nullable Object actual, String expected, boolean ignoreCase) {
        String actualString = stringValue(actual, ignoreCase);
        String normalizedExpected = normalize(expected, ignoreCase);
        return actualString.compareTo(normalizedExpected);
    }

    private String stringValue(@Nullable Object value, boolean ignoreCase) {
        if (value == null) {
            return "";
        }
        String text = String.valueOf(value);
        return normalize(text, ignoreCase);
    }

    private String normalize(String value, boolean ignoreCase) {
        if (value == null) {
            return "";
        }
        return ignoreCase ? value.toLowerCase(Locale.ROOT) : value;
    }

    private static String safeField(@Nullable String value) {
        return value == null ? "" : value.trim();
    }

    private int compareNumbers(@Nullable Object actual, String expected) {
        double actualValue = parseDouble(actual == null ? null : String.valueOf(actual), Double.NaN);
        double expectedValue = parseDouble(expected, Double.NaN);
        if (Double.isNaN(actualValue) || Double.isNaN(expectedValue)) {
            return Integer.MIN_VALUE;
        }
        return Double.compare(actualValue, expectedValue);
    }

    private void executeRule(AutomationRule rule, AutomationEvent event) {
        RuleState state = stateByRule.computeIfAbsent(rule.id, ignored -> new RuleState());
        long nowMs = event.timestampMs();
        if (executingRuleIds.contains(rule.id)) {
            log(rule.id, "WARN", "Skipped due to active execution guard.");
            return;
        }
        // A tick rule runs every tick by design: the loop guard (meant for rules that trigger themselves) and the
        // global rate limit would otherwise silently drop most of a 1-tick rule's runs.
        boolean tick = event.type() == AutomationEventType.TICK_INTERVAL;
        if (!tick && !passesLoopGuard(rule, state, nowMs)) {
            log(rule.id, "WARN", "Skipped by loop prevention.");
            return;
        }
        if (!passesCooldown(rule, state, event)) {
            log(rule.id, "DEBUG", "Skipped by cooldown.");
            return;
        }
        if (!passesRuleRateLimit(rule, state, nowMs)) {
            log(rule.id, "DEBUG", "Skipped by rule rate limit.");
            return;
        }
        if (!tick && !passesGlobalRateLimit(nowMs)) {
            log(rule.id, "WARN", "Skipped by global rate limit.");
            return;
        }

        long startedAt = System.currentTimeMillis();
        ActionExecutor.ActionResult result;
        executingRuleIds.add(rule.id);
        try {
            result = actionExecutor.execute(rule, event);
        } catch (Exception e) {
            result = ActionExecutor.ActionResult.error("Unexpected execution failure: " + e.getMessage());
        } finally {
            executingRuleIds.remove(rule.id);
        }

        markExecution(rule, state, event);
        long durationMs = Math.max(0L, System.currentTimeMillis() - startedAt);
        state.lastExecution = new ExecutionRecord(result.success(), result.message(), nowMs, event.summary(), durationMs);
        state.history.addFirst(state.lastExecution);
        while (state.history.size() > HISTORY_LIMIT) {
            state.history.removeLast();
        }
        log(rule.id, result.success() ? "INFO" : "ERROR", result.message());
    }

    private boolean passesCooldown(AutomationRule rule, RuleState state, AutomationEvent event) {
        long nowMs = event.timestampMs();
        if (event.type() == AutomationEventType.TICK_INTERVAL && rule.cooldownMs > 0L
                && state.lastExecutionTick != Long.MIN_VALUE) {
            // Tick rules count whole ticks; wall-clock jitter must not skip every other tick.
            long needed = Math.max(1L, Math.round(rule.cooldownMs / 50.0));
            return event.clientTick() - state.lastExecutionTick >= needed;
        }
        return rule.cooldownMs <= 0L
                || state.lastExecutionAtMs == Long.MIN_VALUE
                || nowMs - state.lastExecutionAtMs >= rule.cooldownMs;
    }

    private boolean passesRuleRateLimit(AutomationRule rule, RuleState state, long nowMs) {
        if (rule.rateLimitCount <= 0 || rule.rateLimitWindowMs <= 0L) {
            return true;
        }
        trimWindow(state.executionTimes, nowMs, rule.rateLimitWindowMs);
        return state.executionTimes.size() < rule.rateLimitCount;
    }

    /** Events the game produces by itself every tick; actions cannot loop back into them, so the loop guards skip them. */
    private static boolean isContinuous(AutomationEventType type) {
        return type == AutomationEventType.TICK_INTERVAL || type == AutomationEventType.PLAYER_MOVE;
    }

    private boolean passesGlobalRateLimit(long nowMs) {
        DataHandler.GlobalRateLimit limit = config.globalRateLimit == null ? new DataHandler.GlobalRateLimit() : config.globalRateLimit;
        trimWindow(globalExecutionTimes, nowMs, limit.windowMs);
        return globalExecutionTimes.size() < limit.maxExecutions;
    }

    private boolean passesLoopGuard(AutomationRule rule, RuleState state, long nowMs) {
        long loopWindowMs = Math.max(250L, config.loopPreventionWindowMs);
        int burstCount = Math.max(1, config.loopPreventionBurstCount);
        trimWindow(state.loopWindowExecutions, nowMs, loopWindowMs);
        return state.loopWindowExecutions.size() < burstCount;
    }

    /** How many times the rule ran since the game started. */
    public synchronized long fireCount(String ruleId) {
        RuleState state = stateByRule.get(ruleId);
        return state == null ? 0L : state.fireCount;
    }

    private void markExecution(AutomationRule rule, RuleState state, AutomationEvent event) {
        long nowMs = event.timestampMs();
        state.lastExecutionAtMs = nowMs;
        state.lastExecutionTick = event.clientTick();
        state.fireCount++;
        if (rule.rateLimitCount > 0 && rule.rateLimitWindowMs > 0L) {
            trimWindow(state.executionTimes, nowMs, rule.rateLimitWindowMs);
            state.executionTimes.addLast(nowMs);
        }
        if (!isContinuous(event.type())) {
            trimWindow(state.loopWindowExecutions, nowMs, Math.max(250L, config.loopPreventionWindowMs));
            state.loopWindowExecutions.addLast(nowMs);
        }

        DataHandler.GlobalRateLimit limit = config.globalRateLimit == null ? new DataHandler.GlobalRateLimit() : config.globalRateLimit;
        if (!isContinuous(event.type())) {
            trimWindow(globalExecutionTimes, nowMs, limit.windowMs);
            globalExecutionTimes.addLast(nowMs);
        }
    }

    private void trimWindow(Deque<Long> times, long nowMs, long windowMs) {
        long threshold = nowMs - Math.max(0L, windowMs);
        while (!times.isEmpty() && times.peekFirst() < threshold) {
            times.removeFirst();
        }
    }

    private void log(@Nullable String ruleId, String level, String message) {
        diagnostics.addLast(new LogEntry(System.currentTimeMillis(), ruleId, level, message));
        while (diagnostics.size() > DIAGNOSTIC_LIMIT) {
            diagnostics.removeFirst();
        }
    }

    private static List<AutomationRule> copyRules(Collection<AutomationRule> source) {
        List<AutomationRule> copy = new ArrayList<>();
        if (source == null) {
            return copy;
        }
        for (AutomationRule rule : source) {
            if (rule != null) {
                copy.add(rule.copy());
            }
        }
        copy.sort(RULE_ORDER);
        return copy;
    }

    private static @Nullable Object resolvePath(Map<String, Object> map, String path) {
        if (map == null || path == null || path.isBlank()) {
            return null;
        }
        if (map.containsKey(path)) {
            return map.get(path);
        }
        Object current = map;
        for (String part : path.split("\\.")) {
            if (!(current instanceof Map<?, ?> nested)) {
                return null;
            }
            current = nested.get(part);
            if (current == null) {
                return null;
            }
        }
        return current;
    }

    private static long parseLong(String raw, long fallback) {
        try {
            return Long.parseLong(raw == null ? "" : raw.trim());
        } catch (NumberFormatException ignored) {
            return fallback;
        }
    }

    private static double parseDouble(String raw, double fallback) {
        try {
            return Double.parseDouble(raw == null ? "" : raw.trim());
        } catch (NumberFormatException ignored) {
            return fallback;
        }
    }

    private static String formatTime(long timestampMs) {
        return TIME_FORMAT.format(Instant.ofEpochMilli(timestampMs));
    }

    private static final class RuleState {
        private long lastExecutionAtMs = Long.MIN_VALUE;
        private long lastExecutionTick = Long.MIN_VALUE;
        private final Deque<Long> executionTimes = new ArrayDeque<>();
        private final Deque<Long> loopWindowExecutions = new ArrayDeque<>();
        private final Deque<ExecutionRecord> history = new ArrayDeque<>();
        private ExecutionRecord lastExecution;
        private long fireCount;
    }
}
