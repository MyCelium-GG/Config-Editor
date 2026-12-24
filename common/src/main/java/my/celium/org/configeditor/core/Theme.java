package my.celium.org.configeditor.core;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;

import my.celium.org.configeditor.core.syntax.TokenType;

/**
 * An editor color scheme: the editor itself, the panels around it and one color per kind of
 * token. The built-in ones copy the defaults of well-known editors. Colors are 0xRRGGBB.
 */
public record Theme(String id, String name, boolean dark,
                    int background, int foreground, int gutter, int lineNumber, int lineNumberActive,
                    int currentLine, int selection, int caret, int match, int bracket,
                    int panel, int panelAlt, int border, int panelText, int faint, int accent, int hover,
                    int error, int warning, int ok, Map<TokenType, Integer> tokens) {

    /** The IntelliJ themes draw tabs like IntelliJ (underlined) instead of like VS Code. */
    public boolean intellij() {
        return id.startsWith("intellij") || id.equals("darcula");
    }

    public int color(TokenType type) {
        return tokens.getOrDefault(type, foreground);
    }

    private static Map<TokenType, Integer> map(int fg, int key, int string, int number, int keyword, int comment,
                                               int punct, int section, int escape, int invalid) {
        Map<TokenType, Integer> m = new EnumMap<>(TokenType.class);
        m.put(TokenType.TEXT, fg);
        m.put(TokenType.KEY, key);
        m.put(TokenType.STRING, string);
        m.put(TokenType.NUMBER, number);
        m.put(TokenType.KEYWORD, keyword);
        m.put(TokenType.COMMENT, comment);
        m.put(TokenType.PUNCT, punct);
        m.put(TokenType.SECTION, section);
        m.put(TokenType.ESCAPE, escape);
        m.put(TokenType.INVALID, invalid);
        return m;
    }

    /**
     * IntelliJ IDEA's dark default since 2025.3 ("Islands Dark"). Colors from JetBrains'
     * IslandSchemeDark.xml and ManyIslandsDark.theme.json in intellij-community.
     */
    public static final Theme INTELLIJ_DARK = new Theme("intellij_dark", "IntelliJ Dark", true,
            0x191A1C, 0xBCBEC4, 0x191A1C, 0x4B5059, 0xA1A3AB,
            0x1F2024, 0x214283, 0xCED0D6, 0x114957, 0x43454A,
            0x191A1C, 0x26282C, 0x26282C, 0xD1D3D9, 0x73767C, 0x3871E1, 0x2E2F31,
            0xFA6675, 0xF2C55C, 0x6DB083,
            map(0xBCBEC4, 0xC77DBB, 0x6AAB73, 0x2AACB8, 0xCF8E6D, 0x7A7E85, 0xBCBEC4, 0xCF8E6D, 0xCF8E6D, 0xF75464));

    /**
     * IntelliJ IDEA's light default ("Islands Light"). Colors from JetBrains' expUI_lightScheme.xml
     * and ManyIslandsLight.theme.json in intellij-community.
     */
    public static final Theme INTELLIJ_LIGHT = new Theme("intellij_light", "IntelliJ Light", false,
            0xFFFFFF, 0x080808, 0xFFFFFF, 0xAEB3C2, 0x767A8A,
            0xF5F8FE, 0xA6D2FF, 0x000000, 0xFCD47E, 0x93D9D9,
            0xFFFFFF, 0xE9EAEE, 0xE9EAEE, 0x000000, 0x73767C, 0x3871E1, 0xEDEDED,
            0xE55757, 0xC29E4A, 0x5FB865,
            map(0x080808, 0x871094, 0x067D17, 0x1750EB, 0x0033B3, 0x8C8C8C, 0x080808, 0x0033B3, 0x0037A6, 0xF50000));

    /** IntelliJ IDEA's old dark default (Darcula, before the New UI). */
    public static final Theme DARCULA = new Theme("darcula", "IntelliJ Darcula (classic)", true,
            0x2B2B2B, 0xA9B7C6, 0x313335, 0x606366, 0xA4A3A3,
            0x323232, 0x214283, 0xBBBBBB, 0x32593D, 0x3B514D,
            0x3C3F41, 0x313335, 0x323232, 0xBBBBBB, 0x787878, 0x4A88C7, 0x4B4D4F,
            0xFF6B68, 0xBE9117, 0x499C54,
            map(0xA9B7C6, 0x9876AA, 0x6A8759, 0x6897BB, 0xCC7832, 0x808080, 0xA9B7C6, 0xCC7832, 0xCC7832, 0xBC3F3C));

    /** Visual Studio Code's dark default (Dark+ / Dark Modern). */
    public static final Theme VSCODE_DARK = new Theme("vscode_dark", "VS Code Dark+", true,
            0x1E1E1E, 0xD4D4D4, 0x1E1E1E, 0x858585, 0xC6C6C6,
            0x2A2D2E, 0x264F78, 0xAEAFAD, 0x623315, 0x3A3D41,
            0x252526, 0x2D2D2D, 0x3C3C3C, 0xCCCCCC, 0x8B8B8B, 0x007ACC, 0x2A2D2E,
            0xF14C4C, 0xCCA700, 0x89D185,
            map(0xD4D4D4, 0x9CDCFE, 0xCE9178, 0xB5CEA8, 0x569CD6, 0x6A9955, 0xD4D4D4, 0x4EC9B0, 0xD7BA7D, 0xF44747));

    /** Visual Studio Code's light default (Light+). */
    public static final Theme VSCODE_LIGHT = new Theme("vscode_light", "VS Code Light+", false,
            0xFFFFFF, 0x000000, 0xFFFFFF, 0x237893, 0x0B216F,
            0xF3F3F3, 0xADD6FF, 0x000000, 0xF8C9AB, 0xDBDBDB,
            0xF3F3F3, 0xECECEC, 0xE5E5E5, 0x333333, 0x6F6F6F, 0x005FB8, 0xE8E8E8,
            0xE51400, 0xBF8803, 0x388A34,
            map(0x000000, 0x0451A5, 0xA31515, 0x098658, 0x0000FF, 0x008000, 0x000000, 0x267F99, 0xEE0000, 0xCD3131));

    /** Sublime Text's classic. */
    public static final Theme MONOKAI = new Theme("monokai", "Monokai", true,
            0x272822, 0xF8F8F2, 0x272822, 0x90908A, 0xC2C2BF,
            0x3E3D32, 0x49483E, 0xF8F8F0, 0x5E5D4F, 0x4D4C40,
            0x1E1F1C, 0x2D2E27, 0x3B3C35, 0xF8F8F2, 0x90908A, 0xA6E22E, 0x3E3D32,
            0xF92672, 0xE6DB74, 0xA6E22E,
            map(0xF8F8F2, 0xA6E22E, 0xE6DB74, 0xAE81FF, 0xF92672, 0x88846F, 0xF8F8F2, 0x66D9EF, 0xAE81FF, 0xF92672));

    /** Atom's One Dark, as many people know it from VS Code. */
    public static final Theme ONE_DARK = new Theme("one_dark", "One Dark", true,
            0x282C34, 0xABB2BF, 0x282C34, 0x495162, 0xABB2BF,
            0x2C313C, 0x3E4451, 0x528BFF, 0x42557B, 0x515A6B,
            0x21252B, 0x2C313A, 0x181A1F, 0xD7DAE0, 0x7F848E, 0x528BFF, 0x2C313A,
            0xE06C75, 0xE5C07B, 0x98C379,
            map(0xABB2BF, 0xE06C75, 0x98C379, 0xD19A66, 0xC678DD, 0x7F848E, 0xABB2BF, 0xE5C07B, 0x56B6C2, 0xE06C75));

    /** Dracula. */
    public static final Theme DRACULA = new Theme("dracula", "Dracula", true,
            0x282A36, 0xF8F8F2, 0x282A36, 0x6272A4, 0xF8F8F2,
            0x343746, 0x44475A, 0xF8F8F2, 0x55586E, 0x51536A,
            0x21222C, 0x343746, 0x191A21, 0xF8F8F2, 0x6272A4, 0xBD93F9, 0x343746,
            0xFF5555, 0xF1FA8C, 0x50FA7B,
            map(0xF8F8F2, 0x8BE9FD, 0xF1FA8C, 0xBD93F9, 0xFF79C6, 0x6272A4, 0xF8F8F2, 0x50FA7B, 0xFF79C6, 0xFF5555));

    /** GitHub's dark default. */
    public static final Theme GITHUB_DARK = new Theme("github_dark", "GitHub Dark", true,
            0x0D1117, 0xE6EDF3, 0x0D1117, 0x6E7681, 0xE6EDF3,
            0x161B22, 0x264F78, 0xE6EDF3, 0x5C4A1E, 0x30363D,
            0x010409, 0x161B22, 0x30363D, 0xE6EDF3, 0x7D8590, 0x2F81F7, 0x161B22,
            0xF85149, 0xD29922, 0x3FB950,
            map(0xE6EDF3, 0x7EE787, 0xA5D6FF, 0x79C0FF, 0xFF7B72, 0x8B949E, 0xE6EDF3, 0xD2A8FF, 0x79C0FF, 0xFFA198));

    /** Solarized Light. */
    public static final Theme SOLARIZED_LIGHT = new Theme("solarized_light", "Solarized Light", false,
            0xFDF6E3, 0x657B83, 0xEEE8D5, 0x93A1A1, 0x586E75,
            0xEEE8D5, 0xD3CBB7, 0x657B83, 0xF4D58F, 0xD3CBB7,
            0xEEE8D5, 0xE4DDC8, 0xD3CBB7, 0x586E75, 0x93A1A1, 0x268BD2, 0xE4DDC8,
            0xDC322F, 0xB58900, 0x859900,
            map(0x657B83, 0x268BD2, 0x2AA198, 0xD33682, 0x859900, 0x93A1A1, 0x657B83, 0xCB4B16, 0xCB4B16, 0xDC322F));

    public static final List<Theme> ALL = List.of(INTELLIJ_DARK, INTELLIJ_LIGHT, DARCULA, VSCODE_DARK, VSCODE_LIGHT, ONE_DARK, MONOKAI,
            DRACULA, GITHUB_DARK, SOLARIZED_LIGHT);

    public static Theme byId(String id) {
        for (Theme theme : ALL) {
            if (theme.id.equals(id)) {
                return theme;
            }
        }
        return INTELLIJ_DARK;
    }

    /** The next theme in the list, for a quick "cycle themes" click. */
    public Theme next() {
        return ALL.get((ALL.indexOf(this) + 1) % ALL.size());
    }
}
