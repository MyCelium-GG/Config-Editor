package my.celium.org.configeditor.compat;

import com.mojang.blaze3d.platform.InputConstants;

import net.minecraft.client.input.KeyEvent;

/**
 * The character a shortcut key stands for. From 26.3 key() is the key's position, which on a
 * QWERTZ or AZERTY keyboard is another letter, so use the typed character like vanilla's Ctrl+C.
 */
public final class Keys {
    /** SDL_SCANCODE_KP_DIVIDE: InputConstants has no name for it on this line. */
    private static final int KEYPAD_DIVIDE = 84;

    private Keys() {
    }

    /** Lower-case letter, '/' or '#' for Ctrl shortcuts, or -1. */
    public static int shortcut(KeyEvent event) {
        int c = event.shortcutKey();
        if (c >= 'A' && c <= 'Z') {
            c += 'a' - 'A';
        }
        if (c >= 'a' && c <= 'z' || c == '/' || c == '#') {
            return c;
        }
        if (event.key() == KEYPAD_DIVIDE) {
            return '/';
        }
        if (c <= 0 && event.key() >= InputConstants.KEY_A && event.key() <= InputConstants.KEY_Z) {
            // No character known: fall back to the key's position.
            return 'a' + (event.key() - InputConstants.KEY_A);
        }
        return -1;
    }
}
