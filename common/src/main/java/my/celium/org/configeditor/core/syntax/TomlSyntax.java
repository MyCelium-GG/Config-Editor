package my.celium.org.configeditor.core.syntax;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * TOML, the format of Forge and NeoForge configs (and many Fabric ones). The check reads the file
 * like a TOML parser does: keys, tables, every value type, duplicate keys and tables. Unlike JSON it
 * keeps going after a mistake, one statement at a time, so every broken line shows up.
 */
public final class TomlSyntax implements Syntax {
    // Lexer state: bits 0-1 multi-line string (1 basic, 2 literal), bits 2-6 bracket depth,
    // bits 7+ one bit per level: 1 = inline table { }, 0 = array [ ].
    private static final int ML_BASIC = 1;
    private static final int ML_LITERAL = 2;
    private static final int MAX_LEX_DEPTH = 24;

    private static final Pattern BARE_KEY = Pattern.compile("[A-Za-z0-9_-]+");
    private static final Pattern INTEGER = Pattern.compile("[+-]?(0|[1-9](_?\\d)*)");
    private static final Pattern HEX = Pattern.compile("0x[0-9A-Fa-f](_?[0-9A-Fa-f])*");
    private static final Pattern OCT = Pattern.compile("0o[0-7](_?[0-7])*");
    private static final Pattern BIN = Pattern.compile("0b[01](_?[01])*");
    private static final Pattern FLOAT = Pattern.compile(
            "[+-]?(0|[1-9](_?\\d)*)((\\.\\d(_?\\d)*)([eE][+-]?\\d(_?\\d)*)?|[eE][+-]?\\d(_?\\d)*)");
    private static final Pattern SPECIAL_FLOAT = Pattern.compile("[+-]?(inf|nan)");
    private static final Pattern DATE_TIME = Pattern.compile(
            "\\d{4}-\\d{2}-\\d{2}([Tt ]\\d{2}:\\d{2}(:\\d{2}(\\.\\d+)?)?([Zz]|[+-]\\d{2}:\\d{2})?)?");
    private static final Pattern TIME = Pattern.compile("\\d{2}:\\d{2}(:\\d{2}(\\.\\d+)?)?");

    @Override
    public String lineComment() {
        return "# ";
    }

    // ---- colors ----

    @Override
    public int lex(String s, int state, List<Token> out) {
        int ml = state & 3;
        int depth = (state >> 2) & 31;
        int kinds = state >>> 7;
        int i = 0;
        if (ml != 0) {
            String close = ml == ML_BASIC ? "\"\"\"" : "'''";
            int end = findClose(s, 0, close, ml == ML_BASIC);
            if (end < 0) {
                Lex.addString(out, s, 0, s.length(), ml == ML_BASIC);
                return state;
            }
            Lex.addString(out, s, 0, end, ml == ML_BASIC);
            i = end;
            ml = 0;
        }
        boolean expectKey = depth == 0 && i == 0;
        if (depth == 0 && i == 0) {
            i = Lex.skipSpaces(s, 0);
            if (i < s.length() && s.charAt(i) == '[') {
                int end = headerEnd(s, i);
                Lex.add(out, i, end, TokenType.SECTION);
                i = end;
                expectKey = false;
            }
        }
        while (i < s.length()) {
            char c = s.charAt(i);
            if (c == ' ' || c == '\t') {
                i++;
                continue;
            }
            if (c == '#') {
                Lex.add(out, i, s.length(), TokenType.COMMENT);
                break;
            }
            if (expectKey) {
                int eq = keyEnd(s, i);
                Lex.add(out, i, eq, TokenType.KEY);
                i = eq;
                if (i < s.length() && s.charAt(i) == '=') {
                    Lex.add(out, i, i + 1, TokenType.PUNCT);
                    i++;
                }
                expectKey = false;
                continue;
            }
            if (s.startsWith("\"\"\"", i) || s.startsWith("'''", i)) {
                boolean basic = c == '"';
                int end = findClose(s, i + 3, basic ? "\"\"\"" : "'''", basic);
                if (end < 0) {
                    Lex.addString(out, s, i, s.length(), basic);
                    return (basic ? ML_BASIC : ML_LITERAL) | depth << 2 | kinds << 7;
                }
                Lex.addString(out, s, i, end, basic);
                i = end;
            } else if (c == '"' || c == '\'') {
                int end = Lex.stringEnd(s, i, c, c == '"');
                if (end < 0) {
                    end = s.length();
                }
                Lex.addString(out, s, i, end, c == '"');
                i = end;
            } else if (c == '[' || c == '{') {
                Lex.add(out, i, i + 1, TokenType.PUNCT);
                if (depth < MAX_LEX_DEPTH) {
                    if (c == '{') {
                        kinds |= 1 << depth;
                    } else {
                        kinds &= ~(1 << depth);
                    }
                    depth++;
                }
                expectKey = c == '{';
                i++;
            } else if (c == ']' || c == '}') {
                Lex.add(out, i, i + 1, TokenType.PUNCT);
                if (depth > 0) {
                    depth--;
                    kinds &= ~(1 << depth);
                }
                i++;
            } else if (c == ',') {
                Lex.add(out, i, i + 1, TokenType.PUNCT);
                expectKey = depth > 0 && (kinds & (1 << (depth - 1))) != 0;
                i++;
            } else if (c == '=') {
                Lex.add(out, i, i + 1, TokenType.PUNCT);
                i++;
            } else {
                int end = i;
                while (end < s.length() && " \t,]}#".indexOf(s.charAt(end)) < 0) {
                    end++;
                }
                // Dates may hold one space: 1979-05-27 07:32:00
                if (end < s.length() - 1 && s.charAt(end) == ' ' && s.substring(i, end).matches("\\d{4}-\\d{2}-\\d{2}")
                        && Character.isDigit(s.charAt(end + 1))) {
                    end++;
                    while (end < s.length() && " \t,]}#".indexOf(s.charAt(end)) < 0) {
                        end++;
                    }
                }
                String word = s.substring(i, end);
                Lex.add(out, i, end, valueType(word));
                i = end;
            }
        }
        return depth << 2 | kinds << 7;
    }

    private static TokenType valueType(String w) {
        if (w.equals("true") || w.equals("false")) {
            return TokenType.KEYWORD;
        }
        if (isNumberOrDate(w)) {
            return TokenType.NUMBER;
        }
        return TokenType.INVALID;
    }

    private static boolean isNumberOrDate(String w) {
        return INTEGER.matcher(w).matches() || FLOAT.matcher(w).matches() || SPECIAL_FLOAT.matcher(w).matches()
                || HEX.matcher(w).matches() || OCT.matcher(w).matches() || BIN.matcher(w).matches()
                || DATE_TIME.matcher(w).matches() || TIME.matcher(w).matches();
    }

    private static int findClose(String s, int from, String close, boolean escapes) {
        for (int j = from; j <= s.length() - 3; j++) {
            if (escapes && s.charAt(j) == '\\') {
                j++;
                continue;
            }
            if (s.startsWith(close, j)) {
                int end = j + 3;
                // Up to two extra quotes belong to the string: """a""""" ends with the last three.
                while (end < s.length() && s.charAt(end) == close.charAt(0) && end - j < 5) {
                    end++;
                }
                return end;
            }
        }
        return -1;
    }

    private static int headerEnd(String s, int i) {
        char quote = 0;
        int j = i;
        while (j < s.length() && s.charAt(j) == '[') {
            j++;
        }
        for (; j < s.length(); j++) {
            char c = s.charAt(j);
            if (quote != 0) {
                if (c == '\\' && quote == '"') {
                    j++;
                } else if (c == quote) {
                    quote = 0;
                }
            } else if (c == '"' || c == '\'') {
                quote = c;
            } else if (c == ']') {
                int end = j + 1;
                if (end < s.length() && s.charAt(end) == ']') {
                    end++;
                }
                return end;
            } else if (c == '#') {
                return j;
            }
        }
        return s.length();
    }

    /** Where a key (bare, quoted or dotted) ends: at its '=' or where the key can't go on. */
    private static int keyEnd(String s, int i) {
        char quote = 0;
        for (int j = i; j < s.length(); j++) {
            char c = s.charAt(j);
            if (quote != 0) {
                if (c == '\\' && quote == '"') {
                    j++;
                } else if (c == quote) {
                    quote = 0;
                }
            } else if (c == '"' || c == '\'') {
                quote = c;
            } else if (c == '=' || c == '#' || c == ',' || c == '}') {
                int end = j;
                while (end > i && (s.charAt(end - 1) == ' ' || s.charAt(end - 1) == '\t')) {
                    end--;
                }
                return end;
            }
        }
        return s.length();
    }

    // ---- check ----

    /** Thrown to give up on the current statement; the check then goes on with the next line. */
    private static final class Skip extends RuntimeException {
        Skip() {
            super(null, null, false, false);
        }
    }

    private enum Kind { VALUE, TABLE, IMPLICIT, ARRAY_TABLE, INLINE }

    @Override
    public List<Problem> check(List<String> lines) {
        return new Checker(lines).run();
    }

    private static final class Checker {
        final TextCursor in;
        final List<Problem> problems = new ArrayList<>();
        /** Every key path defined so far ("a.b.c") and what it is. */
        final Map<String, Kind> defined = new HashMap<>();
        /** How many [[x]] entries each array of tables has, to give each its own key space. */
        final Map<String, Integer> arrayCount = new HashMap<>();
        String table = "";

        Checker(List<String> lines) {
            this.in = new TextCursor(lines);
        }

        List<Problem> run() {
            while (!in.atEnd() && problems.size() < 300) {
                int line = in.line;
                try {
                    statement();
                } catch (Skip ignored) {
                    // Go on with the next line.
                }
                if (in.line == line) {
                    skipLine();
                } else if (in.col > 0) {
                    skipLine();
                }
            }
            return problems;
        }

        void skipLine() {
            while (in.peek() != '\n' && in.peek() != 0) {
                in.next();
            }
            if (in.peek() == '\n') {
                in.next();
            }
        }

        Skip error(int line, int start, int end, String message) {
            problems.add(Problem.error(line, start, end, message));
            return new Skip();
        }

        Skip errorHere(String message) {
            return error(in.line, in.col, in.col + 1, message);
        }

        void spaces() {
            while (in.peek() == ' ' || in.peek() == '\t' || in.peek() == '\uFEFF') {
                in.next();
            }
        }

        /** Spaces, line breaks and comments, as allowed inside arrays. */
        void blank() {
            while (true) {
                char c = in.peek();
                if (c == ' ' || c == '\t' || c == '\n' || c == '\r') {
                    in.next();
                } else if (c == '#') {
                    comment();
                } else {
                    return;
                }
            }
        }

        void comment() {
            while (in.peek() != '\n' && in.peek() != 0) {
                char c = in.next();
                if (c < 0x20 && c != '\t' || c == 0x7F) {
                    problems.add(Problem.error(in.line, in.col - 1, in.col, "Control characters are not allowed in comments."));
                }
            }
        }

        /** After a statement only a comment may follow on the line. */
        void endOfLine() {
            spaces();
            char c = in.peek();
            if (c == '#') {
                comment();
            }
            c = in.peek();
            if (c == '\n') {
                in.next();
                return;
            }
            if (c == 0) {
                return;
            }
            if (c == '\r') {
                in.next();
                return;
            }
            int line = in.line;
            int col = in.col;
            String rest = in.rest();
            throw error(line, col, col + rest.stripTrailing().length(),
                    "Unexpected text after the value. Put each setting on its own line, and start comments with #.");
        }

        void statement() {
            spaces();
            char c = in.peek();
            if (c == '\n' || c == '\r') {
                in.next();
                return;
            }
            if (c == 0) {
                return;
            }
            if (c == '#') {
                comment();
                return;
            }
            if (c == '[') {
                header();
                endOfLine();
                return;
            }
            int line = in.line;
            int col = in.col;
            List<String> key = key();
            spaces();
            if (in.peek() != '=') {
                if (in.peek() == ':') {
                    throw errorHere("TOML uses '=' between key and value, not ':'.");
                }
                if (in.peek() == '\n' || in.peek() == 0 || in.peek() == '#') {
                    throw error(line, col, in.col, "This line needs a value: key = value.");
                }
                throw errorHere("Expected '=' after the key, found " + Lex.describe(in.peek()) + ".");
            }
            in.next();
            spaces();
            define(table, key, line, col, in.col, false);
            Kind kind = value(0);
            if (kind == Kind.INLINE) {
                // The inline table's own keys were checked inside it.
                lockInline(join(table, key));
            }
            endOfLine();
        }

        void header() {
            int line = in.line;
            int col = in.col;
            in.next();
            boolean array = in.peek() == '[';
            if (array) {
                in.next();
            }
            spaces();
            if (in.peek() == ']') {
                throw error(line, col, in.col + 1, "A table name is missing between the brackets.");
            }
            List<String> key = key();
            spaces();
            if (in.peek() != ']') {
                throw errorHere("Expected ']' to close the table name, found " + Lex.describe(in.peek()) + ".");
            }
            in.next();
            if (array) {
                if (in.peek() != ']') {
                    throw errorHere("An array of tables needs ']]' at the end.");
                }
                in.next();
            }
            String path = String.join(".", key);
            String full = resolve(key);
            Kind existing = defined.get(full);
            if (array) {
                if (existing != null && existing != Kind.ARRAY_TABLE) {
                    throw error(line, col, in.col, "'" + path + "' is already defined as something else, so it can't be a [[list of tables]].");
                }
                defined.put(full, Kind.ARRAY_TABLE);
                int n = arrayCount.merge(full, 1, Integer::sum);
                table = full + "#" + n;
                defined.put(table, Kind.TABLE);
            } else {
                if (existing == Kind.TABLE) {
                    throw error(line, col, in.col, "The table [" + path + "] is defined twice.");
                }
                if (existing == Kind.VALUE || existing == Kind.INLINE) {
                    throw error(line, col, in.col, "'" + path + "' is already a value, so it can't also be a table.");
                }
                if (existing == Kind.ARRAY_TABLE) {
                    throw error(line, col, in.col, "'" + path + "' is a [[list of tables]]; write [[" + path + "]] for another entry.");
                }
                markParents(full, line, col);
                defined.put(full, Kind.TABLE);
                table = full;
            }
        }

        /** Maps a header key to its full path, following the latest entry of any [[array]] on the way. */
        String resolve(List<String> key) {
            StringBuilder path = new StringBuilder();
            for (int i = 0; i < key.size(); i++) {
                if (i > 0) {
                    path.append('.');
                }
                path.append(quote(key.get(i)));
                String p = path.toString();
                if (i < key.size() - 1 && defined.get(p) == Kind.ARRAY_TABLE) {
                    path.append('#').append(arrayCount.getOrDefault(p, 1));
                }
            }
            return path.toString();
        }

        void markParents(String full, int line, int col) {
            int dot = -1;
            while ((dot = nextDot(full, dot + 1)) >= 0) {
                String parent = full.substring(0, dot);
                Kind k = defined.get(parent);
                if (k == Kind.VALUE || k == Kind.INLINE) {
                    throw error(line, col, in.col, "'" + parent + "' is already a value, so it can't hold more keys.");
                }
                if (k == null) {
                    defined.put(parent, Kind.IMPLICIT);
                }
            }
        }

        static int nextDot(String path, int from) {
            boolean quoted = false;
            for (int i = from; i < path.length(); i++) {
                char c = path.charAt(i);
                if (c == '\u0001') {
                    quoted = !quoted;
                } else if (c == '.' && !quoted) {
                    return i;
                }
            }
            return -1;
        }

        /** Keys with dots in them are wrapped so a dot inside a quoted key is not a separator. */
        static String quote(String part) {
            return part.indexOf('.') >= 0 || part.indexOf('#') >= 0 ? "\u0001" + part + "\u0001" : part;
        }

        static String join(String table, List<String> key) {
            StringBuilder b = new StringBuilder(table);
            for (String part : key) {
                if (!b.isEmpty()) {
                    b.append('.');
                }
                b.append(quote(part));
            }
            return b.toString();
        }

        void define(String base, List<String> key, int line, int col, int end, boolean inline) {
            String prefix = base;
            for (int i = 0; i < key.size() - 1; i++) {
                prefix = prefix.isEmpty() ? quote(key.get(i)) : prefix + "." + quote(key.get(i));
                Kind k = defined.get(prefix);
                if (k == Kind.VALUE || k == Kind.INLINE) {
                    throw error(line, col, end, "'" + display(prefix) + "' is already a value, so it can't hold more keys.");
                }
                if (k == Kind.ARRAY_TABLE) {
                    throw error(line, col, end, "'" + display(prefix) + "' is a [[list of tables]] and can't be extended with dotted keys.");
                }
                if (k == null) {
                    defined.put(prefix, Kind.IMPLICIT);
                }
            }
            String full = join(base, key);
            if (defined.containsKey(full)) {
                throw error(line, col, end, "The key '" + String.join(".", key) + "' is set twice"
                        + (base.isEmpty() ? "" : " in [" + display(base) + "]") + "; only one is allowed.");
            }
            defined.put(full, Kind.VALUE);
        }

        void lockInline(String full) {
            defined.put(full, Kind.INLINE);
        }

        static String display(String path) {
            return path.replace("\u0001", "\"").replaceAll("#\\d+", "");
        }

        List<String> key() {
            List<String> parts = new ArrayList<>();
            while (true) {
                spaces();
                char c = in.peek();
                int col = in.col;
                if (c == '"') {
                    if (in.peek(1) == '"' && in.peek(2) == '"') {
                        throw errorHere("Keys can't be multi-line strings.");
                    }
                    parts.add(basicString());
                } else if (c == '\'') {
                    parts.add(literalString());
                } else {
                    StringBuilder b = new StringBuilder();
                    while (true) {
                        char k = in.peek();
                        if (Character.isLetterOrDigit(k) && k < 128 || k == '_' || k == '-') {
                            b.append(in.next());
                        } else {
                            break;
                        }
                    }
                    if (b.isEmpty()) {
                        if (c == '=') {
                            throw errorHere("A key is missing before '='.");
                        }
                        if (c == '\n' || c == 0) {
                            throw errorHere("A key is missing.");
                        }
                        String bad = in.rest().split("[\\s=]", 2)[0];
                        throw error(in.line, col, col + Math.max(1, bad.length()),
                                "Keys may only use letters, digits, _ and - (or be in \"quotes\"); " + Lex.describe(c) + " is not allowed here.");
                    }
                    parts.add(b.toString());
                    if (in.peek() == ' ' && looksLikeSpacedKey()) {
                        throw error(in.line, col, in.col + in.rest().split("=", 2)[0].stripTrailing().length(),
                                "Keys can't contain spaces. Use _ or put the key in \"quotes\".");
                    }
                }
                spaces();
                if (in.peek() == '.') {
                    in.next();
                    continue;
                }
                return parts;
            }
        }

        /** A space inside a bare key, like "max speed = 5". */
        boolean looksLikeSpacedKey() {
            String rest = in.rest();
            int eq = rest.indexOf('=');
            if (eq <= 0) {
                return false;
            }
            String between = rest.substring(0, eq).strip();
            return !between.isEmpty() && !between.startsWith(".") && BARE_KEY.matcher(between.replace(" ", "")).matches();
        }

        Kind value(int depth) {
            if (depth > 128) {
                throw errorHere("Nested too deep.");
            }
            char c = in.peek();
            int line = in.line;
            int col = in.col;
            if (c == '"') {
                if (in.peek(1) == '"' && in.peek(2) == '"') {
                    multiString(true);
                } else {
                    basicString();
                }
                return Kind.VALUE;
            }
            if (c == '\'') {
                if (in.peek(1) == '\'' && in.peek(2) == '\'') {
                    multiString(false);
                } else {
                    literalString();
                }
                return Kind.VALUE;
            }
            if (c == '[') {
                array(depth);
                return Kind.VALUE;
            }
            if (c == '{') {
                inlineTable(depth);
                return Kind.INLINE;
            }
            if (c == '\n' || c == 0 || c == '#') {
                throw error(line, Math.max(0, col - 1), col, "The value is missing after '='.");
            }
            StringBuilder b = new StringBuilder();
            while (true) {
                char k = in.peek();
                if (k == 0 || k == '\n' || k == ',' || k == ']' || k == '}' || k == '#' || k == '\t') {
                    break;
                }
                if (k == ' ') {
                    // Only a date and time may hold a space.
                    if (b.toString().matches("\\d{4}-\\d{2}-\\d{2}") && Character.isDigit(in.peek(1))) {
                        b.append(in.next());
                        continue;
                    }
                    break;
                }
                b.append(in.next());
            }
            String w = b.toString();
            if (w.equals("true") || w.equals("false") || isNumberOrDate(w)) {
                return Kind.VALUE;
            }
            int end = col + w.length();
            if (w.equalsIgnoreCase("true") || w.equalsIgnoreCase("false")) {
                throw error(line, col, end, "Write " + w.toLowerCase(java.util.Locale.ROOT) + " in lower case.");
            }
            if (w.matches("[+-]?0\\d+")) {
                throw error(line, col, end, "Numbers can't start with 0 in TOML (write " + w.replaceFirst("^([+-]?)0+(?=\\d)", "$1") + ").");
            }
            if (w.matches("[+-]?\\d+\\.")) {
                throw error(line, col, end, "A number can't end with '.': write " + w + "0.");
            }
            if (w.matches("[+-]?\\.\\d+")) {
                throw error(line, col, end, "Write a 0 before the '.' (like 0.5).");
            }
            if (w.matches("[+-]?\\d+(\\.\\d+)?[fFdDlL]")) {
                throw error(line, col, end, "TOML numbers have no type letter at the end: write " + w.substring(0, w.length() - 1) + ".");
            }
            if (w.matches("[+-]?[\\d_]+(\\.[\\d_]+)?")) {
                throw error(line, col, end, "Underscores in numbers must sit between digits.");
            }
            String rest = (w + in.rest()).split("#", 2)[0].stripTrailing();
            int restEnd = col + rest.length();
            throw error(line, col, Math.max(end, restEnd), "Text values need quotes: \"" + rest.replace("\"", "\\\"") + "\".");
        }

        void array(int depth) {
            int line = in.line;
            int col = in.col;
            in.next();
            while (true) {
                blank();
                char c = in.peek();
                if (c == ']') {
                    in.next();
                    return;
                }
                if (c == 0) {
                    throw error(line, col, col + 1, "This [ is never closed with ].");
                }
                if (c == ',') {
                    throw errorHere("A value is missing before this ','.");
                }
                value(depth + 1);
                blank();
                c = in.peek();
                if (c == ',') {
                    in.next();
                    continue;
                }
                if (c == ']') {
                    in.next();
                    return;
                }
                if (c == 0) {
                    throw error(line, col, col + 1, "This [ is never closed with ].");
                }
                throw errorHere("Missing ',' between list items.");
            }
        }

        void inlineTable(int depth) {
            int line = in.line;
            int col = in.col;
            in.next();
            String saveTable = table;
            Map<String, Kind> scope = new HashMap<>();
            Map<String, Kind> outer = new HashMap<>(defined);
            spaces();
            if (in.peek() == '}') {
                in.next();
                return;
            }
            try {
                while (true) {
                    spaces();
                    char c = in.peek();
                    if (c == '\n' || c == 0) {
                        throw error(line, col, col + 1, "This { is never closed with } on the same line (inline tables must fit on one line).");
                    }
                    if (c == '}') {
                        throw errorHere("Remove the ',' before this '}': inline tables don't allow a comma after the last entry.");
                    }
                    int kLine = in.line;
                    int kCol = in.col;
                    List<String> key = key();
                    spaces();
                    if (in.peek() != '=') {
                        throw errorHere("Expected '=' after the key, found " + Lex.describe(in.peek()) + ".");
                    }
                    in.next();
                    spaces();
                    // Keys of an inline table live in their own little space.
                    defined.clear();
                    defined.putAll(scope);
                    define("", key, kLine, kCol, in.col, true);
                    Kind kind = value(depth + 1);
                    if (kind == Kind.INLINE) {
                        lockInline(join("", key));
                    }
                    scope.clear();
                    scope.putAll(defined);
                    spaces();
                    c = in.peek();
                    if (c == ',') {
                        in.next();
                        continue;
                    }
                    if (c == '}') {
                        in.next();
                        return;
                    }
                    if (c == '\n' || c == 0) {
                        throw error(line, col, col + 1, "This { is never closed with } on the same line (inline tables must fit on one line).");
                    }
                    throw errorHere("Missing ',' between entries of the inline table.");
                }
            } finally {
                defined.clear();
                defined.putAll(outer);
                table = saveTable;
            }
        }

        String basicString() {
            int line = in.line;
            int col = in.col;
            in.next();
            StringBuilder b = new StringBuilder();
            while (true) {
                char c = in.peek();
                if (c == '"') {
                    in.next();
                    return b.toString();
                }
                if (c == '\n' || c == 0) {
                    throw error(line, col, in.col, "This text is never closed: add a \" at its end.");
                }
                if (c == '\\') {
                    escape(false);
                    continue;
                }
                if (c < 0x20 && c != '\t' || c == 0x7F) {
                    throw errorHere("Control characters must be escaped inside text.");
                }
                b.append(in.next());
            }
        }

        String literalString() {
            int line = in.line;
            int col = in.col;
            in.next();
            StringBuilder b = new StringBuilder();
            while (true) {
                char c = in.peek();
                if (c == '\'') {
                    in.next();
                    return b.toString();
                }
                if (c == '\n' || c == 0) {
                    throw error(line, col, in.col, "This text is never closed: add a ' at its end.");
                }
                b.append(in.next());
            }
        }

        void multiString(boolean basic) {
            int line = in.line;
            int col = in.col;
            char q = basic ? '"' : '\'';
            in.next();
            in.next();
            in.next();
            while (true) {
                char c = in.peek();
                if (c == 0) {
                    throw error(line, col, col + 3, "This multi-line text is never closed with " + (basic ? "\"\"\"" : "'''") + ".");
                }
                if (c == q && in.peek(1) == q && in.peek(2) == q) {
                    in.next();
                    in.next();
                    in.next();
                    // Up to two more quotes are part of the text.
                    for (int k = 0; k < 2 && in.peek() == q; k++) {
                        in.next();
                    }
                    return;
                }
                if (basic && c == '\\') {
                    escape(true);
                    continue;
                }
                in.next();
            }
        }

        void escape(boolean multiline) {
            int col = in.col;
            in.next();
            char e = in.peek();
            switch (e) {
                case 'b', 't', 'n', 'f', 'r', 'e', '"', '\\' -> in.next();
                case 'u', 'U' -> {
                    in.next();
                    int n = e == 'u' ? 4 : 8;
                    for (int k = 0; k < n; k++) {
                        if (Character.digit(in.peek(), 16) < 0) {
                            throw error(in.line, col, in.col + 1, "\\" + e + " needs " + n + " hex digits.");
                        }
                        in.next();
                    }
                }
                case 'x' -> {
                    in.next();
                    for (int k = 0; k < 2; k++) {
                        if (Character.digit(in.peek(), 16) < 0) {
                            throw error(in.line, col, in.col + 1, "\\x needs 2 hex digits.");
                        }
                        in.next();
                    }
                }
                default -> {
                    if (multiline && (e == '\n' || e == ' ' || e == '\t' || e == '\r')) {
                        // A backslash at the end of a line joins it with the next one.
                        while (in.peek() == ' ' || in.peek() == '\t' || in.peek() == '\n' || in.peek() == '\r') {
                            in.next();
                        }
                        return;
                    }
                    throw error(in.line, col, col + 2, "Unknown escape \\" + (e == '\n' || e == 0 ? "" : String.valueOf(e))
                            + ". Write \\\\ for a backslash, or use 'single quotes' for text with backslashes.");
                }
            }
        }
    }
}
