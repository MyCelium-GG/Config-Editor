package my.celium.org.configeditor.core.syntax;

/** A colored piece of one line: chars {@code start} (inclusive) to {@code end} (exclusive). */
public record Token(int start, int end, TokenType type) {
}
