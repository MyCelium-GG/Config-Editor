package my.celium.org.configeditor.core.syntax;

import java.util.ArrayList;
import java.util.List;

/**
 * The colored tokens of every line of one file, kept up to date cheaply: after an edit only lines
 * whose text or incoming state changed are colored again.
 */
public final class Highlighting {
    /** Lines longer than this are drawn without colors (minified JSON can have one huge line). */
    public static final int MAX_LINE = 4000;

    private final Syntax syntax;
    private final List<String> texts = new ArrayList<>();
    private final List<Integer> startStates = new ArrayList<>();
    private final List<Integer> endStates = new ArrayList<>();
    private final List<List<Token>> tokens = new ArrayList<>();

    public Highlighting(Syntax syntax) {
        this.syntax = syntax;
    }

    /** Recolors after a change; cheap when little changed. */
    public void update(List<String> lines) {
        int state = 0;
        for (int i = 0; i < lines.size(); i++) {
            String text = lines.get(i);
            if (i < texts.size() && texts.get(i).equals(text) && startStates.get(i) == state) {
                state = endStates.get(i);
                continue;
            }
            List<Token> out = new ArrayList<>();
            int end;
            if (text.length() > MAX_LINE) {
                end = state;
            } else {
                try {
                    end = syntax.lex(text, state, out);
                } catch (RuntimeException e) {
                    // A coloring bug must never break editing: show the line plain.
                    out.clear();
                    end = 0;
                }
            }
            if (i < texts.size()) {
                texts.set(i, text);
                startStates.set(i, state);
                endStates.set(i, end);
                tokens.set(i, out);
            } else {
                texts.add(text);
                startStates.add(state);
                endStates.add(end);
                tokens.add(out);
            }
            state = end;
        }
        while (texts.size() > lines.size()) {
            int last = texts.size() - 1;
            texts.remove(last);
            startStates.remove(last);
            endStates.remove(last);
            tokens.remove(last);
        }
    }

    public List<Token> tokens(int line) {
        return line < tokens.size() ? tokens.get(line) : List.of();
    }

    /** The token at a column, or {@code null}. */
    public Token tokenAt(int line, int col) {
        for (Token t : tokens(line)) {
            if (col >= t.start() && col < t.end()) {
                return t;
            }
        }
        return null;
    }
}
