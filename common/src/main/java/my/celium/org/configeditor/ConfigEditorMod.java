package my.celium.org.configeditor;

import my.celium.org.Mycel;
import my.celium.org.config.ConfigBuilder;
import my.celium.org.config.ConfigValue;
import my.celium.org.config.MycelConfig;
import my.celium.org.metadata.ModMetadata;

/**
 * Config Editor: browse, edit and save every text config of the game without leaving it, with line
 * numbers, colors, a live syntax check and the themes of well-known code editors.
 *
 * <p>Client side only; it adds no blocks, items or network traffic. The screens live in
 * {@code client/}, the editing logic (pure Java, unit tested) in {@code core/}.
 */
public final class ConfigEditorMod {
    public static final String ID = "configeditor";

    public static final ModMetadata META = ModMetadata.builder(ID, "Config Editor GG", "1.0.0")
            .author("MyCelium")
            .website("https://www.curseforge.com/minecraft/mc-mods/config-editor-gg")
            .updateUrl("https://wiki.mycelium-gg.org/updates/configeditor.json")
            .build();

    public static ConfigValue<String> theme;
    public static ConfigValue<Boolean> monospace;
    public static ConfigValue<Integer> tabSize;
    public static ConfigValue<Boolean> autoClose;
    public static ConfigValue<Boolean> autoComplete;
    public static ConfigValue<Boolean> backups;
    public static ConfigValue<Boolean> whitespace;
    public static ConfigValue<Integer> scale;
    public static MycelConfig config;

    private ConfigEditorMod() {
    }

    /** Called once from each loader's entrypoint. */
    public static void init() {
        Mycel.initialize();
        Mycel.registerMod(META);

        ConfigBuilder builder = Mycel.config(META);
        theme = builder.stringValue("theme", "intellij_dark", 40,
                "Editor colors: intellij_dark, intellij_light, darcula, vscode_dark, vscode_light, one_dark, monokai, dracula, github_dark, solarized_light.");
        monospace = builder.booleanValue("monospace", false,
                "Draw the text in the game's monospace font (Unifont), so columns line up like in a code editor.");
        tabSize = builder.intValue("tab_size", 4, 1, 8, "Spaces one Tab adds, when the file does not show its own indent.");
        autoClose = builder.booleanValue("auto_close", true, "Typing an opening bracket or quote adds the closing one.");
        autoComplete = builder.booleanValue("auto_complete", true, "Show suggestions while typing. Ctrl+Space shows them any time.");
        backups = builder.booleanValue("backups", true,
                "Keep the last 10 versions of every file you save, in the configeditor/backups folder of the game.");
        whitespace = builder.booleanValue("show_whitespace", false, "Show spaces and tabs as faint dots and arrows.");
        scale = builder.intValue("editor_scale", 0, 0, 6,
                "Size of the editor: 0 picks one that fits a code editor (at most 3), 1 to 6 sets it like the GUI scale.");
        config = builder.build();
        ConfigEditorStats.start();
    }

    public static boolean isModEnabled() {
        return Mycel.isEnabled(ID);
    }
}
