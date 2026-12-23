package my.celium.org.configeditor.core.syntax;

import java.util.List;

/** Walks the lines of a file char by char, with a '\n' between lines, for the syntax checks. */
final class TextCursor {
    private final List<String> lines;
    int line;
    int col;

    TextCursor(List<String> lines) {
        this.lines = lines;
    }

    boolean atEnd() {
        return line >= lines.size() || line == lines.size() - 1 && col >= lines.get(line).length();
    }

    /** The char here, '\n' at a line end, or 0 at the end of the file. */
    char peek() {
        return peek(0);
    }

    char peek(int ahead) {
        int l = line;
        int c = col;
        for (int i = 0; i < ahead; i++) {
            if (l >= lines.size()) {
                return 0;
            }
            if (c < lines.get(l).length()) {
                c++;
            } else {
                l++;
                c = 0;
            }
        }
        if (l >= lines.size()) {
            return 0;
        }
        String text = lines.get(l);
        if (c < text.length()) {
            return text.charAt(c);
        }
        return l == lines.size() - 1 ? 0 : '\n';
    }

    char next() {
        char c = peek();
        if (line < lines.size()) {
            if (col < lines.get(line).length()) {
                col++;
            } else if (line < lines.size() - 1) {
                line++;
                col = 0;
            }
        }
        return c;
    }

    String rest() {
        return line < lines.size() ? lines.get(line).substring(Math.min(col, lines.get(line).length())) : "";
    }

    String lineText() {
        return line < lines.size() ? lines.get(line) : "";
    }
}
