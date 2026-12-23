package my.celium.org.configeditor.core.syntax;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * key=value files: .properties (and options.txt, which uses "key:value"), and .ini files with
 * [sections] when {@code ini}. Almost any line is valid here, so the check looks for what really
 * breaks things: broken escapes, unclosed [sections] and keys set twice.
 */
public final class PropertiesSyntax implements Syntax {
    private static final int CONTINUED = 1;

    private final boolean ini;

    public PropertiesSyntax(boolean ini) {
        this.ini = ini;
    }

    @Override
    public String lineComment() {
        return ini ? "; " : "# ";
    }

    private boolean isComment(char c) {
        return c == '#' || (ini ? c == ';' : c == '!');
    }

    @Override
    public int lex(String s, int state, List<Token> out) {
        int i = Lex.skipSpaces(s, 0);
        if (state == CONTINUED) {
            Lex.add(out, i, s.length(), TokenType.STRING);
            return continues(s) ? CONTINUED : 0;
        }
        if (i >= s.length()) {
            return 0;
        }
        char c = s.charAt(i);
        if (isComment(c)) {
            Lex.add(out, i, s.length(), TokenType.COMMENT);
            return 0;
        }
        if (ini && c == '[') {
            int end = s.indexOf(']', i);
            end = end < 0 ? s.length() : end + 1;
            Lex.add(out, i, end, TokenType.SECTION);
            int comment = commentStart(s, end);
            if (comment >= 0) {
                Lex.add(out, comment, s.length(), TokenType.COMMENT);
            }
            return 0;
        }
        int sep = separator(s, i);
        int keyEnd = sep;
        while (keyEnd > i && (s.charAt(keyEnd - 1) == ' ' || s.charAt(keyEnd - 1) == '\t')) {
            keyEnd--;
        }
        Lex.add(out, i, keyEnd, TokenType.KEY);
        if (sep >= s.length()) {
            return 0;
        }
        int v = sep;
        if (s.charAt(sep) == '=' || s.charAt(sep) == ':') {
            Lex.add(out, sep, sep + 1, TokenType.PUNCT);
            v = sep + 1;
        }
        v = Lex.skipSpaces(s, v);
        int end = s.length();
        if (ini) {
            int comment = commentStart(s, v);
            if (comment >= 0) {
                end = comment;
                Lex.add(out, comment, s.length(), TokenType.COMMENT);
            }
        }
        String value = s.substring(v, end);
        int trimmed = v + value.stripTrailing().length();
        TokenType type = Lex.valueType(value);
        if (type == TokenType.STRING && value.startsWith("\"") && value.stripTrailing().endsWith("\"")) {
            Lex.addString(out, s, v, trimmed, true);
        } else {
            Lex.add(out, v, trimmed, type);
        }
        if (ini && end < s.length()) {
            // Keep tokens in order: the comment was added before the value.
            out.sort(java.util.Comparator.comparingInt(Token::start));
        }
        return !ini && continues(s) ? CONTINUED : 0;
    }

    private int commentStart(String s, int from) {
        for (int j = from; j < s.length(); j++) {
            char c = s.charAt(j);
            if ((c == ';' || c == '#') && (j == from || s.charAt(j - 1) == ' ' || s.charAt(j - 1) == '\t')) {
                return j;
            }
        }
        return -1;
    }

    /** Where the key ends: the first unescaped '=' or ':' (or space in .properties). */
    private int separator(String s, int i) {
        for (int j = i; j < s.length(); j++) {
            char c = s.charAt(j);
            if (c == '\\' && !ini) {
                j++;
            } else if (c == '=' || c == ':') {
                return j;
            } else if (!ini && (c == ' ' || c == '\t')) {
                int k = Lex.skipSpaces(s, j);
                if (k < s.length() && (s.charAt(k) == '=' || s.charAt(k) == ':')) {
                    return k;
                }
                return j;
            }
        }
        return s.length();
    }

    private static boolean continues(String s) {
        int n = 0;
        for (int j = s.length() - 1; j >= 0 && s.charAt(j) == '\\'; j--) {
            n++;
        }
        return n % 2 == 1;
    }

    @Override
    public List<Problem> check(List<String> lines) {
        List<Problem> problems = new ArrayList<>();
        Map<String, Integer> seen = new HashMap<>();
        String section = "";
        boolean continued = false;
        for (int n = 0; n < lines.size() && problems.size() < 300; n++) {
            String s = lines.get(n);
            int i = Lex.skipSpaces(s, 0);
            if (continued) {
                continued = continues(s);
                checkEscapes(s, n, i, problems);
                continue;
            }
            if (i >= s.length() || isComment(s.charAt(i))) {
                continue;
            }
            if (ini && s.charAt(i) == '[') {
                int end = s.indexOf(']', i);
                if (end < 0) {
                    problems.add(Problem.error(n, i, s.length(), "This [section] name is never closed with ]."));
                } else {
                    section = s.substring(i + 1, end).strip();
                    if (section.isEmpty()) {
                        problems.add(Problem.warning(n, i, end + 1, "The section name is empty."));
                    }
                    String after = s.substring(end + 1).strip();
                    if (!after.isEmpty() && !isComment(after.charAt(0))) {
                        problems.add(Problem.warning(n, end + 1, s.length(), "Unexpected text after the section name."));
                    }
                }
                continue;
            }
            int sep = separator(s, i);
            String key = s.substring(i, sep).strip();
            if (ini && sep >= s.length()) {
                problems.add(Problem.warning(n, i, s.length(), "Expected key = value on this line."));
                continue;
            }
            if (key.isEmpty()) {
                problems.add(Problem.warning(n, i, i + 1, "A key is missing before '" + s.charAt(sep) + "'."));
                continue;
            }
            String full = section + "\u0000" + key;
            Integer first = seen.putIfAbsent(full, n);
            if (first != null) {
                problems.add(Problem.warning(n, i, i + key.length(),
                        "The key '" + key + "' is already set on line " + (first + 1) + "; the last one wins."));
            }
            if (!ini) {
                checkEscapes(s, n, i, problems);
                continued = continues(s);
            }
        }
        return problems;
    }

    private static void checkEscapes(String s, int n, int from, List<Problem> problems) {
        for (int j = from; j < s.length() - 1; j++) {
            if (s.charAt(j) == '\\') {
                if (s.charAt(j + 1) == 'u') {
                    boolean ok = j + 6 <= s.length();
                    for (int k = j + 2; ok && k < j + 6; k++) {
                        ok = Character.digit(s.charAt(k), 16) >= 0;
                    }
                    if (!ok) {
                        problems.add(Problem.error(n, j, Math.min(s.length(), j + 6), "\\u needs four hex digits, like \\u00e9."));
                    }
                }
                j++;
            }
        }
    }
}
