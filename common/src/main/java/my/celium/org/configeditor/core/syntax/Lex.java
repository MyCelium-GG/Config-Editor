package my.celium.org.configeditor.core.syntax;

import java.util.List;

/** Small scanning helpers the formats share. */
final class Lex {
    private Lex() {
    }

    static void add(List<Token> out, int start, int end, TokenType type) {
        if (end > start) {
            out.add(new Token(start, end, type));
        }
    }

    static int skipSpaces(String s, int i) {
        while (i < s.length() && (s.charAt(i) == ' ' || s.charAt(i) == '\t')) {
            i++;
        }
        return i;
    }

    /** End of a quoted string starting at {@code i} (the quote), just past the closing quote, or -1 if it does not close on this line. */
    static int stringEnd(String s, int i, char quote, boolean escapes) {
        for (int j = i + 1; j < s.length(); j++) {
            char c = s.charAt(j);
            if (escapes && c == '\\') {
                j++;
            } else if (c == quote) {
                return j + 1;
            }
        }
        return -1;
    }

    /** Adds a string token, with escapes like \n colored on their own. */
    static void addString(List<Token> out, String s, int start, int end, boolean escapes) {
        if (!escapes) {
            add(out, start, end, TokenType.STRING);
            return;
        }
        int from = start;
        for (int j = start; j < end; j++) {
            if (s.charAt(j) == '\\' && j + 1 < end) {
                add(out, from, j, TokenType.STRING);
                int escEnd = j + 2;
                char e = s.charAt(j + 1);
                if (e == 'u') {
                    escEnd = Math.min(end, j + 6);
                } else if (e == 'U') {
                    escEnd = Math.min(end, j + 10);
                }
                add(out, j, escEnd, TokenType.ESCAPE);
                from = escEnd;
                j = escEnd - 1;
            }
        }
        add(out, from, end, TokenType.STRING);
    }

    static boolean isNumberStart(String s, int i) {
        char c = s.charAt(i);
        if (Character.isDigit(c)) {
            return true;
        }
        if ((c == '-' || c == '+' || c == '.') && i + 1 < s.length()) {
            char d = s.charAt(i + 1);
            return Character.isDigit(d) || d == '.' && i + 2 < s.length() && Character.isDigit(s.charAt(i + 2));
        }
        return false;
    }

    /** End of a number-like run (digits, letters for hex/exponents/suffixes, '.', '_', signs after e). */
    static int numberEnd(String s, int i) {
        int j = i + 1;
        while (j < s.length()) {
            char c = s.charAt(j);
            char prev = s.charAt(j - 1);
            if (Character.isLetterOrDigit(c) || c == '.' || c == '_'
                    || (c == '-' || c == '+') && (prev == 'e' || prev == 'E')) {
                j++;
            } else {
                break;
            }
        }
        return j;
    }

    static int wordEnd(String s, int i) {
        int j = i;
        while (j < s.length() && (Character.isLetterOrDigit(s.charAt(j)) || s.charAt(j) == '_' || s.charAt(j) == '$')) {
            j++;
        }
        return j;
    }

    /** A plain value as typed: true/false as keyword, numbers as number, anything else as string. */
    static TokenType valueType(String v) {
        String t = v.strip();
        if (t.equalsIgnoreCase("true") || t.equalsIgnoreCase("false")) {
            return TokenType.KEYWORD;
        }
        if (isNumber(t)) {
            return TokenType.NUMBER;
        }
        return TokenType.STRING;
    }

    private static final java.util.regex.Pattern NUMBER =
            java.util.regex.Pattern.compile("[+-]?(\\d[\\d_]*(\\.\\d*)?|\\.\\d+)([eE][+-]?\\d+)?");

    static boolean isNumber(String t) {
        return !t.isEmpty() && NUMBER.matcher(t).matches();
    }

    /** Index of the first '#' that starts a comment (outside quotes, at line start or after a space), or -1. */
    static int hashComment(String s, int from) {
        char quote = 0;
        for (int j = from; j < s.length(); j++) {
            char c = s.charAt(j);
            if (quote != 0) {
                if (c == '\\' && quote == '"') {
                    j++;
                } else if (c == quote) {
                    quote = 0;
                }
            } else if (c == '"' || c == '\'') {
                quote = c;
            } else if (c == '#' && (j == 0 || s.charAt(j - 1) == ' ' || s.charAt(j - 1) == '\t')) {
                return j;
            }
        }
        return -1;
    }

    static String describe(char c) {
        if (c == 0) {
            return "the end of the file";
        }
        if (c == '\n') {
            return "the end of the line";
        }
        return "'" + c + "'";
    }
}
