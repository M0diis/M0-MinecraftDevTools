package me.m0dii.modules.scripting;

import me.m0dii.modules.automation.AutomationActionType;
import me.m0dii.modules.automation.AutomationModule;
import me.m0dii.modules.automation.AutomationRule;

/** Keeps things that point at a script by name (keybinds, automation actions) pointing at it after a rename or move. */
final class ScriptReferences {
    private ScriptReferences() {
    }

    static void renamed(String oldName, String newName) {
        ScriptPins.renamed(oldName, newName);
        try {
            InGameScriptingKeybinds.renameKeybind(oldName, newName);
        } catch (RuntimeException ignored) {
            // keybinds are optional here
        }
        try {
            boolean changed = false;
            for (AutomationRule rule : AutomationModule.INSTANCE.engine().getRules()) {
                for (AutomationRule.Action action : rule.actions) {
                    if (action.type == AutomationActionType.RUN_SCRIPT && oldName.equals(action.target)) {
                        action.target = newName;
                        changed = true;
                    }
                }
            }
            if (changed) {
                AutomationModule.INSTANCE.engine().save();
            }
        } catch (RuntimeException ignored) {
            // automation not ready (tests, early startup)
        }
    }
}
