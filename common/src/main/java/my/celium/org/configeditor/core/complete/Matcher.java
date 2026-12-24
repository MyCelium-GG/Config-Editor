package my.celium.org.configeditor.core.complete;

import java.util.Locale;

/**
 * Matches typed text against a suggestion like IntelliJ does: the start of the label, the start of
 * any word in it ({@code upd} finds {@code enableUpdateChecker}), word initials ({@code euc}), then
 * anywhere in it.
 */
public final class Matcher {
    private Matcher() {
    }

    /** {@code null} when it does not match, else the score (lower is better) followed by the matched indexes. */
    public static int[] match(String label, String query) {
        if (query.isEmpty()) {
            return new int[] {0};
        }
        String l = label.toLowerCase(Locale.ROOT);
        String q = query.toLowerCase(Locale.ROOT);
        if (l.startsWith(q)) {
            return range(label.equals(query) ? 0 : l.equals(q) ? 0 : 1, 0, q.length());
        }
        for (int i = 1; i < label.length(); i++) {
            if (wordStart(label, i) && l.startsWith(q, i)) {
                return range(2, i, q.length());
            }
        }
        int[] humps = humps(label, l, q);
        if (humps != null) {
            return humps;
        }
        int at = l.indexOf(q);
        if (at >= 0) {
            return range(4, at, q.length());
        }
        if (q.length() >= 3) {
            int[] out = new int[q.length() + 1];
            out[0] = 5;
            int from = 0;
            for (int k = 0; k < q.length(); k++) {
                int found = l.indexOf(q.charAt(k), from);
                if (found < 0) {
                    return null;
                }
                out[k + 1] = found;
                from = found + 1;
            }
            return out;
        }
        return null;
    }

    /** Each typed char continues the current word or starts at a later word start. */
    private static int[] humps(String label, String l, String q) {
        if (q.charAt(0) != l.charAt(0) && !hasWordStartWith(label, l, q.charAt(0))) {
            return null;
        }
        int[] out = new int[q.length() + 1];
        out[0] = 3;
        int pos = -1;
        for (int k = 0; k < q.length(); k++) {
            char c = q.charAt(k);
            int found = -1;
            if (pos >= 0 && pos + 1 < l.length() && l.charAt(pos + 1) == c && k > 0) {
                found = pos + 1;
            } else {
                for (int i = pos + 1; i < l.length(); i++) {
                    if ((i == 0 || wordStart(label, i)) && l.charAt(i) == c) {
                        found = i;
                        break;
                    }
                }
            }
            if (found < 0) {
                return null;
            }
            out[k + 1] = found;
            pos = found;
        }
        return out;
    }

    private static boolean hasWordStartWith(String label, String l, char c) {
        for (int i = 1; i < l.length(); i++) {
            if (wordStart(label, i) && l.charAt(i) == c) {
                return true;
            }
        }
        return false;
    }

    /** A new word: after _ - . : / or a space, or a capital after a small letter. */
    static boolean wordStart(String s, int i) {
        if (i == 0) {
            return true;
        }
        char prev = s.charAt(i - 1);
        char c = s.charAt(i);
        if ("_-.:/ ".indexOf(prev) >= 0) {
            return "_-.:/ ".indexOf(c) < 0;
        }
        return Character.isUpperCase(c) && Character.isLowerCase(prev)
                || Character.isDigit(c) && Character.isLetter(prev);
    }

    private static int[] range(int score, int from, int length) {
        int[] out = new int[length + 1];
        out[0] = score;
        for (int i = 0; i < length; i++) {
            out[i + 1] = from + i;
        }
        return out;
    }
}
