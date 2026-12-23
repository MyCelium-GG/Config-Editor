package my.celium.org.configeditor.core.syntax;

import java.util.ArrayList;
import java.util.List;

/**
 * Formats built from braces and key=value pairs without a strict grammar we can check fully:
 * old Forge .cfg files ({@code general { B:enabled=true }}), HOCON .conf files and SNBT. Colors
 * keys, values and comments; the check finds unclosed text and brackets that don't match.
 */
public final class BraceSyntax implements Syntax {
    private static final int IN_COMMENT = 1;

    private final boolean slashComments;
    private final String comment;

    public BraceSyntax(boolean slashComments, String comment) {
        this.slashComments = slashComments;
        this.comment = comment;
    }

    @Override
    public String lineComment() {
        return comment;
    }

    @Override
    public int lex(String s, int state, List<Token> out) {
        int i = 0;
        if (state == IN_COMMENT) {
            int end = s.indexOf("*/");
            if (end < 0) {
                Lex.add(out, 0, s.length(), TokenType.COMMENT);
                return IN_COMMENT;
            }
            Lex.add(out, 0, end + 2, TokenType.COMMENT);
            i = end + 2;
        }
        boolean value = false;
        while (i < s.length()) {
            char c = s.charAt(i);
            if (c == ' ' || c == '\t') {
                i++;
            } else if (c == '#' || slashComments && c == '/' && i + 1 < s.length() && s.charAt(i + 1) == '/') {
                Lex.add(out, i, s.length(), TokenType.COMMENT);
                return 0;
            } else if (slashComments && c == '/' && i + 1 < s.length() && s.charAt(i + 1) == '*') {
                int end = s.indexOf("*/", i + 2);
                if (end < 0) {
                    Lex.add(out, i, s.length(), TokenType.COMMENT);
                    return IN_COMMENT;
                }
                Lex.add(out, i, end + 2, TokenType.COMMENT);
                i = end + 2;
            } else if (c == '"' || c == '\'') {
                int end = Lex.stringEnd(s, i, c, true);
                if (end < 0) {
                    end = s.length();
                }
                if (!value && separatorAfter(s, end)) {
                    Lex.add(out, i, end, TokenType.KEY);
                } else {
                    Lex.addString(out, s, i, end, true);
                }
                i = end;
            } else if ("{}[]<>(),;".indexOf(c) >= 0) {
                Lex.add(out, i, i + 1, TokenType.PUNCT);
                value = c == '[' || c == '<' || c == '(' || c == ',' && value;
                if (c == '{' || c == ';') {
                    value = false;
                }
                i++;
            } else if (c == '=' || c == ':') {
                Lex.add(out, i, i + 1, TokenType.PUNCT);
                value = true;
                i++;
            } else {
                int end = i;
                while (end < s.length() && " \t{}[]<>(),;=:\"#".indexOf(s.charAt(end)) < 0) {
                    end++;
                }
                if (end == i) {
                    end = i + 1;
                }
                String word = s.substring(i, end);
                // Forge's old type prefix: B:name, I:name, S:name, D:name.
                if (!value && end + 1 < s.length() && s.charAt(end) == ':' && word.length() == 1 && "BIDSL".contains(word)) {
                    Lex.add(out, i, end + 1, TokenType.KEYWORD);
                    i = end + 1;
                    continue;
                }
                if (!value) {
                    // A key: everything up to '=', ':' or '{', which may include spaces.
                    int k = end;
                    while (k < s.length() && "={:\"#".indexOf(s.charAt(k)) < 0) {
                        k++;
                    }
                    if (k < s.length() && s.charAt(k) == '{') {
                        Lex.add(out, i, trimEnd(s, i, k), TokenType.SECTION);
                        i = k;
                        continue;
                    }
                    if (k < s.length() && (s.charAt(k) == '=' || s.charAt(k) == ':')) {
                        Lex.add(out, i, trimEnd(s, i, k), TokenType.KEY);
                        i = k;
                        continue;
                    }
                }
                Lex.add(out, i, end, typeOf(word));
                i = end;
            }
        }
        return 0;
    }

    private static int trimEnd(String s, int from, int to) {
        while (to > from && (s.charAt(to - 1) == ' ' || s.charAt(to - 1) == '\t')) {
            to--;
        }
        return to;
    }

    private static boolean separatorAfter(String s, int i) {
        i = Lex.skipSpaces(s, i);
        return i < s.length() && (s.charAt(i) == '=' || s.charAt(i) == ':' || s.charAt(i) == '{');
    }

    private static TokenType typeOf(String w) {
        String l = w.toLowerCase(java.util.Locale.ROOT);
        if (l.equals("true") || l.equals("false") || l.equals("null")) {
            return TokenType.KEYWORD;
        }
        if (Lex.isNumber(w) || w.matches("[+-]?\\d+(\\.\\d+)?[bBsSlLfFdD]")) {
            return TokenType.NUMBER;
        }
        return TokenType.STRING;
    }

    @Override
    public List<Problem> check(List<String> lines) {
        List<Problem> problems = new ArrayList<>();
        List<int[]> stack = new ArrayList<>();
        boolean inComment = false;
        for (int n = 0; n < lines.size() && problems.size() < 300; n++) {
            String s = lines.get(n);
            for (int j = 0; j < s.length(); j++) {
                char c = s.charAt(j);
                if (inComment) {
                    if (c == '*' && j + 1 < s.length() && s.charAt(j + 1) == '/') {
                        inComment = false;
                        j++;
                    }
                    continue;
                }
                if (c == '#' || slashComments && c == '/' && j + 1 < s.length() && s.charAt(j + 1) == '/') {
                    break;
                }
                if (slashComments && c == '/' && j + 1 < s.length() && s.charAt(j + 1) == '*') {
                    inComment = true;
                    j++;
                    continue;
                }
                if (c == '"' || c == '\'' && j + 1 < s.length() && !Character.isLetter(prevChar(s, j))) {
                    int end = Lex.stringEnd(s, j, c, true);
                    if (end < 0) {
                        if (c == '"' && s.startsWith("\"\"\"", j)) {
                            break;
                        }
                        problems.add(Problem.error(n, j, s.length(), "This text is never closed: add a " + c + " at its end."));
                        break;
                    }
                    j = end - 1;
                } else if (c == '{' || c == '[') {
                    stack.add(new int[] {n, j, c});
                } else if (c == '}' || c == ']') {
                    if (stack.isEmpty()) {
                        problems.add(Problem.error(n, j, j + 1, "This " + c + " has no matching opening bracket."));
                        continue;
                    }
                    int[] open = stack.remove(stack.size() - 1);
                    char expect = open[2] == '{' ? '}' : ']';
                    if (c != expect) {
                        problems.add(Problem.error(n, j, j + 1, "Expected " + expect + " (to close the " + (char) open[2]
                                + " on line " + (open[0] + 1) + "), found " + c + "."));
                    }
                }
            }
        }
        for (int[] open : stack) {
            problems.add(Problem.error(open[0], open[1], open[1] + 1, "This " + (char) open[2] + " is never closed."));
        }
        return problems;
    }

    private static char prevChar(String s, int j) {
        return j > 0 ? s.charAt(j - 1) : ' ';
    }
}
