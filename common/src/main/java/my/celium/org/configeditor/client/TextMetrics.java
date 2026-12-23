package my.celium.org.configeditor.client;

import java.util.Arrays;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FontDescription;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.Identifier;

/**
 * Measures and draws editor text in either the normal Minecraft font or its monospace Unifont,
 * with tabs expanded to tab stops. Widths of single chars are cached, so finding the column under
 * the mouse stays cheap on long lines.
 */
final class TextMetrics {
    private static final Style MONO = Style.EMPTY.withFont(new FontDescription.Resource(Identifier.withDefaultNamespace("uniform")));

    private final Font font;
    private final boolean mono;
    private final int tabSize;
    private final int[] widths = new int[0x10000];

    TextMetrics(Font font, boolean mono, int tabSize) {
        this.font = font;
        this.mono = mono;
        this.tabSize = tabSize;
        Arrays.fill(widths, -1);
    }

    boolean sameAs(Font font, boolean mono, int tabSize) {
        return this.font == font && this.mono == mono && this.tabSize == tabSize;
    }

    int lineHeight() {
        return font.lineHeight;
    }

    int charWidth(char c) {
        int w = widths[c];
        if (w < 0) {
            String s = String.valueOf(c);
            w = mono ? font.width(Component.literal(s).withStyle(MONO)) : font.width(s);
            if (Character.isSurrogate(c)) {
                w = mono ? 4 : 3;
            }
            widths[c] = w;
        }
        return w;
    }

    private int tabWidth() {
        return Math.max(1, charWidth(' ') * tabSize);
    }

    /** The x offset of a column from the line's start, with tabs going to the next tab stop. */
    int x(String line, int col) {
        int x = 0;
        int end = Math.min(col, line.length());
        for (int i = 0; i < end; i++) {
            char c = line.charAt(i);
            if (c == '\t') {
                int tab = tabWidth();
                x = (x / tab + 1) * tab;
            } else {
                x += charWidth(c);
            }
        }
        return x;
    }

    /** The column nearest to an x offset (the caret goes to the closer side of a char). */
    int col(String line, int x) {
        if (x <= 0) {
            return 0;
        }
        int at = 0;
        for (int i = 0; i < line.length(); i++) {
            char c = line.charAt(i);
            int next;
            if (c == '\t') {
                int tab = tabWidth();
                next = (at / tab + 1) * tab;
            } else {
                next = at + charWidth(c);
            }
            if (x < (at + next) / 2.0) {
                return i;
            }
            if (x < next) {
                return i + 1;
            }
            at = next;
        }
        return line.length();
    }

    int width(String text) {
        return x(text, text.length());
    }

    /** Draws a piece of a line starting at column {@code from}; {@code baseX} is where the line starts. */
    void draw(GuiGraphicsExtractor gfx, String line, int from, int to, int baseX, int y, int rgb) {
        if (to <= from) {
            return;
        }
        int x = baseX + x(line, from);
        int segStart = from;
        for (int i = from; i <= to; i++) {
            if (i == to || line.charAt(i) == '\t') {
                if (i > segStart) {
                    String piece = line.substring(segStart, i);
                    if (mono) {
                        gfx.text(font, Component.literal(piece).withStyle(MONO), x, y, 0xFF000000 | rgb, false);
                    } else {
                        gfx.text(font, piece, x, y, 0xFF000000 | rgb, false);
                    }
                }
                if (i < to) {
                    x = baseX + x(line, i + 1);
                    segStart = i + 1;
                }
            } else {
                // Advance is computed from line start in x(); only reset after tabs.
                if (i == segStart) {
                    x = baseX + x(line, i);
                }
            }
        }
    }

    /** UI text (labels, buttons) always uses the normal font. */
    Font font() {
        return font;
    }
}
