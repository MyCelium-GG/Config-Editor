package my.celium.org.configeditor.core.complete;

import java.util.List;

/**
 * One setting a mod declares: where it sits in the file, what it accepts and what it is for.
 * Filled from Mycel's config list, so it is exactly what the mod reads.
 */
public record Field(String category, String key, Type type, String defaultText, String description,
                    double min, double max, List<String> options, int maxLength) {

    public enum Type { BOOLEAN, INTEGER, DECIMAL, TEXT, CHOICE, TEXT_LIST }

    public Field {
        options = options == null ? List.of() : List.copyOf(options);
        description = description == null ? "" : description;
    }

    /** {@code key} or {@code category.key}. */
    public String path() {
        return category.isEmpty() ? key : category + "." + key;
    }

    /** Whether the range says something (huge ranges mean "any number"). */
    public boolean hasRange() {
        return (type == Type.INTEGER || type == Type.DECIMAL) && (min > -2_000_000_000d || max < 2_000_000_000d);
    }

    /** What the setting accepts, in words: "true or false", "a whole number from 1 to 64", ... */
    public String accepts() {
        return switch (type) {
            case BOOLEAN -> "true or false";
            case INTEGER -> hasRange() ? "a whole number from " + number(min) + " to " + number(max) : "a whole number";
            case DECIMAL -> hasRange() ? "a number from " + number(min) + " to " + number(max) : "a number";
            case TEXT -> maxLength < 1_000_000 ? "text, up to " + maxLength + " characters" : "text";
            case CHOICE -> "one of " + String.join(", ", options);
            case TEXT_LIST -> "a list of text, like [\"a\", \"b\"]";
        };
    }

    /** A short word for the popup's right side. */
    public String typeWord() {
        return switch (type) {
            case BOOLEAN -> "true/false";
            case INTEGER -> hasRange() ? number(min) + ".." + number(max) : "number";
            case DECIMAL -> hasRange() ? number(min) + ".." + number(max) : "number";
            case TEXT -> "text";
            case CHOICE -> "choice";
            case TEXT_LIST -> "list";
        };
    }

    public static String number(double d) {
        if (d == Math.rint(d) && Math.abs(d) < 1e15) {
            return Long.toString((long) d);
        }
        return Double.toString(d);
    }
}
