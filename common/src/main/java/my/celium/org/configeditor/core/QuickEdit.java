package my.celium.org.configeditor.core;

import java.math.BigDecimal;
import java.util.Locale;

/**
 * One-click value changes: Ctrl+click flips true and false, Ctrl+scroll steps a number. The new
 * text keeps the style of the old one (upper case stays upper case, decimals keep their digits).
 */
public final class QuickEdit {
    private QuickEdit() {
    }

    /** The opposite of a boolean word, or {@code null} when the word is not one. */
    public static String toggle(String word) {
        String[] pairs = {"true", "false", "yes", "no", "on", "off", "enabled", "disabled"};
        String lower = word.toLowerCase(Locale.ROOT);
        for (int i = 0; i < pairs.length; i++) {
            if (pairs[i].equals(lower)) {
                String other = pairs[i ^ 1];
                if (word.equals(word.toUpperCase(Locale.ROOT)) && word.length() > 1) {
                    return other.toUpperCase(Locale.ROOT);
                }
                if (Character.isUpperCase(word.charAt(0))) {
                    return Character.toUpperCase(other.charAt(0)) + other.substring(1);
                }
                return other;
            }
        }
        return null;
    }

    /**
     * The number stepped up or down by one unit of its last digit (5 to 6, 0.25 to 0.26), or by a
     * whole unit when {@code coarse}; {@code null} when the text is not a plain number.
     */
    public static String step(String number, int direction, boolean coarse) {
        String n = number.strip();
        if (!n.matches("[+-]?\\d+(\\.\\d+)?") || n.length() > 30) {
            return null;
        }
        try {
            BigDecimal value = new BigDecimal(n.startsWith("+") ? n.substring(1) : n);
            int scale = coarse ? 0 : Math.max(0, value.scale());
            BigDecimal unit = BigDecimal.ONE.movePointLeft(scale);
            BigDecimal next = value.add(unit.multiply(BigDecimal.valueOf(direction)));
            if (value.scale() > 0) {
                next = next.setScale(value.scale(), java.math.RoundingMode.HALF_UP);
            }
            String out = next.toPlainString();
            if (n.startsWith("+") && next.signum() >= 0) {
                out = "+" + out;
            }
            return out;
        } catch (NumberFormatException | ArithmeticException e) {
            return null;
        }
    }
}
