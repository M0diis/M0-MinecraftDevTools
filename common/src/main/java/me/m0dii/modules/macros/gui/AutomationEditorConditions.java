package me.m0dii.modules.macros.gui;

import me.m0dii.modules.macros.gui.AutomationEditorScreen.Spec;
import me.m0dii.modules.macros.gui.AutomationEditorScreen.Opt;
import me.m0dii.modules.macros.gui.AutomationEditorScreen.DynLabel;
import me.m0dii.modules.macros.gui.AutomationEditorScreen.Btn;
import me.m0dii.modules.macros.gui.AutomationEditorScreen.Bar;
import com.mojang.blaze3d.platform.InputConstants;
import me.m0dii.gui.theme.SidebarNavButton;
import me.m0dii.gui.theme.Theme;
import me.m0dii.gui.theme.ThemeDraw;
import me.m0dii.gui.theme.ThemedScreen;
import me.m0dii.gui.theme.ThemedWidgets;
import me.m0dii.modules.Module;
import me.m0dii.modules.automation.AutomationActionType;
import me.m0dii.modules.automation.AutomationCron;
import me.m0dii.modules.automation.AutomationEngine;
import me.m0dii.modules.automation.AutomationEvent;
import me.m0dii.modules.automation.AutomationEventType;
import me.m0dii.modules.automation.AutomationFieldCatalog;
import me.m0dii.modules.automation.AutomationModule;
import me.m0dii.modules.automation.AutomationRegex;
import me.m0dii.modules.automation.AutomationRule;
import me.m0dii.modules.automation.AutomationTemplates;
import me.m0dii.modules.automation.EventBus;
import me.m0dii.modules.clickgui.ModuleRegistry;
import me.m0dii.modules.macros.MacroDataHandler;
import me.m0dii.modules.macros.MacroPlaceholders;
import me.m0dii.modules.macros.PlaceholderAssist;
import me.m0dii.modules.scripting.ScriptStorage;
import me.m0dii.modules.variables.UserVariables;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.IntSupplier;
import java.util.function.Supplier;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

import static me.m0dii.modules.macros.gui.MacroWorkbenchAutomationSupport.safe;

/** Split out of {@link AutomationEditorScreen}. */
final class AutomationEditorConditions {
    private final AutomationEditorScreen owner;

    AutomationEditorConditions(AutomationEditorScreen owner) {
        this.owner = owner;
    }

    private final Map<Object, String> regexSamples = new IdentityHashMap<>();

    int conditionTree(AutomationRule rule, int w, int y) {
        // Root header: how the top-level rows combine.
        y = owner.headerRow(0, w, y, AutomationEditorScreen.modeLabel(rule.conditionMode), AutomationEditorScreen.modeShort(rule.conditionMode), AutomationEditorScreen.modeOptions(), rule.conditionMode.name(), v -> {
            rule.conditionMode = AutomationRule.GroupMode.valueOf(v);
            owner.touch();
            owner.rebuildRight();
        }, new Btn("+ Condition", 86, false, () -> {
            rule.conditions.add(newCondition(rule));
            owner.touch();
            owner.rebuildRight();
        }), new Btn("+ Group", 70, false, () -> {
            AutomationRule.Condition g = AutomationRule.Condition.group(AutomationRule.GroupMode.ANY);
            g.children.add(newCondition(rule));
            rule.conditions.add(g);
            owner.touch();
            owner.rebuildRight();
        }));
        if (rule.conditions.isEmpty()) {
            owner.label("No conditions: only the event filters decide.", 0, y + 4, Theme.TEXT_DIM);
            y += AutomationEditorScreen.ROW_H;
        } else {
            y = conditionList(rule, rule.conditions, 1, w, y);
            int top = y;
            owner.dynLabels.add(new DynLabel(0, top, w, 2, () -> "Reads as:  " + owner.expression(rule.conditions, rule.conditionMode, true),
                    () -> Theme.TEXT_DIM));
            y += 26;
        }
        return y;
    }

    AutomationRule.Condition newCondition(AutomationRule rule) {
        AutomationRule.Condition c = new AutomationRule.Condition();
        c.source = AutomationRule.ConditionSource.PLAYER;
        c.field = "health";
        c.operator = AutomationRule.Operator.LESS_THAN;
        c.value = "10";
        return c;
    }

    int conditionList(AutomationRule rule, List<AutomationRule.Condition> list, int depth, int w, int y) {
        for (int i = 0; i < list.size(); i++) {
            AutomationRule.Condition c = list.get(i);
            int index = i;
            if (c.isGroup()) {
                y = groupBlock(rule, list, c, index, depth, w, y);
            } else {
                y = leafRow(rule, c, null, w, y, depth * AutomationEditorScreen.INDENT, () -> list.remove(index));
            }
        }
        return y;
    }

    private int groupBlock(AutomationRule rule, List<AutomationRule.Condition> parentList, AutomationRule.Condition group,
                           int index, int depth, int w, int y) {
        int x = depth * AutomationEditorScreen.INDENT;
        int barTop = y;
        y = owner.headerRow(x, w, y, AutomationEditorScreen.modeLabel(group.mode), AutomationEditorScreen.modeShort(group.mode), AutomationEditorScreen.modeOptions(), group.mode.name(), v -> {
            group.mode = AutomationRule.GroupMode.valueOf(v);
            owner.touch();
            owner.rebuildRight();
        }, new Btn("+ Cond", 54, false, () -> {
            group.children.add(newCondition(rule));
            owner.touch();
            owner.rebuildRight();
        }), new Btn("+ Group", 56, false, () -> {
            AutomationRule.Condition g = AutomationRule.Condition.group(AutomationRule.GroupMode.ALL);
            g.children.add(newCondition(rule));
            group.children.add(g);
            owner.touch();
            owner.rebuildRight();
        }), new Btn("x", 20, true, () -> {
            parentList.remove(index);
            owner.touch();
            owner.rebuildRight();
        }));
        if (group.children.isEmpty()) {
            owner.label("(empty group, add a condition)", x + AutomationEditorScreen.INDENT, y + 4, Theme.WARNING);
            y += AutomationEditorScreen.ROW_H;
        } else {
            y = conditionList(rule, group.children, depth + 1, w, y);
        }
        owner.bars.add(new Bar(x + 6, barTop + 2, y - 2, groupColor(group.mode)));
        return y;
    }

    static int groupColor(AutomationRule.GroupMode mode) {
        return switch (mode) {
            case ALL -> Theme.ACCENT;
            case ANY -> Theme.WARNING;
            case NONE -> Theme.DANGER;
        };
    }

    /**
     * One test row. Pass either {@code cond} (a condition, with a source) or {@code filter} (an event filter);
     * returns the next y.
     */
    private int leafRow(AutomationRule rule, AutomationRule.Condition cond, AutomationRule.EventFilter filter,
                        int w, int y, int indent, Runnable remover) {
        boolean isCond = cond != null;
        int avail = w - indent;
        int x = indent;

        Supplier<List<AutomationFieldCatalog.FieldOption>> fieldCatalog = isCond
                ? () -> AutomationFieldCatalog.conditionFields(cond.source, rule.eventType)
                : () -> AutomationFieldCatalog.eventFilterFields(rule.eventType);

        boolean compact = avail < 400;   // narrow pane: source + field on one row, operator + value on the next
        int srcW = isCond ? (compact ? 66 : Math.max(58, avail * 12 / 100)) : 0;
        int opW = compact ? 100 : Math.max(92, avail * 17 / 100);
        int closeW = 20;
        int fieldW = compact
                ? Math.max(50, avail - (isCond ? srcW + 2 : 0) - 44)
                : Math.max(70, avail * (isCond ? 22 : 28) / 100);

        if (isCond) {
            owner.put(owner.drop(AutomationEditorScreen.pretty(cond.source), srcW, AutomationEditorScreen.sourceOptions(), cond.source.name(), v -> {
                AutomationRule.ConditionSource next = AutomationRule.ConditionSource.valueOf(v);
                if (next != cond.source) {
                    cond.source = next;
                    cond.field = "";
                    owner.touch();
                    owner.rebuildRight();
                }
            }), x, y);
            x += srcW + 2;
        }

        String field = isCond ? cond.field : filter.field;
        AutomationRule.Operator op = isCond ? cond.operator : filter.operator;
        String value = isCond ? cond.value : filter.value;

        EditBox fieldBox = owner.edit(safe(field), fieldW, 128, "field", v -> {
            if (isCond) {
                cond.field = v.trim();
            } else {
                filter.field = v.trim();
            }
            owner.touch();
        });
        owner.put(fieldBox, x, y);
        owner.specs.put(fieldBox, new Spec(false, List.of(), () -> owner.fieldOptions(fieldCatalog.get(), isCond && cond.source == AutomationRule.ConditionSource.PLACEHOLDER), false));
        x += fieldW + 2;
        owner.put(owner.button("v", 18, () -> owner.dropdown.openDropdown(fieldBox, owner.fieldOptions(fieldCatalog.get(), isCond && cond.source == AutomationRule.ConditionSource.PLACEHOLDER),
                isCond ? cond.field : filter.field, v -> {
                    if (isCond) {
                        cond.field = v;
                    } else {
                        filter.field = v;
                    }
                    owner.touch();
                    owner.rebuildRight();
                })), x, y);
        x += 20;
        Runnable removeRow = () -> {
            remover.run();
            owner.touch();
            owner.rebuildRight();
        };
        if (compact) {
            owner.put(ThemedWidgets.danger(owner.button("x", closeW, removeRow)), x, y);
            y += AutomationEditorScreen.ROW_H;
            x = indent;
        }

        owner.put(owner.drop(AutomationEditorScreen.operatorLabel(op), opW, AutomationEditorScreen.operatorOptions(), op.name(), v -> {
            AutomationRule.Operator next = AutomationRule.Operator.valueOf(v);
            if (isCond) {
                cond.operator = next;
            } else {
                filter.operator = next;
            }
            owner.touch();
            owner.rebuildRight();
        }), x, y);
        x += opW + 2;

        boolean needsValue = op != AutomationRule.Operator.EXISTS && op != AutomationRule.Operator.NOT_EXISTS;
        List<Opt> valueOpts = owner.valueOptions(rule, fieldCatalog.get(), field, isCond ? cond.source : AutomationRule.ConditionSource.EVENT);
        boolean picker = needsValue && !valueOpts.isEmpty() && op != AutomationRule.Operator.REGEX;
        int valueW = Math.max(50, avail - (x - indent) - (compact ? 0 : closeW + 2) - (picker ? 20 : 0));
        EditBox valueBox = owner.edit(needsValue ? safe(value) : "", valueW, 256, needsValue ? (op == AutomationRule.Operator.REGEX ? "pattern" : "value") : "", v -> {
            if (isCond) {
                cond.value = v;
            } else {
                filter.value = v;
            }
            owner.touch();
        });
        valueBox.setEditable(needsValue);
        owner.put(valueBox, x, y);
        if (picker) {
            owner.specs.put(valueBox, new Spec(false, List.of(), () -> valueOpts, op == AutomationRule.Operator.IN_LIST));
            x += valueW + 2;
            owner.put(owner.button("v", 18, () -> owner.dropdown.openDropdown(valueBox, valueOpts, isCond ? cond.value : filter.value, v -> {
                if (isCond) {
                    cond.value = v;
                } else {
                    filter.value = v;
                }
                owner.touch();
                owner.rebuildRight();
            })), x, y);
            x += 20;
        } else {
            x += valueW + 2;
        }
        if (!compact) {
            owner.put(ThemedWidgets.danger(owner.button("x", closeW, removeRow)), x, y);
        }
        y += AutomationEditorScreen.ROW_H;

        if (op == AutomationRule.Operator.REGEX) {
            y = regexTester(rule, isCond ? (Object) cond : filter, valueBox, isCond ? () -> cond.ignoreCase : () -> filter.ignoreCase,
                    flag -> {
                        if (isCond) {
                            cond.ignoreCase = flag;
                        } else {
                            filter.ignoreCase = flag;
                        }
                    }, indent, avail, y);
        }
        return y;
    }

    /** Live regex check under a regex row: sample text, case toggle, snippets and the result. */
    private int regexTester(AutomationRule rule, Object key, EditBox patternBox, Supplier<Boolean> ignoreCase,
                            Consumer<Boolean> setIgnoreCase, int x0, int avail, int y) {
        owner.label("Test", x0, y + 6, Theme.TEXT_MUTED);
        boolean narrow = avail < 360;
        int sampleW = narrow ? Math.max(50, avail - 28) : Math.max(60, avail - 28 - 2 - 70 - 2 - 76);
        EditBox sample = owner.edit(this.regexSamples.computeIfAbsent(key, k -> defaultSample(rule.eventType)), sampleW, 256, "sample text to test against", v -> this.regexSamples.put(key, v));
        owner.put(sample, x0 + 28, y);
        int x = narrow ? x0 + 28 : x0 + 28 + sampleW + 2;
        if (narrow) {
            y += AutomationEditorScreen.ROW_H;
        }
        owner.put(owner.button(ignoreCase.get() ? "Aa: ignore" : "Aa: exact", 70, () -> {
            setIgnoreCase.accept(!ignoreCase.get());
            owner.touch();
            owner.rebuildRight();
        }), x, y);
        x += 72;
        owner.put(owner.drop("Snippets", 76, regexSnippets(rule), "", v -> {
            patternBox.setValue(patternBox.getValue() + v);
            owner.touch();
            owner.rebuildRight();
        }), x, y);
        y += AutomationEditorScreen.ROW_H - 2;
        owner.dynLabels.add(new DynLabel(x0 + 28, y, avail - 28, 1,
                () -> regexResult(patternBox.getValue(), this.regexSamples.getOrDefault(key, ""), ignoreCase.get()),
                () -> {
                    String r = regexResult(patternBox.getValue(), this.regexSamples.getOrDefault(key, ""), ignoreCase.get());
                    return r.startsWith("MATCH") ? Theme.SUCCESS : r.startsWith("Type") ? Theme.TEXT_DIM : Theme.DANGER;
                }));
        return y + 16;
    }

    private static String defaultSample(AutomationEventType type) {
        return type == AutomationEventType.CHAT_RECEIVED_REGEX ? "<Steve> hello, anyone online?" : "sample text";
    }

    private static String regexResult(String pattern, String sample, boolean ignoreCase) {
        if (pattern == null || pattern.isEmpty()) {
            return "Type a pattern to test it against the sample.";
        }
        try {
            Pattern.compile(pattern);
        } catch (PatternSyntaxException e) {
            return "INVALID: " + e.getDescription() + (e.getIndex() >= 0 ? " (at position " + e.getIndex() + ")" : "");
        }
        AutomationRegex.Result result = AutomationRegex.match(pattern, sample, ignoreCase);
        if (result.error() != null) {
            return "ERROR: " + result.error();
        }
        if (!result.matched()) {
            return "NO MATCH on this sample";
        }
        StringBuilder sb = new StringBuilder("MATCH");
        for (Map.Entry<String, Object> group : result.groups().entrySet()) {
            if (group.getKey().equals("group0")) {
                continue;
            }
            sb.append("   ").append(group.getKey().replace("group.", "")).append("='").append(group.getValue()).append("'");
        }
        return sb.toString();
    }

    private List<Opt> regexSnippets(AutomationRule rule) {
        List<Opt> list = new ArrayList<>();
        String me = Minecraft.getInstance().player == null ? "Name" : Minecraft.getInstance().player.getName().getString();
        list.add(new Opt("^", "^   start of text", ""));
        list.add(new Opt("$", "$   end of text", ""));
        list.add(new Opt("(.*)", "(.*)   capture anything", "becomes {event.group1}"));
        list.add(new Opt("(\\d+)", "(\\d+)   capture a number", "becomes {event.group1}"));
        list.add(new Opt("(\\w+)", "(\\w+)   capture a word", "becomes {event.group1}"));
        list.add(new Opt("\\d+", "\\d+   digits", ""));
        list.add(new Opt("\\w+", "\\w+   word characters", ""));
        list.add(new Opt("\\s+", "\\s+   whitespace", ""));
        list.add(new Opt(".*", ".*   anything", ""));
        list.add(new Opt("(a|b)", "(a|b)   either a or b", ""));
        list.add(new Opt("(?<!\\w)" + Pattern.quote(me) + "(?!\\w)", "your name as a whole word", me));
        list.add(new Opt("(?<name>\\w+)", "(?<name>\\w+)   named capture", "{event.group.name}"));
        return list;
    }

    int filterTree(AutomationRule rule, int w, int y) {
        y = owner.headerRow(0, w, y, AutomationEditorScreen.modeLabel(rule.filterMode), AutomationEditorScreen.modeShort(rule.filterMode), AutomationEditorScreen.modeOptions(), rule.filterMode.name(), v -> {
            rule.filterMode = AutomationRule.GroupMode.valueOf(v);
            owner.touch();
            owner.rebuildRight();
        }, new Btn("+ Filter", 70, false, () -> {
            rule.eventFilters.add(newFilter(rule));
            owner.touch();
            owner.rebuildRight();
        }), new Btn("+ Group", 70, false, () -> {
            AutomationRule.EventFilter g = AutomationRule.EventFilter.group(AutomationRule.GroupMode.ANY);
            g.children.add(newFilter(rule));
            rule.eventFilters.add(g);
            owner.touch();
            owner.rebuildRight();
        }));
        if (rule.eventFilters.isEmpty()) {
            owner.label("No filter: it reacts to every event of this kind.", 0, y + 4, Theme.TEXT_DIM);
            return y + AutomationEditorScreen.ROW_H;
        }
        y = filterList(rule, rule.eventFilters, 1, w, y);
        owner.dynLabels.add(new DynLabel(0, y, w, 2, () -> "Reads as:  " + filterExpression(rule.eventFilters, rule.filterMode, true),
                () -> Theme.TEXT_DIM));
        return y + 26;
    }

    private AutomationRule.EventFilter newFilter(AutomationRule rule) {
        AutomationRule.EventFilter f = new AutomationRule.EventFilter();
        List<AutomationFieldCatalog.FieldOption> fields = AutomationFieldCatalog.eventFilterFields(rule.eventType);
        f.field = fields.size() > 3 ? fields.get(3).key() : fields.isEmpty() ? "" : fields.getLast().key();
        return f;
    }

    private int filterList(AutomationRule rule, List<AutomationRule.EventFilter> list, int depth, int w, int y) {
        for (int i = 0; i < list.size(); i++) {
            AutomationRule.EventFilter f = list.get(i);
            int index = i;
            if (f.isGroup()) {
                y = filterGroupBlock(rule, list, f, index, depth, w, y);
            } else {
                y = leafRow(rule, null, f, w, y, depth * AutomationEditorScreen.INDENT, () -> list.remove(index));
            }
        }
        return y;
    }

    private int filterGroupBlock(AutomationRule rule, List<AutomationRule.EventFilter> parentList, AutomationRule.EventFilter group,
                                 int index, int depth, int w, int y) {
        int x = depth * AutomationEditorScreen.INDENT;
        int barTop = y;
        y = owner.headerRow(x, w, y, AutomationEditorScreen.modeLabel(group.mode), AutomationEditorScreen.modeShort(group.mode), AutomationEditorScreen.modeOptions(), group.mode.name(), v -> {
            group.mode = AutomationRule.GroupMode.valueOf(v);
            owner.touch();
            owner.rebuildRight();
        }, new Btn("+ Filter", 62, false, () -> {
            group.children.add(newFilter(rule));
            owner.touch();
            owner.rebuildRight();
        }), new Btn("+ Group", 56, false, () -> {
            AutomationRule.EventFilter g = AutomationRule.EventFilter.group(AutomationRule.GroupMode.ALL);
            g.children.add(newFilter(rule));
            group.children.add(g);
            owner.touch();
            owner.rebuildRight();
        }), new Btn("x", 20, true, () -> {
            parentList.remove(index);
            owner.touch();
            owner.rebuildRight();
        }));
        if (group.children.isEmpty()) {
            owner.label("(empty group, add a filter)", x + AutomationEditorScreen.INDENT, y + 4, Theme.WARNING);
            y += AutomationEditorScreen.ROW_H;
        } else {
            y = filterList(rule, group.children, depth + 1, w, y);
        }
        owner.bars.add(new Bar(x + 6, barTop + 2, y - 2, groupColor(group.mode)));
        return y;
    }

    private String filterExpression(List<AutomationRule.EventFilter> list, AutomationRule.GroupMode mode, boolean top) {
        List<String> parts = new ArrayList<>();
        for (AutomationRule.EventFilter f : list) {
            if (f == null) {
                continue;
            }
            if (f.isGroup()) {
                parts.add(filterExpression(f.children, f.mode, false));
            } else {
                boolean noValue = f.operator == AutomationRule.Operator.EXISTS || f.operator == AutomationRule.Operator.NOT_EXISTS;
                parts.add((safe(f.field).isBlank() ? "?" : f.field) + " " + AutomationEditorScreen.operatorLabel(f.operator) + (noValue ? "" : " '" + safe(f.value) + "'"));
            }
        }
        if (parts.isEmpty()) {
            return "(empty)";
        }
        AutomationRule.GroupMode m = mode == null ? AutomationRule.GroupMode.ALL : mode;
        String joined = String.join(m == AutomationRule.GroupMode.ALL ? " AND " : " OR ", parts);
        if (m == AutomationRule.GroupMode.NONE) {
            return "NOT (" + joined + ")";
        }
        return top || parts.size() == 1 ? joined : "(" + joined + ")";
    }
}
