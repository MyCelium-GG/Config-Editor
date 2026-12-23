package my.celium.org.configeditor.core;

/** A place in a text: line and column, both from 0. The column counts chars of that line. */
public record Pos(int line, int col) implements Comparable<Pos> {
    public static final Pos START = new Pos(0, 0);

    @Override
    public int compareTo(Pos other) {
        return line != other.line ? Integer.compare(line, other.line) : Integer.compare(col, other.col);
    }

    public boolean before(Pos other) {
        return compareTo(other) < 0;
    }

    public static Pos min(Pos a, Pos b) {
        return a.compareTo(b) <= 0 ? a : b;
    }

    public static Pos max(Pos a, Pos b) {
        return a.compareTo(b) >= 0 ? a : b;
    }
}
