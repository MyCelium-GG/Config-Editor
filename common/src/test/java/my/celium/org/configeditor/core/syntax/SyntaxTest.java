package my.celium.org.configeditor.core.syntax;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import org.junit.jupiter.api.Test;

class SyntaxTest {
    private static List<Problem> check(Syntax syntax, String text) {
        return syntax.check(Arrays.asList(text.split("\n", -1)));
    }

    private static List<Problem> errors(Syntax syntax, String text) {
        return check(syntax, text).stream().filter(Problem::isError).toList();
    }

    private static void ok(Syntax syntax, String text) {
        List<Problem> errors = errors(syntax, text);
        assertTrue(errors.isEmpty(), () -> "expected no errors, got " + errors + " for:\n" + text);
    }

    private static Problem bad(Syntax syntax, String text, int line, String part) {
        List<Problem> errors = errors(syntax, text);
        assertTrue(!errors.isEmpty(), () -> "expected an error for:\n" + text);
        Problem p = errors.get(0);
        assertEquals(line, p.line(), () -> "wrong line: " + p);
        assertTrue(p.message().contains(part), () -> "message '" + p.message() + "' lacks '" + part + "'");
        return p;
    }

    // ---- JSON ----

    @Test
    void jsonValid() {
        Syntax json = new JsonSyntax(false);
        ok(json, "{\n  \"a\": 1,\n  \"b\": [true, false, null, -1.5e3, \"x\\n\\u00e9\"],\n  \"c\": {}\n}");
        ok(json, "[]");
        ok(json, "\"just text\"");
    }

    @Test
    void jsonErrors() {
        Syntax json = new JsonSyntax(false);
        bad(json, "{\n  \"a\": 1,\n}", 2, "Remove the ','");
        bad(json, "{\n  \"a\": 1\n  \"b\": 2\n}", 2, "Missing ','");
        bad(json, "{\n  a: 1\n}", 1, "double quotes");
        bad(json, "{\"a\": yes}", 0, "Unknown value 'yes'");
        bad(json, "{\"a\": True}", 0, "lower case");
        bad(json, "{\"a\": 01}", 0, "can't start with 0");
        bad(json, "{\"a\": \"open}", 0, "never closed");
        bad(json, "{\"a\": 1", 0, "never closed with }");
        bad(json, "{\"a\" 1}", 0, "Missing ':'");
        bad(json, "{\"a\": \"\\q\"}", 0, "Unknown escape");
        bad(json, "", 0, "empty");
        bad(json, "{} {}", 0, "Extra text");
        bad(json, "{'a': 1}", 0, "Expected a key");
    }

    @Test
    void jsonCommentsWarnOnlyAndJson5Relaxed() {
        Syntax json = new JsonSyntax(false);
        List<Problem> p = check(json, "{\n  // hi\n  \"a\": 1\n}");
        assertEquals(1, p.size());
        assertEquals(Problem.Severity.WARNING, p.get(0).severity());
        Syntax json5 = new JsonSyntax(true);
        ok(json5, "{\n  // hi\n  a: 1, 'b': 'x', c: [1,2,],\n  d: +Infinity, e: 0x1F, /* x */\n}");
    }

    @Test
    void jsonDuplicateKeyWarns() {
        List<Problem> p = check(new JsonSyntax(false), "{\"a\": 1, \"a\": 2}");
        assertEquals(1, p.size());
        assertTrue(p.get(0).message().contains("already used"));
    }

    @Test
    void jsonDeepNestingDoesNotOverflow() {
        String deep = "[".repeat(100000) + "]".repeat(100000);
        bad(new JsonSyntax(false), deep, 0, "Nested too deep");
    }

    // ---- TOML ----

    private static final String FORGE = """
            #General settings
            [general]
            \t#Whether the thing is on
            \tenabled = true
            \t#Range: 1 ~ 64
            \tradius = 16
            \tspeed = 1.5
            \tname = "Steve"
            \tpath = 'C:\\Users\\x'
            \tlist = ["a", "b",
            \t  # comment inside
            \t  "c",
            \t]
            \tinline = { x = 1, y.z = "q" }
            \twhen = 1979-05-27T07:32:00Z
            \tday = 1979-05-27 07:32:00
            \thex = 0xDEAD_beef
            \tbig = 1_000_000
            \tnope = -inf
            \tml = \"\"\"
            line one
            line \\
              two\"\"\"
            [[items]]
            id = 1
            [[items]]
            id = 2
            [items.sub]
            k = 1
            ["quoted key"]
            "a.b" = 1
            a.b = 2
            """;

    @Test
    void tomlValid() {
        ok(new TomlSyntax(), FORGE);
    }

    @Test
    void tomlErrors() {
        Syntax toml = new TomlSyntax();
        bad(toml, "a = hello world", 0, "Text values need quotes: \"hello world\"");
        bad(toml, "a = True", 0, "lower case");
        bad(toml, "a = 1\na = 2", 1, "set twice");
        bad(toml, "[x]\n[x]", 1, "defined twice");
        bad(toml, "a: 1", 0, "not ':'");
        bad(toml, "a =", 0, "value is missing");
        bad(toml, "a = \"open", 0, "never closed");
        bad(toml, "a = [1, 2", 0, "never closed");
        bad(toml, "a = [1 2]", 0, "Missing ','");
        bad(toml, "a = 1 b = 2", 0, "Unexpected text");
        bad(toml, "a = 007", 0, "can't start with 0");
        bad(toml, "a = 1.5f", 0, "no type letter");
        bad(toml, "[a\nb = 1", 0, "Expected ']'");
        bad(toml, "max speed = 5", 0, "can't contain spaces");
        bad(toml, "a = \"\\q\"", 0, "Unknown escape");
        bad(toml, "a = 1\n[a]", 1, "already a value");
        bad(toml, "a = {x = 1,}", 0, "Remove the ','");
        bad(toml, "x = 1\n[t]\ny = \"ok\"\nz = nope", 3, "Text values need quotes");
    }

    @Test
    void tomlReportsEveryBrokenLine() {
        List<Problem> errors = errors(new TomlSyntax(), "a = x\nb = 1\nc = y\nd = 2");
        assertEquals(2, errors.size());
        assertEquals(0, errors.get(0).line());
        assertEquals(2, errors.get(1).line());
    }

    @Test
    void tomlSameKeyInDifferentTablesIsFine() {
        ok(new TomlSyntax(), "[a]\nx = 1\n[b]\nx = 1\n[a.c]\nx = 1");
    }

    // ---- YAML ----

    @Test
    void yamlValid() {
        ok(new YamlSyntax(), """
                # comment
                server:
                  name: "My server"
                  port: 25565
                  motd: >
                    folded text
                    goes on: here
                  tags: [a, b, "c"]
                  map: {a: 1, b: 2}
                  list:
                    - one
                    - two: 2
                      three: 3
                    -   four
                  url: https://example.com/a:b
                other: 'it''s'
                ---
                again: true
                """);
    }

    @Test
    void yamlErrors() {
        Syntax yaml = new YamlSyntax();
        bad(yaml, "a:\n\tb: 1", 1, "tabs");
        bad(yaml, "a:\n  b: 1\n c: 2", 2, "Bad indentation");
        bad(yaml, "a: 1\n  b: 2", 1, "Unexpected indentation");
        bad(yaml, "a: \"open", 0, "never closed");
        bad(yaml, "a: [1, 2", 0, "never closed");
        bad(yaml, "a: b: c", 0, "needs quotes");
        bad(yaml, "a: @x", 0, "can't start with @");
    }

    @Test
    void yamlDuplicateKeyWarns() {
        List<Problem> p = check(new YamlSyntax(), "a: 1\nb:\n  c: 1\n  c: 2\na: 3");
        assertEquals(2, p.size());
    }

    // ---- properties / ini / braces ----

    @Test
    void propertiesAndOptions() {
        Syntax props = new PropertiesSyntax(false);
        ok(props, "# comment\n! also\nkey=value\nother: v\nspaced key\\ x = 1\nmulti = a \\\n  b\nversion:4325\nlang:en_us");
        List<Problem> p = check(props, "a=1\na=2");
        assertEquals(1, p.size());
        bad(props, "a=\\u12", 0, "four hex digits");
    }

    @Test
    void ini() {
        Syntax ini = new PropertiesSyntax(true);
        ok(ini, "; comment\n[section]\nkey = value ; note\n[other]\nkey = 2");
        bad(ini, "[open\nkey=1", 0, "never closed");
    }

    @Test
    void braces() {
        Syntax cfg = new BraceSyntax(false, "# ");
        ok(cfg, "# Configuration file\ngeneral {\n    B:enabled=true\n    S:list <\n        a\n     >\n}\n");
        bad(cfg, "general {\n  B:x=true\n", 0, "never closed");
        bad(cfg, "a {\n]\n", 1, "Expected }");
    }

    // ---- coloring ----

    private static List<Token> lex(Syntax syntax, String line) {
        List<Token> out = new ArrayList<>();
        syntax.lex(line, 0, out);
        return out;
    }

    private static TokenType typeAt(List<Token> tokens, int col) {
        for (Token t : tokens) {
            if (col >= t.start() && col < t.end()) {
                return t.type();
            }
        }
        return TokenType.TEXT;
    }

    @Test
    void colors() {
        List<Token> json = lex(new JsonSyntax(false), "  \"key\": \"value\", \"n\": 12, \"b\": true // c");
        assertEquals(TokenType.KEY, typeAt(json, 3));
        assertEquals(TokenType.STRING, typeAt(json, 11));
        assertEquals(TokenType.NUMBER, typeAt(json, 23));
        assertEquals(TokenType.KEYWORD, typeAt(json, 33));
        assertEquals(TokenType.COMMENT, typeAt(json, 38));

        List<Token> toml = lex(new TomlSyntax(), "speed = 1.5 # fast");
        assertEquals(TokenType.KEY, typeAt(toml, 0));
        assertEquals(TokenType.NUMBER, typeAt(toml, 8));
        assertEquals(TokenType.COMMENT, typeAt(toml, 13));
        assertEquals(TokenType.SECTION, typeAt(lex(new TomlSyntax(), "[general]"), 2));

        List<Token> yaml = lex(new YamlSyntax(), "  - name: on # c");
        assertEquals(TokenType.PUNCT, typeAt(yaml, 2));
        assertEquals(TokenType.KEY, typeAt(yaml, 4));
        assertEquals(TokenType.KEYWORD, typeAt(yaml, 10));
        assertEquals(TokenType.COMMENT, typeAt(yaml, 13));

        List<Token> props = lex(new PropertiesSyntax(false), "fov:0.5");
        assertEquals(TokenType.KEY, typeAt(props, 0));
        assertEquals(TokenType.NUMBER, typeAt(props, 4));
    }

    @Test
    void multiLineStateCarriesOver() {
        Highlighting h = new Highlighting(new TomlSyntax());
        h.update(List.of("a = \"\"\"", "inside = 1", "\"\"\"", "b = 2"));
        assertEquals(TokenType.STRING, typeAt(h.tokens(1), 0));
        assertEquals(TokenType.KEY, typeAt(h.tokens(3), 0));
        Highlighting j = new Highlighting(new JsonSyntax(true));
        j.update(List.of("/* start", "\"x\": 1", "end */ \"y\": 2"));
        assertEquals(TokenType.COMMENT, typeAt(j.tokens(1), 1));
        assertEquals(TokenType.KEY, typeAt(j.tokens(2), 8));
    }

    @Test
    void languagesByName() {
        assertEquals(Language.PROPERTIES, Language.forFile("options.txt"));
        assertEquals(Language.TOML, Language.forFile("sodium-extra.TOML"));
        assertEquals(Language.JSON, Language.forFile("pack.mcmeta"));
        assertEquals(Language.JSON5, Language.forFile("x.json5"));
        assertEquals(Language.YAML, Language.forFile("a.yml"));
        assertEquals(null, Language.forFile("mod.jar"));
        assertEquals(null, Language.forFile("level.dat"));
    }

    /** Random garbage must never crash a lexer or a check. */
    @Test
    void fuzz() {
        java.util.Random random = new java.util.Random(1);
        String alphabet = "{}[]()\"'\\:=#,.;!-+_ \tab01ex/*|>&@\u00e9\n";
        for (Language language : Language.values()) {
            Syntax syntax = language.syntax();
            for (int round = 0; round < 400; round++) {
                StringBuilder b = new StringBuilder();
                int len = random.nextInt(200);
                for (int i = 0; i < len; i++) {
                    b.append(alphabet.charAt(random.nextInt(alphabet.length())));
                }
                List<String> lines = Arrays.asList(b.toString().split("\n", -1));
                syntax.check(lines);
                Highlighting h = new Highlighting(syntax);
                h.update(lines);
                for (int i = 0; i < lines.size(); i++) {
                    int last = 0;
                    for (Token t : h.tokens(i)) {
                        assertTrue(t.start() >= last && t.end() <= lines.get(i).length() && t.end() > t.start(),
                                () -> language + " bad token " + t + " in " + lines);
                        last = t.end();
                    }
                }
                for (Problem p : syntax.check(lines)) {
                    assertTrue(p.line() >= 0 && p.line() < lines.size(), () -> language + " bad problem line " + p);
                }
            }
        }
    }
}
