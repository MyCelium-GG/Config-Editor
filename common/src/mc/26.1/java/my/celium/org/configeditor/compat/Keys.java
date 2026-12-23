package my.celium.org.configeditor.compat;

import com.mojang.blaze3d.platform.InputConstants;

import net.minecraft.client.input.KeyEvent;

/** The character a shortcut key stands for. This line only knows key positions (US layout), like vanilla. */
public final class Keys {
    /** GLFW_KEY_KP_DIVIDE: InputConstants has no name for it on this line. */
    private static final int KEYPAD_DIVIDE = 331;

    private Keys() {
    }

    /** Lower-case letter, '/' or '#' for Ctrl shortcuts, or -1. */
    public static int shortcut(KeyEvent event) {
        int key = event.key();
        if (key >= InputConstants.KEY_A && key <= InputConstants.KEY_Z) {
            return 'a' + (key - InputConstants.KEY_A);
        }
        if (key == InputConstants.KEY_SLASH || key == KEYPAD_DIVIDE) {
            return '/';
        }
        if (key == InputConstants.KEY_BACKSLASH) {
            // The # key of German keyboards sits here.
            return '#';
        }
        return -1;
    }
}
