package my.celium.org.configeditor.core.complete;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

import my.celium.org.configeditor.core.Pos;
import my.celium.org.configeditor.core.complete.Suggestion.Kind;
import my.celium.org.configeditor.core.syntax.Language;

/**
 * Builds the popup for the caret: settings and their allowed values when the file belongs to a
 * mod that told Mycel about them, game names like {@code minecraft:diamond} where a value wants
 * one, and keys and words the file already uses everywhere else.
 */
public final class Completer {
    public static final int MAX = 300;

    /** Key names that hint the value is a game name (an item, a block, ...). */
    private static final Pattern ID_HINT = Pattern.compile(
            "(?i).*(item|block|entit|mob|sound|biome|effect|enchant|potion|dimension|particle|structure|fluid|"
                    + "attribute|recipe|loot|tag|registry|whitelist|blacklist|allowlist|denylist|ids?$|_id|Id).*");
    private static final Pattern ID_TEXT = Pattern.compile("#?[a-z0-9_.\\-]+:[a-z0-9_./\\-]+");
    private static final Pattern WORD = Pattern.compile("[A-Za-z_][A-Za-z0-9_.\\-:/]{2,}");

    private Completer() {
    }

    public static Completion complete(List<String> lines, Pos caret, Language lang, Schema schema,
                                      List<IdEntry> ids, boolean explicit) {
        if (lines.isEmpty() || caret.line() >= lines.size()) {
            return null;
        }
        LineScan.Style style = style(lang);
        boolean json = lang == Language.JSON || lang == Language.JSON5;
        Context ctx;
        if (json) {
            ctx = JsonScan.context(lines, caret);
        } else if (style != null) {
            ctx = LineScan.context(style, lines, caret);
        } else {
            return words(lines, caret, ids, explicit);
        }
        if (ctx.where() == Context.Where.NONE || !explicit && ctx.prefix().isEmpty()) {
            return null;
        }
        List<Suggestion> all = new ArrayList<>();
        if (ctx.where() == Context.Where.KEY) {
            keys(all, lines, ctx, lang, style, schema);
        } else {
            values(all, lines, ctx, lang, style, schema, ids, explicit);
        }
        List<Suggestion> items = filter(all, ctx.prefix());
        if (items.isEmpty() && ctx.where() == Context.Where.VALUE && ids != null && ctx.prefix().length() >= 3
                && (ctx.quote() != 0 || !json) && ctx.prefix().matches("[a-z0-9_]+")) {
            // A string nobody hinted at: game names are still a good guess.
            List<Suggestion> idItems = new ArrayList<>();
            addIds(idItems, ids, ctx, lang, 0);
            items = filter(idItems, ctx.prefix());
        }
        if (items.isEmpty()) {
            return null;
        }
        if (!explicit && items.size() == 1 && strip(items.get(0).insert()).equals(ctx.prefix())) {
            return null;
        }
        return new Completion(ctx.line(), ctx.start(), ctx.end(), ctx.prefix(), items,
                json ? ctx.commaAt() : null, json && ctx.commaAfter());
    }

    static LineScan.Style style(Language lang) {
        return switch (lang) {
            case TOML -> LineScan.Style.TOML;
            case INI -> LineScan.Style.INI;
            case PROPERTIES -> LineScan.Style.PROPERTIES;
            case YAML -> LineScan.Style.YAML;
            case CFG, HOCON -> LineScan.Style.BRACES;
            default -> null;
        };
    }

    // ---- keys ----

    private static void keys(List<Suggestion> out, List<String> lines, Context ctx, Language lang,
                             LineScan.Style style, Schema schema) {
        boolean json = style == null;
        if (schema != null && json && ctx.path().size() <= 1) {
            String category = ctx.path().isEmpty() ? "" : ctx.path().get(0);
            if (!category.isEmpty() && !schema.isCategory(category)) {
                return;
            }
            int rank = 0;
            for (Field f : schema.in(category)) {
                if (!ctx.present().contains(f.key())) {
                    out.add(settingKey(f, ctx, rank++, schema.name()));
                }
            }
            if (category.isEmpty()) {
                for (String cat : schema.categories()) {
                    if (!ctx.present().contains(cat)) {
                        List<String> names = new ArrayList<>();
                        for (Field f : schema.in(cat)) {
                            names.add(f.key());
                        }
                        String insert = jsonKey(ctx, cat) + (ctx.separatorFollows() ? "" : ": {}");
                        out.add(Suggestion.of(cat, insert, Kind.CATEGORY, "group", "A group of " + schema.name()
                                + " settings: " + String.join(", ", names) + ".", rank++)
                                .withCaret(ctx.separatorFollows() ? 0 : 1, 0, !ctx.separatorFollows()));
                    }
                }
            }
            return;
        }
        // No list of settings: offer the keys this file uses elsewhere, closest groups first.
        Map<String, Integer> seen = new LinkedHashMap<>();
        if (json) {
            for (JsonScan.Member m : JsonScan.members(lines)) {
                if (m.item() || m.line() == ctx.line()) {
                    continue;
                }
                int rank = m.path().equals(ctx.path()) ? 0 : sameParent(m.path(), ctx.path()) ? 1 : 2;
                seen.merge(m.key(), rank, Math::min);
            }
        } else {
            for (LineScan.Entry e : LineScan.entries(style, lines)) {
                if (e.line() == ctx.line()) {
                    continue;
                }
                int rank = e.path().equals(ctx.path()) ? 0 : sameParent(e.path(), ctx.path()) ? 1 : 2;
                seen.merge(e.key(), rank, Math::min);
            }
        }
        for (Map.Entry<String, Integer> e : seen.entrySet()) {
            String key = e.getKey();
            if (ctx.present().contains(key) || key.isEmpty()) {
                continue;
            }
            String insert = json ? jsonKey(ctx, key) + (ctx.separatorFollows() ? "" : ": ") : lineKey(style, lines, key, ctx);
            out.add(Suggestion.of(key, insert, Kind.KEY, e.getValue() == 0 ? "in this group elsewhere" : "used in this file", "", e.getValue())
                    .withCaret(0, 0, !ctx.separatorFollows()));
        }
    }

    private static boolean sameParent(List<String> a, List<String> b) {
        return !a.isEmpty() && !b.isEmpty() && a.get(a.size() - 1).equals(b.get(b.size() - 1));
    }

    private static Suggestion settingKey(Field f, Context ctx, int rank, String mod) {
        String key = jsonKey(ctx, f.key());
        String doc = doc(f);
        if (ctx.separatorFollows()) {
            return Suggestion.of(f.key(), key, Kind.SETTING, f.defaultText(), doc, rank);
        }
        return switch (f.type()) {
            case BOOLEAN, CHOICE -> Suggestion.of(f.key(), key + ": ", Kind.SETTING, f.defaultText(), doc, rank)
                    .withCaret(0, 0, true);
            case INTEGER, DECIMAL -> Suggestion.of(f.key(), key + ": " + f.defaultText(), Kind.SETTING, f.defaultText(), doc, rank)
                    .withCaret(0, f.defaultText().length(), false);
            case TEXT -> {
                String inner = f.defaultText().length() >= 2 ? f.defaultText().substring(1, f.defaultText().length() - 1) : "";
                yield Suggestion.of(f.key(), key + ": " + f.defaultText(), Kind.SETTING, f.defaultText(), doc, rank)
                        .withCaret(1, inner.length(), false);
            }
            case TEXT_LIST -> Suggestion.of(f.key(), key + ": " + f.defaultText(), Kind.SETTING, "list", doc, rank)
                    .withCaret(0, f.defaultText().length(), false);
        };
    }

    /** The side panel text for a setting. */
    public static String doc(Field f) {
        StringBuilder sb = new StringBuilder();
        if (!f.description().isEmpty()) {
            sb.append(f.description()).append("\n\n");
        }
        sb.append("Accepts ").append(f.accepts()).append(".\nDefault: ").append(f.defaultText());
        return sb.toString();
    }

    private static String jsonKey(Context ctx, String key) {
        char q = ctx.quote() != 0 ? ctx.quote() : '"';
        return q + escape(key, q) + q;
    }

    private static String lineKey(LineScan.Style style, List<String> lines, String key, Context ctx) {
        if (ctx.separatorFollows()) {
            return key;
        }
        return switch (style) {
            case YAML -> key + ": ";
            case TOML -> key + " = ";
            default -> key + (spacedEquals(lines) ? " = " : "=");
        };
    }

    private static boolean spacedEquals(List<String> lines) {
        int spaced = 0;
        int tight = 0;
        for (int i = 0; i < lines.size() && i < 500; i++) {
            String l = lines.get(i);
            if (l.contains(" = ")) {
                spaced++;
            } else if (l.contains("=")) {
                tight++;
            }
        }
        return spaced > tight;
    }

    // ---- values ----

    private static void values(List<Suggestion> out, List<String> lines, Context ctx, Language lang,
                               LineScan.Style style, Schema schema, List<IdEntry> ids, boolean explicit) {
        boolean json = style == null;
        Field field = null;
        if (schema != null && json && ctx.key() != null && ctx.path().size() <= 1) {
            field = schema.find(ctx.path().isEmpty() ? "" : ctx.path().get(0), ctx.key());
        }
        boolean idish = ctx.prefix().contains(":");
        if (field != null) {
            String doc = doc(field);
            switch (field.type()) {
                case BOOLEAN -> {
                    for (String v : List.of("true", "false")) {
                        boolean def = v.equals(field.defaultText());
                        out.add(Suggestion.of(v, v, Kind.VALUE, def ? "default" : "", doc, def ? 0 : 1));
                    }
                }
                case CHOICE -> {
                    int rank = 0;
                    for (String o : field.options()) {
                        boolean def = ("\"" + o + "\"").equals(field.defaultText());
                        out.add(Suggestion.of(o, quote(ctx, lang, style, o, true), Kind.VALUE, def ? "default" : "", doc, rank++));
                    }
                }
                case INTEGER, DECIMAL -> out.add(Suggestion.of(field.defaultText(), field.defaultText(), Kind.VALUE,
                        "default, " + field.typeWord(), doc, 0));
                case TEXT -> {
                    String inner = field.defaultText().length() >= 2 ? field.defaultText().substring(1, field.defaultText().length() - 1) : "";
                    if (!inner.isEmpty()) {
                        out.add(Suggestion.of(inner, quote(ctx, lang, style, inner, true), Kind.VALUE, "default", doc, 0));
                    }
                    idish |= inner.contains(":") || ID_HINT.matcher(field.key()).matches();
                }
                case TEXT_LIST -> {
                    if (ctx.inList()) {
                        String def = field.defaultText();
                        java.util.regex.Matcher m = Pattern.compile("\"((?:[^\"\\\\]|\\\\.)*)\"").matcher(def);
                        int rank = 0;
                        while (m.find()) {
                            out.add(Suggestion.of(m.group(1), quote(ctx, lang, style, m.group(1), true), Kind.VALUE, "default", doc, rank++));
                        }
                        idish |= def.contains(":") || ID_HINT.matcher(field.key()).matches();
                    } else {
                        out.add(Suggestion.of(field.defaultText(), field.defaultText(), Kind.VALUE, "default", doc, 0));
                    }
                }
            }
        } else {
            // What the file already uses for this key, then true/false.
            Set<String> used = new LinkedHashSet<>();
            boolean anyId = false;
            if (json) {
                for (JsonScan.Member m : JsonScan.members(lines)) {
                    if (ctx.key() != null && ctx.key().equals(m.key()) && (m.valueType() == 's' || m.valueType() == 'w')
                            && !(m.valueLine() == ctx.line() && m.valueStart() == ctx.start())) {
                        used.add((m.valueType() == 's' ? "\"" : "") + m.valueText());
                        anyId |= ID_TEXT.matcher(m.valueText()).matches();
                    }
                }
            } else {
                for (LineScan.Entry e : LineScan.entries(style, lines)) {
                    if (ctx.key() != null && ctx.key().equals(e.key()) && e.line() != ctx.line() && !e.value().isEmpty()) {
                        used.add(e.value());
                        anyId |= ID_TEXT.matcher(e.value().replace("\"", "")).find();
                    }
                }
            }
            int rank = 0;
            for (String u : used) {
                if (used.size() > 40 || u.length() > 80) {
                    break;
                }
                if (json && u.startsWith("\"")) {
                    String text = u.substring(1);
                    out.add(Suggestion.of(text, quote(ctx, lang, style, text, true), Kind.WORD, "used in this file", "", rank++));
                } else if (!json) {
                    out.add(Suggestion.of(u, u, Kind.WORD, "used in this file", "", rank++));
                } else {
                    out.add(Suggestion.of(u, u, Kind.WORD, "used in this file", "", rank++));
                }
            }
            if (ctx.quote() == 0 || json) {
                for (String v : json ? List.of("true", "false", "null") : List.of("true", "false")) {
                    if (!used.contains(v)) {
                        out.add(Suggestion.of(v, v, Kind.VALUE, "", "", 50));
                    }
                }
            }
            idish |= anyId || ctx.key() != null && ID_HINT.matcher(ctx.key()).matches() && (ctx.quote() != 0 || !json);
        }
        if (ids != null && idish && (ctx.prefix().length() >= 1 || explicit)) {
            addIds(out, ids, ctx, lang, 10);
        }
        if (json) {
            // A word typed inside quotes can't be true/false/a number: leave those to unquoted values.
            if (ctx.quote() != 0 && field == null) {
                out.removeIf(s -> s.kind() == Kind.VALUE && !s.insert().startsWith(String.valueOf(ctx.quote())));
            }
        }
    }

    private static void addIds(List<Suggestion> out, List<IdEntry> ids, Context ctx, Language lang, int rank) {
        boolean json = lang == Language.JSON || lang == Language.JSON5;
        boolean tag = ctx.prefix().startsWith("#");
        for (IdEntry e : ids) {
            String label = tag ? "#" + e.id() : e.id();
            out.add(Suggestion.of(label, quote(ctx, lang, style(lang), label, json || lang == Language.TOML), Kind.ID, e.kind(), "", rank)
                    .withIcon(e.icon()));
        }
    }

    /** Text as the format writes it: in quotes for JSON and TOML (keeping the quote the user typed). */
    private static String quote(Context ctx, Language lang, LineScan.Style style, String text, boolean needsQuotes) {
        if (ctx.quote() != 0) {
            return ctx.quote() + escape(text, ctx.quote()) + ctx.quote();
        }
        if (needsQuotes && (style == null || style == LineScan.Style.TOML)) {
            return "\"" + escape(text, '"') + "\"";
        }
        return text;
    }

    private static String escape(String s, char q) {
        return s.replace("\\", "\\\\").replace(String.valueOf(q), "\\" + q);
    }

    private static String strip(String insert) {
        if (insert.length() >= 2 && (insert.charAt(0) == '"' || insert.charAt(0) == '\'')) {
            int end = insert.indexOf(insert.charAt(0), 1);
            if (end > 0) {
                return insert.substring(1, end);
            }
        }
        return insert;
    }

    // ---- plain words ----

    private static Completion words(List<String> lines, Pos caret, List<IdEntry> ids, boolean explicit) {
        String line = lines.get(caret.line());
        int col = Math.min(caret.col(), line.length());
        int s = col;
        while (s > 0 && idChar(line.charAt(s - 1))) {
            s--;
        }
        int e = col;
        while (e < line.length() && idChar(line.charAt(e))) {
            e++;
        }
        String prefix = line.substring(s, col);
        if (prefix.length() < 2 && !explicit) {
            return null;
        }
        Map<String, Integer> seen = new LinkedHashMap<>();
        for (int i = 0; i < lines.size() && i < 20000; i++) {
            java.util.regex.Matcher m = WORD.matcher(lines.get(i));
            while (m.find()) {
                if (i == caret.line() && m.start() <= col && m.end() >= s) {
                    continue;
                }
                seen.merge(m.group(), 1, Integer::sum);
            }
        }
        List<Suggestion> all = new ArrayList<>();
        for (Map.Entry<String, Integer> w : seen.entrySet()) {
            all.add(Suggestion.of(w.getKey(), w.getKey(), Kind.WORD, "", "", -Math.min(w.getValue(), 50)));
        }
        if (ids != null && prefix.contains(":")) {
            for (IdEntry id : ids) {
                all.add(Suggestion.of(id.id(), id.id(), Kind.ID, id.kind(), "", 0).withIcon(id.icon()));
            }
        }
        List<Suggestion> items = filter(all, prefix);
        items.removeIf(x -> x.label().equals(prefix));
        if (items.isEmpty()) {
            return null;
        }
        return new Completion(caret.line(), s, e, prefix, items, null, false);
    }

    private static boolean idChar(char c) {
        return Character.isLetterOrDigit(c) || c == '_' || c == '.' || c == '-' || c == ':' || c == '/';
    }

    // ---- matching ----

    static List<Suggestion> filter(List<Suggestion> all, String prefix) {
        List<Suggestion> out = new ArrayList<>();
        Set<String> labels = new LinkedHashSet<>();
        for (Suggestion s : all) {
            int[] m = Matcher.match(s.label(), prefix);
            if (m == null || !labels.add(s.label())) {
                continue;
            }
            int[] hits = new int[m.length - 1];
            System.arraycopy(m, 1, hits, 0, hits.length);
            out.add(s.matched(m[0], hits));
        }
        out.sort(Comparator.comparingInt(Suggestion::score)
                .thenComparingInt(Suggestion::rank)
                .thenComparingInt(s -> s.label().length())
                .thenComparing(s -> s.label().toLowerCase(Locale.ROOT)));
        return out.size() > MAX ? new ArrayList<>(out.subList(0, MAX)) : out;
    }
}
