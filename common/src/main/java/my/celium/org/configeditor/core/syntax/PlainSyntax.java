package my.celium.org.configeditor.core.syntax;

import java.util.List;

/** Plain text: no colors, no check. */
public final class PlainSyntax implements Syntax {
    private final String comment;

    public PlainSyntax(String comment) {
        this.comment = comment;
    }

    @Override
    public int lex(String line, int state, List<Token> out) {
        return 0;
    }

    @Override
    public List<Problem> check(List<String> lines) {
        return List.of();
    }

    @Override
    public String lineComment() {
        return comment;
    }
}
