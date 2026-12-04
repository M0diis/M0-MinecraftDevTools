package me.m0dii.modules.scripting;

import me.m0dii.modules.automation.AutomationEventType;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ScriptHooksTest {
    @Test
    void resolvesShortAndFullEventNames() {
        assertEquals(AutomationEventType.CHAT_RECEIVED_REGEX, ScriptHooks.resolve("chat"));
        assertEquals(AutomationEventType.ITEM_GAINED, ScriptHooks.resolve("Item-Gained"));
        assertEquals(AutomationEventType.ENTITY_NEARBY, ScriptHooks.resolve("entity nearby"));
        assertThrows(ScriptExecutionException.class, () -> ScriptHooks.resolve("bogus"));
    }

    @Test
    void errorHistoryFindsLineNumbers() {
        ScriptErrors.clear();
        ScriptErrors.record("a.groovy", null, "Script failed @ line 12, column 3.");
        assertEquals(12, ScriptErrors.all().getFirst().line());
        ScriptErrors.record("b.js", null, "something without a line");
        assertEquals(0, ScriptErrors.all().getFirst().line());
        ScriptErrors.clear();
    }
}
