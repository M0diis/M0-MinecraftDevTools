package me.m0dii.modules.macros.gui.inspector;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class TextEditorTest {

    @Test
    void typingReplacesTheSelection() {
        TextEditor editor = new TextEditor("say hello", false);
        editor.left(true, true);
        assertEquals("hello", editor.selectedText());
        editor.insert("bye");
        assertEquals("say bye", editor.text());
        assertFalse(editor.hasSelection());
        assertEquals(7, editor.cursor());
    }

    @Test
    void singleLineFieldsNeverGetLineBreaks() {
        TextEditor editor = new TextEditor("a\r\nb", false);
        editor.insert("\nc");
        assertEquals("a b c", editor.text());
    }

    @Test
    void deletingTakesWholeCharacters() {
        TextEditor editor = new TextEditor("a😀", false);
        editor.backspace();
        assertEquals("a", editor.text());
        editor.home(false);
        editor.delete();
        assertEquals("", editor.text());
        editor.backspace();
        editor.delete();
        assertEquals("", editor.text());
    }

    @Test
    void movingUpAndDownKeepsTheColumnWhereItCan() {
        TextEditor editor = new TextEditor("long line\nab\nanother", true);
        editor.moveTo(7, false);
        editor.vertical(1, false);
        assertEquals(12, editor.cursor(), "end of the short line");
        assertEquals(1, editor.cursorLine());
        editor.vertical(1, false);
        assertEquals(15, editor.cursor());
        editor.vertical(1, false);
        assertEquals(editor.text().length(), editor.cursor());
        editor.moveTo(3, false);
        editor.vertical(-1, false);
        assertEquals(0, editor.cursor());
    }

    @Test
    void homeAndEndStayOnTheLine() {
        TextEditor editor = new TextEditor("one\ntwo", true);
        editor.home(false);
        assertEquals(4, editor.cursor());
        editor.end(true);
        assertEquals("two", editor.selectedText());
        editor.selectAll();
        assertEquals("one\ntwo", editor.selectedText());
    }

    @Test
    void outsideChangesKeepTheCursorInRange() {
        TextEditor editor = new TextEditor("abcdef", false);
        editor.sync("ab");
        assertEquals(2, editor.cursor());
    }

    @Test
    void colourCodes() {
        assertEquals(0xFF112233, SidePanel.parseColor("#112233"));
        assertEquals(0x80112233, SidePanel.parseColor("80112233"));
        assertNull(SidePanel.parseColor("#12345"));
        assertNull(SidePanel.parseColor("red"));
    }
}
