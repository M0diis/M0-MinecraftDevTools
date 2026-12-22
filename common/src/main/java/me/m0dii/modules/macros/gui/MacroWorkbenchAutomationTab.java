package me.m0dii.modules.macros.gui;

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

final class MacroWorkbenchAutomationTab {
    /** Below this content width the rule list and the rule editor are shown one at a time. */
    private static final int MASTER_DETAIL_MIN_W = 520;
    /** Height reserved for the section panels; the detail pane scrolls when the window is shorter. */
    private static final int SECTION_H = 350;
    private static final int SCROLL_STEP = 24;
    private static final int PARKED = -10_000;
    private static final int GAP = 12;
    private static final int PANEL_GAP = 8;
    private static final int PANEL_TITLE_Y = 8;
    private static final int BUTTON_H = 20;
    private static final int FIELD_H = 18;
    private static final int LINE_H = 10;
    private static final int ACTION_HINT_Y = 260;
    private static final int FILTER_LIST_H = 40;
    private static final int CONDITION_LIST_H = 32;
    private static final int ACTION_LIST_H = 88;
    private static final int DIAGNOSTIC_ROWS = 6;
    static final int FIELD_PICKER_W = 380;
    private static final int HOVER_SUPPRESS_MOUSE = -10_000;
    private static final int FILTER_FIELD_Y = 86;
    private static final int FILTER_OPERATOR_Y = 150;
    private static final int FILTER_VALUE_Y = 188;
    private static final int CONDITION_SOURCE_Y = 72;
    private static final int CONDITION_FIELD_Y = 110;
    private static final int CONDITION_OPERATOR_Y = 174;
    private static final int CONDITION_VALUE_Y = 212;

    final AutomationTabPickers pickers = new AutomationTabPickers(this);
    final AutomationTabEditing ruleEditing = new AutomationTabEditing(this);
    final MacroWorkbenchScreen owner;
    private final List<AbstractWidget> widgets;
    final UiSelectionList ruleList = new UiSelectionList(0, 0, 1, 1);
    final UiSelectionList filterList = new UiSelectionList(0, 0, 1, 1);
    final UiSelectionList conditionList = new UiSelectionList(0, 0, 1, 1);
    final UiSelectionList actionList = new UiSelectionList(0, 0, 1, 1);
    final UiSelectionList filterPickerList = new UiSelectionList(0, 0, 1, 1);
    final UiSelectionList templatePickerList = new UiSelectionList(0, 0, 1, 1);
    final UiSelectionList conditionPickerList = new UiSelectionList(0, 0, 1, 1);
    final UiSelectionList fieldPickerList = new UiSelectionList(0, 0, 1, 1);
    final EditBox fieldPickerSearchField;

    final List<AutomationRule> rules = new ArrayList<>();
    String selectedRuleId;
    int selectedFilterIndex = -1;
    int selectedConditionIndex = -1;
    int selectedActionIndex = -1;
    boolean syncing = false;
    boolean dirty = false;
    boolean filterPickerOpen = false;
    boolean templatePickerOpen = false;
    boolean conditionPickerOpen = false;
    boolean fieldPickerOpen = false;
    FieldPickerMode fieldPickerMode = FieldPickerMode.NONE;
    private EditorSection activeSection = EditorSection.OVERVIEW;
    String fieldPickerSearchQuery = "";
    private String statusMessage = "Automation rules are stored in config/m0-dev-tools-automation.json";
    private int statusColor = 0xFF9FCFCF;

    private Button newRuleButton;
    Button duplicateRuleButton;
    Button deleteRuleButton;
    private Button reloadButton;
    Button saveButton;
    Button testButton;
    private Button overviewTabButton;
    private Button filtersTabButton;
    private Button conditionsTabButton;
    private Button actionsTabButton;
    Button eventTypeButton;
    Button enabledButton;
    Button filterPickButton;
    Button filterAddButton;
    Button filterDeleteButton;
    Button filterFieldButton;
    Button filterOperatorButton;
    Button filterIgnoreCaseButton;
    Button conditionPickButton;
    Button conditionAddButton;
    Button conditionDeleteButton;
    Button conditionSourceButton;
    Button conditionFieldButton;
    Button conditionFieldModeButton;
    Button conditionOperatorButton;
    Button conditionIgnoreCaseButton;
    Button actionAddButton;
    Button actionDeleteButton;
    Button actionUpButton;
    Button actionDownButton;
    Button actionTypeButton;
    Button actionEnabledButton;

    EditBox ruleIdField;
    EditBox ruleNameField;
    EditBox priorityField;
    EditBox cooldownField;
    EditBox debounceField;
    EditBox rateCountField;
    EditBox rateWindowField;
    EditBox filterValueField;
    EditBox conditionFieldManualField;
    EditBox conditionValueField;
    EditBox actionTargetField;
    EditBox actionArgumentField;
    boolean placeholderConditionManualEntry = false;

    MacroWorkbenchAutomationTab(MacroWorkbenchScreen owner, List<AbstractWidget> widgets) {
        this.owner = owner;
        this.widgets = widgets;
        this.fieldPickerSearchField = textField(0, 0, FIELD_PICKER_W - 20, 128, "Search placeholders");
        this.fieldPickerSearchField.setResponder(value -> {
            if (this.syncing) {
                return;
            }
            this.fieldPickerSearchQuery = value == null ? "" : value;
            pickers.refreshFieldPickerRows(pickers.currentFieldPickerValue());
        });
    }

    private final List<Placed> placedWidgets = new ArrayList<>();
    private int detailScroll = 0;
    boolean narrowShowDetail = false;
    private Button backButton;

    void initWidgets() {
        this.detailScroll = 0;
        this.placedWidgets.clear();
        Layout layout = layout();

        this.ruleList.setRowHeight(18);
        this.ruleList.setEmptyText("No automation rules");
        this.filterList.setRowHeight(18);
        this.filterList.setEmptyText("No filters");
        this.conditionList.setRowHeight(18);
        this.conditionList.setEmptyText("No conditions");
        this.actionList.setRowHeight(18);
        this.actionList.setEmptyText("No actions");
        this.templatePickerList.setRowHeight(18);
        this.templatePickerList.setEmptyText("No templates");
        this.filterPickerList.setRowHeight(18);
        this.filterPickerList.setEmptyText("No filters");
        this.conditionPickerList.setRowHeight(18);
        this.conditionPickerList.setEmptyText("No conditions");
        this.fieldPickerList.setRowHeight(18);
        this.fieldPickerList.setEmptyText("No fields");

        int buttonY = layout.topY();
        boolean twoRows = layout.leftW() < 220;
        int perRow = twoRows ? 2 : 4;
        int listButtonW = (layout.leftW() - Theme.GAP_S * (perRow - 1)) / perRow;
        int[][] slots = new int[4][2];
        for (int i = 0; i < 4; i++) {
            int col = i % perRow;
            int row = i / perRow;
            slots[i][0] = layout.leftX() + col * (listButtonW + Theme.GAP_S);
            slots[i][1] = buttonY + row * (BUTTON_H + Theme.GAP_S);
        }
        this.newRuleButton = register(ThemedWidgets.primary(Button.builder(Component.literal("+ New"), b -> pickers.openTemplatePicker())
                .bounds(slots[0][0], slots[0][1], listButtonW, BUTTON_H)
                .build()));
        this.duplicateRuleButton = register(Button.builder(Component.literal("Copy"), b -> ruleEditing.duplicateRule())
                .bounds(slots[1][0], slots[1][1], listButtonW, BUTTON_H)
                .build());
        this.deleteRuleButton = register(ThemedWidgets.danger(Button.builder(Component.literal("Delete"), b -> ruleEditing.deleteRule())
                .bounds(slots[2][0], slots[2][1], listButtonW, BUTTON_H)
                .build()));
        this.reloadButton = register(Button.builder(Component.literal("Editor"), b -> net.minecraft.client.Minecraft.getInstance().gui.setScreen(new AutomationEditorScreen(this.owner)))
                .bounds(slots[3][0], slots[3][1], listButtonW, BUTTON_H)
                .build());

        int tabsX = layout.rightX();
        int tabsW = layout.rightW();
        if (layout.narrow()) {
            int backW = 52;
            this.backButton = register(ThemedWidgets.ghost(Button.builder(Component.literal("\u2190 Rules"), b -> this.narrowShowDetail = false)
                    .bounds(tabsX, buttonY, backW, BUTTON_H)
                    .build()));
            tabsX += backW + Theme.GAP_S;
            tabsW -= backW + Theme.GAP_S;
        } else {
            this.backButton = null;
        }
        int tabW = (tabsW - Theme.GAP_XS * 3) / 4;
        this.overviewTabButton = register(Button.builder(Component.literal("Overview"), b -> setActiveSection(EditorSection.OVERVIEW))
                .bounds(tabsX, buttonY, tabW, BUTTON_H)
                .build());
        this.filtersTabButton = register(Button.builder(Component.literal("Filters"), b -> setActiveSection(EditorSection.FILTERS))
                .bounds(tabsX + (tabW + Theme.GAP_XS), buttonY, tabW, BUTTON_H)
                .build());
        this.conditionsTabButton = register(Button.builder(Component.literal("Conditions"), b -> setActiveSection(EditorSection.CONDITIONS))
                .bounds(tabsX + (tabW + Theme.GAP_XS) * 2, buttonY, tabW, BUTTON_H)
                .build());
        this.actionsTabButton = register(Button.builder(Component.literal("Actions"), b -> setActiveSection(EditorSection.ACTIONS))
                .bounds(tabsX + (tabW + Theme.GAP_XS) * 3, buttonY, tabsW - (tabW + Theme.GAP_XS) * 3, BUTTON_H)
                .build());

        this.ruleIdField = register(textField(layout.rightX() + 12, layout.headerY() + 20, layout.fieldW(), 128, "rule id"));
        this.ruleNameField = register(textField(layout.rightX2() + 12, layout.headerY() + 20, layout.fieldW(), 128, "name"));
        this.eventTypeButton = register(Button.builder(Component.literal("Event"), b -> ruleEditing.cycleEventType())
                .bounds(layout.rightX() + 12, layout.headerY() + 52, layout.fieldW(), BUTTON_H)
                .build());
        this.enabledButton = register(Button.builder(Component.literal("Enabled"), b -> ruleEditing.toggleRuleEnabled())
                .bounds(layout.rightX2() + 12, layout.headerY() + 52, layout.fieldW(), BUTTON_H)
                .build());

        this.priorityField = register(signedNumberField(layout.rightX() + 12, layout.numberRowY(), layout.numericW(), 8, "0"));
        this.cooldownField = register(numberField(layout.rightX() + 12 + (layout.numericW() + PANEL_GAP), layout.numberRowY(), layout.numericW(), 10, "0"));
        this.debounceField = register(numberField(layout.rightX() + 12 + ((layout.numericW() + PANEL_GAP) * 2), layout.numberRowY(), layout.numericW(), 10, "0"));
        this.rateCountField = register(numberField(layout.rightX() + 12 + ((layout.numericW() + PANEL_GAP) * 3), layout.numberRowY(), layout.numericW(), 8, "0"));
        this.rateWindowField = register(numberField(layout.rightX() + 12 + ((layout.numericW() + PANEL_GAP) * 4), layout.numberRowY(), layout.numericW(), 10, "0"));

        this.filterList.setBounds(layout.rightX(), layout.filterPanelY() + 24, layout.columnW(), FILTER_LIST_H);
        this.conditionList.setBounds(layout.rightX(), layout.conditionPanelY() + 24, layout.columnW(), CONDITION_LIST_H);
        this.actionList.setBounds(layout.rightX2(), layout.actionsY() + 24, layout.columnW(), ACTION_LIST_H);

        int halfW = (layout.columnW() - 20) / 2;
        this.filterPickButton = register(Button.builder(Component.literal("Pick"), b -> pickers.openFilterPicker())
                .bounds(layout.rightX() + layout.columnW() - 106, layout.filterPanelY() + 4, 44, 18)
                .build());
        this.filterAddButton = register(Button.builder(Component.literal("+"), b -> ruleEditing.addFilter())
                .bounds(layout.rightX() + layout.columnW() - 58, layout.filterPanelY() + 4, 26, 18)
                .build());
        this.filterDeleteButton = register(Button.builder(Component.literal("-"), b -> ruleEditing.deleteFilter())
                .bounds(layout.rightX() + layout.columnW() - 30, layout.filterPanelY() + 4, 26, 18)
                .build());
        this.filterFieldButton = register(Button.builder(Component.literal("Field"), b -> pickers.openFilterFieldPicker())
                .bounds(layout.rightX() + 8, layout.filterPanelY() + FILTER_FIELD_Y, layout.columnW() - 16, BUTTON_H)
                .build());
        this.filterOperatorButton = register(Button.builder(Component.literal("Operator"), b -> ruleEditing.cycleFilterOperator())
                .bounds(layout.rightX() + 8, layout.filterPanelY() + FILTER_OPERATOR_Y, halfW, BUTTON_H)
                .build());
        this.filterIgnoreCaseButton = register(Button.builder(Component.literal("Ignore Case"), b -> ruleEditing.toggleFilterIgnoreCase())
                .bounds(layout.rightX() + 12 + halfW, layout.filterPanelY() + FILTER_OPERATOR_Y, halfW, BUTTON_H)
                .build());
        this.filterValueField = register(textField(layout.rightX() + 8, layout.filterPanelY() + FILTER_VALUE_Y, layout.columnW() - 16, 256, "value or regex"));

        this.conditionPickButton = register(Button.builder(Component.literal("Pick"), b -> pickers.openConditionPicker())
                .bounds(layout.rightX() + layout.columnW() - 106, layout.conditionPanelY() + 4, 44, 18)
                .build());
        this.conditionAddButton = register(Button.builder(Component.literal("+"), b -> ruleEditing.addCondition())
                .bounds(layout.rightX() + layout.columnW() - 58, layout.conditionPanelY() + 4, 26, 18)
                .build());
        this.conditionDeleteButton = register(Button.builder(Component.literal("-"), b -> ruleEditing.deleteCondition())
                .bounds(layout.rightX() + layout.columnW() - 30, layout.conditionPanelY() + 4, 26, 18)
                .build());
        this.conditionSourceButton = register(Button.builder(Component.literal("Source"), b -> ruleEditing.cycleConditionSource())
                .bounds(layout.rightX() + 8, layout.conditionPanelY() + CONDITION_SOURCE_Y, layout.columnW() - 16, BUTTON_H)
                .build());
        int conditionFieldModeButtonW = 84;
        this.conditionFieldButton = register(Button.builder(Component.literal("Field"), b -> pickers.openConditionFieldPicker())
                .bounds(layout.rightX() + 8, layout.conditionPanelY() + CONDITION_FIELD_Y, layout.columnW() - 24 - conditionFieldModeButtonW, BUTTON_H)
                .build());
        this.conditionFieldModeButton = register(Button.builder(Component.literal("Pick"), b -> ruleEditing.togglePlaceholderConditionFieldMode())
                .bounds(layout.rightX() + layout.columnW() - 8 - conditionFieldModeButtonW, layout.conditionPanelY() + CONDITION_FIELD_Y, conditionFieldModeButtonW, BUTTON_H)
                .build());
        this.conditionFieldManualField = register(textField(layout.rightX() + 8, layout.conditionPanelY() + CONDITION_FIELD_Y, layout.columnW() - 16, 256, "placeholder token (e.g. player.name)"));
        this.conditionOperatorButton = register(Button.builder(Component.literal("Operator"), b -> ruleEditing.cycleConditionOperator())
                .bounds(layout.rightX() + 8, layout.conditionPanelY() + CONDITION_OPERATOR_Y, halfW, BUTTON_H)
                .build());
        this.conditionIgnoreCaseButton = register(Button.builder(Component.literal("Ignore Case"), b -> ruleEditing.toggleConditionIgnoreCase())
                .bounds(layout.rightX() + 12 + halfW, layout.conditionPanelY() + CONDITION_OPERATOR_Y, halfW, BUTTON_H)
                .build());
        this.conditionValueField = register(textField(layout.rightX() + 8, layout.conditionPanelY() + CONDITION_VALUE_Y, layout.columnW() - 16, 256, "expected value"));

        this.actionAddButton = register(Button.builder(Component.literal("+"), b -> ruleEditing.addAction())
                .bounds(layout.rightX2() + layout.columnW() - 116, layout.actionsY() + 4, 22, 18)
                .build());
        this.actionDeleteButton = register(Button.builder(Component.literal("-"), b -> ruleEditing.deleteAction())
                .bounds(layout.rightX2() + layout.columnW() - 92, layout.actionsY() + 4, 22, 18)
                .build());
        this.actionUpButton = register(Button.builder(Component.literal("Up"), b -> ruleEditing.moveAction(-1))
                .bounds(layout.rightX2() + layout.columnW() - 68, layout.actionsY() + 4, 26, 18)
                .build());
        this.actionDownButton = register(Button.builder(Component.literal("Down"), b -> ruleEditing.moveAction(1))
                .bounds(layout.rightX2() + layout.columnW() - 40, layout.actionsY() + 4, 36, 18)
                .build());
        this.actionTypeButton = register(Button.builder(Component.literal("Type"), b -> ruleEditing.cycleActionType())
                .bounds(layout.rightX2() + 8, layout.actionsY() + 128, layout.columnW() - 16, BUTTON_H)
                .build());
        this.actionTargetField = register(textField(layout.rightX2() + 8, layout.actionsY() + 164, layout.columnW() - 16, 256, "target"));
        this.actionArgumentField = register(textField(layout.rightX2() + 8, layout.actionsY() + 208, layout.columnW() - 16, 256, "argument"));
        this.actionEnabledButton = register(Button.builder(Component.literal("Enabled"), b -> ruleEditing.toggleActionEnabled())
                .bounds(layout.rightX2() + 8, layout.actionsY() + 232, Math.min(140, layout.columnW() - 16), BUTTON_H)
                .build());
        int footerW = Math.min(90, (layout.columnW() - 20) / 2);
        this.saveButton = register(ThemedWidgets.primary(Button.builder(Component.literal(footerW < 76 ? "Save" : "Save Rules"), b -> commitAll())
                .bounds(layout.rightX2() + 8, layout.actionsY() + layout.actionsH() - 24, footerW, BUTTON_H)
                .build()));
        this.testButton = register(Button.builder(Component.literal("Fire Test"), b -> ruleEditing.testSelectedRule())
                .bounds(layout.rightX2() + 12 + footerW, layout.actionsY() + layout.actionsH() - 24, footerW, BUTTON_H)
                .build());

        classifyWidgets(layout);
        bindListeners();
        reloadFromEngine(null);
        ruleEditing.syncAllFields();
    }

    void reloadFromEngine(String preferredId) {
        this.rules.clear();
        this.rules.addAll(AutomationModule.INSTANCE.engine().getRules());
        this.rules.sort((left, right) -> Integer.compare(right.priority, left.priority));
        this.dirty = false;
        this.selectedRuleId = preferredId == null ? this.selectedRuleId : preferredId;
        if (this.selectedRuleId == null || this.rules.stream().noneMatch(rule -> this.selectedRuleId.equals(rule.id))) {
            this.selectedRuleId = this.rules.isEmpty() ? null : this.rules.getFirst().id;
        }
        this.selectedFilterIndex = 0;
        this.selectedConditionIndex = 0;
        this.selectedActionIndex = 0;
        this.fieldPickerOpen = false;
        this.fieldPickerMode = FieldPickerMode.NONE;
        this.filterPickerOpen = false;
        this.conditionPickerOpen = false;
        ruleEditing.refreshRuleRows();
        ruleEditing.syncAllFields();
        status("Automation rules reloaded.", 0xFF9FCFCF);
    }

    void commitAll() {
        String preferredId = selectedRule() == null ? this.selectedRuleId : selectedRule().id;
        AutomationModule.INSTANCE.engine().setRules(this.rules);
        reloadFromEngine(preferredId);
        status("Automation rules saved.", 0xFF70D070);
    }

    void extractRenderState(GuiGraphicsExtractor context, int mouseX, int mouseY) {
        Layout layout = layout();
        int renderMouseX = hasOverlayOpen() ? HOVER_SUPPRESS_MOUSE : mouseX;
        int renderMouseY = hasOverlayOpen() ? HOVER_SUPPRESS_MOUSE : mouseY;

        applyWidgetPlacement(layout);
        boolean showList = !layout.narrow() || !this.narrowShowDetail;
        boolean showDetail = !layout.narrow() || this.narrowShowDetail;
        Font font = this.owner.workbenchTextRenderer();
        if (showList) {
            int listBottom = layout.bottom() - 12;
            this.ruleList.setBounds(layout.leftX(), layout.listY(), layout.leftW(), Math.max(20, listBottom - layout.listY()));
            ruleEditing.refreshRuleStatusRows();
            this.ruleList.extractRenderState(context, font, renderMouseX, renderMouseY);
            context.text(font, trimToWidth(this.statusMessage, layout.leftW()), layout.leftX(), layout.bottom() - 9, this.statusColor, false);
        } else {
            this.ruleList.setBounds(PARKED, PARKED, 1, 1);
        }
        if (!showDetail) {
            this.filterList.setBounds(PARKED, PARKED, 1, 1);
            this.conditionList.setBounds(PARKED, PARKED, 1, 1);
            this.actionList.setBounds(PARKED, PARKED, 1, 1);
            return;
        }
        this.filterList.setBounds(layout.rightX(), layout.filterPanelY() + 24, layout.columnW(), FILTER_LIST_H);
        this.conditionList.setBounds(layout.rightX(), layout.conditionPanelY() + 24, layout.columnW(), CONDITION_LIST_H);
        this.actionList.setBounds(layout.rightX2(), layout.actionsY() + 24, layout.columnW(), ACTION_LIST_H);

        context.enableScissor(layout.rightX(), layout.detailTop(), layout.rightX() + layout.rightW(), layout.bottom());
        UiForms.drawPanel(context, layout.rightX(), layout.headerY(), layout.rightW(), layout.headerH());
        syncSectionButtons();

        context.text(this.owner.workbenchTextRenderer(), "Id", layout.rightX() + 12, layout.headerY() + PANEL_TITLE_Y, 0xFFB8B8B8);
        context.text(this.owner.workbenchTextRenderer(), "Name", layout.rightX2() + 12, layout.headerY() + PANEL_TITLE_Y, 0xFFB8B8B8);
        AutomationRule labelRule = selectedRule();
        boolean tickRule = labelRule != null && labelRule.eventType == AutomationEventType.TICK_INTERVAL;
        String[] numberLabels = {"Priority", tickRule ? "Every N ticks" : "Cooldown ms", "Debounce ms", "Rate", "Window ms"};
        for (int i = 0; i < numberLabels.length; i++) {
            context.text(font, trimToWidth(numberLabels[i], layout.numericW()),
                    layout.rightX() + 12 + (layout.numericW() + PANEL_GAP) * i, layout.numberRowY() - 11, 0xFFB8B8B8);
        }

        AutomationRule rule = selectedRule();
        AutomationEngine.RuleRuntimeSnapshot runtime = rule == null
                ? new AutomationEngine.RuleRuntimeSnapshot(null, false, 0L)
                : AutomationModule.INSTANCE.engine().getRuntimeSnapshot(rule.id);
        renderActiveSection(context, layout, rule, runtime, renderMouseX, renderMouseY);
        String saveState = trimToWidth(this.dirty ? "Unsaved changes" : "Saved", layout.columnW() - 16);
        context.text(font, saveState, layout.rightX2() + layout.columnW() - 8 - font.width(saveState),
                layout.actionsY() + layout.actionsH() - 35, this.dirty ? Theme.WARNING : Theme.SUCCESS, false);
        context.disableScissor();

        int maxScroll = maxDetailScroll(layout);
        if (maxScroll > 0) {
            int trackX = layout.rightX() + layout.rightW() + 3;
            int trackH = layout.bottom() - layout.detailTop();
            int thumbH = Math.max(12, trackH * trackH / (trackH + maxScroll));
            this.detailScroll = this.detailDrag.drag(layout.detailTop(), trackH, thumbH, maxScroll, this.detailScroll);
            int thumbY = layout.detailTop() + (trackH - thumbH) * this.detailScroll / maxScroll;
            context.fill(trackX, layout.detailTop(), trackX + 2, layout.bottom(), Theme.DIVIDER);
            context.fill(trackX, thumbY, trackX + 2, thumbY + thumbH,
                    me.m0dii.gui.local.ScrollbarDrag.thumbColor(this.detailDrag.active(), trackX, thumbY, 2, thumbH));
        }

    }

    private void reloadFromDisk() {
        AutomationModule.INSTANCE.engine().reload();
        reloadFromEngine(this.selectedRuleId);
        status("Automation rules reloaded from disk.", 0xFF9FCFCF);
    }

    private void setActiveSection(EditorSection section) {
        this.activeSection = section == null ? EditorSection.OVERVIEW : section;
        syncSectionButtons();
        syncSectionVisibility();
    }

    void syncSectionButtons() {
        if (this.overviewTabButton == null) {
            return;
        }
        ThemedWidgets.selected(this.overviewTabButton, this.activeSection == EditorSection.OVERVIEW);
        ThemedWidgets.selected(this.filtersTabButton, this.activeSection == EditorSection.FILTERS);
        ThemedWidgets.selected(this.conditionsTabButton, this.activeSection == EditorSection.CONDITIONS);
        ThemedWidgets.selected(this.actionsTabButton, this.activeSection == EditorSection.ACTIONS);
    }

    private void renderActiveSection(GuiGraphicsExtractor context,
                                     Layout layout,
                                     AutomationRule rule,
                                     AutomationEngine.RuleRuntimeSnapshot runtime,
                                     int mouseX,
                                     int mouseY) {
        switch (this.activeSection) {
            case OVERVIEW -> renderOverviewSection(context, layout, rule, runtime);
            case FILTERS -> renderFiltersSection(context, layout, rule, mouseX, mouseY);
            case CONDITIONS -> renderConditionsSection(context, layout, rule, mouseX, mouseY);
            case ACTIONS -> renderActionsSection(context, layout, rule, runtime, mouseX, mouseY);
        }
    }

    private void renderOverviewSection(GuiGraphicsExtractor context,
                                       Layout layout,
                                       AutomationRule rule,
                                       AutomationEngine.RuleRuntimeSnapshot runtime) {
        UiForms.drawPanel(context, layout.diagnosticsX(), layout.diagnosticsY(), layout.columnW(), layout.diagnosticsH());
        UiForms.drawPanel(context, layout.actionsX(), layout.actionsY(), layout.columnW(), layout.actionsH());
        context.text(this.owner.workbenchTextRenderer(), "Recent Diagnostics", layout.diagnosticsX() + 8, layout.diagnosticsY() + PANEL_TITLE_Y, 0xFFFFFFFF);
        context.text(this.owner.workbenchTextRenderer(), "Summary", layout.actionsX() + 8, layout.actionsY() + PANEL_TITLE_Y, 0xFFFFFFFF);
        renderDiagnostics(context, layout.diagnosticsX() + 8, layout.diagnosticsY() + 28, layout.columnW() - 16, layout.diagnosticsH() - 36);
        renderOverviewSummary(context, layout.actionsX() + 8, layout.actionsY() + 28, layout.columnW() - 16, layout.actionsH() - 44, rule, runtime);
    }

    private void renderFiltersSection(GuiGraphicsExtractor context,
                                      Layout layout,
                                      AutomationRule rule,
                                      int mouseX,
                                      int mouseY) {
        UiForms.drawPanel(context, layout.filterPanelX(), layout.filterPanelY(), layout.columnW(), layout.filterPanelH());
        UiForms.drawPanel(context, layout.actionsX(), layout.actionsY(), layout.columnW(), layout.actionsH());
        context.text(this.owner.workbenchTextRenderer(), "Filters", layout.filterPanelX() + 8, layout.filterPanelY() + PANEL_TITLE_Y, 0xFFFFFFFF);
        context.text(this.owner.workbenchTextRenderer(), "Available Event Fields", layout.actionsX() + 8, layout.actionsY() + PANEL_TITLE_Y, 0xFFFFFFFF);
        this.filterList.extractRenderState(context, this.owner.workbenchTextRenderer(), mouseX, mouseY);
        renderFilterEditorLabels(context, layout);
        renderFieldCatalog(context,
                layout.actionsX() + 8,
                layout.actionsY() + 28,
                layout.columnW() - 16,
                layout.actionsH() - 64,
                rule == null ? List.of() : AutomationFieldCatalog.eventFilterFields(rule.eventType),
                selectedFilter() == null ? "" : safe(selectedFilter().field));
    }

    private void renderConditionsSection(GuiGraphicsExtractor context,
                                         Layout layout,
                                         AutomationRule rule,
                                         int mouseX,
                                         int mouseY) {
        UiForms.drawPanel(context, layout.conditionPanelX(), layout.conditionPanelY(), layout.columnW(), layout.conditionPanelH());
        UiForms.drawPanel(context, layout.actionsX(), layout.actionsY(), layout.columnW(), layout.actionsH());
        context.text(this.owner.workbenchTextRenderer(), "Conditions", layout.conditionPanelX() + 8, layout.conditionPanelY() + PANEL_TITLE_Y, 0xFFFFFFFF);
        context.text(this.owner.workbenchTextRenderer(), "Available Source Fields", layout.actionsX() + 8, layout.actionsY() + PANEL_TITLE_Y, 0xFFFFFFFF);
        this.conditionList.extractRenderState(context, this.owner.workbenchTextRenderer(), mouseX, mouseY);
        renderConditionEditorLabels(context, layout);
        AutomationRule.Condition condition = selectedCondition();
        AutomationRule.ConditionSource source = condition == null ? AutomationRule.ConditionSource.EVENT : condition.source;
        renderFieldCatalog(context,
                layout.actionsX() + 8,
                layout.actionsY() + 28,
                layout.columnW() - 16,
                layout.actionsH() - 64,
                rule == null ? List.of() : AutomationFieldCatalog.conditionFields(source, rule.eventType),
                condition == null ? "" : safe(condition.field));
    }

    private void renderActionsSection(GuiGraphicsExtractor context,
                                      Layout layout,
                                      AutomationRule rule,
                                      AutomationEngine.RuleRuntimeSnapshot runtime,
                                      int mouseX,
                                      int mouseY) {
        UiForms.drawPanel(context, layout.diagnosticsX(), layout.diagnosticsY(), layout.columnW(), layout.diagnosticsH());
        UiForms.drawPanel(context, layout.actionsX(), layout.actionsY(), layout.columnW(), layout.actionsH());
        context.text(this.owner.workbenchTextRenderer(), "Action Notes", layout.diagnosticsX() + 8, layout.diagnosticsY() + PANEL_TITLE_Y, 0xFFFFFFFF);
        context.text(this.owner.workbenchTextRenderer(), "Actions", layout.actionsX() + 8, layout.actionsY() + PANEL_TITLE_Y, 0xFFFFFFFF);
        this.actionList.extractRenderState(context, this.owner.workbenchTextRenderer(), mouseX, mouseY);
        renderActionEditorLabels(context, layout);
        renderActionsHelp(context, layout.diagnosticsX() + 8, layout.diagnosticsY() + 28, layout.columnW() - 16, layout.diagnosticsH() - 36, rule, runtime);
    }

    private void renderFilterEditorLabels(GuiGraphicsExtractor context, Layout layout) {
        if (selectedFilter() != null) {
            context.text(this.owner.workbenchTextRenderer(), "Field", this.filterFieldButton.getX(), this.filterFieldButton.getY() - 12, 0xFFB8B8B8);
            context.text(this.owner.workbenchTextRenderer(), "Op / Case", this.filterOperatorButton.getX(), this.filterOperatorButton.getY() - 12, 0xFFB8B8B8);
            drawWrapped(context, this.filterFieldButton.getX(), this.filterFieldButton.getY() + BUTTON_H + 5,
                    layout.columnW() - 16, 2, filterFieldHelpText(), 0xFF909090);
            context.text(this.owner.workbenchTextRenderer(), "Value", this.filterValueField.getX(), this.filterValueField.getY() - 12, 0xFFB8B8B8);
        } else {
            int y = drawWrapped(context, layout.filterPanelX() + 8, layout.filterPanelY() + 78, layout.columnW() - 16, 3,
                    "Select a filter or click + to add one.", 0xFF909090);
            drawWrapped(context, layout.filterPanelX() + 8, y + 6, layout.columnW() - 16, 3,
                    "Field choices are tied to the selected event type.", 0xFF909090);
        }
    }

    private void renderConditionEditorLabels(GuiGraphicsExtractor context, Layout layout) {
        if (selectedCondition() != null) {
            context.text(this.owner.workbenchTextRenderer(), "Field", this.conditionFieldButton.getX(), this.conditionFieldButton.getY() - 12, 0xFFB8B8B8);
            context.text(this.owner.workbenchTextRenderer(), "Op / Case", this.conditionOperatorButton.getX(), this.conditionOperatorButton.getY() - 12, 0xFFB8B8B8);
            drawWrapped(context, this.conditionFieldButton.getX(), this.conditionFieldButton.getY() + BUTTON_H + 5,
                    layout.columnW() - 16, 2, conditionFieldHelpText(), 0xFF909090);
            context.text(this.owner.workbenchTextRenderer(), "Value", this.conditionValueField.getX(), this.conditionValueField.getY() - 12, 0xFFB8B8B8);
        } else {
            int y = drawWrapped(context, layout.conditionPanelX() + 8, layout.conditionPanelY() + 72, layout.columnW() - 16, 3,
                    "No condition selected. Click + to add one.", 0xFF909090);
            drawWrapped(context, layout.conditionPanelX() + 8, y + 6, layout.columnW() - 16, 3,
                    "Conditions can read event, client, player, or world fields.", 0xFF909090);
        }
    }

    private void renderActionEditorLabels(GuiGraphicsExtractor context, Layout layout) {
        if (selectedAction() != null) {
            context.text(this.owner.workbenchTextRenderer(), "Target", this.actionTargetField.getX(), this.actionTargetField.getY() - 12, 0xFFB8B8B8);
            context.text(this.owner.workbenchTextRenderer(), actionArgumentLabel(), this.actionArgumentField.getX(), this.actionArgumentField.getY() - 12, 0xFFB8B8B8);
            drawWrapped(context, layout.actionsX() + 8, layout.actionsY() + ACTION_HINT_Y, layout.columnW() - 16, 5,
                    actionTargetHint(), 0xFF9FCFCF);
        } else {
            drawWrapped(context, layout.actionsX() + 8, layout.actionsY() + 150, layout.columnW() - 16, 3,
                    "Select an action or click + to add one.", 0xFF909090);
        }
    }

    boolean hasOverlayOpen() {
        return this.fieldPickerOpen || this.filterPickerOpen || this.conditionPickerOpen || this.templatePickerOpen;
    }

    boolean handleCharTyped(CharacterEvent input) {
        if (!hasOverlayOpen()) {
            return false;
        }
        if (this.fieldPickerOpen && pickers.fieldPickerShowsSearch()) {
            if (!this.fieldPickerSearchField.isFocused()) {
                this.fieldPickerSearchField.setFocused(true);
            }
            this.fieldPickerSearchField.charTyped(input);
        }
        return true;
    }

    boolean handleKeyPressed(KeyEvent input) {
        if (!hasOverlayOpen()) {
            return false;
        }
        if (input.input() == InputConstants.KEY_ESCAPE) {
            pickers.closeActiveOverlay();
            return true;
        }
        if (this.fieldPickerOpen && pickers.fieldPickerShowsSearch()) {
            if (!this.fieldPickerSearchField.isFocused()) {
                this.fieldPickerSearchField.setFocused(true);
            }
            this.fieldPickerSearchField.keyPressed(input);
        }
        return true;
    }

    void renderOverlay(GuiGraphicsExtractor context, int mouseX, int mouseY) {
        if (this.templatePickerOpen) {
            pickers.renderTemplatePicker(context, mouseX, mouseY);
        } else if (this.fieldPickerOpen) {
            pickers.renderFieldPicker(context, mouseX, mouseY);
        } else if (this.filterPickerOpen) {
            pickers.renderFilterPicker(context, mouseX, mouseY);
        } else if (this.conditionPickerOpen) {
            pickers.renderConditionPicker(context, mouseX, mouseY);
        }
    }

    private final me.m0dii.gui.local.ScrollbarDrag detailDrag = new me.m0dii.gui.local.ScrollbarDrag();

    private boolean pressDetailBar(double mouseX, double mouseY) {
        Layout layout = layout();
        int maxScroll = maxDetailScroll(layout);
        int trackX = layout.rightX() + layout.rightW() + 3;
        if (maxScroll <= 0 || mouseX < trackX - 3 || mouseX >= trackX + 5
                || mouseY < layout.detailTop() || mouseY >= layout.bottom()) {
            return false;
        }
        int trackH = layout.bottom() - layout.detailTop();
        int thumbH = Math.max(12, trackH * trackH / (trackH + maxScroll));
        int thumbY = layout.detailTop() + (trackH - thumbH) * this.detailScroll / maxScroll;
        this.detailScroll = this.detailDrag.pressAndScroll(mouseY, layout.detailTop(), trackH, thumbH, thumbY, maxScroll);
        return true;
    }

    boolean handleMouseClick(double mouseX, double mouseY, int button) {
        if (this.templatePickerOpen) {
            return pickers.handleTemplatePickerClick(mouseX, mouseY, button);
        }
        if (this.fieldPickerOpen) {
            return pickers.handleFieldPickerClick(mouseX, mouseY, button);
        }
        if (this.filterPickerOpen) {
            return pickers.handleFilterPickerClick(mouseX, mouseY, button);
        }
        if (this.conditionPickerOpen) {
            return pickers.handleConditionPickerClick(mouseX, mouseY, button);
        }
        if (button != InputConstants.MOUSE_BUTTON_LEFT) {
            return false;
        }
        if (pressDetailBar(mouseX, mouseY)) {
            return true;
        }
        if (this.ruleList.handleMouseClick(mouseX, mouseY)) {
            if (this.ruleList.lastClickWasScrollbar()) {
                return true;
            }
            int index = this.ruleList.selectedIndex();
            if (index >= 0 && index < this.rules.size()) {
                this.selectedRuleId = this.rules.get(index).id;
                this.selectedFilterIndex = 0;
                this.selectedConditionIndex = 0;
                this.selectedActionIndex = 0;
                this.fieldPickerOpen = false;
                this.filterPickerOpen = false;
                this.conditionPickerOpen = false;
                this.narrowShowDetail = true;
                ruleEditing.syncAllFields();
            }
            return true;
        }
        Layout clickLayout = layout();
        if (mouseY < clickLayout.detailTop() || mouseY > clickLayout.bottom()) {
            return false;
        }
        if (this.activeSection == EditorSection.FILTERS && this.filterList.handleMouseClick(mouseX, mouseY)) {
            if (this.filterList.lastClickWasScrollbar()) {
                return true;
            }
            this.selectedFilterIndex = this.filterList.selectedIndex();
            ruleEditing.syncFilterFields();
            return true;
        }
        if (this.activeSection == EditorSection.CONDITIONS && this.conditionList.handleMouseClick(mouseX, mouseY)) {
            if (this.conditionList.lastClickWasScrollbar()) {
                return true;
            }
            this.selectedConditionIndex = this.conditionList.selectedIndex();
            ruleEditing.syncConditionFields();
            return true;
        }
        if (this.activeSection == EditorSection.ACTIONS && this.actionList.handleMouseClick(mouseX, mouseY)) {
            if (this.actionList.lastClickWasScrollbar()) {
                return true;
            }
            this.selectedActionIndex = this.actionList.selectedIndex();
            ruleEditing.syncActionFields();
            return true;
        }
        return false;
    }

    boolean handleMouseScroll(double mouseX, double mouseY, double verticalAmount) {
        if (this.templatePickerOpen) {
            return this.templatePickerList.handleMouseScroll(mouseX, mouseY, verticalAmount);
        }
        if (this.fieldPickerOpen) {
            return this.fieldPickerList.handleMouseScroll(mouseX, mouseY, verticalAmount);
        }
        if (this.filterPickerOpen) {
            return this.filterPickerList.handleMouseScroll(mouseX, mouseY, verticalAmount);
        }
        if (this.conditionPickerOpen) {
            return this.conditionPickerList.handleMouseScroll(mouseX, mouseY, verticalAmount);
        }
        if (this.ruleList.handleMouseScroll(mouseX, mouseY, verticalAmount)) {
            return true;
        }
        boolean listScrolled = switch (this.activeSection) {
            case FILTERS -> this.filterList.handleMouseScroll(mouseX, mouseY, verticalAmount);
            case CONDITIONS -> this.conditionList.handleMouseScroll(mouseX, mouseY, verticalAmount);
            case ACTIONS -> this.actionList.handleMouseScroll(mouseX, mouseY, verticalAmount);
            case OVERVIEW -> false;
        };
        if (listScrolled) {
            return true;
        }
        Layout layout = layout();
        boolean overDetail = mouseX >= layout.rightX() && mouseX <= layout.rightX() + layout.rightW()
                && mouseY >= layout.detailTop() && mouseY <= layout.bottom();
        int maxScroll = maxDetailScroll(layout);
        if (!overDetail || maxScroll <= 0) {
            return false;
        }
        this.detailScroll = Math.clamp(this.detailScroll + (verticalAmount > 0 ? -SCROLL_STEP : SCROLL_STEP), 0, maxScroll);
        return true;
    }

    private void bindListeners() {
        this.ruleIdField.setResponder(value -> {
            if (this.syncing) {
                return;
            }
            AutomationRule rule = selectedRule();
            if (rule == null) {
                return;
            }
            rule.id = sanitizeRuleIdInput(this.ruleIdField, value);
            this.selectedRuleId = rule.id;
            markDirty();
            ruleEditing.refreshRuleRows();
        });
        this.ruleNameField.setResponder(value -> {
            if (this.syncing) {
                return;
            }
            AutomationRule rule = selectedRule();
            if (rule == null) {
                return;
            }
            rule.name = sanitizeFieldValue(this.ruleNameField, value);
            markDirty();
            ruleEditing.refreshRuleRows();
        });
        this.priorityField.setResponder(value -> updateRuleInt(value, RuleIntField.PRIORITY));
        this.cooldownField.setResponder(value -> updateRuleLong(value, RuleLongField.COOLDOWN));
        this.debounceField.setResponder(value -> updateRuleLong(value, RuleLongField.DEBOUNCE));
        this.rateCountField.setResponder(value -> updateRuleInt(value, RuleIntField.RATE_COUNT));
        this.rateWindowField.setResponder(value -> updateRuleLong(value, RuleLongField.RATE_WINDOW));

        this.filterValueField.setResponder(value -> {
            if (this.syncing) {
                return;
            }
            AutomationRule.EventFilter filter = selectedFilter();
            if (filter == null) {
                return;
            }
            filter.value = sanitizeFieldValue(this.filterValueField, value);
            markDirty();
            ruleEditing.refreshFilterRows();
        });

        this.conditionValueField.setResponder(value -> {
            if (this.syncing) {
                return;
            }
            AutomationRule.Condition condition = selectedCondition();
            if (condition == null) {
                return;
            }
            condition.value = sanitizeFieldValue(this.conditionValueField, value);
            markDirty();
            ruleEditing.refreshConditionRows();
        });

        this.conditionFieldManualField.setResponder(value -> {
            if (this.syncing) {
                return;
            }
            AutomationRule.Condition condition = selectedCondition();
            if (condition == null || condition.source != AutomationRule.ConditionSource.PLACEHOLDER || !this.placeholderConditionManualEntry) {
                return;
            }
            condition.field = normalizePlaceholderField(sanitizeFieldValue(this.conditionFieldManualField, value));
            markDirty();
            ruleEditing.refreshConditionRows();
            ruleEditing.syncConditionFields();
        });

        this.actionTargetField.setResponder(value -> {
            if (this.syncing) {
                return;
            }
            AutomationRule.Action action = selectedAction();
            if (action == null) {
                return;
            }
            action.target = sanitizeFieldValue(this.actionTargetField, value);
            markDirty();
            ruleEditing.refreshActionRows();
        });
        this.actionArgumentField.setResponder(value -> {
            if (this.syncing) {
                return;
            }
            AutomationRule.Action action = selectedAction();
            if (action == null) {
                return;
            }
            action.argument = sanitizeFieldValue(this.actionArgumentField, value);
            markDirty();
            ruleEditing.refreshActionRows();
        });
    }

    static final long TICK_MS = 50L;

    void syncSectionVisibility() {
        boolean hasRule = selectedRule() != null;
        boolean showFilters = this.activeSection == EditorSection.FILTERS;
        boolean showConditions = this.activeSection == EditorSection.CONDITIONS;
        boolean showActions = this.activeSection == EditorSection.ACTIONS;
        boolean hasFilter = selectedFilter() != null;
        boolean hasCondition = selectedCondition() != null;
        boolean hasAction = selectedAction() != null;

        AutomationTabPickers.setWidgetState(this.filterPickButton, showFilters, showFilters && hasRule && !pickers.filterListRows().isEmpty());
        AutomationTabPickers.setWidgetState(this.filterAddButton, showFilters, showFilters && hasRule);
        AutomationTabPickers.setWidgetState(this.filterDeleteButton, showFilters, showFilters && hasFilter);
        AutomationTabPickers.setWidgetState(this.filterFieldButton, showFilters && hasFilter, showFilters && hasFilter);
        AutomationTabPickers.setWidgetState(this.filterOperatorButton, showFilters && hasFilter, showFilters && hasFilter);
        AutomationTabPickers.setWidgetState(this.filterIgnoreCaseButton, showFilters && hasFilter, showFilters && hasFilter);
        AutomationTabPickers.setWidgetState(this.filterValueField, showFilters && hasFilter, showFilters && hasFilter);

        AutomationTabPickers.setWidgetState(this.conditionPickButton, showConditions, showConditions && hasRule && !pickers.conditionListRows().isEmpty());
        AutomationTabPickers.setWidgetState(this.conditionAddButton, showConditions, showConditions && hasRule);
        AutomationTabPickers.setWidgetState(this.conditionDeleteButton, showConditions, showConditions && hasCondition);
        AutomationTabPickers.setWidgetState(this.conditionSourceButton, showConditions && hasCondition, showConditions && hasCondition);
        boolean placeholderCondition = hasCondition && selectedCondition().source == AutomationRule.ConditionSource.PLACEHOLDER;
        boolean manualPlaceholder = placeholderCondition && this.placeholderConditionManualEntry;
        AutomationTabPickers.setWidgetState(this.conditionFieldButton, showConditions && hasCondition && !manualPlaceholder, showConditions && hasCondition && !manualPlaceholder);
        AutomationTabPickers.setWidgetState(this.conditionFieldModeButton, showConditions && placeholderCondition, showConditions && placeholderCondition);
        AutomationTabPickers.setWidgetState(this.conditionFieldManualField, showConditions && manualPlaceholder, showConditions && manualPlaceholder);
        AutomationTabPickers.setWidgetState(this.conditionOperatorButton, showConditions && hasCondition, showConditions && hasCondition);
        AutomationTabPickers.setWidgetState(this.conditionIgnoreCaseButton, showConditions && hasCondition, showConditions && hasCondition);
        AutomationTabPickers.setWidgetState(this.conditionValueField, showConditions && hasCondition, showConditions && hasCondition);

        AutomationTabPickers.setWidgetState(this.actionAddButton, showActions, showActions && hasRule);
        AutomationTabPickers.setWidgetState(this.actionDeleteButton, showActions, showActions && hasAction);
        AutomationTabPickers.setWidgetState(this.actionUpButton, showActions, showActions && hasAction && this.selectedActionIndex > 0);
        AutomationTabPickers.setWidgetState(this.actionDownButton, showActions, showActions && hasAction && ruleHasActionAfterSelection());
        AutomationTabPickers.setWidgetState(this.actionTypeButton, showActions && hasAction, showActions && hasAction);
        AutomationTabPickers.setWidgetState(this.actionTargetField, showActions && hasAction, showActions && hasAction);
        AutomationTabPickers.setWidgetState(this.actionArgumentField, showActions && hasAction, showActions && hasAction);
        AutomationTabPickers.setWidgetState(this.actionEnabledButton, showActions && hasAction, showActions && hasAction);

        AutomationTabPickers.setWidgetState(this.saveButton, true, hasRule || this.dirty);
        AutomationTabPickers.setWidgetState(this.testButton, true, hasRule);
    }

    private boolean ruleHasActionAfterSelection() {
        AutomationRule rule = selectedRule();
        return rule != null
                && rule.actions != null
                && this.selectedActionIndex >= 0
                && this.selectedActionIndex < rule.actions.size() - 1;
    }

    private void renderOverviewSummary(GuiGraphicsExtractor context,
                                       int x,
                                       int y,
                                       int width,
                                       int height,
                                       AutomationRule rule,
                                       AutomationEngine.RuleRuntimeSnapshot runtime) {
        int rowY = y;
        rowY = drawInfoLine(context, x, rowY, width, rule == null ? "Select a rule to edit automation details." : "Event: " + AutomationTabEditing.pretty(rule.eventType), 0xFFFFFFFF);
        if (rule != null) {
            rowY = drawInfoLine(context, x, rowY, width, "Filters: " + sizeOf(rule.eventFilters) + "  Conditions: " + sizeOf(rule.conditions) + "  Actions: " + sizeOf(rule.actions), 0xFFB8B8B8);
            rowY = drawInfoLine(context, x, rowY, width, "Priority " + rule.priority + "  Cooldown " + rule.cooldownMs + "ms  Debounce " + rule.debounceMs + "ms", 0xFFB8B8B8);
            rowY = drawInfoLine(context, x, rowY, width, actionHint(rule), 0xFF9FCFCF);
        }
        rowY += 6;
        rowY = drawExecutionSummary(context, x, rowY, width, runtime);
        rowY += 6;
        drawInfoLine(context, x, rowY, width, "Use the section tabs to focus on one editor at a time.", 0xFF9FCFCF);
    }

    private void renderActionsHelp(GuiGraphicsExtractor context,
                                   int x,
                                   int y,
                                   int width,
                                   int height,
                                   AutomationRule rule,
                                   AutomationEngine.RuleRuntimeSnapshot runtime) {
        int rowY = y;
        rowY = drawInfoLine(context, x, rowY, width, "Targets and arguments expand placeholders before dispatch.", 0xFFFFFFFF);
        rowY = drawInfoLine(context, x, rowY, width, "{event.*} reads the triggering event.", 0xFFB8B8B8);
        rowY = drawInfoLine(context, x, rowY, width, "{client.*}, {player.*}, {world.*} read live state.", 0xFFB8B8B8);
        rowY = drawInfoLine(context, x, rowY, width, "Regular macro placeholders like {player.name} still work.", 0xFFB8B8B8);
        rowY += 6;
        rowY = drawExecutionSummary(context, x, rowY, width, runtime);
        rowY += 6;
        int diagnosticsY = rowY + 14;
        int diagnosticsH = Math.max(24, height - (diagnosticsY - y));
        if (diagnosticsH > 24) {
            context.text(this.owner.workbenchTextRenderer(), "Recent Diagnostics", x, rowY, 0xFFFFFFFF);
            renderDiagnostics(context, x, diagnosticsY, width, diagnosticsH);
        }
    }

    private int drawExecutionSummary(GuiGraphicsExtractor context,
                                     int x,
                                     int y,
                                     int width,
                                     AutomationEngine.RuleRuntimeSnapshot runtime) {
        if (runtime.lastExecution() == null) {
            return drawInfoLine(context, x, y, width, "Last result: never executed", 0xFFB8B8B8);
        }
        AutomationEngine.ExecutionRecord last = runtime.lastExecution();
        int rowY = drawInfoLine(context, x, y, width, "Last result: " + (last.success() ? "OK" : "FAIL"), last.success() ? 0xFF70D070 : 0xFFFF8080);
        rowY = drawInfoLine(context, x, rowY, width, "Message: " + last.message(), 0xFFB8B8B8);
        rowY = drawInfoLine(context, x, rowY, width, "Event: " + last.eventSummary(), 0xFFB8B8B8);
        if (runtime.pendingDebounce()) {
            rowY = drawInfoLine(context, x, rowY, width, "Debounce pending until " + runtime.pendingDebounceDueAtMs(), 0xFFFFFF99);
        }
        return rowY;
    }

    private void renderFieldCatalog(GuiGraphicsExtractor context,
                                    int x,
                                    int y,
                                    int width,
                                    int height,
                                    List<AutomationFieldCatalog.FieldOption> options,
                                    String selectedKey) {
        if (options == null || options.isEmpty()) {
            context.text(this.owner.workbenchTextRenderer(), "No fields available.", x, y, 0xFF909090);
            return;
        }
        int x1 = Math.max(0, x - 1);
        int y1 = Math.max(0, y - 1);
        int x2 = Math.min(this.owner.width, x + width);
        int y2 = Math.min(this.owner.height, y + height);
        boolean scissor = x2 > x1 && y2 > y1;
        if (scissor) {
            context.enableScissor(x1, y1, x2, y2);
        }
        int rowY = y;
        for (AutomationFieldCatalog.FieldOption option : options) {
            if (rowY > y + height - 22) {
                break;
            }
            boolean selected = safe(selectedKey).equals(option.key());
            int titleColor = selected ? 0xFFFFFFFF : 0xFFB8E8FF;
            int descColor = selected ? 0xFFDFDFDF : 0xFF909090;
            context.text(this.owner.workbenchTextRenderer(),
                    trimToWidth(option.key() + " - " + option.label(), width),
                    x,
                    rowY,
                    titleColor);
            rowY += 12;
            rowY = drawWrapped(context, x + 6, rowY, width - 8, 3, option.description(), descColor) + 4;
        }
        if (scissor) {
            context.disableScissor();
        }
    }

    private int drawInfoLine(GuiGraphicsExtractor context, int x, int y, int width, String text, int color) {
        return drawWrapped(context, x, y, width, 3, text, color) + 4;
    }

    /** Draws text over as many lines as it needs, up to a limit, and returns the y below it. */
    private int drawWrapped(GuiGraphicsExtractor context, int x, int y, int width, int maxLines, String text, int color) {
        Font font = this.owner.workbenchTextRenderer();
        List<FormattedCharSequence> lines = font.split(Component.literal(text), Math.max(1, width));
        int shown = Math.min(maxLines, lines.size());
        for (int i = 0; i < shown; i++) {
            context.text(font, lines.get(i), x, y + i * LINE_H, color);
        }
        return y + shown * LINE_H;
    }

    private void renderDiagnostics(GuiGraphicsExtractor context, int x, int y, int width, int height) {
        List<AutomationEngine.LogEntry> logs = AutomationModule.INSTANCE.engine().getDiagnostics(DIAGNOSTIC_ROWS);
        if (logs.isEmpty()) {
            context.text(this.owner.workbenchTextRenderer(), "No diagnostics yet.", x, y, 0xFF909090);
            return;
        }
        int x1 = Math.max(0, x - 1);
        int y1 = Math.max(0, y - 1);
        int x2 = Math.min(this.owner.width, x + width);
        int y2 = Math.min(this.owner.height, y + height);
        boolean scissor = x2 > x1 && y2 > y1;
        if (scissor) {
            context.enableScissor(x1, y1, x2, y2);
        }
        int rowY = y;
        int lineHeight = 12;
        int visible = Math.max(1, Math.max(0, height - 4) / lineHeight);
        int start = Math.max(0, logs.size() - visible);
        for (int i = start; i < logs.size() && rowY < y + height - lineHeight; i++) {
            AutomationEngine.LogEntry log = logs.get(i);
            int color = switch (log.level()) {
                case "ERROR" -> 0xFFFF8080;
                case "WARN" -> 0xFFFFD17A;
                case "INFO" -> 0xFFB8E8B8;
                default -> 0xFFB8B8B8;
            };
            String prefix = log.ruleId() == null ? "" : "[" + log.ruleId() + "] ";
            String line = log.level() + " " + prefix + log.message();
            context.text(this.owner.workbenchTextRenderer(), trimToWidth(line, width), x, rowY, color);
            rowY += lineHeight;
        }
        if (scissor) {
            context.disableScissor();
        }
    }

    private void updateRuleInt(String raw, RuleIntField field) {
        if (this.syncing) {
            return;
        }
        AutomationRule rule = selectedRule();
        if (rule == null || raw == null || raw.isBlank()) {
            return;
        }
        try {
            int value = Integer.parseInt(raw.trim());
            switch (field) {
                case PRIORITY -> rule.priority = value;
                case RATE_COUNT -> rule.rateLimitCount = Math.max(0, value);
            }
            markDirty();
            if (field == RuleIntField.PRIORITY) {
                this.rules.sort((left, right) -> Integer.compare(right.priority, left.priority));
                ruleEditing.refreshRuleRows();
            }
        } catch (NumberFormatException ignored) {
        }
    }

    private void updateRuleLong(String raw, RuleLongField field) {
        if (this.syncing) {
            return;
        }
        AutomationRule rule = selectedRule();
        if (rule == null || raw == null || raw.isBlank()) {
            return;
        }
        try {
            long value = Long.parseLong(raw.trim());
            switch (field) {
                case COOLDOWN -> rule.cooldownMs = rule.eventType == AutomationEventType.TICK_INTERVAL
                        ? Math.max(0L, value) * TICK_MS : Math.max(0L, value);
                case DEBOUNCE -> rule.debounceMs = Math.max(0L, value);
                case RATE_WINDOW -> rule.rateLimitWindowMs = Math.max(0L, value);
            }
            markDirty();
        } catch (NumberFormatException ignored) {
        }
    }

    void markDirty() {
        this.dirty = true;
        previewRules();
        this.saveButton.active = true;
        this.statusMessage = "Unsaved changes are live in memory. Click Save Rules to persist them.";
        this.statusColor = 0xFFFFFF99;
    }

    void status(String message, int color) {
        this.statusMessage = message;
        this.statusColor = color;
    }

    int selectedRuleIndex() {
        if (this.selectedRuleId == null) {
            return this.rules.isEmpty() ? -1 : 0;
        }
        for (int i = 0; i < this.rules.size(); i++) {
            if (this.selectedRuleId.equals(this.rules.get(i).id)) {
                return i;
            }
        }
        return this.rules.isEmpty() ? -1 : 0;
    }

    AutomationRule selectedRule() {
        int index = selectedRuleIndex();
        if (index < 0 || index >= this.rules.size()) {
            return null;
        }
        return this.rules.get(index);
    }

    AutomationRule.EventFilter selectedFilter() {
        AutomationRule rule = selectedRule();
        if (rule == null || rule.eventFilters == null || this.selectedFilterIndex < 0 || this.selectedFilterIndex >= rule.eventFilters.size()) {
            return null;
        }
        return rule.eventFilters.get(this.selectedFilterIndex);
    }

    AutomationRule.Condition selectedCondition() {
        AutomationRule rule = selectedRule();
        if (rule == null || rule.conditions == null || this.selectedConditionIndex < 0 || this.selectedConditionIndex >= rule.conditions.size()) {
            return null;
        }
        return rule.conditions.get(this.selectedConditionIndex);
    }

    AutomationRule.Action selectedAction() {
        AutomationRule rule = selectedRule();
        if (rule == null || rule.actions == null || this.selectedActionIndex < 0 || this.selectedActionIndex >= rule.actions.size()) {
            return null;
        }
        return rule.actions.get(this.selectedActionIndex);
    }

    String filterFieldButtonLabel(AutomationRule.EventFilter filter) {
        AutomationFieldCatalog.FieldOption option = AutomationFieldCatalog.findEventFilterField(selectedRule() == null ? null : selectedRule().eventType, filter.field);
        return option == null ? "Field: " + safe(filter.field) : "Field: " + option.key();
    }

    String conditionFieldButtonLabel(AutomationRule.Condition condition) {
        AutomationFieldCatalog.FieldOption option = AutomationFieldCatalog.findConditionField(
                condition.source,
                selectedRule() == null ? null : selectedRule().eventType,
                condition.field
        );
        String field = option == null ? safe(condition.field) : option.key();
        return "Field: " + displayConditionField(condition.source, field);
    }

    private String filterFieldHelpText() {
        AutomationRule.EventFilter filter = selectedFilter();
        AutomationRule rule = selectedRule();
        if (filter == null || rule == null) {
            return "";
        }
        AutomationFieldCatalog.FieldOption option = AutomationFieldCatalog.findEventFilterField(rule.eventType, filter.field);
        if (option == null) {
            return "Choose a field from the picker to see what this event exposes.";
        }
        return option.key() + ": " + option.description();
    }

    private String conditionFieldHelpText() {
        AutomationRule.Condition condition = selectedCondition();
        AutomationRule rule = selectedRule();
        if (condition == null || rule == null) {
            return "";
        }
        AutomationFieldCatalog.FieldOption option = AutomationFieldCatalog.findConditionField(condition.source, rule.eventType, condition.field);
        if (option == null) {
            if (condition.source == AutomationRule.ConditionSource.PLACEHOLDER) {
                return "Use Pick for known tokens, or Manual to enter any placeholder token.";
            }
            return "Choose a field from the picker to see what the selected source exposes.";
        }
        return displayConditionField(condition.source, option.key()) + ": " + option.description();
    }

    void ensureConditionField(AutomationRule.Condition condition) {
        AutomationRule rule = selectedRule();
        if (condition == null || rule == null) {
            return;
        }
        if (AutomationFieldCatalog.findConditionField(condition.source, rule.eventType, condition.field) != null) {
            return;
        }
        if (condition.source == AutomationRule.ConditionSource.PLACEHOLDER) {
            String normalized = normalizePlaceholderField(condition.field);
            if (!normalized.isBlank()) {
                condition.field = normalized;
                return;
            }
        }
        if (condition.source == AutomationRule.ConditionSource.EVENT) {
            condition.field = defaultConditionFor(rule.eventType).field;
            return;
        }
        List<AutomationFieldCatalog.FieldOption> options = AutomationFieldCatalog.conditionFields(condition.source, rule.eventType);
        if (!options.isEmpty()) {
            condition.field = options.getFirst().key();
        }
    }

    void normalizeEventBoundFields(AutomationRule rule) {
        if (rule == null) {
            return;
        }
        if (rule.eventFilters != null) {
            for (AutomationRule.EventFilter filter : rule.eventFilters) {
                if (filter == null) {
                    continue;
                }
                if (AutomationFieldCatalog.findEventFilterField(rule.eventType, filter.field) == null) {
                    filter.field = defaultFilterFor(rule.eventType).field;
                }
            }
        }
        if (rule.conditions != null) {
            for (AutomationRule.Condition condition : rule.conditions) {
                ensureConditionField(condition);
            }
        }
    }

    private String sanitizeFieldValue(EditBox widget, String value) {
        String sanitized = sanitizeInlineText(value);
        if (!safe(value).equals(sanitized)) {
            this.syncing = true;
            widget.setValue(sanitized);
            this.syncing = false;
        }
        return sanitized;
    }

    private String sanitizeRuleIdInput(EditBox widget, String value) {
        String sanitized = sanitizeInlineText(value).trim()
                .toLowerCase(Locale.ROOT)
                .replaceAll("[^a-z0-9_.-]", "_");
        if (!safe(value).equals(sanitized)) {
            this.syncing = true;
            widget.setValue(sanitized);
            this.syncing = false;
        }
        return sanitized;
    }

    private me.m0dii.gui.local.ValidatedEditBox textField(int x, int y, int width, int maxLength, String placeholder) {
        me.m0dii.gui.local.ValidatedEditBox widget = new me.m0dii.gui.local.ValidatedEditBox(this.owner.workbenchTextRenderer(), x, y, width, FIELD_H, Component.literal(placeholder));
        widget.setMaxLength(maxLength);
        return widget;
    }

    private EditBox numberField(int x, int y, int width, int maxLength, String placeholder) {
        me.m0dii.gui.local.ValidatedEditBox widget = textField(x, y, width, maxLength, placeholder);
        widget.setFilter(value -> value == null || value.isEmpty() || value.chars().allMatch(Character::isDigit));
        return widget;
    }

    private EditBox signedNumberField(int x, int y, int width, int maxLength, String placeholder) {
        me.m0dii.gui.local.ValidatedEditBox widget = textField(x, y, width, maxLength, placeholder);
        widget.setFilter(value -> {
            if (value == null || value.isEmpty() || "-".equals(value)) {
                return true;
            }
            int start = value.startsWith("-") ? 1 : 0;
            return start < value.length() && value.substring(start).chars().allMatch(Character::isDigit);
        });
        return widget;
    }

    String trimToWidth(String raw, int maxWidth) {
        if (raw == null) {
            return "";
        }
        if (this.owner.workbenchTextRenderer().width(raw) <= maxWidth) {
            return raw;
        }
        String text = raw;
        while (text.length() > 4 && this.owner.workbenchTextRenderer().width(text + "...") > maxWidth) {
            text = text.substring(0, text.length() - 1);
        }
        return text + "...";
    }

    private <T extends AbstractWidget> T register(T widget) {
        this.widgets.add(widget);
        this.owner.addRenderableWidget(widget);
        return widget;
    }

    void previewRules() {
        AutomationModule.INSTANCE.engine().setRulesInMemory(this.rules);
    }

    private String actionArgumentLabel() {
        AutomationRule.Action action = selectedAction();
        if (action == null) {
            return "Argument";
        }
        return switch (action.type) {
            case TOGGLE_MODULE -> "State (on/off, optional)";
            case RUN_SCRIPT -> "Argument (optional)";
            case RUN_MACRO -> "Modifier / Notes (optional)";
            case SEND_CLIENT_COMMAND -> "Unused / Notes (optional)";
            case SHOW_MESSAGE -> "Options: actionbar, ping (optional)";
            default -> "Unused";
        };
    }

    private String actionTargetHint() {
        AutomationRule.Action action = selectedAction();
        if (action == null) {
            return "Select an action to edit its target.";
        }
        return switch (action.type) {
            case RUN_MACRO -> "Target is a macro id from the Macros tab. Placeholders can build the id.";
            case RUN_SCRIPT -> "Target is a file in config/m0-dev-tools/scripts. Placeholders can change the file name.";
            case SEND_CLIENT_COMMAND -> "Target is a client command or chat message. Placeholders expand before sending.";
            case TOGGLE_MODULE -> "Target is a module id; argument can force on/off. Both can use placeholders.";
            case SHOW_MESSAGE -> "Target is text only you see, e.g. 'Mentioned: {event.message}'. Placeholders expand.";
            default -> "Use the rule editor for this action.";
        };
    }

    private Layout layout() {
        int left = this.owner.contentLeft();
        int top = this.owner.contentTop();
        int right = this.owner.contentRight();
        int bottom = this.owner.contentBottom();
        boolean narrow = this.owner.contentWidth() < MASTER_DETAIL_MIN_W;

        int leftW = narrow ? this.owner.contentWidth() : Math.clamp(Math.round(this.owner.contentWidth() * 0.27f), 140, 220);
        int listButtonRows = leftW < 220 ? 2 : 1;
        int listY = top + listButtonRows * (BUTTON_H + Theme.GAP_S);
        int rightX = narrow ? left : left + leftW + GAP;
        int rightW = right - rightX - (narrow ? 0 : 6);
        int detailTop = top + BUTTON_H + Theme.GAP_S;

        int headerY = detailTop - this.detailScroll;
        int headerH = 126;
        int columnW = (rightW - GAP) / 2;
        int rightX2 = rightX + columnW + GAP;
        int fieldW = Math.max(20, columnW - 20);
        int numericW = Math.max(20, (rightW - 24 - (PANEL_GAP * 4)) / 5);
        int numberRowY = headerY + 92;
        int contentY = headerY + headerH + PANEL_GAP;
        int contentH = SECTION_H;
        return new Layout(narrow, left, top, leftW, listY, rightX, rightW, detailTop, bottom,
                headerY, headerH, columnW, rightX2, fieldW,
                numericW, numberRowY,
                rightX, contentY, contentH,
                rightX, contentY, contentH,
                rightX, contentY, contentH,
                rightX2, contentY, contentH);
    }

    private int maxDetailScroll(Layout layout) {
        int unscrolledBottom = layout.actionsY() + this.detailScroll + layout.actionsH();
        return Math.max(0, unscrolledBottom - layout.bottom());
    }

    /** Records each widget's group and unscrolled position; called once after all widgets are created. */
    private void classifyWidgets(Layout layout) {
        for (AbstractWidget widget : this.widgets) {
            WidgetGroup group;
            if (widget == this.newRuleButton || widget == this.duplicateRuleButton
                    || widget == this.deleteRuleButton || widget == this.reloadButton) {
                group = WidgetGroup.LIST;
            } else if (widget.getY() < layout.detailTop()) {
                group = WidgetGroup.TABS;
            } else {
                group = WidgetGroup.DETAIL;
            }
            this.placedWidgets.add(new Placed(widget, group, widget.getX(), widget.getY()));
        }
    }

    /**
     * Applies scrolling and the narrow master/detail switch by moving widgets; widgets that are out of view are
     * parked off-screen so their visibility flags (owned by the section logic) stay untouched.
     */
    private void applyWidgetPlacement(Layout layout) {
        this.detailScroll = Math.clamp(this.detailScroll, 0, maxDetailScroll(layout));
        boolean showList = !layout.narrow() || !this.narrowShowDetail;
        boolean showDetail = !layout.narrow() || this.narrowShowDetail;
        for (Placed placed : this.placedWidgets) {
            AbstractWidget widget = placed.widget();
            boolean shown = placed.group() == WidgetGroup.LIST ? showList : showDetail;
            int y = placed.group() == WidgetGroup.DETAIL ? placed.baseY() - this.detailScroll : placed.baseY();
            boolean inView = placed.group() != WidgetGroup.DETAIL
                    || (y >= layout.detailTop() && y + widget.getHeight() <= layout.bottom());
            if (shown && inView) {
                widget.setX(placed.baseX());
                widget.setY(y);
            } else {
                widget.setX(PARKED);
                widget.setY(PARKED);
            }
        }
    }
}
