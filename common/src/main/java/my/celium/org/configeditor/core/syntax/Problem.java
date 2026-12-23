package my.celium.org.configeditor.core.syntax;

/**
 * A mistake the syntax check found: where it is (line from 0, columns {@code start..end} on that
 * line) and what is wrong, in words a player understands.
 */
public record Problem(int line, int start, int end, Severity severity, String message) {
    public enum Severity { ERROR, WARNING }

    public static Problem error(int line, int start, int end, String message) {
        return new Problem(line, start, Math.max(end, start + 1), Severity.ERROR, message);
    }

    public static Problem warning(int line, int start, int end, String message) {
        return new Problem(line, start, Math.max(end, start + 1), Severity.WARNING, message);
    }

    public boolean isError() {
        return severity == Severity.ERROR;
    }
}
