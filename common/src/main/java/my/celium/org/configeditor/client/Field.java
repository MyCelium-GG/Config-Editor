package my.celium.org.configeditor.client;

import com.mojang.blaze3d.platform.InputConstants;

import my.celium.org.configeditor.compat.Keys;
import my.celium.org.configeditor.core.Pos;
import my.celium.org.configeditor.core.TextBuffer;
import my.celium.org.configeditor.core.Theme;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.input.KeyEvent;

/** A one-line text box drawn in the editor's theme (file filter, find, replace, go to line). */
final class Field {
    private static final int MAX_LENGTH = 500;

    final String hint;
    TextBuffer text = new TextBuffer("");
    int x;
    int y;
    int w;
    int h = 14;
    private int scroll;
    boolean error;

    Field(String hint) {
        this.hint = hint;
    }

    String value() {
        return text.line(0);
    }

    void set(String value) {
        text = new TextBuffer(value.replace("\n", " "));
        text.selectAll();
    }

    boolean contains(double mx, double my) {
        return mx >= x && mx < x + w && my >= y && my < y + h;
    }

    void click(Font font, double mx, boolean extend) {
        String v = value();
        int target = (int) mx - x - 4 + scroll;
        int col = 0;
        while (col < v.length() && font.width(v.substring(0, col + 1)) < target) {
            col++;
        }
        if (col < v.length() && target - font.width(v.substring(0, col)) > font.width(v.substring(0, col + 1)) - target) {
            col++;
        }
        text.setCaret(new Pos(0, col), extend);
    }

    /** Handles editing keys; returns whether the key was used. */
    boolean key(KeyEvent e) {
        boolean ctrl = e.hasControlDown();
        boolean shift = e.hasShiftDown();
        int key = e.key();
        if (e.isSelectAll()) {
            text.selectAll();
            return true;
        }
        if (e.isCopy()) {
            if (text.hasSelection()) {
                Minecraft.getInstance().keyboardHandler.setClipboard(text.selectedText());
            }
            return true;
        }
        if (e.isCut()) {
            if (text.hasSelection()) {
                Minecraft.getInstance().keyboardHandler.setClipboard(text.selectedText());
                text.type("");
            }
            return true;
        }
        if (e.isPaste()) {
            String clip = Minecraft.getInstance().keyboardHandler.getClipboard();
            clip = clip.replace("\r\n", " ").replace('\n', ' ').replace('\r', ' ').replace('\t', ' ');
            int room = MAX_LENGTH - value().length() + text.selectedText().length();
            if (clip.length() > room) {
                clip = clip.substring(0, Math.max(0, room));
            }
            text.paste(clip);
            return true;
        }
        if (ctrl && Keys.shortcut(e) == 'z') {
            if (shift) {
                text.redo();
            } else {
                text.undo();
            }
            return true;
        }
        if (ctrl && Keys.shortcut(e) == 'y') {
            text.redo();
            return true;
        }
        if (key == InputConstants.KEY_LEFT) {
            text.moveLeft(shift, ctrl);
            return true;
        }
        if (key == InputConstants.KEY_RIGHT) {
            text.moveRight(shift, ctrl);
            return true;
        }
        if (key == InputConstants.KEY_HOME) {
            text.setCaret(Pos.START, shift);
            return true;
        }
        if (key == InputConstants.KEY_END) {
            text.setCaret(text.end(), shift);
            return true;
        }
        if (key == InputConstants.KEY_BACKSPACE) {
            text.deleteBackward(ctrl);
            return true;
        }
        if (key == InputConstants.KEY_DELETE) {
            text.deleteForward(ctrl);
            return true;
        }
        return false;
    }

    void type(String s) {
        if (value().length() - text.selectedText().length() + s.length() <= MAX_LENGTH) {
            text.type(s);
        }
    }

    void draw(GuiGraphicsExtractor gfx, Font font, Theme theme, boolean focused, long time) {
        gfx.fill(x, y, x + w, y + h, 0xFF000000 | theme.background());
        gfx.outline(x, y, w, h, 0xFF000000 | (error ? theme.error() : focused ? theme.accent() : theme.border()));
        String v = value();
        int inner = w - 8;
        int caretX = font.width(v.substring(0, text.caret().col()));
        if (caretX - scroll > inner) {
            scroll = caretX - inner;
        }
        if (caretX - scroll < 0) {
            scroll = caretX;
        }
        scroll = Math.max(0, Math.min(scroll, Math.max(0, font.width(v) - inner)));
        int tx = x + 4 - scroll;
        int ty = y + (h - 8) / 2;
        gfx.enableScissor(x + 2, y + 1, x + w - 2, y + h - 1);
        if (v.isEmpty() && !focused) {
            gfx.text(font, hint, x + 4, ty, 0xFF000000 | theme.faint(), false);
        } else if (v.isEmpty()) {
            gfx.text(font, hint, x + 4, ty, 0x80000000 | theme.faint(), false);
        }
        if (text.hasSelection()) {
            int a = font.width(v.substring(0, text.selectionStart().col()));
            int b = font.width(v.substring(0, text.selectionEnd().col()));
            gfx.fill(tx + a, ty - 1, tx + b, ty + 9, 0xFF000000 | theme.selection());
        }
        gfx.text(font, v, tx, ty, 0xFF000000 | theme.foreground(), false);
        if (focused && (time / 500) % 2 == 0) {
            gfx.fill(tx + caretX, ty - 1, tx + caretX + 1, ty + 9, 0xFF000000 | theme.caret());
        }
        gfx.disableScissor();
    }
}
