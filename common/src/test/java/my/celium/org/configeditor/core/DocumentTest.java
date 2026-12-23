package my.celium.org.configeditor.core;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class DocumentTest {
    @TempDir
    Path dir;

    @Test
    void savesBackExactlyAsStored() throws Exception {
        byte[] original = "\uFEFFa = 1\r\nb = \"\u00e9\"\r\n".getBytes(StandardCharsets.UTF_8);
        Path file = dir.resolve("x.toml");
        Files.write(file, original);
        Document doc = Document.open(file, "x.toml");
        assertEquals("CRLF", doc.lineBreakName());
        assertEquals("UTF-8 BOM", doc.charsetName());
        assertEquals("a = 1\nb = \"\u00e9\"\n", doc.buffer().text());
        assertArrayEquals(original, doc.encode());
    }

    @Test
    void latin1RoundTripsAndSwitchesToUtf8WhenNeeded() throws Exception {
        byte[] original = {'k', '=', (byte) 0xE9, '\n'};
        Path file = dir.resolve("a.properties");
        Files.write(file, original);
        Document doc = Document.open(file, "a.properties");
        assertEquals("ISO-8859-1", doc.charsetName());
        assertArrayEquals(original, doc.encode());
        doc.buffer().setCaret(doc.buffer().end(), false);
        doc.buffer().type("\u20AC");
        byte[] saved = doc.encode();
        assertEquals("k=\u00e9\n\u20AC", new String(saved, StandardCharsets.UTF_8));
    }

    @Test
    void refusesBinaryAndHugeFiles() throws Exception {
        Path bin = dir.resolve("x.json");
        Files.write(bin, new byte[] {'{', 0, '}'});
        assertThrows(Document.OpenException.class, () -> Document.open(bin, "x.json"));
        Path big = dir.resolve("big.txt");
        Files.write(big, new byte[(int) Document.MAX_BYTES + 1]);
        assertThrows(Document.OpenException.class, () -> Document.open(big, "big.txt"));
    }

    @Test
    void saveWritesAtomicallyKeepsBackupsAndClearsDirty() throws Exception {
        Path file = dir.resolve("config").resolve("m.json");
        Files.createDirectories(file.getParent());
        Files.writeString(file, "{}");
        Path backups = dir.resolve("backups");
        Document doc = Document.open(file, "config/m.json");
        for (int i = 0; i < 13; i++) {
            doc.buffer().replaceAll("{\"n\": " + i + "}");
            assertTrue(doc.dirty());
            doc.save(backups);
            assertFalse(doc.dirty());
            Thread.sleep(2);
        }
        assertEquals("{\"n\": 12}", Files.readString(file));
        try (Stream<Path> list = Files.list(backups.resolve("config"))) {
            List<Path> kept = list.toList();
            assertEquals(10, kept.size());
        }
        try (Stream<Path> list = Files.list(file.getParent())) {
            assertEquals(1, list.count(), "no temp files left behind");
        }
        assertFalse(doc.changedOnDisk());
        Files.writeString(file, "{\"changed\": true}");
        assertTrue(doc.changedOnDisk());
        doc.reload();
        assertEquals("{\"changed\": true}", doc.buffer().text());
        assertFalse(doc.dirty());
        doc.buffer().undo();
        assertEquals("{\"n\": 12}", doc.buffer().text());
    }

    @Test
    void indentUnitFollowsFile() throws Exception {
        Path a = dir.resolve("a.json");
        Files.writeString(a, "{\n  \"a\": {\n    \"b\": 1\n  }\n}");
        assertEquals("  ", Document.open(a, "a.json").indentUnit(4));
        Path b = dir.resolve("b.toml");
        Files.writeString(b, "[a]\n\tx = 1\n\ty = 2");
        assertEquals("\t", Document.open(b, "b.toml").indentUnit(4));
    }

    @Test
    void problemsFollowEdits() throws Exception {
        Path a = dir.resolve("a.toml");
        Files.writeString(a, "a = 1");
        Document doc = Document.open(a, "a.toml");
        assertEquals(0, doc.errorCount());
        doc.buffer().replaceAll("a = oops");
        assertEquals(1, doc.errorCount());
    }

    @Test
    void treeShowsOnlyTextAndSearches() throws Exception {
        Files.createDirectories(dir.resolve("config/sodium"));
        Files.writeString(dir.resolve("config/sodium/options.json"), "{}");
        Files.writeString(dir.resolve("config/b.toml"), "");
        Files.createDirectories(dir.resolve("mods"));
        Files.writeString(dir.resolve("mods/x.json"), "{}");
        Files.createDirectories(dir.resolve("empty/deeper"));
        Files.write(dir.resolve("empty/deeper/x.dat"), new byte[] {1});
        Files.writeString(dir.resolve("options.txt"), "a:b");
        Files.writeString(dir.resolve("mod.jar"), "x");
        FileTree tree = new FileTree(dir);
        tree.openDefaults();
        List<String> names = tree.visibleRows().stream().map(n -> n.name).toList();
        assertEquals(List.of("config", "sodium", "b.toml", "options.txt"), names);
        List<Path> hits = tree.search("sod opt", 10);
        assertEquals(1, hits.size());
        assertEquals("config/sodium/options.json", tree.relative(hits.get(0)));
        assertTrue(tree.contains(dir.resolve("config/b.toml")));
        assertFalse(tree.contains(dir.resolve("../outside.toml")));
    }

    @Test
    void optionsTxtNeedsItsVersionLine() {
        assertEquals(null, Document.optionsVersion(java.util.List.of("version:4671", "fov:0.0")));
        assertTrue(Document.optionsVersion(java.util.List.of("fov:0.0")).isError());
        assertTrue(Document.optionsVersion(java.util.List.of("version:-['", "fov:0.0")).isError());
        assertTrue(Document.optionsVersion(java.util.List.of()).isError());
    }
}
