package my.celium.org.configeditor.core;

/** Brackets and quotes that come in pairs, for auto-closing and for Backspace inside an empty pair. */
public final class Pairs {
    private Pairs() {
    }

    public static boolean isPair(char open, char close) {
        return open == '(' && close == ')' || open == '[' && close == ']' || open == '{' && close == '}'
                || open == '"' && close == '"' || open == '\'' && close == '\'';
    }

    /** The closing half for an opening char, or 0. */
    public static char closer(char open) {
        return switch (open) {
            case '(' -> ')';
            case '[' -> ']';
            case '{' -> '}';
            case '"' -> '"';
            case '\'' -> '\'';
            default -> 0;
        };
    }

    public static boolean isCloser(char c) {
        return c == ')' || c == ']' || c == '}' || c == '"' || c == '\'';
    }
}
