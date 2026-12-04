package me.m0dii.modules.macros.gui.inspector;

/** Text, cursor and selection of one input field. No drawing and no game types, so it can be unit tested. */
public final class TextEditor {
    private final boolean multiline;
    private String text;
    private int cursor;
    /** The other end of the selection; equal to the cursor when nothing is selected. */
    private int anchor;

    public TextEditor(String text, boolean multiline) {
        this.multiline = multiline;
        this.text = clean(text);
        this.cursor = this.text.length();
        this.anchor = this.cursor;
    }

    private String clean(String raw) {
        String value = raw == null ? "" : raw.replace("\r\n", "\n").replace('\r', '\n').replace("\t", "  ");
        return multiline ? value : value.replace('\n', ' ');
    }

    public String text() {
        return text;
    }

    public int cursor() {
        return cursor;
    }

    public boolean isMultiline() {
        return multiline;
    }

    /** Takes over a value changed from outside, keeping the cursor where possible. */
    public void sync(String value) {
        String cleaned = clean(value);
        if (!cleaned.equals(text)) {
            text = cleaned;
            cursor = Math.min(cursor, text.length());
            anchor = cursor;
        }
    }

    public void replaceAll(String value) {
        text = clean(value);
        cursor = text.length();
        anchor = cursor;
    }

    public int selectionStart() {
        return Math.min(cursor, anchor);
    }

    public int selectionEnd() {
        return Math.max(cursor, anchor);
    }

    public boolean hasSelection() {
        return cursor != anchor;
    }

    public String selectedText() {
        return text.substring(selectionStart(), selectionEnd());
    }

    public void selectAll() {
        anchor = 0;
        cursor = text.length();
    }

    /** Typing or pasting: replaces the selection. */
    public void insert(String value) {
        String cleaned = clean(value);
        int start = selectionStart();
        text = text.substring(0, start) + cleaned + text.substring(selectionEnd());
        cursor = start + cleaned.length();
        anchor = cursor;
    }

    public void backspace() {
        if (!hasSelection() && cursor > 0) {
            anchor = text.offsetByCodePoints(cursor, -1);
        }
        insert("");
    }

    public void delete() {
        if (!hasSelection() && cursor < text.length()) {
            anchor = text.offsetByCodePoints(cursor, 1);
        }
        insert("");
    }

    /** Moves the cursor; with {@code select} the selection grows, otherwise it is dropped. */
    public void moveTo(int index, boolean select) {
        cursor = Math.clamp(index, 0, text.length());
        if (!select) {
            anchor = cursor;
        }
    }

    public void left(boolean select, boolean word) {
        if (hasSelection() && !select) {
            moveTo(selectionStart(), false);
        } else if (word) {
            int i = cursor;
            while (i > 0 && Character.isWhitespace(text.charAt(i - 1))) {
                i--;
            }
            while (i > 0 && !Character.isWhitespace(text.charAt(i - 1))) {
                i--;
            }
            moveTo(i, select);
        } else {
            moveTo(cursor > 0 ? text.offsetByCodePoints(cursor, -1) : 0, select);
        }
    }

    public void right(boolean select, boolean word) {
        if (hasSelection() && !select) {
            moveTo(selectionEnd(), false);
        } else if (word) {
            int i = cursor;
            while (i < text.length() && !Character.isWhitespace(text.charAt(i))) {
                i++;
            }
            while (i < text.length() && Character.isWhitespace(text.charAt(i))) {
                i++;
            }
            moveTo(i, select);
        } else {
            moveTo(cursor < text.length() ? text.offsetByCodePoints(cursor, 1) : cursor, select);
        }
    }

    public int lineStart(int index) {
        return index <= 0 ? 0 : text.lastIndexOf('\n', index - 1) + 1;
    }

    public int lineEnd(int index) {
        int end = text.indexOf('\n', index);
        return end < 0 ? text.length() : end;
    }

    public void home(boolean select) {
        moveTo(lineStart(cursor), select);
    }

    public void end(boolean select) {
        moveTo(lineEnd(cursor), select);
    }

    /** One line up ({@code -1}) or down ({@code 1}), keeping the column where the line is long enough. */
    public void vertical(int direction, boolean select) {
        int start = lineStart(cursor);
        int column = cursor - start;
        if (direction < 0) {
            if (start == 0) {
                moveTo(0, select);
                return;
            }
            int previous = lineStart(start - 1);
            moveTo(Math.min(previous + column, start - 1), select);
        } else {
            int end = lineEnd(cursor);
            if (end == text.length()) {
                moveTo(end, select);
                return;
            }
            moveTo(Math.min(end + 1 + column, lineEnd(end + 1)), select);
        }
    }

    public int cursorLine() {
        int line = 0;
        for (int i = 0; i < cursor; i++) {
            if (text.charAt(i) == '\n') {
                line++;
            }
        }
        return line;
    }
}
