package me.m0dii.modules.scripting.ide;

import me.m0dii.modules.scripting.ide.ScriptNames.Language;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ScriptValidationTest {
    @Test
    void apostropheInCommentIsNotAString() {
        String source = "m0.message(\"hi\")\n// The last expression is the script's result\n\"done\"\n";
        assertTrue(ScriptValidation.lightweightValidation(source, Language.GROOVY).isEmpty());
    }

    @Test
    void bracketsInCommentsAreIgnored() {
        String source = "/* ( [ { */\nint x = 1 // )))\n";
        assertTrue(ScriptValidation.lightweightValidation(source, Language.JAVASCRIPT).isEmpty());
    }

    @Test
    void tripleQuotedStringsMaySpanLinesAndHoldQuotes() {
        String source = "def s = \"\"\"it's (fine\n\"quoted\"\n\"\"\"\nint y = 2\n";
        assertTrue(ScriptValidation.lightweightValidation(source, Language.GROOVY).isEmpty());
    }

    @Test
    void realUnclosedStringIsStillReportedOnItsLine() {
        var found = ScriptValidation.lightweightValidation("int a = 1\nString s = \"oops\n", Language.GROOVY);
        assertEquals(1, found.size());
        assertEquals(2, found.getFirst().line());
    }
}
