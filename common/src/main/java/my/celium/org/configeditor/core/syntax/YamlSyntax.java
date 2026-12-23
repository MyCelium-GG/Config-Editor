package my.celium.org.configeditor.core.syntax;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * YAML (.yml / .yaml), used by Bukkit-style and some Fabric configs. The check covers what goes
 * wrong when people edit YAML by hand: tabs, indentation that does not line up, unclosed quotes and
 * brackets, a ": " inside a value, and keys set twice.
 */
public final class YamlSyntax implements Syntax {
    @Override
    public String lineComment() {
        return "# ";
    }

    // ---- colors ----

    @Override
    public int lex(String s, int state, List<Token> out) {
        int indent = Lex.skipSpaces(s, 0);
        if (state > 0) {
            // Inside a | or > block: every line indented deeper than its key is text.
            if (indent >= s.length() || indent > state - 1) {
                Lex.add(out, indent, s.length(), TokenType.STRING);
                return state;
            }
        }
        int i = indent;
        if (i >= s.length()) {
            return 0;
        }
        if (s.charAt(i) == '#') {
            Lex.add(out, i, s.length(), TokenType.COMMENT);
            return 0;
        }
        if (s.startsWith("---", i) || s.startsWith("...", i)) {
            Lex.add(out, i, i + 3, TokenType.KEYWORD);
            i += 3;
        }
        while (i < s.length() && s.charAt(i) == '-' && (i + 1 == s.length() || s.charAt(i + 1) == ' ')) {
            Lex.add(out, i, i + 1, TokenType.PUNCT);
            i = Lex.skipSpaces(s, i + 1);
        }
        int keyIndent = indent;
        int colon = keyColon(s, i);
        if (colon >= 0) {
            Lex.add(out, i, colon, TokenType.KEY);
            Lex.add(out, colon, colon + 1, TokenType.PUNCT);
            i = colon + 1;
        }
        return value(s, i, out, keyIndent);
    }

    /** Colors a value; returns the block state when it starts a | or > block. */
    private int value(String s, int i, List<Token> out, int keyIndent) {
        int depth = 0;
        while (i < s.length()) {
            char c = s.charAt(i);
            if (c == ' ' || c == '\t') {
                i++;
                continue;
            }
            if (c == '#' && (i == 0 || s.charAt(i - 1) == ' ' || s.charAt(i - 1) == '\t')) {
                Lex.add(out, i, s.length(), TokenType.COMMENT);
                return 0;
            }
            if ((c == '|' || c == '>') && depth == 0) {
                int end = i + 1;
                while (end < s.length() && "+-0123456789".indexOf(s.charAt(end)) >= 0) {
                    end++;
                }
                Lex.add(out, i, end, TokenType.KEYWORD);
                int comment = s.indexOf('#', end);
                if (comment >= 0) {
                    Lex.add(out, comment, s.length(), TokenType.COMMENT);
                }
                return keyIndent + 1;
            }
            if (c == '"' || c == '\'') {
                int end = Lex.stringEnd(s, i, c, c == '"');
                if (c == '\'') {
                    // '' is an escaped quote inside single quotes.
                    end = i + 1;
                    while (end < s.length()) {
                        if (s.charAt(end) == '\'') {
                            if (end + 1 < s.length() && s.charAt(end + 1) == '\'') {
                                end += 2;
                                continue;
                            }
                            end++;
                            break;
                        }
                        end++;
                    }
                }
                if (end < 0) {
                    end = s.length();
                }
                if (depth > 0 && keyAfter(s, end)) {
                    Lex.add(out, i, end, TokenType.KEY);
                } else {
                    Lex.addString(out, s, i, end, c == '"');
                }
                i = end;
                continue;
            }
            if ("[]{},".indexOf(c) >= 0) {
                depth += c == '[' || c == '{' ? 1 : c == ']' || c == '}' ? -1 : 0;
                Lex.add(out, i, i + 1, TokenType.PUNCT);
                i++;
                continue;
            }
            if (c == '&' || c == '*' || c == '!') {
                int end = i + 1;
                while (end < s.length() && " ,[]{}".indexOf(s.charAt(end)) < 0) {
                    end++;
                }
                Lex.add(out, i, end, TokenType.KEYWORD);
                i = end;
                continue;
            }
            int end = i;
            while (end < s.length()) {
                char e = s.charAt(end);
                if (depth > 0 && ",[]{}".indexOf(e) >= 0) {
                    break;
                }
                if (e == '#' && (s.charAt(end - 1) == ' ' || s.charAt(end - 1) == '\t')) {
                    break;
                }
                if (depth > 0 && e == ':' && (end + 1 == s.length() || s.charAt(end + 1) == ' ')) {
                    break;
                }
                end++;
            }
            String word = s.substring(i, end).stripTrailing();
            int wordEnd = i + word.length();
            if (depth > 0 && end < s.length() && s.charAt(end) == ':') {
                Lex.add(out, i, wordEnd, TokenType.KEY);
                Lex.add(out, end, end + 1, TokenType.PUNCT);
                i = end + 1;
                continue;
            }
            Lex.add(out, i, wordEnd, scalarType(word));
            i = Math.max(end, i + 1);
        }
        return 0;
    }

    private static boolean keyAfter(String s, int i) {
        i = Lex.skipSpaces(s, i);
        return i < s.length() && s.charAt(i) == ':';
    }

    static TokenType scalarType(String w) {
        String l = w.toLowerCase(java.util.Locale.ROOT);
        if (l.equals("true") || l.equals("false") || l.equals("yes") || l.equals("no") || l.equals("on") || l.equals("off")
                || l.equals("null") || l.equals("~")) {
            return TokenType.KEYWORD;
        }
        if (Lex.isNumber(w) || l.matches("0x[0-9a-f]+|0o[0-7]+|[-+]?\\.(inf|nan)")) {
            return TokenType.NUMBER;
        }
        return TokenType.STRING;
    }

    /** The ':' that ends a mapping key on this line (outside quotes, followed by a space or the line end), or -1. */
    static int keyColon(String s, int i) {
        if (i >= s.length()) {
            return -1;
        }
        char first = s.charAt(i);
        if (first == '"' || first == '\'') {
            int end = Lex.stringEnd(s, i, first, first == '"');
            if (end < 0) {
                return -1;
            }
            int j = Lex.skipSpaces(s, end);
            return j < s.length() && s.charAt(j) == ':' && (j + 1 == s.length() || s.charAt(j + 1) == ' ' || s.charAt(j + 1) == '\t') ? j : -1;
        }
        if (first == '[' || first == '{' || first == '#' || first == '|' || first == '>' || first == '&' || first == '*' || first == '!') {
            return -1;
        }
        for (int j = i; j < s.length(); j++) {
            char c = s.charAt(j);
            if (c == '#' && j > 0 && (s.charAt(j - 1) == ' ' || s.charAt(j - 1) == '\t')) {
                return -1;
            }
            if (c == ':' && (j + 1 == s.length() || s.charAt(j + 1) == ' ' || s.charAt(j + 1) == '\t')) {
                return j;
            }
        }
        return -1;
    }

    // ---- check ----

    @Override
    public List<Problem> check(List<String> lines) {
        List<Problem> problems = new ArrayList<>();
        List<Integer> levels = new ArrayList<>();
        List<Map<String, Integer>> keys = new ArrayList<>();
        boolean opener = false;
        int block = -1;
        int flow = 0;
        int flowLine = 0;
        int flowCol = 0;
        int prevContent = -1;
        boolean prevHadValue = false;
        for (int n = 0; n < lines.size() && problems.size() < 300; n++) {
            String s = lines.get(n);
            int indent = Lex.skipSpaces(s, 0);
            if (block >= 0) {
                if (indent >= s.length() || spacesOnly(s, indent) > block) {
                    continue;
                }
                block = -1;
            }
            if (indent >= s.length() || s.charAt(indent) == '#') {
                continue;
            }
            int realIndent = spacesOnly(s, s.length());
            if (realIndent < indent && flow == 0) {
                int tab = s.indexOf('\t');
                problems.add(Problem.error(n, tab, tab + 1, "YAML does not allow tabs for indentation; use spaces."));
                continue;
            }
            if (flow > 0) {
                // Inside a multi-line [ ] or { }: only track the brackets.
                flow = scanFlow(s, indent, flow, n, problems);
                if (flow == 0) {
                    prevContent = n;
                }
                continue;
            }
            if (s.startsWith("---", indent) || s.startsWith("...", indent)) {
                levels.clear();
                keys.clear();
                opener = false;
                prevContent = -1;
                continue;
            }
            if (s.startsWith("%", indent) && indent == 0) {
                continue;
            }
            // Sequence markers: "- " (possibly several, "- - a").
            int i = indent;
            List<Integer> marks = new ArrayList<>();
            while (i < s.length() && s.charAt(i) == '-' && (i + 1 == s.length() || s.charAt(i + 1) == ' ')) {
                marks.add(i);
                i = Lex.skipSpaces(s, i + 1);
            }
            int colon = keyColon(s, i);
            boolean isKey = colon >= 0;

            // Indentation.
            if (levels.isEmpty()) {
                levels.add(indent);
                keys.add(new HashMap<>());
            } else {
                int top = levels.get(levels.size() - 1);
                if (indent > top) {
                    if (opener) {
                        levels.add(indent);
                        keys.add(new HashMap<>());
                    } else if (isKey || !marks.isEmpty()) {
                        problems.add(Problem.error(n, 0, Math.max(1, indent), prevHadValue
                                ? "Unexpected indentation: the line above already has a value, so this line can't be inside it."
                                : "Unexpected indentation: this line is indented deeper than the lines above."));
                        continue;
                    } else {
                        // A plain value going on over several lines.
                        continue;
                    }
                } else {
                    while (levels.size() > 1 && indent < levels.get(levels.size() - 1)) {
                        levels.remove(levels.size() - 1);
                        keys.remove(keys.size() - 1);
                    }
                    if (indent != levels.get(levels.size() - 1)) {
                        problems.add(Problem.error(n, 0, Math.max(1, indent),
                                "Bad indentation: this line doesn't line up with any line above. Use the same number of spaces as its siblings."));
                        continue;
                    }
                }
            }
            Map<String, Integer> scope = keys.get(keys.size() - 1);
            for (int m = 0; m < marks.size(); m++) {
                // Each "- " starts a new item; keys inside it start fresh.
                int col = m + 1 < marks.size() ? marks.get(m + 1) : i;
                if (m == 0) {
                    scope.clear();
                }
                levels.add(col);
                scope = new HashMap<>();
                keys.add(scope);
            }

            opener = false;
            prevHadValue = false;
            int valueStart = i;
            if (isKey) {
                String key = s.substring(i, colon).strip();
                if (key.length() > 1 && (key.charAt(0) == '"' || key.charAt(0) == '\'')) {
                    key = key.substring(1, key.length() - 1);
                }
                Integer first = scope.putIfAbsent(key, n);
                if (first != null) {
                    problems.add(Problem.warning(n, i, colon, "The key '" + key + "' is already used on line " + (first + 1) + " at this level."));
                }
                valueStart = Lex.skipSpaces(s, colon + 1);
            }
            String rest = valueStart < s.length() ? s.substring(valueStart) : "";
            int comment = Lex.hashComment(s, valueStart);
            String value = (comment >= 0 ? s.substring(valueStart, Math.max(valueStart, comment)) : rest).strip();
            if (value.isEmpty()) {
                opener = isKey || !marks.isEmpty();
                continue;
            }
            prevHadValue = true;
            char c = value.charAt(0);
            if (c == '|' || c == '>') {
                block = indent;
                continue;
            }
            if (c == '@' || c == '`') {
                problems.add(Problem.error(n, valueStart, valueStart + 1, "A value can't start with " + c + ": put it in quotes."));
                continue;
            }
            if (c == '"' || c == '\'') {
                int end = c == '"' ? Lex.stringEnd(s, valueStart, '"', true) : singleEnd(s, valueStart);
                if (end < 0) {
                    problems.add(Problem.error(n, valueStart, s.length(), "This text is never closed: add a " + c + " at its end."));
                    continue;
                }
                String after = s.substring(end).strip();
                if (!after.isEmpty() && !after.startsWith("#")) {
                    problems.add(Problem.error(n, end, s.length(), "Unexpected text after the closing quote."));
                }
                continue;
            }
            if (c == '[' || c == '{') {
                flowLine = n;
                flowCol = valueStart;
                flow = scanFlow(s, valueStart, 0, n, problems);
                continue;
            }
            if (c == ']' || c == '}') {
                problems.add(Problem.error(n, valueStart, valueStart + 1, "This " + c + " has no matching opening bracket."));
                continue;
            }
            if (isKey && (c != '&' && c != '*' && c != '!')) {
                int inner = keyColon(value, 0);
                if (inner >= 0 && !value.startsWith("http") && !value.contains("://")) {
                    problems.add(Problem.error(n, valueStart, valueStart + value.length(),
                            "A ': ' inside a value needs quotes: \"" + value.replace("\"", "\\\"") + "\"."));
                }
            }
            prevContent = n;
        }
        if (flow > 0) {
            problems.add(Problem.error(flowLine, flowCol, flowCol + 1, "This bracket is never closed."));
        }
        return problems;
    }

    private static int spacesOnly(String s, int limit) {
        int i = 0;
        while (i < s.length() && i < limit && s.charAt(i) == ' ') {
            i++;
        }
        return i;
    }

    private static int singleEnd(String s, int i) {
        int end = i + 1;
        while (end < s.length()) {
            if (s.charAt(end) == '\'') {
                if (end + 1 < s.length() && s.charAt(end + 1) == '\'') {
                    end += 2;
                    continue;
                }
                return end + 1;
            }
            end++;
        }
        return -1;
    }

    /** Follows [ ] and { } brackets on one line; returns the depth left open at its end. */
    private static int scanFlow(String s, int from, int depth, int n, List<Problem> problems) {
        Deque stack = new Deque(depth);
        for (int j = from; j < s.length(); j++) {
            char c = s.charAt(j);
            if (c == '"' || c == '\'') {
                int end = c == '"' ? Lex.stringEnd(s, j, '"', true) : singleEnd(s, j);
                if (end < 0) {
                    problems.add(Problem.error(n, j, s.length(), "This text is never closed: add a " + c + " at its end."));
                    return stack.depth();
                }
                j = end - 1;
            } else if (c == '#' && j > 0 && (s.charAt(j - 1) == ' ' || s.charAt(j - 1) == '\t')) {
                break;
            } else if (c == '[' || c == '{') {
                stack.push(c);
            } else if (c == ']' || c == '}') {
                if (stack.depth() == 0) {
                    problems.add(Problem.error(n, j, j + 1, "This " + c + " has no matching opening bracket."));
                    return 0;
                }
                char open = stack.pop();
                if (open != 0 && (open == '[') != (c == ']')) {
                    problems.add(Problem.error(n, j, j + 1, "Expected " + (open == '[' ? ']' : '}') + " here, found " + c + "."));
                }
                if (stack.depth() == 0) {
                    String after = s.substring(j + 1).strip();
                    if (!after.isEmpty() && !after.startsWith("#") && !after.startsWith(",")) {
                        problems.add(Problem.error(n, j + 1, s.length(), "Unexpected text after the closing bracket."));
                    }
                    return 0;
                }
            }
        }
        return stack.depth();
    }

    /** Bracket stack that also knows about brackets opened on earlier lines (their kind unknown: 0). */
    private static final class Deque {
        private final StringBuilder kinds = new StringBuilder();
        private int unknown;

        Deque(int depth) {
            unknown = depth;
        }

        void push(char c) {
            kinds.append(c);
        }

        char pop() {
            if (!kinds.isEmpty()) {
                char c = kinds.charAt(kinds.length() - 1);
                kinds.setLength(kinds.length() - 1);
                return c;
            }
            unknown--;
            return 0;
        }

        int depth() {
            return unknown + kinds.length();
        }
    }
}
