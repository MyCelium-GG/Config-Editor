package my.celium.org.configeditor.core.syntax;

import java.util.Locale;
import java.util.function.Supplier;

/** The file formats the editor knows, picked by file name. */
public enum Language {
    JSON("JSON", () -> new JsonSyntax(false), "json", "mcmeta"),
    JSON5("JSON5", () -> new JsonSyntax(true), "json5", "jsonc", "hjson"),
    TOML("TOML", TomlSyntax::new, "toml"),
    YAML("YAML", YamlSyntax::new, "yml", "yaml"),
    PROPERTIES("Properties", () -> new PropertiesSyntax(false), "properties", "lang", "cfg.txt"),
    INI("INI", () -> new PropertiesSyntax(true), "ini"),
    CFG("Forge CFG", () -> new BraceSyntax(false, "# "), "cfg"),
    HOCON("HOCON", () -> new BraceSyntax(true, "# "), "conf", "hocon"),
    SNBT("SNBT", () -> new BraceSyntax(false, null), "snbt", "nbt.txt"),
    MARKDOWN("Markdown", () -> new PlainSyntax(null), "md"),
    TEXT("Text", () -> new PlainSyntax("# "), "txt", "log", "csv", "list", "mcfunction", "zs", "js", "sh", "bat", "xml");

    private final String display;
    private final Supplier<Syntax> syntax;
    private final String[] extensions;

    Language(String display, Supplier<Syntax> syntax, String... extensions) {
        this.display = display;
        this.syntax = syntax;
        this.extensions = extensions;
    }

    public String display() {
        return display;
    }

    public Syntax syntax() {
        return syntax.get();
    }

    /** The format for a file name, or {@code null} when the editor does not open such files. */
    public static Language forFile(String fileName) {
        String name = fileName.toLowerCase(Locale.ROOT);
        // Vanilla and well-known key:value text files.
        if (name.equals("options.txt") || name.equals("optionsof.txt") || name.equals("optionsshaders.txt")
                || name.equals("server.properties") || name.endsWith(".properties")) {
            return PROPERTIES;
        }
        if (name.equals("usercache.json") || name.equals("usernamecache.json")) {
            return JSON;
        }
        if (name.endsWith(".mcfunction")) {
            return TEXT;
        }
        Language best = null;
        int bestLength = -1;
        for (Language language : values()) {
            for (String ext : language.extensions) {
                if (name.endsWith("." + ext) && ext.length() > bestLength) {
                    best = language;
                    bestLength = ext.length();
                }
            }
        }
        return best;
    }

    /** Whether the editor lists and opens this file. */
    public static boolean isEditable(String fileName) {
        return forFile(fileName) != null;
    }
}
