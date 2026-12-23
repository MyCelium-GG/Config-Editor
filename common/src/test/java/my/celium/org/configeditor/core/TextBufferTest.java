package my.celium.org.configeditor.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.concurrent.atomic.AtomicLong;

import org.junit.jupiter.api.Test;

class TextBufferTest {
    private final AtomicLong now = new AtomicLong(1000);

    private TextBuffer buffer(String text) {
        return new TextBuffer(text, now::get);
    }

    @Test
    void typingJoinsOneUndoStepAndUndoRestoresClean() {
        TextBuffer b = buffer("a = 1");
        b.setCaret(new Pos(0, 5), false);
        for (char c : "23".toCharArray()) {
            b.type(String.valueOf(c));
            now.addAndGet(100);
        }
        assertEquals("a = 123", b.text());
        assertTrue(b.dirty());
        b.undo();
        assertEquals("a = 1", b.text());
        assertFalse(b.dirty());
        b.redo();
        assertEquals("a = 123", b.text());
        assertTrue(b.dirty());
    }

    @Test
    void pauseOrSaveStartsNewUndoStep() {
        TextBuffer b = buffer("");
        b.type("a");
        now.addAndGet(5000);
        b.type("b");
        b.undo();
        assertEquals("a", b.text());
        b.type("c");
        b.markSaved();
        b.type("d");
        b.undo();
        assertEquals("ac", b.text());
        assertFalse(b.dirty());
    }

    @Test
    void multiLineReplaceAndUndo() {
        TextBuffer b = buffer("one\ntwo\nthree");
        b.select(new Pos(0, 1), new Pos(2, 2));
        b.type("X");
        assertEquals("oXree", b.text());
        assertEquals(1, b.lineCount());
        b.undo();
        assertEquals("one\ntwo\nthree", b.text());
        assertEquals(new Pos(2, 2), b.caret());
        assertEquals(new Pos(0, 1), b.anchor());
    }

    @Test
    void pasteNormalizesLineBreaks() {
        TextBuffer b = buffer("");
        b.paste("a\r\nb\rc");
        assertEquals("a\nb\nc", b.text());
        assertEquals(new Pos(2, 1), b.caret());
    }

    @Test
    void backspaceRemovesEmptyPair() {
        TextBuffer b = buffer("x = \"\"");
        b.setCaret(new Pos(0, 5), false);
        b.deleteBackward(false);
        assertEquals("x = ", b.text());
    }

    @Test
    void backspaceJoinsLines() {
        TextBuffer b = buffer("ab\ncd");
        b.setCaret(new Pos(1, 0), false);
        b.deleteBackward(false);
        assertEquals("abcd", b.text());
        assertEquals(new Pos(0, 2), b.caret());
    }

    @Test
    void newlineKeepsIndentAndSplitsBrackets() {
        TextBuffer b = buffer("  \"a\": {}");
        b.setCaret(new Pos(0, 8), false);
        b.newline("  ");
        assertEquals("  \"a\": {\n    \n  }", b.text());
        assertEquals(new Pos(1, 4), b.caret());
    }

    @Test
    void indentAndOutdentSelection() {
        TextBuffer b = buffer("a\nb\nc");
        b.select(new Pos(0, 0), new Pos(1, 1));
        b.indentLines("  ", false);
        assertEquals("  a\n  b\nc", b.text());
        b.indentLines("  ", true);
        assertEquals("a\nb\nc", b.text());
    }

    @Test
    void toggleCommentBothWays() {
        TextBuffer b = buffer("  a = 1\n  b = 2");
        b.select(new Pos(0, 0), new Pos(1, 3));
        b.toggleComment("# ");
        assertEquals("  # a = 1\n  # b = 2", b.text());
        b.toggleComment("# ");
        assertEquals("  a = 1\n  b = 2", b.text());
    }

    @Test
    void duplicateAndDeleteAndMoveLines() {
        TextBuffer b = buffer("a\nb\nc");
        b.setCaret(new Pos(1, 1), false);
        b.duplicate();
        assertEquals("a\nb\nb\nc", b.text());
        assertEquals(new Pos(2, 1), b.caret());
        b.deleteLines();
        assertEquals("a\nb\nc", b.text());
        b.setCaret(new Pos(2, 0), false);
        b.moveLines(-1);
        assertEquals("a\nc\nb", b.text());
        assertEquals(1, b.caret().line());
        b.moveLines(-1);
        b.moveLines(-1);
        assertEquals("c\na\nb", b.text());
    }

    @Test
    void deleteLastLine() {
        TextBuffer b = buffer("a\nb");
        b.setCaret(new Pos(1, 0), false);
        b.deleteLines();
        assertEquals("a", b.text());
        b.deleteLines();
        assertEquals("", b.text());
    }

    @Test
    void cutWholeLineWithoutSelection() {
        TextBuffer b = buffer("a\nb\nc");
        b.setCaret(new Pos(1, 0), false);
        assertEquals("b\n", b.cut());
        assertEquals("a\nc", b.text());
    }

    @Test
    void wordMovesAndHome() {
        TextBuffer b = buffer("    max_speed = 10");
        b.setCaret(new Pos(0, 18), false);
        b.moveLeft(false, true);
        assertEquals(16, b.caret().col());
        b.moveLeft(false, true);
        assertEquals(14, b.caret().col());
        b.moveLeft(false, true);
        assertEquals(4, b.caret().col());
        b.moveHome(false);
        assertEquals(0, b.caret().col());
        b.moveHome(false);
        assertEquals(4, b.caret().col());
    }

    @Test
    void verticalMoveRemembersColumn() {
        TextBuffer b = buffer("long line here\nab\nlong line here");
        b.setCaret(new Pos(0, 10), false);
        b.moveVertical(1, false);
        assertEquals(new Pos(1, 2), b.caret());
        b.moveVertical(1, false);
        assertEquals(new Pos(2, 10), b.caret());
        b.moveVertical(5, false);
        assertEquals(b.end(), b.caret());
    }

    @Test
    void findAndReplaceAll() {
        TextBuffer b = buffer("Foo foo\nfoo");
        assertEquals(3, b.findAll("foo", false).size());
        assertEquals(2, b.findAll("foo", true).size());
        assertEquals(3, b.replaceAllMatches("foo", "bar", false));
        assertEquals("bar bar\nbar", b.text());
        b.undo();
        assertEquals("Foo foo\nfoo", b.text());
    }

    @Test
    void surrogatePairsMoveAsOne() {
        TextBuffer b = buffer("a\uD83D\uDE00b");
        b.setCaret(new Pos(0, 3), false);
        b.moveLeft(false, false);
        assertEquals(1, b.caret().col());
        b.deleteForward(false);
        assertEquals("ab", b.text());
    }

    @Test
    void manyEditsKeepConsistent() {
        java.util.Random random = new java.util.Random(42);
        TextBuffer b = buffer("start\n");
        StringBuilder log = new StringBuilder();
        for (int i = 0; i < 5000; i++) {
            int op = random.nextInt(10);
            Pos p = new Pos(random.nextInt(b.lineCount() + 2) - 1, random.nextInt(30) - 2);
            switch (op) {
                case 0 -> b.setCaret(p, random.nextBoolean());
                case 1 -> b.type(String.valueOf((char) ('a' + random.nextInt(26))));
                case 2 -> b.paste("x\ny");
                case 3 -> b.deleteBackward(random.nextBoolean());
                case 4 -> b.deleteForward(random.nextBoolean());
                case 5 -> b.newline("  ");
                case 6 -> b.undo();
                case 7 -> b.redo();
                case 8 -> b.moveLines(random.nextBoolean() ? 1 : -1);
                default -> b.indentLines("\t", random.nextBoolean());
            }
            now.addAndGet(random.nextInt(2000));
            assertEquals(b.caret(), b.clamp(b.caret()), "caret out of range after op " + op);
            log.setLength(0);
        }
        // Undo everything: back to the start.
        while (b.undo()) {
            // keep undoing
        }
        assertTrue(b.lineCount() >= 1);
    }

    @Test
    void undoAllRestoresOriginal() {
        java.util.Random random = new java.util.Random(7);
        TextBuffer b = buffer("alpha\nbeta\ngamma");
        for (int i = 0; i < 300; i++) {
            b.setCaret(new Pos(random.nextInt(b.lineCount()), random.nextInt(8)), false);
            switch (random.nextInt(6)) {
                case 0 -> b.type("z");
                case 1 -> b.deleteBackward(false);
                case 2 -> b.newline(" ");
                case 3 -> b.duplicate();
                case 4 -> b.toggleComment("# ");
                default -> b.moveLines(1);
            }
            now.addAndGet(50);
        }
        while (b.undo()) {
            // keep undoing
        }
        assertEquals("alpha\nbeta\ngamma", b.text());
        assertFalse(b.dirty());
    }

    @Test
    void commentWholeFileWhenFirstLineIsAComment() {
        TextBuffer b = buffer("#head\n[general]\n\tenabled = true\n");
        b.selectAll();
        b.toggleComment("# ");
        assertEquals("# #head\n# [general]\n# \tenabled = true\n", b.text());
        b.toggleComment("# ");
        assertEquals("#head\n[general]\n\tenabled = true\n", b.text());
    }
}
