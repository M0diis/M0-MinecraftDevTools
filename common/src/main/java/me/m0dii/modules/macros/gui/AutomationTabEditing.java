package me.m0dii.modules.macros.gui;

import net.minecraft.client.Minecraft;
import com.mojang.blaze3d.platform.InputConstants;
import me.m0dii.gui.local.UiForms;
import me.m0dii.gui.local.UiSelectionList;
import me.m0dii.gui.theme.Theme;
import me.m0dii.gui.theme.ThemedWidgets;
import me.m0dii.modules.automation.*;
import me.m0dii.modules.macros.gui.MacroWorkbenchAutomationModels.*;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

import static me.m0dii.modules.macros.gui.MacroWorkbenchAutomationSupport.*;

/** Split out of {@link MacroWorkbenchAutomationTab}. */
final class AutomationTabEditing {
    private final MacroWorkbenchAutomationTab owner;

    AutomationTabEditing(MacroWorkbenchAutomationTab owner) {
        this.owner = owner;
    }

    private List<String> lastRuleRows = List.of();
    private int ruleRowRefreshCountdown = 0;

    void createRule() {
        owner.narrowShowDetail = true;
        AutomationRule rule = new AutomationRule();
        rule.id = AutomationRule.newId();
        rule.name = "New Rule";
        rule.enabled = true;
        rule.eventType = AutomationEventType.TICK_INTERVAL;
        rule.priority = 0;
        rule.cooldownMs = 0L;
        rule.debounceMs = 0L;
        rule.rateLimitCount = 0;
        rule.rateLimitWindowMs = 0L;
        rule.eventFilters = new ArrayList<>();
        rule.eventFilters.add(defaultFilterFor(rule.eventType));
        rule.conditions = new ArrayList<>();
        rule.actions = new ArrayList<>();
        rule.actions.add(defaultActionFor(rule.eventType));
        owner.rules.add(rule);
        owner.rules.sort((left, right) -> Integer.compare(right.priority, left.priority));
        owner.selectedRuleId = rule.id;
        owner.selectedFilterIndex = 0;
        owner.selectedConditionIndex = -1;
        owner.selectedActionIndex = 0;
        owner.markDirty();
        refreshRuleRows();
        syncAllFields();
        owner.status("Created rule '" + rule.id + "'.", 0xFF70D070);
    }

    void createRuleFromTemplate(AutomationTemplates.Template template) {
        owner.narrowShowDetail = true;
        net.minecraft.client.player.LocalPlayer player = net.minecraft.client.Minecraft.getInstance().player;
        String name = player == null ? null : player.getGameProfile().name();
        AutomationRule rule = AutomationTemplates.create(template, new AutomationTemplates.Context(name), owner.rules);
        owner.rules.add(rule);
        owner.rules.sort((left, right) -> Integer.compare(right.priority, left.priority));
        owner.selectedRuleId = rule.id;
        owner.selectedFilterIndex = 0;
        owner.selectedConditionIndex = -1;
        owner.selectedActionIndex = 0;
        owner.markDirty();
        refreshRuleRows();
        syncAllFields();
        owner.status("Added '" + template.title() + "'. Click Save Rules to keep it.", 0xFF70D070);
    }

    /** TICK_INTERVAL -> "Tick interval": enum names read badly on buttons. */
    static String pretty(Enum<?> value) {
        String text = value.name().toLowerCase(java.util.Locale.ROOT).replace('_', ' ');
        return Character.toUpperCase(text.charAt(0)) + text.substring(1);
    }

    /** Tick rules edit their cooldown as a number of ticks (stored as ms: 1 tick = 50 ms). */
    private static long cooldownShown(AutomationRule rule) {
        long ms = Math.max(0L, rule.cooldownMs);
        return rule.eventType == AutomationEventType.TICK_INTERVAL ? Math.round(ms / (double) MacroWorkbenchAutomationTab.TICK_MS) : ms;
    }

    /** One line per rule: on/off, name, event, and what the last run did. */
    private String ruleRow(AutomationRule rule) {
        StringBuilder row = new StringBuilder("[" + (rule.enabled ? "x" : " ") + "] " + displayRuleName(rule)
                + " -> " + pretty(rule.eventType));
        try {
            long fired = AutomationModule.INSTANCE.engine().fireCount(rule.id);
            AutomationEngine.ExecutionRecord last = AutomationModule.INSTANCE.engine().getRuntimeSnapshot(rule.id).lastExecution();
            if (fired > 0 && last != null) {
                row.append("  ").append(last.success() ? "ok" : "ERR").append(" x").append(fired);
            }
        } catch (RuntimeException ignored) {
            // engine not ready; show the plain row
        }
        return row.toString();
    }

    /** Keeps the status in the rule list live without rebuilding the list every frame. */
    void refreshRuleStatusRows() {
        if (--this.ruleRowRefreshCountdown > 0) {
            return;
        }
        this.ruleRowRefreshCountdown = 20;
        List<String> rows = new ArrayList<>();
        for (AutomationRule rule : owner.rules) {
            rows.add(ruleRow(rule));
        }
        if (!rows.equals(this.lastRuleRows)) {
            this.lastRuleRows = rows;
            owner.ruleList.setRows(rows);
            owner.ruleList.setSelectedIndex(owner.selectedRuleIndex());
        }
    }

    void duplicateRule() {
        owner.narrowShowDetail = true;
        AutomationRule rule = owner.selectedRule();
        if (rule == null) {
            return;
        }
        AutomationRule copy = rule.copy();
        copy.id = AutomationRule.newId();
        copy.name = (rule.name == null || rule.name.isBlank() ? "Rule" : rule.name) + " Copy";
        owner.rules.add(copy);
        owner.rules.sort((left, right) -> Integer.compare(right.priority, left.priority));
        owner.selectedRuleId = copy.id;
        owner.markDirty();
        refreshRuleRows();
        syncAllFields();
        owner.status("Duplicated rule.", 0xFF70D070);
    }

    void deleteRule() {
        AutomationRule rule = owner.selectedRule();
        if (rule == null) {
            return;
        }
        int removedIndex = owner.selectedRuleIndex();
        owner.rules.remove(removedIndex);
        if (owner.rules.isEmpty()) {
            owner.selectedRuleId = null;
        } else {
            owner.selectedRuleId = owner.rules.get(Math.clamp(removedIndex, 0, owner.rules.size() - 1)).id;
        }
        owner.selectedFilterIndex = 0;
        owner.selectedConditionIndex = 0;
        owner.selectedActionIndex = 0;
        owner.markDirty();
        refreshRuleRows();
        syncAllFields();
        owner.status("Deleted rule.", 0xFF70D070);
    }

    void cycleEventType() {
        AutomationRule rule = owner.selectedRule();
        if (rule == null) {
            return;
        }
        AutomationEventType[] values = AutomationEventType.values();
        AutomationEventType previousType = rule.eventType;
        int next = (rule.eventType.ordinal() + 1) % values.length;
        rule.eventType = values[next];
        if (shouldResetFilters(rule, previousType)) {
            rule.eventFilters = new ArrayList<>();
            rule.eventFilters.add(defaultFilterFor(rule.eventType));
            owner.selectedFilterIndex = 0;
        }
        if (shouldResetActions(rule, previousType)) {
            rule.actions = new ArrayList<>();
            rule.actions.add(defaultActionFor(rule.eventType));
            owner.selectedActionIndex = 0;
        }
        owner.normalizeEventBoundFields(rule);
        owner.markDirty();
        refreshRuleRows();
        syncAllFields();
        owner.status("Event type set to " + rule.eventType.name() + ".", 0xFF9FCFCF);
    }

    void toggleRuleEnabled() {
        AutomationRule rule = owner.selectedRule();
        if (rule == null) {
            return;
        }
        rule.enabled = !rule.enabled;
        owner.markDirty();
        refreshRuleRows();
        syncRuleHeader();
    }

    void addFilter() {
        AutomationRule rule = owner.selectedRule();
        if (rule == null) {
            return;
        }
        if (rule.eventFilters == null) {
            rule.eventFilters = new ArrayList<>();
        }
        rule.eventFilters.add(defaultFilterFor(rule.eventType));
        owner.selectedFilterIndex = rule.eventFilters.size() - 1;
        owner.markDirty();
        refreshFilterRows();
        syncFilterFields();
        owner.fieldPickerOpen = false;
        owner.filterPickerOpen = false;
    }

    void deleteFilter() {
        AutomationRule rule = owner.selectedRule();
        AutomationRule.EventFilter filter = owner.selectedFilter();
        if (rule == null || filter == null || rule.eventFilters == null) {
            return;
        }
        rule.eventFilters.remove(owner.selectedFilterIndex);
        owner.selectedFilterIndex = clampIndex(owner.selectedFilterIndex, rule.eventFilters.size());
        owner.markDirty();
        refreshFilterRows();
        syncFilterFields();
        if (rule.eventFilters.isEmpty()) {
            owner.fieldPickerOpen = false;
            owner.filterPickerOpen = false;
        }
    }

    void cycleFilterOperator() {
        AutomationRule.EventFilter filter = owner.selectedFilter();
        if (filter == null) {
            return;
        }
        filter.operator = nextEnum(filter.operator);
        owner.markDirty();
        refreshFilterRows();
        syncFilterFields();
    }

    void toggleFilterIgnoreCase() {
        AutomationRule.EventFilter filter = owner.selectedFilter();
        if (filter == null) {
            return;
        }
        filter.ignoreCase = !filter.ignoreCase;
        owner.markDirty();
        refreshFilterRows();
        syncFilterFields();
    }

    void addCondition() {
        AutomationRule rule = owner.selectedRule();
        if (rule == null) {
            return;
        }
        if (rule.conditions == null) {
            rule.conditions = new ArrayList<>();
        }
        AutomationRule.Condition condition = defaultConditionFor(rule.eventType);
        rule.conditions.add(condition);
        owner.selectedConditionIndex = rule.conditions.size() - 1;
        owner.markDirty();
        refreshConditionRows();
        syncConditionFields();
        owner.fieldPickerOpen = false;
        owner.conditionPickerOpen = false;
    }

    void deleteCondition() {
        AutomationRule rule = owner.selectedRule();
        AutomationRule.Condition condition = owner.selectedCondition();
        if (rule == null || condition == null || rule.conditions == null) {
            return;
        }
        rule.conditions.remove(owner.selectedConditionIndex);
        owner.selectedConditionIndex = clampIndex(owner.selectedConditionIndex, rule.conditions.size());
        owner.markDirty();
        refreshConditionRows();
        syncConditionFields();
        if (rule.conditions.isEmpty()) {
            owner.fieldPickerOpen = false;
            owner.conditionPickerOpen = false;
        }
    }

    void cycleConditionSource() {
        AutomationRule.Condition condition = owner.selectedCondition();
        if (condition == null) {
            return;
        }
        condition.source = nextEnum(condition.source);
        owner.ensureConditionField(condition);
        owner.markDirty();
        refreshConditionRows();
        syncConditionFields();
    }

    void cycleConditionOperator() {
        AutomationRule.Condition condition = owner.selectedCondition();
        if (condition == null) {
            return;
        }
        condition.operator = nextEnum(condition.operator);
        owner.markDirty();
        refreshConditionRows();
        syncConditionFields();
    }

    void togglePlaceholderConditionFieldMode() {
        AutomationRule.Condition condition = owner.selectedCondition();
        if (condition == null || condition.source != AutomationRule.ConditionSource.PLACEHOLDER) {
            return;
        }
        owner.placeholderConditionManualEntry = !owner.placeholderConditionManualEntry;
        owner.syncing = true;
        owner.conditionFieldManualField.setValue(normalizePlaceholderField(condition.field));
        owner.syncing = false;
        syncConditionFields();
    }

    void toggleConditionIgnoreCase() {
        AutomationRule.Condition condition = owner.selectedCondition();
        if (condition == null) {
            return;
        }
        condition.ignoreCase = !condition.ignoreCase;
        owner.markDirty();
        refreshConditionRows();
        syncConditionFields();
    }

    void addAction() {
        AutomationRule rule = owner.selectedRule();
        if (rule == null) {
            return;
        }
        if (rule.actions == null) {
            rule.actions = new ArrayList<>();
        }
        rule.actions.add(defaultActionFor(rule.eventType));
        owner.selectedActionIndex = rule.actions.size() - 1;
        owner.markDirty();
        refreshActionRows();
        syncActionFields();
    }

    void deleteAction() {
        AutomationRule rule = owner.selectedRule();
        AutomationRule.Action action = owner.selectedAction();
        if (rule == null || action == null || rule.actions == null) {
            return;
        }
        rule.actions.remove(owner.selectedActionIndex);
        owner.selectedActionIndex = clampIndex(owner.selectedActionIndex, rule.actions.size());
        owner.markDirty();
        refreshActionRows();
        syncActionFields();
    }

    void moveAction(int delta) {
        AutomationRule rule = owner.selectedRule();
        if (rule == null || rule.actions == null || owner.selectedActionIndex < 0 || owner.selectedActionIndex >= rule.actions.size()) {
            return;
        }
        int target = owner.selectedActionIndex + delta;
        if (target < 0 || target >= rule.actions.size()) {
            return;
        }
        AutomationRule.Action current = rule.actions.remove(owner.selectedActionIndex);
        rule.actions.add(target, current);
        owner.selectedActionIndex = target;
        owner.markDirty();
        refreshActionRows();
        syncActionFields();
    }

    void cycleActionType() {
        AutomationRule.Action action = owner.selectedAction();
        if (action == null) {
            return;
        }
        action.type = nextEnum(action.type);
        if (action.target == null || action.target.isBlank()) {
            action.target = defaultActionFor(owner.selectedRule() == null ? AutomationEventType.TICK_INTERVAL : owner.selectedRule().eventType).target;
        }
        owner.markDirty();
        refreshActionRows();
        syncActionFields();
    }

    void toggleActionEnabled() {
        AutomationRule.Action action = owner.selectedAction();
        if (action == null) {
            return;
        }
        action.enabled = !action.enabled;
        owner.markDirty();
        refreshActionRows();
        syncActionFields();
    }

    void testSelectedRule() {
        AutomationRule rule = owner.selectedRule();
        if (rule == null) {
            return;
        }
        owner.previewRules();
        switch (rule.eventType) {
            case TICK_INTERVAL -> AutomationModule.INSTANCE.fireTickTest();
            case PLAYER_MOVE -> AutomationModule.INSTANCE.firePlayerMoveTest();
            case WORLD_JOIN -> AutomationModule.INSTANCE.fireWorldJoinTest();
            case WORLD_LEAVE -> AutomationModule.INSTANCE.fireWorldLeaveTest();
            case DIMENSION_CHANGE -> AutomationModule.INSTANCE.fireDimensionChangeTest("minecraft:the_nether");
            case CHAT_RECEIVED_REGEX -> AutomationModule.INSTANCE.fireChatTest("automation test message");
            case SCREEN_CHANGED -> AutomationModule.INSTANCE.fireScreenChangeTest("InventoryScreen");
            case WEATHER_CHANGED -> AutomationModule.INSTANCE.fireWeatherChangeTest(false, true, false, false);
            case HOTBAR_SLOT_CHANGED -> AutomationModule.INSTANCE.fireHotbarSlotChangeTest(1);
            case HELD_ITEM_CHANGED -> AutomationModule.INSTANCE.fireHeldItemChangeTest("minecraft:diamond_sword");
            case PLAYER_LEVEL_CHANGED -> AutomationModule.INSTANCE.firePlayerLevelChangeTest(10, 11, 0.25F, 0.05F);
            case PLAYER_HEALTH_CHANGED -> AutomationModule.INSTANCE.firePlayerHealthChangeTest(20.0F, 16.0F);
            case PLAYER_FOOD_CHANGED -> AutomationModule.INSTANCE.firePlayerFoodChangeTest(20, 16);
            case PLAYER_DEATH -> AutomationModule.INSTANCE.firePlayerDeathTest(0.0F);
        }
        owner.status("Fired test event for " + rule.eventType.name() + ".", 0xFF70D070);
    }

    void syncAllFields() {
        refreshRuleRows();
        syncRuleHeader();
        refreshFilterRows();
        syncFilterFields();
        refreshConditionRows();
        syncConditionFields();
        refreshActionRows();
        syncActionFields();
        owner.syncSectionButtons();
        owner.syncSectionVisibility();
    }

    private void syncRuleHeader() {
        owner.syncing = true;
        AutomationRule rule = owner.selectedRule();
        boolean active = rule != null;
        owner.filterAddButton.active = active;
        owner.conditionAddButton.active = active;
        owner.actionAddButton.active = active;
        owner.filterPickButton.active = active && rule != null && rule.eventFilters != null && !rule.eventFilters.isEmpty();
        owner.conditionPickButton.active = active && rule != null && rule.conditions != null && !rule.conditions.isEmpty();

        owner.ruleIdField.setEditable(active);
        owner.ruleNameField.setEditable(active);
        owner.priorityField.setEditable(active);
        owner.cooldownField.setEditable(active);
        owner.debounceField.setEditable(active);
        owner.rateCountField.setEditable(active);
        owner.rateWindowField.setEditable(active);
        owner.eventTypeButton.active = active;
        owner.enabledButton.active = active;
        owner.duplicateRuleButton.active = active;
        owner.deleteRuleButton.active = active;
        owner.saveButton.active = active || owner.dirty;
        owner.testButton.active = active;

        if (active) {
            owner.ruleIdField.setValue(safe(rule.id));
            owner.ruleNameField.setValue(safe(rule.name));
            owner.priorityField.setValue(Integer.toString(rule.priority));
            owner.cooldownField.setValue(Long.toString(cooldownShown(rule)));
            owner.debounceField.setValue(Long.toString(Math.max(0L, rule.debounceMs)));
            owner.rateCountField.setValue(Integer.toString(Math.max(0, rule.rateLimitCount)));
            owner.rateWindowField.setValue(Long.toString(Math.max(0L, rule.rateLimitWindowMs)));
            owner.eventTypeButton.setMessage(Component.literal("Event: " + pretty(rule.eventType)));
            owner.enabledButton.setMessage(Component.literal(rule.enabled ? "Enabled" : "Disabled"));
        } else {
            owner.ruleIdField.setValue("");
            owner.ruleNameField.setValue("");
            owner.priorityField.setValue("0");
            owner.cooldownField.setValue("0");
            owner.debounceField.setValue("0");
            owner.rateCountField.setValue("0");
            owner.rateWindowField.setValue("0");
            owner.eventTypeButton.setMessage(Component.literal("Event"));
            owner.enabledButton.setMessage(Component.literal("Disabled"));
        }
        owner.syncing = false;
    }

    void refreshRuleRows() {
        List<String> rows = new ArrayList<>();
        for (AutomationRule rule : owner.rules) {
            rows.add(ruleRow(rule));
        }
        this.lastRuleRows = rows;
        owner.ruleList.setRows(rows);
        owner.ruleList.setSelectedIndex(owner.selectedRuleIndex());
    }

    void refreshFilterRows() {
        AutomationRule rule = owner.selectedRule();
        List<String> rows = new ArrayList<>();
        if (rule != null && rule.eventFilters != null) {
            for (AutomationRule.EventFilter filter : rule.eventFilters) {
                rows.add(filterSummary(filter));
            }
        }
        owner.filterList.setRows(rows);
        owner.filterPickerList.setRows(rows);
        owner.selectedFilterIndex = clampIndex(owner.selectedFilterIndex, rows.size());
        owner.filterList.setSelectedIndex(owner.selectedFilterIndex);
        owner.filterPickerList.setSelectedIndex(owner.selectedFilterIndex);
        boolean active = !rows.isEmpty();
        owner.filterPickButton.active = active;
        owner.filterDeleteButton.active = active;
        owner.filterOperatorButton.active = active;
        owner.filterIgnoreCaseButton.active = active;
    }

    void syncFilterFields() {
        owner.syncing = true;
        AutomationRule.EventFilter filter = owner.selectedFilter();
        boolean active = filter != null;
        owner.filterValueField.setEditable(active);
        AutomationTabPickers.setVisible(owner.filterFieldButton, active);
        AutomationTabPickers.setVisible(owner.filterValueField, active);
        AutomationTabPickers.setVisible(owner.filterOperatorButton, active);
        AutomationTabPickers.setVisible(owner.filterIgnoreCaseButton, active);
        if (active) {
            owner.filterFieldButton.setMessage(Component.literal(owner.filterFieldButtonLabel(filter)));
            owner.filterValueField.setValue(safe(filter.value));
            owner.filterOperatorButton.setMessage(Component.literal("Op: " + pretty(filter.operator)));
            owner.filterIgnoreCaseButton.setMessage(Component.literal(filter.ignoreCase ? "Ignore Case" : "Case Sensitive"));
        } else {
            owner.filterFieldButton.setMessage(Component.literal("Field"));
            owner.filterValueField.setValue("");
            owner.filterOperatorButton.setMessage(Component.literal("Op"));
            owner.filterIgnoreCaseButton.setMessage(Component.literal("Ignore Case"));
        }
        owner.syncing = false;
    }

    void refreshConditionRows() {
        AutomationRule rule = owner.selectedRule();
        List<String> rows = new ArrayList<>();
        if (rule != null && rule.conditions != null) {
            for (AutomationRule.Condition condition : rule.conditions) {
                rows.add(conditionSummary(condition));
            }
        }
        owner.conditionList.setRows(rows);
        owner.conditionPickerList.setRows(rows);
        owner.selectedConditionIndex = clampIndex(owner.selectedConditionIndex, rows.size());
        owner.conditionList.setSelectedIndex(owner.selectedConditionIndex);
        owner.conditionPickerList.setSelectedIndex(owner.selectedConditionIndex);
        boolean active = !rows.isEmpty();
        owner.conditionPickButton.active = active;
        owner.conditionDeleteButton.active = active;
        owner.conditionSourceButton.active = active;
        owner.conditionFieldModeButton.active = active;
        owner.conditionOperatorButton.active = active;
        owner.conditionIgnoreCaseButton.active = active;
    }

    void syncConditionFields() {
        owner.syncing = true;
        AutomationRule.Condition condition = owner.selectedCondition();
        boolean active = condition != null;
        boolean placeholderSource = active && condition.source == AutomationRule.ConditionSource.PLACEHOLDER;
        boolean manualPlaceholder = placeholderSource && owner.placeholderConditionManualEntry;
        owner.conditionValueField.setEditable(active);
        owner.conditionFieldManualField.setEditable(manualPlaceholder);
        AutomationTabPickers.setVisible(owner.conditionSourceButton, active);
        AutomationTabPickers.setVisible(owner.conditionFieldButton, active && (!placeholderSource || !manualPlaceholder));
        AutomationTabPickers.setVisible(owner.conditionFieldModeButton, placeholderSource);
        AutomationTabPickers.setVisible(owner.conditionFieldManualField, manualPlaceholder);
        AutomationTabPickers.setVisible(owner.conditionValueField, active);
        AutomationTabPickers.setVisible(owner.conditionOperatorButton, active);
        AutomationTabPickers.setVisible(owner.conditionIgnoreCaseButton, active);
        if (active) {
            owner.conditionFieldButton.setMessage(Component.literal(owner.conditionFieldButtonLabel(condition)));
            owner.conditionFieldModeButton.setMessage(Component.literal(owner.placeholderConditionManualEntry ? "Manual" : "Pick"));
            owner.conditionFieldManualField.setValue(normalizePlaceholderField(condition.field));
            owner.conditionValueField.setValue(safe(condition.value));
            owner.conditionSourceButton.setMessage(Component.literal("Source: " + pretty(condition.source)));
            owner.conditionOperatorButton.setMessage(Component.literal("Op: " + pretty(condition.operator)));
            owner.conditionIgnoreCaseButton.setMessage(Component.literal(condition.ignoreCase ? "Ignore Case" : "Case Sensitive"));
        } else {
            owner.conditionFieldButton.setMessage(Component.literal("Field"));
            owner.conditionFieldModeButton.setMessage(Component.literal("Pick"));
            owner.conditionFieldManualField.setValue("");
            owner.conditionValueField.setValue("");
            owner.conditionSourceButton.setMessage(Component.literal("Source"));
            owner.conditionOperatorButton.setMessage(Component.literal("Op"));
            owner.conditionIgnoreCaseButton.setMessage(Component.literal("Ignore Case"));
        }
        owner.syncing = false;
    }

    void refreshActionRows() {
        AutomationRule rule = owner.selectedRule();
        List<String> rows = new ArrayList<>();
        if (rule != null && rule.actions != null) {
            for (AutomationRule.Action action : rule.actions) {
                rows.add(actionSummary(action));
            }
        }
        owner.actionList.setRows(rows);
        owner.selectedActionIndex = clampIndex(owner.selectedActionIndex, rows.size());
        owner.actionList.setSelectedIndex(owner.selectedActionIndex);
        boolean active = !rows.isEmpty();
        owner.actionDeleteButton.active = active;
        owner.actionUpButton.active = active && owner.selectedActionIndex > 0;
        owner.actionDownButton.active = active && owner.selectedActionIndex >= 0 && owner.selectedActionIndex < rows.size() - 1;
        owner.actionTypeButton.active = active;
        owner.actionEnabledButton.active = active;
        owner.saveButton.active = owner.selectedRule() != null || owner.dirty;
    }

    void syncActionFields() {
        owner.syncing = true;
        AutomationRule.Action action = owner.selectedAction();
        boolean active = action != null;
        owner.actionTargetField.setEditable(active);
        owner.actionArgumentField.setEditable(active);
        AutomationTabPickers.setVisible(owner.actionTypeButton, active);
        AutomationTabPickers.setVisible(owner.actionTargetField, active);
        AutomationTabPickers.setVisible(owner.actionArgumentField, active);
        AutomationTabPickers.setVisible(owner.actionEnabledButton, active);
        if (active) {
            owner.actionTypeButton.setMessage(Component.literal("Type: " + pretty(action.type)));
            owner.actionTargetField.setValue(safe(action.target));
            owner.actionArgumentField.setValue(safe(action.argument));
            owner.actionEnabledButton.setMessage(Component.literal(action.enabled ? "Enabled" : "Disabled"));
        } else {
            owner.actionTypeButton.setMessage(Component.literal("Type"));
            owner.actionTargetField.setValue("");
            owner.actionArgumentField.setValue("");
            owner.actionEnabledButton.setMessage(Component.literal("Enabled"));
        }
        owner.syncing = false;
    }
}
