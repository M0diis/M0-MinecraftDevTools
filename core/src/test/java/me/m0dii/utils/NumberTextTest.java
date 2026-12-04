package me.m0dii.utils;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class NumberTextTest {
    @Test
    void parsesTheFirstNumberInText() {
        assertEquals(12.0, NumberText.parseFirstDouble("12"));
        assertEquals(3.5, NumberText.parseFirstDouble("3,5"));
        assertEquals(-4.25, NumberText.parseFirstDouble("-4.25 hp"));
        assertEquals(7.0, NumberText.parseFirstDouble("x7y"));
        assertNull(NumberText.parseFirstDouble("none"));
        assertNull(NumberText.parseFirstDouble("  "));
        assertNull(NumberText.parseFirstDouble(null));
    }

    @Test
    void printsWholeNumbersWithoutDecimals() {
        assertEquals("20", NumberText.formatValue(20.0));
        assertEquals("20", NumberText.formatValue(19.99999));
        assertEquals("3.14", NumberText.formatValue(3.14159));
        assertEquals("0", NumberText.formatValue(Double.NaN));
    }

    @Test
    void wrapsTextIntoIndentedLines() {
        List<String> lines = new ArrayList<>();
        StringUtils.appendWrapped(lines, "Desc: ", "one two three four five", 16);
        assertEquals(List.of("Desc: one two", "    three four", "    five"), lines);
        lines.clear();
        StringUtils.appendWrapped(lines, "Hint: ", "  ", 16);
        assertEquals(List.of("Hint:"), lines);
    }
}
