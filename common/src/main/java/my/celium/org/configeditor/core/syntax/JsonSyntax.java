package my.celium.org.configeditor.core.syntax;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * JSON, and JSON5 / JSONC (comments, trailing commas, unquoted keys, single quotes) when
 * {@code relaxed}. Plain .json files still accept comments, with a warning, because many mods
 * read them leniently.
 */
public final class JsonSyntax implements Syntax {
    private static final int MAX_DEPTH = 256;
    private static final int IN_COMMENT = 1;

    private final boolean relaxed;

    public JsonSyntax(boolean relaxed) {
        this.relaxed = relaxed;
    }

    @Override
    public String lineComment() {
        return "// ";
    }

    // ---- colors ----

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
        while (i < s.length()) {
            char c = s.charAt(i);
            if (c == ' ' || c == '\t') {
                i++;
            } else if (c == '/' && i + 1 < s.length() && s.charAt(i + 1) == '/') {
                Lex.add(out, i, s.length(), TokenType.COMMENT);
                return 0;
            } else if (c == '/' && i + 1 < s.length() && s.charAt(i + 1) == '*') {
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
                if (followedByColon(s, end)) {
                    Lex.add(out, i, end, TokenType.KEY);
                } else {
                    Lex.addString(out, s, i, end, true);
                }
                i = end;
            } else if (Lex.isNumberStart(s, i)) {
                int end = Lex.numberEnd(s, i);
                Lex.add(out, i, end, TokenType.NUMBER);
                i = end;
            } else if (Character.isLetter(c) || c == '_' || c == '$') {
                int end = Lex.wordEnd(s, i);
                String word = s.substring(i, end);
                TokenType type;
                if (followedByColon(s, end)) {
                    type = TokenType.KEY;
                } else if (word.equals("true") || word.equals("false") || word.equals("null")) {
                    type = TokenType.KEYWORD;
                } else if (word.equals("Infinity") || word.equals("NaN")) {
                    type = TokenType.NUMBER;
                } else {
                    type = TokenType.INVALID;
                }
                Lex.add(out, i, end, type);
                i = end;
            } else if ("{}[],:".indexOf(c) >= 0) {
                Lex.add(out, i, i + 1, TokenType.PUNCT);
                i++;
            } else {
                Lex.add(out, i, i + 1, TokenType.INVALID);
                i++;
            }
        }
        return 0;
    }

    private static boolean followedByColon(String s, int i) {
        i = Lex.skipSpaces(s, i);
        return i < s.length() && s.charAt(i) == ':';
    }

    // ---- check ----

    /** Thrown at the first real mistake; JSON cannot be read past it reliably. */
    private static final class Stop extends RuntimeException {
        Stop() {
            super(null, null, false, false);
        }
    }

    @Override
    public List<Problem> check(List<String> lines) {
        List<Problem> problems = new ArrayList<>();
        Parser parser = new Parser(new TextCursor(lines), problems);
        try {
            parser.skipBlank();
            if (parser.in.atEnd()) {
                problems.add(Problem.error(0, 0, 1, "The file is empty: a JSON file needs at least {} in it."));
                return problems;
            }
            parser.value(0);
            parser.skipBlank();
            if (!parser.in.atEnd()) {
                parser.fail("Extra text after the end of the JSON data. Everything must be inside the outer { }.");
            }
        } catch (Stop ignored) {
            // The error is in the list.
        }
        return problems;
    }

    private final class Parser {
        final TextCursor in;
        final List<Problem> problems;
        boolean warnedComment;

        Parser(TextCursor in, List<Problem> problems) {
            this.in = in;
            this.problems = problems;
        }

        void fail(String message) {
            int len = in.peek() == '\n' || in.peek() == 0 ? 1 : 1;
            problems.add(Problem.error(in.line, in.col, in.col + len, message));
            throw new Stop();
        }

        void failAt(int line, int col, int end, String message) {
            problems.add(Problem.error(line, col, end, message));
            throw new Stop();
        }

        void skipBlank() {
            while (true) {
                char c = in.peek();
                if (c == ' ' || c == '\t' || c == '\n' || c == '\r' || c == '\uFEFF') {
                    in.next();
                } else if (c == '/' && (in.peek(1) == '/' || in.peek(1) == '*')) {
                    int line = in.line;
                    int col = in.col;
                    if (!relaxed && !warnedComment) {
                        warnedComment = true;
                        problems.add(Problem.warning(line, col, col + 2,
                                "Comments are not part of standard JSON. Many mods accept them, but some fail to read the file."));
                    }
                    in.next();
                    if (in.next() == '/') {
                        while (in.peek() != '\n' && in.peek() != 0) {
                            in.next();
                        }
                    } else {
                        while (!(in.peek() == '*' && in.peek(1) == '/')) {
                            if (in.atEnd()) {
                                failAt(line, col, col + 2, "This /* comment is never closed with */.");
                            }
                            in.next();
                        }
                        in.next();
                        in.next();
                    }
                } else {
                    return;
                }
            }
        }

        void value(int depth) {
            if (depth > MAX_DEPTH) {
                fail("Nested too deep (more than " + MAX_DEPTH + " levels).");
            }
            char c = in.peek();
            switch (c) {
                case '{' -> object(depth);
                case '[' -> array(depth);
                case '"' -> string('"');
                case '\'' -> {
                    if (!relaxed) {
                        fail("Use double quotes \" for text in JSON, not single quotes '.");
                    }
                    string('\'');
                }
                default -> {
                    if (c == '-' || c == '+' || c == '.' || Character.isDigit(c)) {
                        number();
                    } else if (Character.isLetter(c) || c == '_' || c == '$') {
                        literal();
                    } else if (c == 0) {
                        fail("The file ends too early: a value is missing here.");
                    } else if (c == '}' || c == ']') {
                        fail("A value is missing before " + Lex.describe(c) + ".");
                    } else if (c == ',') {
                        fail("A value is missing before this ','.");
                    } else {
                        fail("Unexpected " + Lex.describe(c) + ": expected a value (text in \"quotes\", a number, true, false, null, { } or [ ]).");
                    }
                }
            }
        }

        void object(int depth) {
            int openLine = in.line;
            int openCol = in.col;
            in.next();
            Set<String> keys = new HashSet<>();
            skipBlank();
            if (in.peek() == '}') {
                in.next();
                return;
            }
            while (true) {
                skipBlank();
                int keyLine = in.line;
                int keyCol = in.col;
                String key;
                char c = in.peek();
                if (c == '"' || c == '\'' && relaxed) {
                    key = string(c);
                } else if (relaxed && (Character.isLetter(c) || c == '_' || c == '$')) {
                    StringBuilder b = new StringBuilder();
                    while (Character.isLetterOrDigit(in.peek()) || in.peek() == '_' || in.peek() == '$') {
                        b.append(in.next());
                    }
                    key = b.toString();
                } else if (c == '}') {
                    fail("Remove the ',' before this '}': JSON does not allow a comma after the last entry.");
                    return;
                } else if (c == 0) {
                    failAt(openLine, openCol, openCol + 1, "This { is never closed with }.");
                    return;
                } else if (Character.isLetter(c)) {
                    fail("Keys need double quotes in JSON: \"" + in.rest().split("[^A-Za-z0-9_$.-]", 2)[0] + "\".");
                    return;
                } else {
                    fail("Expected a key in \"quotes\", found " + Lex.describe(c) + ".");
                    return;
                }
                if (!keys.add(key)) {
                    problems.add(Problem.warning(keyLine, keyCol, in.col,
                            "The key \"" + key + "\" is already used in this object; only one of them counts."));
                }
                skipBlank();
                if (in.peek() != ':') {
                    fail("Missing ':' after the key \"" + key + "\".");
                }
                in.next();
                skipBlank();
                value(depth + 1);
                skipBlank();
                c = in.peek();
                if (c == ',') {
                    in.next();
                    skipBlank();
                    if (in.peek() == '}' && relaxed) {
                        in.next();
                        return;
                    }
                    continue;
                }
                if (c == '}') {
                    in.next();
                    return;
                }
                if (c == 0) {
                    failAt(openLine, openCol, openCol + 1, "This { is never closed with }.");
                }
                if (c == '"' || Character.isLetter(c)) {
                    fail("Missing ',' before this entry.");
                }
                fail("Expected ',' or '}' here, found " + Lex.describe(c) + ".");
            }
        }

        void array(int depth) {
            int openLine = in.line;
            int openCol = in.col;
            in.next();
            skipBlank();
            if (in.peek() == ']') {
                in.next();
                return;
            }
            while (true) {
                skipBlank();
                if (in.peek() == ']') {
                    fail("Remove the ',' before this ']': JSON does not allow a comma after the last item.");
                }
                if (in.peek() == 0) {
                    failAt(openLine, openCol, openCol + 1, "This [ is never closed with ].");
                }
                value(depth + 1);
                skipBlank();
                char c = in.peek();
                if (c == ',') {
                    in.next();
                    skipBlank();
                    if (in.peek() == ']' && relaxed) {
                        in.next();
                        return;
                    }
                    continue;
                }
                if (c == ']') {
                    in.next();
                    return;
                }
                if (c == 0) {
                    failAt(openLine, openCol, openCol + 1, "This [ is never closed with ].");
                }
                if (c == '}') {
                    fail("Expected ']' to close the list, found '}'.");
                }
                fail("Missing ',' between list items.");
            }
        }

        String string(char quote) {
            int line = in.line;
            int col = in.col;
            in.next();
            StringBuilder b = new StringBuilder();
            while (true) {
                char c = in.peek();
                if (c == quote) {
                    in.next();
                    return b.toString();
                }
                if (c == '\n' || c == 0) {
                    failAt(line, col, in.col, "This text is never closed: add a " + quote + " at its end.");
                }
                if (c == '\\') {
                    int escCol = in.col;
                    in.next();
                    char e = in.next();
                    switch (e) {
                        case '"', '\\', '/', 'b', 'f', 'n', 'r', 't' -> b.append(e);
                        case 'u' -> {
                            for (int k = 0; k < 4; k++) {
                                if (Character.digit(in.peek(), 16) < 0) {
                                    failAt(in.line, escCol, in.col + 1, "\\u needs four hex digits, like \\u00e9.");
                                }
                                in.next();
                            }
                        }
                        case '\'', '0' -> {
                            if (!relaxed) {
                                failAt(in.line, escCol, escCol + 2, "Unknown escape \\" + e + " in JSON.");
                            }
                        }
                        case 'x' -> {
                            if (!relaxed) {
                                failAt(in.line, escCol, escCol + 2, "Unknown escape \\x in JSON; use \\u00XX.");
                            }
                            in.next();
                            in.next();
                        }
                        case '\n' -> {
                            if (!relaxed) {
                                failAt(line, col, escCol + 1, "This text is never closed: add a " + quote + " at its end.");
                            }
                        }
                        default -> failAt(in.line, escCol, escCol + 2,
                                "Unknown escape \\" + (e == 0 ? "" : String.valueOf(e)) + ". Write \\\\ for a backslash.");
                    }
                    continue;
                }
                if (c == '\t' && !relaxed) {
                    // Tabs inside strings are invalid JSON, but almost every reader accepts them.
                    problems.add(Problem.warning(in.line, in.col, in.col + 1, "A tab inside text; standard JSON wants \\t here."));
                }
                b.append(in.next());
            }
        }

        void number() {
            int line = in.line;
            int col = in.col;
            StringBuilder b = new StringBuilder();
            while (true) {
                char c = in.peek();
                if (Character.isLetterOrDigit(c) || c == '.' || c == '+' || c == '-') {
                    b.append(in.next());
                } else {
                    break;
                }
            }
            String n = b.toString();
            boolean ok = n.matches("-?(0|[1-9]\\d*)(\\.\\d+)?([eE][+-]?\\d+)?");
            if (!ok && relaxed) {
                ok = n.matches("[+-]?((0|[1-9]\\d*)(\\.\\d*)?|\\.\\d+)([eE][+-]?\\d+)?") || n.matches("[+-]?0[xX][0-9a-fA-F]+")
                        || n.matches("[+-]?(Infinity|NaN)");
            }
            if (!ok) {
                String hint;
                if (n.matches("-?0\\d+.*")) {
                    hint = "Numbers can't start with 0 in JSON (write " + n.replaceFirst("^(-?)0+(?=\\d)", "$1") + ").";
                } else if (n.endsWith(".")) {
                    hint = "A number can't end with '.': add a digit after it.";
                } else if (n.startsWith(".") || n.startsWith("-.")) {
                    hint = "Write a 0 before the '.' (like 0.5).";
                } else if (n.startsWith("+")) {
                    hint = "JSON numbers can't start with '+'.";
                } else if (n.matches("-?\\d.*[a-zA-Z].*")) {
                    hint = "'" + n + "' is not a number. If it is text, put it in \"quotes\".";
                } else {
                    hint = "'" + n + "' is not a valid number.";
                }
                failAt(line, col, in.col, hint);
            }
        }

        void literal() {
            int line = in.line;
            int col = in.col;
            StringBuilder b = new StringBuilder();
            while (Character.isLetterOrDigit(in.peek()) || in.peek() == '_' || in.peek() == '$') {
                b.append(in.next());
            }
            String w = b.toString();
            if (w.equals("true") || w.equals("false") || w.equals("null")) {
                return;
            }
            if (relaxed && (w.equals("Infinity") || w.equals("NaN"))) {
                return;
            }
            if (w.equalsIgnoreCase("true") || w.equalsIgnoreCase("false") || w.equalsIgnoreCase("null")) {
                failAt(line, col, in.col, "Write " + w.toLowerCase(java.util.Locale.ROOT) + " in lower case.");
            }
            failAt(line, col, in.col, "Unknown value '" + w + "'. Text needs \"quotes\": \"" + w + "\".");
        }
    }
}
