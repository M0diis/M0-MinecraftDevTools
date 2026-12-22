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

/** Split out of {@link MacroWorkbenchAutomationTab}. */
final class AutomationTabPickers {
    private final MacroWorkbenchAutomationTab owner;

    AutomationTabPickers(MacroWorkbenchAutomationTab owner) {
        this.owner = owner;
    }

    private static final int FILTER_PICKER_W = 320;
    private static final int FILTER_PICKER_H = 220;
    private static final int CONDITION_PICKER_W = 320;
    private static final int CONDITION_PICKER_H = 220;
    private static final int FIELD_PICKER_H = 244;
    private static final int MODAL_SCRIM_COLOR = 0xC0000000;
    private List<AutomationFieldCatalog.FieldOption> fieldPickerSourceOptions = List.of();
    private List<AutomationFieldCatalog.FieldOption> fieldPickerOptions = List.of();

    /** "+ New" asks first: a blank rule, or one of the ready-made templates. */
    void openTemplatePicker() {
        closeActiveOverlay();
        List<String> rows = new ArrayList<>();
        rows.add("Blank rule");
        for (AutomationTemplates.Template template : AutomationTemplates.ALL) {
            rows.add(template.title());
        }
        owner.templatePickerList.setRows(rows);
        owner.templatePickerList.setSelectedIndex(0);
        owner.templatePickerOpen = true;
    }

    void renderTemplatePicker(GuiGraphicsExtractor context, int mouseX, int mouseY) {
        FilterPickerLayout layout = filterPickerLayout();
        context.fill(0, 0, owner.owner.width, owner.owner.height, MODAL_SCRIM_COLOR);
        UiForms.drawPanel(context, layout.x(), layout.y(), layout.width(), layout.height());
        context.text(owner.owner.workbenchTextRenderer(), "New Rule", layout.x() + 10, layout.y() + 8, 0xFFFFFFFF);
        context.text(owner.owner.workbenchTextRenderer(), "Start blank, or from a ready-made template.", layout.x() + 10, layout.y() + 22, 0xFFB8B8B8);
        context.text(owner.owner.workbenchTextRenderer(), "Close", layout.closeX(), layout.y() + 8, 0xFFFFFFFF);
        owner.templatePickerList.setBounds(layout.listX(), layout.listY(), layout.listW(), layout.listH());
        owner.templatePickerList.extractRenderState(context, owner.owner.workbenchTextRenderer(), mouseX, mouseY);
    }

    boolean handleTemplatePickerClick(double mouseX, double mouseY, int button) {
        if (button != InputConstants.MOUSE_BUTTON_LEFT) {
            return true;
        }
        FilterPickerLayout layout = filterPickerLayout();
        if (contains(mouseX, mouseY, layout.closeX(), layout.y() + 6, 38, 12)) {
            owner.templatePickerOpen = false;
            return true;
        }
        if (owner.templatePickerList.handleMouseClick(mouseX, mouseY)) {
            if (owner.templatePickerList.lastClickWasScrollbar()) {
                return true;
            }
            int index = owner.templatePickerList.selectedIndex();
            owner.templatePickerOpen = false;
            if (index == 0) {
                owner.ruleEditing.createRule();
            } else if (index > 0 && index <= AutomationTemplates.ALL.size()) {
                owner.ruleEditing.createRuleFromTemplate(AutomationTemplates.ALL.get(index - 1));
            }
            return true;
        }
        if (!contains(mouseX, mouseY, layout.x(), layout.y(), layout.width(), layout.height())) {
            owner.templatePickerOpen = false;
        }
        return true;
    }

    void openFilterFieldPicker() {
        AutomationRule rule = owner.selectedRule();
        AutomationRule.EventFilter filter = owner.selectedFilter();
        if (rule == null || filter == null) {
            return;
        }
        openFieldPicker(FieldPickerMode.FILTER_FIELD, AutomationFieldCatalog.eventFilterFields(rule.eventType), filter.field);
    }

    void openConditionFieldPicker() {
        AutomationRule rule = owner.selectedRule();
        AutomationRule.Condition condition = owner.selectedCondition();
        if (rule == null || condition == null) {
            return;
        }
        openFieldPicker(FieldPickerMode.CONDITION_FIELD, AutomationFieldCatalog.conditionFields(condition.source, rule.eventType), condition.field);
    }

    private void openFieldPicker(FieldPickerMode mode, List<AutomationFieldCatalog.FieldOption> options, String currentField) {
        owner.fieldPickerMode = mode;
        owner.fieldPickerOpen = true;
        owner.filterPickerOpen = false;
        owner.conditionPickerOpen = false;
        this.fieldPickerSourceOptions = withCurrentCustomOption(options, normalizePlaceholderField(currentField));
        owner.fieldPickerSearchQuery = "";
        owner.syncing = true;
        owner.fieldPickerSearchField.setValue("");
        owner.syncing = false;
        owner.fieldPickerSearchField.setFocused(fieldPickerShowsSearch());
        refreshFieldPickerRows(currentField);
    }

    void openFilterPicker() {
        if (owner.selectedRule() == null || owner.selectedRule().eventFilters == null || owner.selectedRule().eventFilters.isEmpty()) {
            return;
        }
        closeFieldPicker();
        owner.filterPickerOpen = true;
        owner.conditionPickerOpen = false;
        owner.filterPickerList.setRows(filterListRows());
        owner.filterPickerList.setSelectedIndex(owner.selectedFilterIndex);
    }

    void renderFilterPicker(GuiGraphicsExtractor context, int mouseX, int mouseY) {
        FilterPickerLayout layout = filterPickerLayout();
        context.fill(0, 0, owner.owner.width, owner.owner.height, MODAL_SCRIM_COLOR);
        UiForms.drawPanel(context, layout.x(), layout.y(), layout.width(), layout.height());
        context.text(owner.owner.workbenchTextRenderer(), "Select Filter", layout.x() + 10, layout.y() + 8, 0xFFFFFFFF);
        context.text(owner.owner.workbenchTextRenderer(), "Click a filter to edit it.", layout.x() + 10, layout.y() + 22, 0xFFB8B8B8);
        context.text(owner.owner.workbenchTextRenderer(), "Close", layout.closeX(), layout.y() + 8, 0xFFFFFFFF);
        owner.filterPickerList.setBounds(layout.listX(), layout.listY(), layout.listW(), layout.listH());
        owner.filterPickerList.extractRenderState(context, owner.owner.workbenchTextRenderer(), mouseX, mouseY);
    }

    boolean handleFilterPickerClick(double mouseX, double mouseY, int button) {
        if (button != InputConstants.MOUSE_BUTTON_LEFT) {
            return true;
        }
        FilterPickerLayout layout = filterPickerLayout();
        if (contains(mouseX, mouseY, layout.closeX(), layout.y() + 6, 38, 12)) {
            owner.filterPickerOpen = false;
            return true;
        }
        if (owner.filterPickerList.handleMouseClick(mouseX, mouseY)) {
            if (owner.filterPickerList.lastClickWasScrollbar()) {
                return true;
            }
            owner.selectedFilterIndex = owner.filterPickerList.selectedIndex();
            owner.ruleEditing.syncFilterFields();
            owner.filterPickerOpen = false;
            return true;
        }
        if (!contains(mouseX, mouseY, layout.x(), layout.y(), layout.width(), layout.height())) {
            owner.filterPickerOpen = false;
            return true;
        }
        return true;
    }

    void closeActiveOverlay() {
        owner.templatePickerOpen = false;
        closeFieldPicker();
        owner.filterPickerOpen = false;
        owner.conditionPickerOpen = false;
    }

    void openConditionPicker() {
        if (owner.selectedRule() == null || owner.selectedRule().conditions == null || owner.selectedRule().conditions.isEmpty()) {
            return;
        }
        closeFieldPicker();
        owner.conditionPickerOpen = true;
        owner.filterPickerOpen = false;
        owner.conditionPickerList.setRows(conditionListRows());
        owner.conditionPickerList.setSelectedIndex(owner.selectedConditionIndex);
    }

    void renderConditionPicker(GuiGraphicsExtractor context, int mouseX, int mouseY) {
        ConditionPickerLayout layout = conditionPickerLayout();
        context.fill(0, 0, owner.owner.width, owner.owner.height, MODAL_SCRIM_COLOR);
        UiForms.drawPanel(context, layout.x(), layout.y(), layout.width(), layout.height());
        context.text(owner.owner.workbenchTextRenderer(), "Select Condition", layout.x() + 10, layout.y() + 8, 0xFFFFFFFF);
        context.text(owner.owner.workbenchTextRenderer(), "Click a condition to edit it.", layout.x() + 10, layout.y() + 22, 0xFFB8B8B8);
        context.text(owner.owner.workbenchTextRenderer(), "Close", layout.closeX(), layout.y() + 8, 0xFFFFFFFF);
        owner.conditionPickerList.setBounds(layout.listX(), layout.listY(), layout.listW(), layout.listH());
        owner.conditionPickerList.extractRenderState(context, owner.owner.workbenchTextRenderer(), mouseX, mouseY);
    }

    boolean handleConditionPickerClick(double mouseX, double mouseY, int button) {
        if (button != InputConstants.MOUSE_BUTTON_LEFT) {
            return true;
        }
        ConditionPickerLayout layout = conditionPickerLayout();
        if (contains(mouseX, mouseY, layout.closeX(), layout.y() + 6, 38, 12)) {
            owner.conditionPickerOpen = false;
            return true;
        }
        if (owner.conditionPickerList.handleMouseClick(mouseX, mouseY)) {
            if (owner.conditionPickerList.lastClickWasScrollbar()) {
                return true;
            }
            owner.selectedConditionIndex = owner.conditionPickerList.selectedIndex();
            owner.ruleEditing.syncConditionFields();
            owner.conditionPickerOpen = false;
            return true;
        }
        if (!contains(mouseX, mouseY, layout.x(), layout.y(), layout.width(), layout.height())) {
            owner.conditionPickerOpen = false;
            return true;
        }
        return true;
    }

    void renderFieldPicker(GuiGraphicsExtractor context, int mouseX, int mouseY) {
        FieldPickerLayout layout = fieldPickerLayout();
        context.fill(0, 0, owner.owner.width, owner.owner.height, MODAL_SCRIM_COLOR);
        UiForms.drawPanel(context, layout.x(), layout.y(), layout.width(), layout.height());
        context.text(owner.owner.workbenchTextRenderer(), fieldPickerTitle(), layout.x() + 10, layout.y() + 8, 0xFFFFFFFF);
        context.text(owner.owner.workbenchTextRenderer(), owner.trimToWidth(fieldPickerSubtitle(), layout.width() - 72), layout.x() + 10, layout.y() + 22, 0xFFB8B8B8);
        context.text(owner.owner.workbenchTextRenderer(), "Close", layout.closeX(), layout.y() + 8, 0xFFFFFFFF);
        int listY = layout.listY();
        int listH = layout.listH();
        if (fieldPickerShowsSearch()) {
            owner.fieldPickerSearchField.setX(layout.listX());
            owner.fieldPickerSearchField.setY(layout.listY());
            owner.fieldPickerSearchField.setWidth(layout.listW());
            owner.fieldPickerSearchField.extractRenderState(context, mouseX, mouseY, 0.0F);
            listY += 24;
            listH -= 24;
        }
        owner.fieldPickerList.setBounds(layout.listX(), listY, layout.listW(), listH);
        owner.fieldPickerList.extractRenderState(context, owner.owner.workbenchTextRenderer(), mouseX, mouseY);

        AutomationFieldCatalog.FieldOption option = selectedFieldPickerOption();
        if (option != null) {
            String key = fieldPickerShowsSearch() ? formatPlaceholderKey(option.key()) : option.key();
            context.text(
                    owner.owner.workbenchTextRenderer(),
                    owner.trimToWidth(key + ": " + option.description(), layout.width() - 20),
                    layout.x() + 10,
                    layout.footerY(),
                    0xFF909090
            );
        }
    }

    boolean handleFieldPickerClick(double mouseX, double mouseY, int button) {
        if (button != InputConstants.MOUSE_BUTTON_LEFT) {
            return true;
        }
        FieldPickerLayout layout = fieldPickerLayout();
        if (contains(mouseX, mouseY, layout.closeX(), layout.y() + 6, 38, 12)) {
            closeFieldPicker();
            return true;
        }
        if (fieldPickerShowsSearch()) {
            boolean insideSearch = contains(mouseX, mouseY,
                    owner.fieldPickerSearchField.getX(),
                    owner.fieldPickerSearchField.getY(),
                    owner.fieldPickerSearchField.getWidth(),
                    owner.fieldPickerSearchField.getHeight());
            owner.fieldPickerSearchField.setFocused(insideSearch);
            if (insideSearch) {
                return true;
            }
        }
        if (owner.fieldPickerList.handleMouseClick(mouseX, mouseY)) {
            if (owner.fieldPickerList.lastClickWasScrollbar()) {
                return true;
            }
            applyFieldPickerSelection(owner.fieldPickerList.selectedIndex());
            closeFieldPicker();
            return true;
        }
        if (!contains(mouseX, mouseY, layout.x(), layout.y(), layout.width(), layout.height())) {
            closeFieldPicker();
            return true;
        }
        return true;
    }

    static void setWidgetState(AbstractWidget widget, boolean visible, boolean active) {
        widget.visible = visible;
        widget.active = visible && active;
    }

    static void setVisible(AbstractWidget widget, boolean visible) {
        widget.visible = visible;
        widget.active = visible;
    }

    List<String> filterListRows() {
        List<String> rows = new ArrayList<>();
        AutomationRule rule = owner.selectedRule();
        if (rule != null && rule.eventFilters != null) {
            for (AutomationRule.EventFilter filter : rule.eventFilters) {
                rows.add(filterSummary(filter));
            }
        }
        return rows;
    }

    List<String> conditionListRows() {
        List<String> rows = new ArrayList<>();
        AutomationRule rule = owner.selectedRule();
        if (rule != null && rule.conditions != null) {
            for (AutomationRule.Condition condition : rule.conditions) {
                rows.add(conditionSummary(condition));
            }
        }
        return rows;
    }

    private List<String> fieldPickerRows(List<AutomationFieldCatalog.FieldOption> options) {
        List<String> rows = new ArrayList<>();
        for (AutomationFieldCatalog.FieldOption option : options) {
            if (fieldPickerShowsSearch()) {
                rows.add(formatPlaceholderKey(option.key()));
            } else if (option.label().equals(option.key())) {
                rows.add(option.key());
            } else {
                rows.add(option.label() + " [" + option.key() + "]");
            }
        }
        return rows;
    }

    void refreshFieldPickerRows(String currentField) {
        String normalizedCurrent = normalizePlaceholderField(currentField);
        List<AutomationFieldCatalog.FieldOption> filtered = this.fieldPickerSourceOptions;
        if (fieldPickerShowsSearch()) {
            String query = safe(owner.fieldPickerSearchQuery).trim().toLowerCase(Locale.ROOT);
            if (!query.isEmpty()) {
                filtered = this.fieldPickerSourceOptions.stream()
                        .filter(option -> option.key().toLowerCase(Locale.ROOT).contains(query)
                                || option.label().toLowerCase(Locale.ROOT).contains(query)
                                || option.description().toLowerCase(Locale.ROOT).contains(query))
                        .sorted(Comparator.comparing(AutomationFieldCatalog.FieldOption::key))
                        .toList();
            } else {
                filtered = this.fieldPickerSourceOptions.stream()
                        .sorted(Comparator.comparing(AutomationFieldCatalog.FieldOption::key))
                        .toList();
            }
        }
        this.fieldPickerOptions = filtered;
        owner.fieldPickerList.setRows(fieldPickerRows(this.fieldPickerOptions));
        owner.fieldPickerList.setSelectedIndex(fieldOptionIndex(this.fieldPickerOptions, normalizedCurrent));
    }

    private List<AutomationFieldCatalog.FieldOption> withCurrentCustomOption(List<AutomationFieldCatalog.FieldOption> options, String currentField) {
        if (currentField == null || currentField.isBlank()) {
            return options;
        }
        if (fieldOptionIndex(options, currentField) >= 0) {
            return options;
        }
        ArrayList<AutomationFieldCatalog.FieldOption> copy = new ArrayList<>(options.size() + 1);
        copy.add(new AutomationFieldCatalog.FieldOption(currentField, "Custom / Loaded Field", "This rule uses a field that is not in the current preset list."));
        copy.addAll(options);
        return List.copyOf(copy);
    }

    private int fieldOptionIndex(List<AutomationFieldCatalog.FieldOption> options, String key) {
        if (key == null || key.isBlank()) {
            return 0;
        }
        for (int i = 0; i < options.size(); i++) {
            if (key.equals(options.get(i).key())) {
                return i;
            }
        }
        return 0;
    }

    private AutomationFieldCatalog.FieldOption selectedFieldPickerOption() {
        int index = owner.fieldPickerList.selectedIndex();
        if (index < 0 || index >= this.fieldPickerOptions.size()) {
            return null;
        }
        return this.fieldPickerOptions.get(index);
    }

    String currentFieldPickerValue() {
        return switch (owner.fieldPickerMode) {
            case FILTER_FIELD -> {
                AutomationRule.EventFilter filter = owner.selectedFilter();
                yield filter == null ? "" : filter.field;
            }
            case CONDITION_FIELD -> {
                AutomationRule.Condition condition = owner.selectedCondition();
                yield condition == null ? "" : condition.field;
            }
            case NONE -> "";
        };
    }

    boolean fieldPickerShowsSearch() {
        AutomationRule.Condition condition = owner.selectedCondition();
        return owner.fieldPickerMode == FieldPickerMode.CONDITION_FIELD
                && condition != null
                && condition.source == AutomationRule.ConditionSource.PLACEHOLDER;
    }

    private void closeFieldPicker() {
        owner.fieldPickerOpen = false;
        owner.fieldPickerMode = FieldPickerMode.NONE;
        owner.fieldPickerSearchField.setFocused(false);
    }

    private void applyFieldPickerSelection(int index) {
        if (index < 0 || index >= this.fieldPickerOptions.size()) {
            return;
        }
        AutomationFieldCatalog.FieldOption option = this.fieldPickerOptions.get(index);
        switch (owner.fieldPickerMode) {
            case FILTER_FIELD -> {
                AutomationRule.EventFilter filter = owner.selectedFilter();
                if (filter == null) {
                    return;
                }
                filter.field = option.key();
                owner.markDirty();
                owner.ruleEditing.refreshFilterRows();
                owner.ruleEditing.syncFilterFields();
            }
            case CONDITION_FIELD -> {
                AutomationRule.Condition condition = owner.selectedCondition();
                if (condition == null) {
                    return;
                }
                condition.field = option.key();
                owner.markDirty();
                owner.ruleEditing.refreshConditionRows();
                owner.ruleEditing.syncConditionFields();
            }
            case NONE -> {
            }
        }
    }

    private String fieldPickerTitle() {
        return switch (owner.fieldPickerMode) {
            case FILTER_FIELD -> "Select Filter Field";
            case CONDITION_FIELD -> "Select Condition Field";
            case NONE -> "Select Field";
        };
    }

    private String fieldPickerSubtitle() {
        AutomationRule rule = owner.selectedRule();
        AutomationRule.Condition condition = owner.selectedCondition();
        return switch (owner.fieldPickerMode) {
            case FILTER_FIELD -> rule == null
                    ? "Pick one of the fields exposed by the selected event."
                    : "Event " + rule.eventType.name() + " exposes these filterable fields.";
            case CONDITION_FIELD -> rule == null || condition == null
                    ? "Pick one of the fields exposed by the selected source."
                    : condition.source == AutomationRule.ConditionSource.PLACEHOLDER
                    ? "Search and select a macro placeholder token for this condition."
                    : condition.source.name() + " exposes these fields for " + rule.eventType.name() + ".";
            case NONE -> "Pick a field.";
        };
    }

    private FilterPickerLayout filterPickerLayout() {
        int width = Math.min(FILTER_PICKER_W, owner.owner.width - 40);
        int height = Math.min(FILTER_PICKER_H, owner.owner.height - 40);
        int x = (owner.owner.width - width) / 2;
        int y = (owner.owner.height - height) / 2;
        return new FilterPickerLayout(x, y, width, height, x + 10, y + 40, width - 20, height - 50, x + width - 48);
    }

    private ConditionPickerLayout conditionPickerLayout() {
        int width = Math.min(CONDITION_PICKER_W, owner.owner.width - 40);
        int height = Math.min(CONDITION_PICKER_H, owner.owner.height - 40);
        int x = (owner.owner.width - width) / 2;
        int y = (owner.owner.height - height) / 2;
        return new ConditionPickerLayout(x, y, width, height, x + 10, y + 40, width - 20, height - 50, x + width - 48);
    }

    private FieldPickerLayout fieldPickerLayout() {
        int width = Math.min(MacroWorkbenchAutomationTab.FIELD_PICKER_W, owner.owner.width - 40);
        int height = Math.min(FIELD_PICKER_H, owner.owner.height - 40);
        int x = (owner.owner.width - width) / 2;
        int y = (owner.owner.height - height) / 2;
        return new FieldPickerLayout(x, y, width, height, x + 10, y + 40, width - 20, height - 64, y + height - 16, x + width - 48);
    }

    private static boolean contains(double mouseX, double mouseY, int x, int y, int width, int height) {
        return mouseX >= x && mouseX <= x + width && mouseY >= y && mouseY <= y + height;
    }
}
