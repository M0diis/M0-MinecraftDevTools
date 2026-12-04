package me.m0dii.modules.variables;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class PlaceholderFunctionsTest {
    @Test
    void calculatesAndRounds() {
        assertEquals("14", PlaceholderFunctions.evaluate("calc(2+3*4)"));
        assertEquals("5", PlaceholderFunctions.evaluate("calc((1+4)*(3-2))"));
        assertEquals("3.14", PlaceholderFunctions.evaluate("round(3.14159,2)"));
        assertEquals("4", PlaceholderFunctions.evaluate("ceil(3.2)"));
        assertEquals("7", PlaceholderFunctions.evaluate("max(3,7)"));
    }

    @Test
    void textFunctions() {
        assertEquals("007", PlaceholderFunctions.evaluate("pad(7,3,0)"));
        assertEquals("abc", PlaceholderFunctions.evaluate("substr(abcdef,0,3)"));
        assertEquals("a-b-c", PlaceholderFunctions.evaluate("join(-,a,b,c)"));
        assertEquals("fallback", PlaceholderFunctions.evaluate("default(,fallback)"));
        assertEquals("LOW", PlaceholderFunctions.evaluate("if(3<10,LOW,ok)"));
        assertEquals("ok", PlaceholderFunctions.evaluate("if(30<10,LOW,ok)"));
    }

    @Test
    void ignoresWhatIsNotAFunction() {
        assertNull(PlaceholderFunctions.evaluate("player.x"));
        assertNull(PlaceholderFunctions.evaluate("nothing(1)"));
    }

    @Test
    void variableValuesFormatAndParseBooleans() {
        assertEquals("3", UserVariables.format(3.0));
        assertEquals("2.5", UserVariables.format(2.5));
        assertTrue(UserVariables.truthy("Yes"));
        assertFalse(UserVariables.truthy("0"));
        assertTrue(UserVariables.validName("my.counter-1"));
        assertFalse(UserVariables.validName("bad name"));
    }
}
