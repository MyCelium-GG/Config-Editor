package my.celium.org.configeditor.core.syntax;

import java.util.List;

/**
 * One file format: how to color a line and how to check the whole file.
 *
 * <p>{@link #lex} works line by line and carries a small state number from one line to the next
 * (for example "inside a multi-line string"), so a view can recolor only the lines that changed.
 */
public interface Syntax {
    /**
     * Colors one line.
     *
     * @param line  the line's text, without line break
     * @param state the state the previous line ended in (0 for the first line)
     * @param out   receives the tokens, in order; text without a token is drawn as {@link TokenType#TEXT}
     * @return the state this line ends in
     */
    int lex(String line, int state, List<Token> out);

    /** Every problem in the file, at most a few hundred. */
    List<Problem> check(List<String> lines);

    /** What Ctrl+/ puts in front of a line, or {@code null} when the format has no comments. */
    String lineComment();
}
