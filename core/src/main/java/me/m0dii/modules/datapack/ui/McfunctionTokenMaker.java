package me.m0dii.modules.datapack.ui;

import org.fife.ui.rsyntaxtextarea.AbstractTokenMaker;
import org.fife.ui.rsyntaxtextarea.Token;
import org.fife.ui.rsyntaxtextarea.TokenMap;

import javax.swing.text.Segment;

/** Colours {@code .mcfunction} lines: comments, the command name, selectors, strings, numbers, ids and NBT braces. */
public final class McfunctionTokenMaker extends AbstractTokenMaker {

    @Override
    public TokenMap getWordsToHighlight() {
        return new TokenMap();
    }

    @Override
    public Token getTokenList(Segment text, int initialTokenType, int startOffset) {
        resetTokenList();
        char[] a = text.array;
        int from = text.offset;
        int end = from + text.count;
        int shift = startOffset - from;
        int i = from;
        boolean commandExpected = true;
        while (i < end) {
            char c = a[i];
            int start = i;
            int type;
            if (c == ' ' || c == '\t') {
                while (i < end && (a[i] == ' ' || a[i] == '\t')) {
                    i++;
                }
                type = Token.WHITESPACE;
            } else if (c == '#' && commandExpected) {
                i = end;
                type = Token.COMMENT_EOL;
            } else if (c == '"' || c == '\'') {
                i++;
                while (i < end && a[i] != c) {
                    i += a[i] == '\\' && i + 1 < end ? 2 : 1;
                }
                i = Math.min(end, i + 1);
                type = Token.LITERAL_STRING_DOUBLE_QUOTE;
                commandExpected = false;
            } else if (c == '@' && i + 1 < end && "aeprsn".indexOf(a[i + 1]) >= 0) {
                i += 2;
                type = Token.VARIABLE;
                commandExpected = false;
            } else if (c == '$' && i + 1 < end && a[i + 1] == '(') {
                while (i < end && a[i] != ')') {
                    i++;
                }
                i = Math.min(end, i + 1);
                type = Token.PREPROCESSOR;
            } else if (c == '$' && commandExpected) {
                i++;
                type = Token.PREPROCESSOR;
            } else if ("{}[](),=".indexOf(c) >= 0) {
                i++;
                type = Token.SEPARATOR;
            } else {
                while (i < end && " \t\"'{}[](),=$".indexOf(a[i]) < 0) {
                    i++;
                }
                if (i == start) {
                    i++;
                }
                String word = new String(a, start, i - start);
                if (commandExpected) {
                    type = Token.RESERVED_WORD;
                } else if (word.matches("[~^]?-?\\d*\\.?\\d*[bslfdt]?|-?\\d*\\.\\.-?\\d*")) {
                    type = Token.LITERAL_NUMBER_DECIMAL_INT;
                } else if (word.equals("run")) {
                    type = Token.RESERVED_WORD;
                } else if (word.indexOf(':') >= 0) {
                    type = Token.FUNCTION;
                } else {
                    type = Token.IDENTIFIER;
                }
                commandExpected = word.equals("run");
            }
            addToken(text, start, i - 1, type, start + shift);
        }
        addNullToken();
        return firstToken;
    }
}
