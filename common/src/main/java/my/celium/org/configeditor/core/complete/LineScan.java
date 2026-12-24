package my.celium.org.configeditor.core.complete;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import my.celium.org.configeditor.core.Pos;

/**
 * The caret's context in line based formats: TOML, INI, .properties, YAML and Forge's .cfg /
 * HOCON. A line is {@code key = value} (or {@code key: value}); sections come from {@code [headers]},
 * indentation (YAML) or {@code name {} blocks}.
 */
public final class LineScan {
    public enum Style { TOML, INI, PROPERTIES, YAML, BRACES }

    /** A key found in the file, with the section it is in and its value text. */
    public record Entry(List<String> path, String key, String value, int line) {
    }

    private LineScan() {
    }

    static boolean comment(Style style, String trimmed) {
        return trimmed.startsWith("#") || style == Style.INI && trimmed.startsWith(";")
                || style == Style.PROPERTIES && trimmed.startsWith("!")
                || style == Style.BRACES && trimmed.startsWith("//");
    }

    /** Where key and value meet on this line, or -1. */
    static int separator(Style style, String s) {
        char q = 0;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (q != 0) {
                if (c == q) {
                    q = 0;
                }
                continue;
            }
            if (c == '"' || c == '\'') {
                if (style == Style.TOML || style == Style.YAML || style == Style.BRACES) {
                    q = c;
                }
                continue;
            }
            if (c == '=' && style != Style.YAML) {
                return i;
            }
            if (c == ':' && (style == Style.PROPERTIES || style == Style.BRACES && i + 1 < s.length() && Character.isWhitespace(s.charAt(i + 1)))) {
                return i;
            }
            if (c == ':' && style == Style.YAML && (i + 1 == s.length() || s.charAt(i + 1) == ' ')) {
                return i;
            }
        }
        return -1;
    }

    static String cleanKey(Style style, String raw) {
        String k = raw.trim();
        if (style == Style.YAML && k.startsWith("- ")) {
            k = k.substring(2).trim();
        }
        if (k.length() >= 2 && (k.charAt(0) == '"' || k.charAt(0) == '\'') && k.charAt(k.length() - 1) == k.charAt(0)) {
            k = k.substring(1, k.length() - 1);
        }
        if (style == Style.BRACES && k.length() > 2 && k.charAt(1) == ':' && Character.isUpperCase(k.charAt(0))) {
            k = k.substring(2); // Forge cfg type prefix like B:name
        }
        return k;
    }

    /** Every key in the file with its section path. */
    public static List<Entry> entries(Style style, List<String> lines) {
        List<Entry> out = new ArrayList<>();
        List<String> section = new ArrayList<>();
        List<Integer> yamlIndents = new ArrayList<>();
        List<String> yamlKeys = new ArrayList<>();
        for (int i = 0; i < lines.size(); i++) {
            String line = lines.get(i);
            String t = line.trim();
            if (t.isEmpty() || comment(style, t)) {
                continue;
            }
            if ((style == Style.TOML || style == Style.INI) && t.startsWith("[")) {
                String inner = t.replaceAll("^\\[+|\\]+.*$", "").trim();
                section = new ArrayList<>();
                for (String p : inner.split("\\.")) {
                    section.add(cleanKey(style, p));
                }
                continue;
            }
            if (style == Style.BRACES) {
                if (t.endsWith("{") && separator(style, t) < 0) {
                    section.add(cleanKey(style, t.substring(0, t.length() - 1)));
                    continue;
                }
                if (t.startsWith("}")) {
                    if (!section.isEmpty()) {
                        section.remove(section.size() - 1);
                    }
                    continue;
                }
            }
            List<String> path = section;
            if (style == Style.YAML) {
                int indent = line.length() - line.stripLeading().length();
                while (!yamlIndents.isEmpty() && yamlIndents.get(yamlIndents.size() - 1) >= indent) {
                    yamlIndents.remove(yamlIndents.size() - 1);
                    yamlKeys.remove(yamlKeys.size() - 1);
                }
                path = new ArrayList<>(yamlKeys);
                int sep = separator(style, t);
                if (sep >= 0) {
                    String key = cleanKey(style, t.substring(0, sep));
                    String value = t.substring(sep + 1).trim();
                    out.add(new Entry(List.copyOf(path), key, value, i));
                    if (value.isEmpty()) {
                        yamlIndents.add(indent);
                        yamlKeys.add(key);
                    }
                } else if (t.startsWith("- ") && !yamlKeys.isEmpty()) {
                    List<String> parent = new ArrayList<>(yamlKeys.subList(0, yamlKeys.size() - 1));
                    out.add(new Entry(List.copyOf(parent), yamlKeys.get(yamlKeys.size() - 1), t.substring(2).trim(), i));
                }
                continue;
            }
            int sep = separator(style, t);
            if (sep > 0) {
                out.add(new Entry(List.copyOf(path), cleanKey(style, t.substring(0, sep)), t.substring(sep + 1).trim(), i));
            }
        }
        return out;
    }

    public static Context context(Style style, List<String> lines, Pos caret) {
        int ln = caret.line();
        String line = lines.get(ln);
        int col = Math.min(caret.col(), line.length());
        String before = line.substring(0, col);
        String t = before.trim();
        if (comment(style, t) || (style == Style.TOML || style == Style.INI) && t.startsWith("[")) {
            return Context.none(ln, col);
        }
        // The section the caret is in: the entries above it say it.
        List<String> path = sectionAt(style, lines, ln);
        int indent = before.length() - before.stripLeading().length();
        int sep = separator(style, line);
        if (sep < 0 || sep >= col) {
            // Typing a key.
            int s = col;
            while (s > indent && keyChar(line.charAt(s - 1))) {
                s--;
            }
            if (style == Style.YAML && before.stripLeading().startsWith("- ")) {
                // A list item: a value of the parent key.
                return valueContext(style, lines, ln, col, line, indent + 2, path);
            }
            int e = col;
            while (e < line.length() && keyChar(line.charAt(e))) {
                e++;
            }
            if (s != indent && !before.substring(indent, s).isBlank()) {
                return Context.none(ln, col);
            }
            Set<String> present = new LinkedHashSet<>();
            for (Entry en : entries(style, lines)) {
                if (en.path().equals(path) && en.line() != ln) {
                    present.add(en.key());
                }
            }
            return new Context(Context.Where.KEY, path, null, line.substring(s, col), ln, s, e, (char) 0, present,
                    false, sep >= 0, null, false);
        }
        String key = cleanKey(style, line.substring(0, sep));
        List<String> p = path;
        Context c = valueContext(style, lines, ln, col, line, sep + 1, p);
        return new Context(c.where(), c.path(), key, c.prefix(), c.line(), c.start(), c.end(), c.quote(),
                c.present(), c.inList(), false, null, false);
    }

    private static Context valueContext(Style style, List<String> lines, int ln, int col, String line, int from, List<String> path) {
        String key = null;
        List<String> p = path;
        if (style == Style.YAML && line.stripLeading().startsWith("- ") && !path.isEmpty()) {
            key = path.get(path.size() - 1);
            p = path.subList(0, path.size() - 1);
        }
        // Find the current item: after the last unquoted separator, or inside the open quote.
        char q = 0;
        int itemStart = from;
        for (int i = from; i < col; i++) {
            char c = line.charAt(i);
            if (q != 0) {
                if (c == q) {
                    q = 0;
                }
            } else if (c == '"' || c == '\'') {
                q = c;
                itemStart = i;
            } else if (Character.isWhitespace(c) || c == ',' || c == '[' || c == '=') {
                itemStart = i + 1;
            }
        }
        int start = itemStart;
        int contentStart = q != 0 ? start + 1 : start;
        int end = col;
        if (q != 0) {
            while (end < line.length() && line.charAt(end) != q) {
                end++;
            }
            if (end < line.length()) {
                end++;
            }
        } else {
            while (end < line.length() && !Character.isWhitespace(line.charAt(end)) && ",]#".indexOf(line.charAt(end)) < 0) {
                end++;
            }
        }
        String prefix = line.substring(Math.min(contentStart, col), col);
        boolean list = line.lastIndexOf('[', col) > from - 1 && line.lastIndexOf('[', col) >= 0 || key != null;
        return new Context(Context.Where.VALUE, List.copyOf(p), key, prefix, ln, start, end, q, Set.of(), list, false, null, false);
    }

    private static boolean keyChar(char c) {
        return Character.isLetterOrDigit(c) || c == '_' || c == '-' || c == '.';
    }

    private static List<String> sectionAt(Style style, List<String> lines, int ln) {
        List<String> section = new ArrayList<>();
        if (style == Style.TOML || style == Style.INI) {
            for (int i = ln - 1; i >= 0; i--) {
                String t = lines.get(i).trim();
                if (t.startsWith("[")) {
                    String inner = t.replaceAll("^\\[+|\\]+.*$", "").trim();
                    for (String p : inner.split("\\.")) {
                        section.add(cleanKey(style, p));
                    }
                    break;
                }
            }
            return section;
        }
        if (style == Style.BRACES) {
            for (int i = 0; i < ln; i++) {
                String t = lines.get(i).trim();
                if (t.endsWith("{") && separator(style, t) < 0 && !comment(style, t)) {
                    section.add(cleanKey(style, t.substring(0, t.length() - 1)));
                } else if (t.startsWith("}") && !section.isEmpty()) {
                    section.remove(section.size() - 1);
                }
            }
            return section;
        }
        if (style == Style.YAML) {
            String cur = lines.get(ln);
            int indent = cur.length() - cur.stripLeading().length();
            if (cur.isBlank()) {
                indent = Integer.MAX_VALUE;
            }
            Map<Integer, String> chain = new LinkedHashMap<>();
            int limit = indent;
            for (int i = ln - 1; i >= 0 && limit > 0; i--) {
                String l = lines.get(i);
                String t = l.trim();
                if (t.isEmpty() || t.startsWith("#")) {
                    continue;
                }
                int ind = l.length() - l.stripLeading().length();
                if (ind < limit && t.endsWith(":")) {
                    chain.put(i, cleanKey(style, t.substring(0, t.length() - 1)));
                    limit = ind;
                } else if (indent == Integer.MAX_VALUE) {
                    // A blank line: take the indent of the line above as the caret's.
                    limit = ind + 1;
                    if (t.endsWith(":")) {
                        chain.put(i, cleanKey(style, t.substring(0, t.length() - 1)));
                        limit = ind;
                    }
                }
            }
            List<String> keys = new ArrayList<>(chain.values());
            java.util.Collections.reverse(keys);
            return keys;
        }
        return section;
    }
}
