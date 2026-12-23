package my.celium.org.configeditor.core;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.function.LongSupplier;

/**
 * The text of one open file with its caret, selection and undo history. Lines never hold a line
 * break; the file's own line separator is kept by {@link Document}. Every change goes through
 * {@link #replace}, so undo, redo and the "unsaved" marker always agree.
 *
 * <p>Pure Java (no Minecraft classes), so it is unit tested.
 */
public final class TextBuffer {
    /** Typing within this many milliseconds of the last key joins the same undo step. */
    private static final long MERGE_MS = 1200;
    /** Undo steps kept per file. */
    private static final int MAX_UNDO = 1000;

    private final List<String> lines = new ArrayList<>();
    private final LongSupplier clock;

    private Pos caret = Pos.START;
    private Pos anchor = Pos.START;
    /** Column the caret wants on up/down moves, so it comes back after a short line. */
    private int wantedCol = -1;

    private final Deque<Edit> undo = new ArrayDeque<>();
    private final Deque<Edit> redo = new ArrayDeque<>();
    private long nextStateId = 1;
    private long stateId;
    private long savedStateId;
    /** Set after a save or a caret jump, so the next typing starts a new undo step. */
    private boolean sealed = true;
    private int revision;

    /** One undo step: the text between {@code from} and the end of {@code removed} became {@code inserted}. */
    private record Edit(Pos from, String removed, String inserted, Pos caretBefore, Pos anchorBefore,
                        Pos caretAfter, long time, Kind kind, long stateId, long stateBefore) {
    }

    /** What made an edit, to decide which ones join one undo step. */
    public enum Kind { TYPE, DELETE, OTHER }

    public TextBuffer(String text) {
        this(text, System::currentTimeMillis);
    }

    public TextBuffer(String text, LongSupplier clock) {
        this.clock = clock;
        setLines(text);
    }

    private void setLines(String text) {
        lines.clear();
        int start = 0;
        for (int i = 0; i < text.length(); i++) {
            if (text.charAt(i) == '\n') {
                lines.add(text.substring(start, i));
                start = i + 1;
            }
        }
        lines.add(text.substring(start));
    }

    // ---- reading ----

    public int lineCount() {
        return lines.size();
    }

    public String line(int index) {
        return lines.get(index);
    }

    public List<String> lines() {
        return java.util.Collections.unmodifiableList(lines);
    }

    public String text() {
        return String.join("\n", lines);
    }

    public Pos caret() {
        return caret;
    }

    public Pos anchor() {
        return anchor;
    }

    public boolean hasSelection() {
        return !caret.equals(anchor);
    }

    public Pos selectionStart() {
        return Pos.min(caret, anchor);
    }

    public Pos selectionEnd() {
        return Pos.max(caret, anchor);
    }

    public String selectedText() {
        return textBetween(selectionStart(), selectionEnd());
    }

    /** Changes with every edit, undo and redo; lets views know when to recolor. */
    public int revision() {
        return revision;
    }

    /** Whether the text differs from the last save (undoing back to it counts as saved). */
    public boolean dirty() {
        return stateId != savedStateId;
    }

    public void markSaved() {
        savedStateId = stateId;
        sealed = true;
    }

    public boolean canUndo() {
        return !undo.isEmpty();
    }

    public boolean canRedo() {
        return !redo.isEmpty();
    }

    public String textBetween(Pos from, Pos to) {
        from = clamp(from);
        to = clamp(to);
        if (to.before(from)) {
            Pos t = from;
            from = to;
            to = t;
        }
        if (from.line() == to.line()) {
            return lines.get(from.line()).substring(from.col(), to.col());
        }
        StringBuilder out = new StringBuilder(lines.get(from.line()).substring(from.col()));
        for (int i = from.line() + 1; i < to.line(); i++) {
            out.append('\n').append(lines.get(i));
        }
        return out.append('\n').append(lines.get(to.line()), 0, to.col()).toString();
    }

    public Pos clamp(Pos pos) {
        int line = Math.max(0, Math.min(lines.size() - 1, pos.line()));
        int col = Math.max(0, Math.min(lines.get(line).length(), pos.col()));
        return line == pos.line() && col == pos.col() ? pos : new Pos(line, col);
    }

    public Pos end() {
        return new Pos(lines.size() - 1, lines.get(lines.size() - 1).length());
    }

    // ---- caret and selection ----

    public void setCaret(Pos pos, boolean extend) {
        caret = clamp(pos);
        if (!extend) {
            anchor = caret;
        }
        wantedCol = -1;
        sealed = true;
    }

    public void select(Pos from, Pos to) {
        anchor = clamp(from);
        caret = clamp(to);
        wantedCol = -1;
        sealed = true;
    }

    public void selectAll() {
        select(Pos.START, end());
    }

    public void moveLeft(boolean extend, boolean word) {
        if (hasSelection() && !extend) {
            setCaret(selectionStart(), false);
            return;
        }
        setCaret(word ? wordLeft(caret) : stepLeft(caret), extend);
    }

    public void moveRight(boolean extend, boolean word) {
        if (hasSelection() && !extend) {
            setCaret(selectionEnd(), false);
            return;
        }
        setCaret(word ? wordRight(caret) : stepRight(caret), extend);
    }

    /** Up or down by {@code delta} lines, keeping the column the caret wants. */
    public void moveVertical(int delta, boolean extend) {
        int want = wantedCol >= 0 ? wantedCol : caret.col();
        int line = caret.line() + delta;
        Pos target;
        if (line < 0) {
            target = Pos.START;
            want = 0;
        } else if (line >= lines.size()) {
            target = end();
            want = target.col();
        } else {
            target = new Pos(line, Math.min(want, lines.get(line).length()));
        }
        caret = target;
        if (!extend) {
            anchor = caret;
        }
        wantedCol = want;
        sealed = true;
    }

    /** Home: first non-blank char, or the line start when already there (both IDEs do this). */
    public void moveHome(boolean extend) {
        String text = lines.get(caret.line());
        int indent = indentOf(text).length();
        int col = caret.col() == indent ? 0 : indent;
        setCaret(new Pos(caret.line(), col), extend);
    }

    public void moveEnd(boolean extend) {
        setCaret(new Pos(caret.line(), lines.get(caret.line()).length()), extend);
    }

    public Pos stepLeft(Pos pos) {
        if (pos.col() > 0) {
            String text = lines.get(pos.line());
            int col = pos.col() - 1;
            if (col > 0 && Character.isLowSurrogate(text.charAt(col)) && Character.isHighSurrogate(text.charAt(col - 1))) {
                col--;
            }
            return new Pos(pos.line(), col);
        }
        return pos.line() > 0 ? new Pos(pos.line() - 1, lines.get(pos.line() - 1).length()) : pos;
    }

    public Pos stepRight(Pos pos) {
        String text = lines.get(pos.line());
        if (pos.col() < text.length()) {
            int col = pos.col() + 1;
            if (col < text.length() && Character.isLowSurrogate(text.charAt(col)) && Character.isHighSurrogate(text.charAt(col - 1))) {
                col++;
            }
            return new Pos(pos.line(), col);
        }
        return pos.line() < lines.size() - 1 ? new Pos(pos.line() + 1, 0) : pos;
    }

    private static int charClass(char c) {
        if (Character.isLetterOrDigit(c) || c == '_') {
            return 2;
        }
        return Character.isWhitespace(c) ? 0 : 1;
    }

    public Pos wordLeft(Pos pos) {
        if (pos.col() == 0) {
            return stepLeft(pos);
        }
        String text = lines.get(pos.line());
        int col = pos.col();
        while (col > 0 && charClass(text.charAt(col - 1)) == 0) {
            col--;
        }
        if (col > 0) {
            int cls = charClass(text.charAt(col - 1));
            while (col > 0 && charClass(text.charAt(col - 1)) == cls) {
                col--;
            }
        }
        return new Pos(pos.line(), col);
    }

    public Pos wordRight(Pos pos) {
        String text = lines.get(pos.line());
        if (pos.col() >= text.length()) {
            return stepRight(pos);
        }
        int col = pos.col();
        int cls = charClass(text.charAt(col));
        while (col < text.length() && charClass(text.charAt(col)) == cls) {
            col++;
        }
        while (col < text.length() && charClass(text.charAt(col)) == 0) {
            col++;
        }
        return new Pos(pos.line(), col);
    }

    /** The word (letters, digits, _) at a place, for double-click; empty range when none. */
    public Pos[] wordAt(Pos pos) {
        pos = clamp(pos);
        String text = lines.get(pos.line());
        int start = pos.col();
        int end = pos.col();
        if (text.isEmpty()) {
            return new Pos[] {pos, pos};
        }
        int probe = start < text.length() ? start : start - 1;
        int cls = charClass(text.charAt(probe));
        start = probe;
        end = probe;
        while (start > 0 && charClass(text.charAt(start - 1)) == cls) {
            start--;
        }
        while (end < text.length() && charClass(text.charAt(end)) == cls) {
            end++;
        }
        return new Pos[] {new Pos(pos.line(), start), new Pos(pos.line(), end)};
    }

    // ---- editing ----

    /**
     * The one way text changes: replaces {@code from..to} with {@code text}, puts the caret after the
     * new text and records an undo step.
     */
    public void replace(Pos from, Pos to, String text, Kind kind) {
        from = clamp(from);
        to = clamp(to);
        if (to.before(from)) {
            Pos t = from;
            from = to;
            to = t;
        }
        String removed = textBetween(from, to);
        if (removed.isEmpty() && text.isEmpty()) {
            return;
        }
        Pos caretBefore = caret;
        Pos anchorBefore = anchor;
        Pos after = apply(from, to, text);
        caret = after;
        anchor = after;
        wantedCol = -1;
        record(new Edit(from, removed, text, caretBefore, anchorBefore, after, clock.getAsLong(), kind, 0, 0));
    }

    /** Changes the lines without touching history; returns the place right after the new text. */
    private Pos apply(Pos from, Pos to, String text) {
        String head = lines.get(from.line()).substring(0, from.col());
        String tail = lines.get(to.line()).substring(to.col());
        for (int i = to.line(); i > from.line(); i--) {
            lines.remove(i);
        }
        String[] parts = text.split("\n", -1);
        if (parts.length == 1) {
            lines.set(from.line(), head + parts[0] + tail);
            revision++;
            return new Pos(from.line(), head.length() + parts[0].length());
        }
        lines.set(from.line(), head + parts[0]);
        for (int i = 1; i < parts.length - 1; i++) {
            lines.add(from.line() + i, parts[i]);
        }
        String last = parts[parts.length - 1];
        lines.add(from.line() + parts.length - 1, last + tail);
        revision++;
        return new Pos(from.line() + parts.length - 1, last.length());
    }

    private static Pos endOf(Pos from, String text) {
        int nl = text.lastIndexOf('\n');
        if (nl < 0) {
            return new Pos(from.line(), from.col() + text.length());
        }
        int count = 0;
        for (int i = 0; i < text.length(); i++) {
            if (text.charAt(i) == '\n') {
                count++;
            }
        }
        return new Pos(from.line() + count, text.length() - nl - 1);
    }

    private void record(Edit edit) {
        redo.clear();
        Edit last = undo.peek();
        long now = edit.time();
        if (!sealed && last != null && last.kind() == edit.kind() && edit.kind() != Kind.OTHER
                && now - last.time() < MERGE_MS && stateId != savedStateId && mergeable(last, edit)) {
            undo.pop();
            Edit merged;
            if (edit.kind() == Kind.TYPE) {
                merged = new Edit(last.from(), last.removed(), last.inserted() + edit.inserted(), last.caretBefore(),
                        last.anchorBefore(), edit.caretAfter(), now, Kind.TYPE, last.stateId(), last.stateBefore());
            } else {
                // Backspace runs leftwards: the new removal comes before the old one.
                boolean backwards = edit.from().before(last.from());
                String removed = backwards ? edit.removed() + last.removed() : last.removed() + edit.removed();
                merged = new Edit(backwards ? edit.from() : last.from(), removed, "", last.caretBefore(),
                        last.anchorBefore(), edit.caretAfter(), now, Kind.DELETE, last.stateId(), last.stateBefore());
            }
            undo.push(merged);
            stateId = merged.stateId();
        } else {
            long id = nextStateId++;
            undo.push(new Edit(edit.from(), edit.removed(), edit.inserted(), edit.caretBefore(), edit.anchorBefore(),
                    edit.caretAfter(), now, edit.kind(), id, stateId));
            stateId = id;
            while (undo.size() > MAX_UNDO) {
                undo.removeLast();
            }
        }
        sealed = false;
    }

    private static boolean mergeable(Edit last, Edit edit) {
        if (edit.kind() == Kind.TYPE) {
            // Only plain typing on one line joins; a new line or a word break starts a new step.
            if (edit.inserted().contains("\n") || !edit.removed().isEmpty() || !last.removed().isEmpty()) {
                return false;
            }
            if (!endOf(last.from(), last.inserted()).equals(edit.from())) {
                return false;
            }
            char c = edit.inserted().isEmpty() ? 'a' : edit.inserted().charAt(0);
            char prev = last.inserted().isEmpty() ? 'a' : last.inserted().charAt(last.inserted().length() - 1);
            return !(Character.isWhitespace(c) && !Character.isWhitespace(prev));
        }
        if (edit.removed().contains("\n") || last.removed().contains("\n")) {
            return false;
        }
        return edit.from().equals(last.from()) || endOf(edit.from(), edit.removed()).equals(last.from());
    }

    public boolean undo() {
        Edit edit = undo.poll();
        if (edit == null) {
            return false;
        }
        apply(edit.from(), endOf(edit.from(), edit.inserted()), edit.removed());
        caret = clamp(edit.caretBefore());
        anchor = clamp(edit.anchorBefore());
        redo.push(edit);
        stateId = edit.stateBefore();
        sealed = true;
        wantedCol = -1;
        return true;
    }

    public boolean redo() {
        Edit edit = redo.poll();
        if (edit == null) {
            return false;
        }
        apply(edit.from(), endOf(edit.from(), edit.removed()), edit.inserted());
        caret = clamp(edit.caretAfter());
        anchor = caret;
        undo.push(edit);
        stateId = edit.stateId();
        sealed = true;
        wantedCol = -1;
        return true;
    }

    /** Replaces the whole text as one undo step (used by "reload from disk" and "format"). */
    public void replaceAll(String text) {
        Pos keep = caret;
        replace(Pos.START, end(), text.replace("\r\n", "\n").replace('\r', '\n'), Kind.OTHER);
        setCaret(keep, false);
    }

    /** Typing: replaces the selection with {@code text}. */
    public void type(String text) {
        Pos from = selectionStart();
        Pos to = selectionEnd();
        replace(from, to, text, from.equals(to) ? Kind.TYPE : Kind.OTHER);
    }

    /** Pastes text, with line breaks of any kind turned into ours. */
    public void paste(String text) {
        text = text.replace("\r\n", "\n").replace('\r', '\n');
        replace(selectionStart(), selectionEnd(), text, Kind.OTHER);
    }

    public void deleteBackward(boolean word) {
        if (hasSelection()) {
            replace(selectionStart(), selectionEnd(), "", Kind.OTHER);
            return;
        }
        Pos from = word ? wordLeft(caret) : stepLeft(caret);
        if (!word && caret.col() > 0) {
            // Backspace inside an empty pair like () or "" removes both halves.
            String text = lines.get(caret.line());
            if (caret.col() < text.length() && Pairs.isPair(text.charAt(caret.col() - 1), text.charAt(caret.col()))) {
                replace(from, new Pos(caret.line(), caret.col() + 1), "", Kind.DELETE);
                return;
            }
        }
        replace(from, caret, "", Kind.DELETE);
    }

    public void deleteForward(boolean word) {
        if (hasSelection()) {
            replace(selectionStart(), selectionEnd(), "", Kind.OTHER);
            return;
        }
        Pos to = word ? wordRight(caret) : stepRight(caret);
        Pos at = caret;
        replace(caret, to, "", Kind.DELETE);
        caret = at;
        anchor = at;
    }

    /** Enter: a new line with the same indent, one level more after an opening bracket. */
    public void newline(String indentUnit) {
        String text = lines.get(caret.line());
        String indent = indentOf(text);
        if (indent.length() > caret.col()) {
            indent = indent.substring(0, caret.col());
        }
        String before = text.substring(0, Math.min(caret.col(), text.length())).stripTrailing();
        String after = hasSelection() ? "" : text.substring(caret.col()).stripLeading();
        char open = before.isEmpty() ? 0 : before.charAt(before.length() - 1);
        boolean opens = open == '{' || open == '[' || open == '(';
        if (opens && !after.isEmpty() && Pairs.isPair(open, after.charAt(0))) {
            // Between a pair: put the closing bracket on its own line below.
            replace(selectionStart(), selectionEnd(), "\n" + indent + indentUnit + "\n" + indent, Kind.OTHER);
            Pos end = caret;
            setCaret(new Pos(end.line() - 1, (indent + indentUnit).length()), false);
            return;
        }
        if (before.endsWith(":") && indentUnit.startsWith(" ")) {
            // YAML and Python style blocks.
            opens = true;
        }
        replace(selectionStart(), selectionEnd(), "\n" + indent + (opens ? indentUnit : ""), Kind.OTHER);
    }

    /** Tab with a selection over lines, or Shift+Tab: indents or outdents every selected line. */
    public void indentLines(String unit, boolean out) {
        int first = selectionStart().line();
        int last = selectionEnd().line();
        if (last > first && selectionEnd().col() == 0) {
            last--;
        }
        StringBuilder out2 = new StringBuilder();
        int[] shift = new int[last - first + 1];
        for (int i = first; i <= last; i++) {
            String text = lines.get(i);
            String changed;
            if (out) {
                int remove = 0;
                if (text.startsWith("\t")) {
                    remove = 1;
                } else {
                    while (remove < unit.length() && remove < text.length() && text.charAt(remove) == ' ') {
                        remove++;
                    }
                }
                changed = text.substring(remove);
                shift[i - first] = -remove;
            } else {
                changed = text.isBlank() && first != last ? text : unit + text;
                shift[i - first] = changed.length() - text.length();
            }
            if (i > first) {
                out2.append('\n');
            }
            out2.append(changed);
        }
        Pos selStart = selectionStart();
        Pos selEnd = selectionEnd();
        boolean caretAtEnd = !caret.before(anchor);
        boolean had = hasSelection();
        replace(new Pos(first, 0), new Pos(last, lines.get(last).length()), out2.toString(), Kind.OTHER);
        Pos ns = new Pos(selStart.line(), Math.max(0, selStart.col() + shift[selStart.line() - first]));
        int endIdx = Math.min(selEnd.line(), last) - first;
        Pos ne = selEnd.line() > last ? selEnd : new Pos(selEnd.line(), Math.max(0, selEnd.col() + shift[endIdx]));
        if (!had) {
            setCaret(ns, false);
        } else if (caretAtEnd) {
            select(ns, ne);
        } else {
            select(ne, ns);
        }
    }

    /** Ctrl+/ : comments or uncomments the selected lines with {@code prefix} (e.g. "# "). */
    public void toggleComment(String prefix) {
        if (prefix == null || prefix.isEmpty()) {
            return;
        }
        String bare = prefix.strip();
        int first = selectionStart().line();
        int last = selectionEnd().line();
        if (last > first && selectionEnd().col() == 0) {
            last--;
        }
        boolean allCommented = true;
        int minIndent = Integer.MAX_VALUE;
        for (int i = first; i <= last; i++) {
            String text = lines.get(i);
            if (text.isBlank()) {
                continue;
            }
            minIndent = Math.min(minIndent, indentOf(text).length());
            if (!text.stripLeading().startsWith(bare)) {
                allCommented = false;
            }
        }
        if (minIndent == Integer.MAX_VALUE) {
            minIndent = 0;
            allCommented = false;
        }
        StringBuilder out = new StringBuilder();
        for (int i = first; i <= last; i++) {
            String text = lines.get(i);
            String changed;
            if (allCommented) {
                int at = text.indexOf(bare);
                if (at < 0) {
                    changed = text;
                } else {
                    int end = at + bare.length();
                    if (text.startsWith(" ", end) && prefix.endsWith(" ")) {
                        end++;
                    }
                    changed = text.substring(0, at) + text.substring(end);
                }
            } else if (text.isBlank() && first != last) {
                changed = text;
            } else {
                int at = Math.min(minIndent, text.length());
                changed = text.substring(0, at) + prefix + text.substring(at);
            }
            if (i > first) {
                out.append('\n');
            }
            out.append(changed);
        }
        Pos keepCaret = caret;
        Pos keepAnchor = anchor;
        int[] oldLen = new int[last - first + 1];
        for (int i = first; i <= last; i++) {
            oldLen[i - first] = lines.get(i).length();
        }
        replace(new Pos(first, 0), new Pos(last, lines.get(last).length()), out.toString(), Kind.OTHER);
        Pos c = shiftCol(keepCaret, first, last, oldLen, minIndent);
        Pos a = shiftCol(keepAnchor, first, last, oldLen, minIndent);
        if (keepCaret.equals(keepAnchor)) {
            setCaret(c, false);
        } else {
            select(a, c);
        }
    }

    private Pos shiftCol(Pos p, int first, int last, int[] oldLen, int minIndent) {
        if (p.line() < first || p.line() > last || p.col() < minIndent) {
            return clamp(p);
        }
        int d = lines.get(p.line()).length() - oldLen[p.line() - first];
        return clamp(new Pos(p.line(), Math.max(minIndent, p.col() + d)));
    }

    /** Ctrl+D: duplicates the selection, or the caret's line when nothing is selected. */
    public void duplicate() {
        if (hasSelection()) {
            String text = selectedText();
            Pos end = selectionEnd();
            replace(end, end, text, Kind.OTHER);
            select(end, caret);
            return;
        }
        Pos at = caret;
        String text = lines.get(at.line());
        replace(new Pos(at.line(), text.length()), new Pos(at.line(), text.length()), "\n" + text, Kind.OTHER);
        setCaret(new Pos(at.line() + 1, at.col()), false);
    }

    /** Deletes the caret's line(s) (Ctrl+Y in IntelliJ, Ctrl+Shift+K in VS Code). */
    public void deleteLines() {
        int first = selectionStart().line();
        int last = selectionEnd().line();
        if (last > first && selectionEnd().col() == 0) {
            last--;
        }
        int col = caret.col();
        if (last < lines.size() - 1) {
            replace(new Pos(first, 0), new Pos(last + 1, 0), "", Kind.OTHER);
        } else if (first > 0) {
            replace(new Pos(first - 1, lines.get(first - 1).length()), new Pos(last, lines.get(last).length()), "", Kind.OTHER);
        } else {
            replace(new Pos(0, 0), new Pos(last, lines.get(last).length()), "", Kind.OTHER);
        }
        setCaret(new Pos(Math.min(first, lines.size() - 1), col), false);
    }

    /** Alt+Up / Alt+Down: moves the selected lines one line up or down. */
    public void moveLines(int delta) {
        int first = selectionStart().line();
        int last = selectionEnd().line();
        if (last > first && selectionEnd().col() == 0) {
            last--;
        }
        if (delta < 0 && first == 0 || delta > 0 && last >= lines.size() - 1) {
            return;
        }
        Pos keepCaret = caret;
        Pos keepAnchor = anchor;
        List<String> block = new ArrayList<>(lines.subList(first, last + 1));
        if (delta < 0) {
            String above = lines.get(first - 1);
            block.add(above);
            replace(new Pos(first - 1, 0), new Pos(last, lines.get(last).length()), String.join("\n", block), Kind.OTHER);
        } else {
            String below = lines.get(last + 1);
            block.add(0, below);
            replace(new Pos(first, 0), new Pos(last + 1, lines.get(last + 1).length()), String.join("\n", block), Kind.OTHER);
        }
        select(new Pos(keepAnchor.line() + delta, keepAnchor.col()), new Pos(keepCaret.line() + delta, keepCaret.col()));
    }

    /** The text Ctrl+C copies: the selection, or the whole line (with its break) when nothing is selected. */
    public String copyText() {
        return hasSelection() ? selectedText() : lines.get(caret.line()) + "\n";
    }

    /** Ctrl+X: cuts the selection, or the whole line when nothing is selected. */
    public String cut() {
        String text = copyText();
        if (hasSelection()) {
            replace(selectionStart(), selectionEnd(), "", Kind.OTHER);
        } else {
            deleteLines();
        }
        return text;
    }

    // ---- search ----

    /** Every match of {@code query}, as start/end pairs. */
    public List<Pos[]> findAll(String query, boolean matchCase) {
        List<Pos[]> out = new ArrayList<>();
        if (query.isEmpty() || query.indexOf('\n') >= 0) {
            return out;
        }
        String q = matchCase ? query : query.toLowerCase(java.util.Locale.ROOT);
        for (int i = 0; i < lines.size() && out.size() < 10000; i++) {
            String text = matchCase ? lines.get(i) : lines.get(i).toLowerCase(java.util.Locale.ROOT);
            if (text.length() != lines.get(i).length()) {
                // Lowercasing changed the length (rare letters); fall back to a case-sensitive search here.
                text = lines.get(i);
            }
            int at = text.indexOf(q);
            while (at >= 0) {
                out.add(new Pos[] {new Pos(i, at), new Pos(i, at + q.length())});
                at = text.indexOf(q, at + Math.max(1, q.length()));
            }
        }
        return out;
    }

    /** Replaces every match in one undo step; returns how many were replaced. */
    public int replaceAllMatches(String query, String with, boolean matchCase) {
        List<Pos[]> matches = findAll(query, matchCase);
        if (matches.isEmpty()) {
            return 0;
        }
        StringBuilder out = new StringBuilder();
        Pos last = Pos.START;
        for (Pos[] m : matches) {
            out.append(textBetween(last, m[0])).append(with);
            last = m[1];
        }
        out.append(textBetween(last, end()));
        Pos keep = caret;
        replace(Pos.START, end(), out.toString(), Kind.OTHER);
        setCaret(keep, false);
        return matches.size();
    }

    // ---- helpers ----

    public static String indentOf(String text) {
        int i = 0;
        while (i < text.length() && (text.charAt(i) == ' ' || text.charAt(i) == '\t')) {
            i++;
        }
        return text.substring(0, i);
    }
}
