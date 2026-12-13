package me.m0dii.modules.datapack.ui;

import org.fife.ui.rsyntaxtextarea.RSyntaxTextArea;
import org.fife.ui.rsyntaxtextarea.SyntaxScheme;
import org.fife.ui.rsyntaxtextarea.Token;
import org.fife.ui.rtextarea.Gutter;
import org.fife.ui.rtextarea.RTextScrollPane;

import java.awt.*;

/** One dark palette for the text editor, matching the window's accent colour. */
final class EditorTheme {
    static final Color BACKGROUND = new Color(0x1B1D23);
    static final Color ACCENT = new Color(0x4FB66A);

    private EditorTheme() {
    }

    static void apply(RSyntaxTextArea text) {
        text.setBackground(BACKGROUND);
        text.setForeground(new Color(0xD4D7DE));
        text.setCaretColor(new Color(0xE8EAF0));
        text.setCurrentLineHighlightColor(new Color(0x23262E));
        text.setSelectionColor(new Color(0x2D4A39));
        text.setMarkOccurrencesColor(new Color(0x34503F));
        text.setMatchedBracketBGColor(new Color(0x34503F));
        text.setMatchedBracketBorderColor(ACCENT);
        text.setFadeCurrentLineHighlight(false);

        SyntaxScheme scheme = text.getSyntaxScheme();
        color(scheme, Token.COMMENT_EOL, 0x7A8190);
        color(scheme, Token.COMMENT_MULTILINE, 0x7A8190);
        color(scheme, Token.LITERAL_STRING_DOUBLE_QUOTE, 0xA5D6A7);
        color(scheme, Token.LITERAL_NUMBER_DECIMAL_INT, 0xF2B880);
        color(scheme, Token.LITERAL_NUMBER_FLOAT, 0xF2B880);
        color(scheme, Token.LITERAL_BOOLEAN, 0xF78C6C);
        color(scheme, Token.RESERVED_WORD, 0xC792EA);
        color(scheme, Token.FUNCTION, 0x82AAFF);
        color(scheme, Token.VARIABLE, 0xF78C6C);
        color(scheme, Token.PREPROCESSOR, 0xFFCB6B);
        color(scheme, Token.SEPARATOR, 0x89949F);
        color(scheme, Token.OPERATOR, 0x89949F);
        color(scheme, Token.IDENTIFIER, 0xD4D7DE);
        color(scheme, Token.DATA_TYPE, 0x7FDBCA);
        color(scheme, Token.ERROR_STRING_DOUBLE, 0xFF6B68);
        text.setSyntaxScheme(scheme);
    }

    static void gutter(RTextScrollPane scroll) {
        Gutter gutter = scroll.getGutter();
        gutter.setBackground(new Color(0x181A1F));
        gutter.setBorderColor(new Color(0x2A2D35));
        gutter.setLineNumberColor(new Color(0x5C6370));
        gutter.setFoldIndicatorForeground(new Color(0x5C6370));
    }

    private static void color(SyntaxScheme scheme, int token, int rgb) {
        if (scheme.getStyle(token) != null) {
            scheme.getStyle(token).foreground = new Color(rgb);
        }
    }
}
