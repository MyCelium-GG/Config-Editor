package my.celium.org.configeditor.core.complete;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import my.celium.org.configeditor.core.syntax.Problem;

/**
 * Checks a mod's config file against the settings the mod declared, with the same rules Mycel
 * uses when it reads the file: an unknown name does nothing, a wrong value falls back to the
 * default, a number out of range is moved to the nearest allowed one.
 */
public final class SchemaCheck {
    private SchemaCheck() {
    }

    public static List<Problem> check(List<String> lines, Schema schema) {
        List<Problem> out = new ArrayList<>();
        for (JsonScan.Member m : JsonScan.members(lines)) {
            if (out.size() > 200) {
                break;
            }
            if (m.path().size() > 1 || m.path().size() == 1 && !schema.isCategory(m.path().get(0))) {
                continue;
            }
            String category = m.path().isEmpty() ? "" : m.path().get(0);
            if (m.item()) {
                Field f = schema.find(category, m.key());
                if (f != null && f.type() == Field.Type.TEXT_LIST && (m.valueType() == 'o' || m.valueType() == 'a')) {
                    out.add(Problem.warning(m.valueLine(), m.valueStart(), m.valueEnd(),
                            "Only text goes in this list; " + schema.name() + " skips this entry."));
                }
                continue;
            }
            if (category.isEmpty() && Schema.VERSION_KEY.equals(m.key())) {
                continue;
            }
            if (category.isEmpty() && schema.isCategory(m.key())) {
                if (m.valueType() != 'o') {
                    out.add(Problem.error(m.valueLine(), m.valueStart(), m.valueEnd(),
                            "\"" + m.key() + "\" is a group of settings, written as \"" + m.key() + "\": { ... }."));
                }
                continue;
            }
            Field f = schema.find(category, m.key());
            if (f == null) {
                String hint = closest(schema, category, m.key());
                out.add(Problem.warning(m.line(), m.keyStart(), m.keyEnd(),
                        schema.name() + " has no setting \"" + m.key() + "\"" + (category.isEmpty() ? "" : " in \"" + category + "\"")
                                + ", so this line does nothing." + (hint == null ? "" : " Did you mean \"" + hint + "\"?")));
                continue;
            }
            Problem p = value(f, m, schema.name());
            if (p != null) {
                out.add(p);
            }
        }
        return out;
    }

    private static Problem value(Field f, JsonScan.Member m, String mod) {
        int ln = m.valueLine();
        int s = m.valueStart();
        int e = m.valueEnd();
        String fallback = " " + mod + " uses the default (" + f.defaultText() + ") instead.";
        boolean container = m.valueType() == 'o' || m.valueType() == 'a';
        String text = m.valueText().trim();
        switch (f.type()) {
            case BOOLEAN -> {
                if (container || !(text.equalsIgnoreCase("true") || text.equalsIgnoreCase("false") || text.equals("1") || text.equals("0"))) {
                    return Problem.error(ln, s, e, "\"" + f.key() + "\" must be true or false." + fallback);
                }
            }
            case INTEGER, DECIMAL -> {
                BigDecimal n = container ? null : number(text);
                if (n == null) {
                    return Problem.error(ln, s, e, "\"" + f.key() + "\" must be " + f.accepts() + "." + fallback);
                }
                if (f.type() == Field.Type.INTEGER && n.stripTrailingZeros().scale() > 0) {
                    return Problem.warning(ln, s, e, "\"" + f.key() + "\" must be a whole number; " + mod + " drops the part after the point.");
                }
                double d = n.doubleValue();
                if (d < f.min() || d > f.max()) {
                    double used = d < f.min() ? f.min() : f.max();
                    return Problem.warning(ln, s, e, "\"" + f.key() + "\" goes from " + Field.number(f.min()) + " to "
                            + Field.number(f.max()) + ". " + mod + " uses " + Field.number(used) + " instead.");
                }
            }
            case TEXT -> {
                if (container) {
                    return Problem.error(ln, s, e, "\"" + f.key() + "\" must be text in quotes." + fallback);
                }
                if (m.valueText().length() > f.maxLength()) {
                    return Problem.warning(ln, s, e, "\"" + f.key() + "\" can be at most " + f.maxLength()
                            + " characters long; " + mod + " cuts the rest off.");
                }
            }
            case CHOICE -> {
                boolean ok = false;
                for (String o : f.options()) {
                    ok |= o.equalsIgnoreCase(text);
                }
                if (container || !ok) {
                    return Problem.error(ln, s, e, "\"" + f.key() + "\" must be one of " + String.join(", ", f.options()) + "." + fallback);
                }
            }
            case TEXT_LIST -> {
                if (m.valueType() == 'o') {
                    return Problem.error(ln, s, e, "\"" + f.key() + "\" must be a list, like [\"a\", \"b\"]." + fallback);
                }
            }
        }
        return null;
    }

    private static BigDecimal number(String text) {
        try {
            return new BigDecimal(text.trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /** A setting name that is probably what was meant: same letters, or one or two typos away. */
    static String closest(Schema schema, String category, String key) {
        List<String> names = new ArrayList<>();
        for (Field f : schema.in(category)) {
            names.add(f.key());
        }
        if (category.isEmpty()) {
            names.addAll(schema.categories());
        }
        String best = null;
        int bestD = Math.max(1, Math.min(3, key.length() / 4));
        for (String n : names) {
            if (n.equalsIgnoreCase(key)) {
                return n;
            }
            int d = distance(n.toLowerCase(Locale.ROOT), key.toLowerCase(Locale.ROOT));
            if (d <= bestD) {
                best = n;
                bestD = d - 1;
            }
        }
        return best;
    }

    private static int distance(String a, String b) {
        int[] prev = new int[b.length() + 1];
        int[] cur = new int[b.length() + 1];
        for (int j = 0; j <= b.length(); j++) {
            prev[j] = j;
        }
        for (int i = 1; i <= a.length(); i++) {
            cur[0] = i;
            for (int j = 1; j <= b.length(); j++) {
                int cost = a.charAt(i - 1) == b.charAt(j - 1) ? 0 : 1;
                cur[j] = Math.min(Math.min(cur[j - 1] + 1, prev[j] + 1), prev[j - 1] + cost);
            }
            int[] t = prev;
            prev = cur;
            cur = t;
        }
        return prev[b.length()];
    }
}
