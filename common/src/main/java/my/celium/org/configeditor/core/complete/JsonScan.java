package my.celium.org.configeditor.core.complete;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import my.celium.org.configeditor.core.Pos;

/**
 * Walks a JSON (or JSON5) file once, forgiving mistakes, and finds out what the caret is typing
 * and every key: value pair with its position. Works on broken files too, since that is what a
 * file looks like while someone types in it.
 */
public final class JsonScan {
    /** One key: value pair (or a list item, then {@code item} is true and {@code key} is the list's key). */
    public record Member(List<String> path, String key, int line, int keyStart, int keyEnd,
                         int valueLine, int valueStart, int valueEnd, char valueType, String valueText, boolean item) {
        /** 's' string, 'w' word or number, 'o' object, 'a' list. */
        public boolean isString() {
            return valueType == 's';
        }
    }

    private enum T { STRING, WORD, OPEN_OBJ, OPEN_ARR, CLOSE, COLON, COMMA }

    private record Tok(T type, int line, int start, int end, String text, char quote, boolean closed) {
    }

    private static final class Frame {
        final boolean object;
        final List<String> path;
        final String name;
        final Set<String> keys = new LinkedHashSet<>();
        int state = 0;
        String key;

        Frame(boolean object, List<String> path, String name) {
            this.object = object;
            this.path = path;
            this.name = name;
            this.state = object ? 0 : 2;
        }
    }

    private final List<Member> members = new ArrayList<>();
    private Context context;

    private JsonScan() {
    }

    public static List<Member> members(List<String> lines) {
        JsonScan s = new JsonScan();
        s.run(lines, null);
        return s.members;
    }

    public static Context context(List<String> lines, Pos caret) {
        JsonScan s = new JsonScan();
        s.run(lines, caret);
        return s.context == null ? Context.none(caret.line(), caret.col()) : s.context;
    }

    // Context bookkeeping, filled while walking.
    private Frame target;
    private Tok caretTok;
    private Context pending;
    private boolean wantNext;
    private boolean decided;
    private Tok last;

    private void run(List<String> lines, Pos caret) {
        List<Tok> toks = tokens(lines, caret == null ? Integer.MAX_VALUE : caret.line() + 400);
        Deque<Frame> stack = new ArrayDeque<>();
        for (Tok t : toks) {
            if (caret != null && !decided) {
                boolean before = t.line > caret.line() || t.line == caret.line() && t.start >= caret.col();
                if (before && !inside(t, caret)) {
                    decided = true;
                    pending = blank(stack.peek(), caret);
                    if (pending != null) {
                        // This token is the first thing after the caret.
                        finish(t);
                    }
                } else if (inside(t, caret)) {
                    decided = true;
                    caretTok = t;
                    pending = onToken(stack.peek(), t, caret);
                    wantNext = true;
                    step(stack, t, lines);
                    last = t;
                    continue;
                }
            } else if (wantNext && pending != null) {
                finish(t);
            }
            step(stack, t, lines);
            last = t;
        }
        if (caret != null && !decided) {
            pending = blank(stack.peek(), caret);
        }
        if (pending != null && context == null) {
            context = pending;
        }
        if (context != null && target != null) {
            Set<String> present = new LinkedHashSet<>(target.keys);
            if (caretTok != null && context.where() == Context.Where.KEY) {
                // The key being typed is not "already there".
                present.remove(unquote(caretTok));
                present.remove(context.prefix());
            }
            context = new Context(context.where(), context.path(), context.key(), context.prefix(), context.line(),
                    context.start(), context.end(), context.quote(), present, context.inList(),
                    context.separatorFollows(), context.commaAt(), context.commaAfter());
        }
    }

    private void finish(Tok next) {
        wantNext = false;
        boolean comma = next.type == T.STRING || next.type == T.WORD || next.type == T.OPEN_OBJ || next.type == T.OPEN_ARR;
        boolean sep = next.type == T.COLON;
        Context p = pending;
        if (p.where() == Context.Where.KEY && sep) {
            comma = false;
        }
        context = new Context(p.where(), p.path(), p.key(), p.prefix(), p.line(), p.start(), p.end(), p.quote(),
                p.present(), p.inList(), p.where() == Context.Where.KEY && sep, p.commaAt(), comma);
    }

    private static boolean inside(Tok t, Pos caret) {
        if (t.line != caret.line()) {
            return false;
        }
        int c = caret.col();
        if (t.type == T.STRING) {
            return c > t.start && (t.closed ? c < t.end : c <= t.end);
        }
        if (t.type == T.WORD) {
            return c > t.start && c <= t.end;
        }
        return false;
    }

    /** The caret sits between tokens. */
    private Context blank(Frame f, Pos caret) {
        if (f == null) {
            return null;
        }
        target = f;
        int line = caret.line();
        int col = caret.col();
        if (f.object && (f.state == 0 || f.state == 3)) {
            Pos comma = f.state == 3 && last != null ? new Pos(last.line, last.end) : null;
            return new Context(Context.Where.KEY, f.path, null, "", line, col, col, (char) 0, Set.of(), false, false, comma, false);
        }
        if (f.state == 2) {
            return new Context(Context.Where.VALUE, f.path, f.object ? f.key : f.name, "", line, col, col, (char) 0,
                    Set.of(), !f.object, false, null, false);
        }
        if (!f.object && f.state == 3) {
            Pos comma = last != null ? new Pos(last.line, last.end) : null;
            return new Context(Context.Where.VALUE, f.path, f.name, "", line, col, col, (char) 0, Set.of(), true, false, comma, false);
        }
        return null;
    }

    /** The caret is inside a string or word token. */
    private Context onToken(Frame f, Tok t, Pos caret) {
        if (f == null) {
            return null;
        }
        target = f;
        int contentStart = t.type == T.STRING ? t.start + 1 : t.start;
        String prefix = t.text.substring(0, Math.max(0, Math.min(t.text.length(), caret.col() - contentStart)));
        if (f.object && (f.state == 0 || f.state == 3 || f.state == 1)) {
            Pos comma = f.state == 3 && last != null ? new Pos(last.line, last.end) : null;
            return new Context(Context.Where.KEY, f.path, null, prefix, t.line, t.start, t.end, t.quote, Set.of(),
                    false, false, comma, false);
        }
        if (f.state == 2) {
            return new Context(Context.Where.VALUE, f.path, f.object ? f.key : f.name, prefix, t.line, t.start, t.end,
                    t.quote, Set.of(), !f.object, false, null, false);
        }
        if (!f.object && f.state == 3) {
            Pos comma = last != null ? new Pos(last.line, last.end) : null;
            return new Context(Context.Where.VALUE, f.path, f.name, prefix, t.line, t.start, t.end, t.quote, Set.of(),
                    true, false, comma, false);
        }
        return null;
    }

    private static String unquote(Tok t) {
        return t.text;
    }

    private int keyLine;
    private int keyStart;
    private int keyEnd;

    private void step(Deque<Frame> stack, Tok t, List<String> lines) {
        Frame f = stack.peek();
        if (f == null) {
            if (t.type == T.OPEN_OBJ) {
                stack.push(new Frame(true, List.of(), null));
            } else if (t.type == T.OPEN_ARR) {
                stack.push(new Frame(false, List.of(), null));
            }
            return;
        }
        switch (t.type) {
            case STRING, WORD -> {
                if (f.object && f.state != 2) {
                    f.key = t.text;
                    keyLine = t.line;
                    keyStart = t.start;
                    keyEnd = t.end;
                    if (t != caretTok) {
                        f.keys.add(t.text);
                    }
                    f.state = 1;
                } else if (f.object) {
                    members.add(new Member(f.path, f.key, keyLine, keyStart, keyEnd, t.line, t.start, t.end,
                            t.type == T.STRING ? 's' : 'w', t.text, false));
                    f.state = 3;
                } else {
                    members.add(new Member(f.path, f.name, t.line, t.start, t.end, t.line, t.start, t.end,
                            t.type == T.STRING ? 's' : 'w', t.text, true));
                    f.state = 3;
                }
            }
            case OPEN_OBJ, OPEN_ARR -> {
                boolean obj = t.type == T.OPEN_OBJ;
                Frame child;
                if (f.object) {
                    String key = f.state == 2 ? f.key : null;
                    if (key != null) {
                        members.add(new Member(f.path, key, keyLine, keyStart, keyEnd, t.line, t.start, t.end,
                                obj ? 'o' : 'a', "", false));
                    }
                    List<String> path = new ArrayList<>(f.path);
                    if (key != null) {
                        path.add(key);
                    }
                    child = obj ? new Frame(true, List.copyOf(path), key) : new Frame(false, f.path, key);
                } else {
                    members.add(new Member(f.path, f.name, t.line, t.start, t.end, t.line, t.start, t.end,
                            obj ? 'o' : 'a', "", true));
                    List<String> path = new ArrayList<>(f.path);
                    if (f.name != null) {
                        path.add(f.name);
                    }
                    child = obj ? new Frame(true, List.copyOf(path), f.name) : new Frame(false, List.copyOf(path), f.name);
                }
                f.state = 3;
                stack.push(child);
            }
            case CLOSE -> {
                stack.pop();
                if (stack.isEmpty()) {
                    // Keep a frame so text after the closing brace has somewhere to go.
                    stack.push(f);
                    f.state = 3;
                }
            }
            case COLON -> {
                if (f.object) {
                    f.state = 2;
                }
            }
            case COMMA -> f.state = f.object ? 0 : 2;
        }
    }

    private static List<Tok> tokens(List<String> lines, int lastLine) {
        List<Tok> out = new ArrayList<>();
        boolean block = false;
        for (int ln = 0; ln < lines.size() && ln <= lastLine; ln++) {
            String s = lines.get(ln);
            int i = 0;
            int n = s.length();
            if (n > 20000) {
                continue;
            }
            while (i < n) {
                char c = s.charAt(i);
                if (block) {
                    int e = s.indexOf("*/", i);
                    if (e < 0) {
                        break;
                    }
                    block = false;
                    i = e + 2;
                    continue;
                }
                if (Character.isWhitespace(c)) {
                    i++;
                } else if (c == '/' && i + 1 < n && s.charAt(i + 1) == '/') {
                    break;
                } else if (c == '/' && i + 1 < n && s.charAt(i + 1) == '*') {
                    block = true;
                    i += 2;
                } else if (c == '"' || c == '\'') {
                    int j = i + 1;
                    StringBuilder sb = new StringBuilder();
                    boolean closed = false;
                    while (j < n) {
                        char d = s.charAt(j);
                        if (d == '\\' && j + 1 < n) {
                            sb.append(d).append(s.charAt(j + 1));
                            j += 2;
                            continue;
                        }
                        if (d == c) {
                            closed = true;
                            j++;
                            break;
                        }
                        sb.append(d);
                        j++;
                    }
                    out.add(new Tok(T.STRING, ln, i, j, sb.toString(), c, closed));
                    i = j;
                } else if (c == '{' || c == '[') {
                    out.add(new Tok(c == '{' ? T.OPEN_OBJ : T.OPEN_ARR, ln, i, i + 1, "", (char) 0, true));
                    i++;
                } else if (c == '}' || c == ']') {
                    out.add(new Tok(T.CLOSE, ln, i, i + 1, "", (char) 0, true));
                    i++;
                } else if (c == ':') {
                    out.add(new Tok(T.COLON, ln, i, i + 1, "", (char) 0, true));
                    i++;
                } else if (c == ',') {
                    out.add(new Tok(T.COMMA, ln, i, i + 1, "", (char) 0, true));
                    i++;
                } else {
                    int j = i;
                    while (j < n && !Character.isWhitespace(s.charAt(j)) && "{}[]:,\"'".indexOf(s.charAt(j)) < 0
                            && !(s.charAt(j) == '/' && j + 1 < n && (s.charAt(j + 1) == '/' || s.charAt(j + 1) == '*'))) {
                        j++;
                    }
                    out.add(new Tok(T.WORD, ln, i, j, s.substring(i, j), (char) 0, true));
                    i = j;
                }
            }
        }
        return out;
    }
}
