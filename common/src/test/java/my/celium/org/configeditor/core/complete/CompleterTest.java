package my.celium.org.configeditor.core.complete;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;
import java.util.List;

import org.junit.jupiter.api.Test;

import my.celium.org.configeditor.core.Pos;
import my.celium.org.configeditor.core.syntax.Language;
import my.celium.org.configeditor.core.syntax.Problem;

class CompleterTest {
    static final Schema SCHEMA = new Schema("Test Mod", List.of(
            new Field("", "enableUpdateChecker", Field.Type.BOOLEAN, "true", "Checks for updates.", 0, 0, null, 0),
            new Field("", "shareStats", Field.Type.BOOLEAN, "false", "Sends stats.", 0, 0, null, 0),
            new Field("", "radius", Field.Type.INTEGER, "8", "How far.", 1, 64, null, 0),
            new Field("", "slotStyle", Field.Type.CHOICE, "\"GLOW\"", "Look.", 0, 0, List.of("GLOW", "OUTLINE", "FILL"), 0),
            new Field("", "items", Field.Type.TEXT_LIST, "[\"minecraft:stone\"]", "Items.", 0, 0, null, 0),
            new Field("sidebar", "title", Field.Type.TEXT, "\"Server\"", "Title.", 0, 0, null, 32),
            new Field("sidebar", "lines", Field.Type.INTEGER, "5", "Lines.", 1, 15, null, 0)));

    static final List<IdEntry> IDS = List.of(
            new IdEntry("minecraft:diamond", "Item", null),
            new IdEntry("minecraft:diamond_block", "Item, Block", null),
            new IdEntry("minecraft:stone", "Item, Block", null),
            new IdEntry("minecraft:zombie", "Entity", null));

    /** Text with a | where the caret is. */
    static Completion at(String text, Language lang, Schema schema, boolean explicit) {
        int i = text.indexOf('|');
        String clean = text.substring(0, i) + text.substring(i + 1);
        String before = text.substring(0, i);
        int line = (int) before.chars().filter(c -> c == '\n').count();
        int col = before.length() - before.lastIndexOf('\n') - 1;
        return Completer.complete(Arrays.asList(clean.split("\n", -1)), new Pos(line, col), lang, schema, IDS, explicit);
    }

    static List<String> labels(Completion c) {
        return c.items().stream().map(Suggestion::label).toList();
    }

    @Test
    void settingNamesFromTheMod() {
        Completion c = at("{\n  \"ena|\"\n}", Language.JSON, SCHEMA, false);
        assertNotNull(c);
        Suggestion s = c.items().get(0);
        assertEquals("enableUpdateChecker", s.label());
        assertEquals("\"enableUpdateChecker\": ", s.insert());
        assertTrue(s.reopen());
        assertEquals(2, c.start());
        assertEquals(7, c.end());
    }

    @Test
    void unquotedKeyGetsQuotes() {
        Completion c = at("{\n  rad|\n}", Language.JSON, SCHEMA, false);
        assertEquals("\"radius\": 8", c.items().get(0).insert());
        assertEquals(1, c.items().get(0).select());
    }

    @Test
    void settingsAlreadyThereAreLeftOut() {
        Completion c = at("{\n  \"shareStats\": true,\n  |\n}", Language.JSON, SCHEMA, true);
        assertFalse(labels(c).contains("shareStats"));
        assertTrue(labels(c).contains("enableUpdateChecker"));
        assertTrue(labels(c).contains("sidebar"));
    }

    @Test
    void wordStartsAndInitialsMatch() {
        assertNotNull(Matcher.match("enableUpdateChecker", "upd"));
        assertNotNull(Matcher.match("enableUpdateChecker", "euc"));
        assertNull(Matcher.match("enableUpdateChecker", "xyz"));
        assertTrue(Matcher.match("radius", "ra")[0] < Matcher.match("enableUpdateChecker", "upd")[0]);
    }

    @Test
    void booleanValues() {
        Completion c = at("{\n  \"shareStats\": |\n}", Language.JSON, SCHEMA, true);
        assertEquals(List.of("false", "true"), labels(c));
    }

    @Test
    void choiceValuesInQuotes() {
        Completion c = at("{\n  \"slotStyle\": \"ou|\"\n}", Language.JSON, SCHEMA, false);
        assertEquals("OUTLINE", c.items().get(0).label());
        assertEquals("\"OUTLINE\"", c.items().get(0).insert());
        assertEquals(15, c.start());
        assertEquals(19, c.end());
    }

    @Test
    void settingsInsideAGroup() {
        Completion c = at("{\n  \"sidebar\": {\n    \"t|\"\n  }\n}", Language.JSON, SCHEMA, false);
        assertEquals(List.of("title"), labels(c));
        assertEquals("\"title\": \"Server\"", c.items().get(0).insert());
    }

    @Test
    void missingCommaBeforeIsAdded() {
        Completion c = at("{\n  \"shareStats\": true\n  \"rad|\n}", Language.JSON, SCHEMA, false);
        assertEquals(new Pos(1, 20), c.commaAt());
    }

    @Test
    void commaAfterWhenAKeyFollows() {
        Completion c = at("{\n  |\n  \"shareStats\": true\n}", Language.JSON, SCHEMA, true);
        assertTrue(c.commaAfter());
        Completion d = at("{\n  \"shareStats\": true,\n  |\n}", Language.JSON, SCHEMA, true);
        assertFalse(d.commaAfter());
    }

    @Test
    void keyWithColonAlreadyThereOnlyReplacesTheKey() {
        Completion c = at("{\n  \"shar|\": true\n}", Language.JSON, SCHEMA, false);
        assertEquals("\"shareStats\"", c.items().get(0).insert());
    }

    @Test
    void gameNamesInLists() {
        Completion c = at("{\n  \"items\": [\"dia|\"]\n}", Language.JSON, SCHEMA, false);
        assertEquals("minecraft:diamond", c.items().get(0).label());
        assertEquals("\"minecraft:diamond\"", c.items().get(0).insert());
    }

    @Test
    void gameNamesAfterANamespaceAnywhere() {
        Completion c = at("{\n  \"something\": \"minecraft:zo|\"\n}", Language.JSON, null, false);
        assertEquals("minecraft:zombie", c.items().get(0).label());
    }

    @Test
    void otherFilesUseTheirOwnKeysAndValues() {
        Completion c = at("{\n  \"a\": {\"color\": \"red\"},\n  \"b\": {\"co|\"}\n}", Language.JSON, null, false);
        assertEquals("color", c.items().get(0).label());
        Completion v = at("{\n  \"a\": {\"color\": \"red\"},\n  \"b\": {\"color\": \"r|\"}\n}", Language.JSON, null, false);
        assertEquals("red", v.items().get(0).label());
        assertEquals("\"red\"", v.items().get(0).insert());
    }

    @Test
    void tomlKeysAndValues() {
        String toml = "[general]\nenabled = true\nmode = \"fast\"\n[other]\nen|";
        Completion c = at(toml, Language.TOML, null, false);
        assertEquals("enabled", c.items().get(0).label());
        assertEquals("enabled = ", c.items().get(0).insert());
        Completion v = at("[a]\nmode = \"fast\"\n[b]\nmode = \"f|\"", Language.TOML, null, false);
        assertEquals("\"fast\"", v.items().get(0).label());
    }

    @Test
    void yamlKeysInTheirSection() {
        String yaml = "server:\n  port: 25565\n  motd: hi\nclient:\n  po|";
        Completion c = at(yaml, Language.YAML, null, false);
        assertEquals("port", c.items().get(0).label());
        assertEquals("port: ", c.items().get(0).insert());
    }

    @Test
    void propertiesValues() {
        Completion c = at("difficulty=easy\npvp=true\nhardcore=f|", Language.PROPERTIES, null, false);
        assertEquals("false", c.items().get(0).label());
    }

    @Test
    void plainTextWords() {
        Completion c = at("hello wonderful world\nwon|", Language.TEXT, null, false);
        assertEquals("wonderful", c.items().get(0).label());
    }

    @Test
    void nothingWhenTheOnlyMatchIsTyped() {
        assertNull(at("{\n  \"shareStats\": true|\n}", Language.JSON, SCHEMA, false));
    }

    @Test
    void checksValuesLikeMycel() {
        List<String> lines = List.of(
                "{",
                "  \"mycel_config_version\": 1,",
                "  \"enableUpdateChekcer\": true,",
                "  \"shareStats\": maybe,",
                "  \"radius\": 100,",
                "  \"slotStyle\": \"SPARKLE\",",
                "  \"sidebar\": { \"lines\": 3, \"color\": 1 }",
                "}");
        List<Problem> ps = SchemaCheck.check(lines, SCHEMA);
        assertEquals(5, ps.size(), ps.toString());
        assertTrue(ps.get(0).message().contains("Did you mean \"enableUpdateChecker\""), ps.get(0).message());
        assertFalse(ps.get(0).isError());
        assertTrue(ps.get(1).isError() && ps.get(1).message().contains("true or false"));
        assertTrue(!ps.get(2).isError() && ps.get(2).message().contains("uses 64"), ps.get(2).message());
        assertTrue(ps.get(3).isError() && ps.get(3).message().contains("GLOW, OUTLINE, FILL"));
        assertTrue(ps.get(4).message().contains("no setting \"color\" in \"sidebar\""), ps.get(4).message());
        assertEquals(2, ps.get(0).line());
    }

    @Test
    void validFileHasNoProblems() {
        List<String> lines = List.of("{", "  \"shareStats\": \"true\",", "  \"radius\": 64,", "  \"slotStyle\": \"glow\",",
                "  \"items\": [\"minecraft:dirt\"],", "  \"sidebar\": {\"title\": \"Hi\"}", "}");
        assertEquals(List.of(), SchemaCheck.check(lines, SCHEMA));
    }
}
