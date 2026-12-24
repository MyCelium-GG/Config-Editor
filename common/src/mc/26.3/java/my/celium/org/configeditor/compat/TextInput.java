package my.celium.org.configeditor.compat;

import net.minecraft.client.Minecraft;

/**
 * Typed characters on this line. From 26.3 the game reads the keyboard through SDL, which only
 * sends typed text while text input is on, and vanilla only turns it on for its own text boxes.
 * The editor draws its own text, so it turns it on itself (like the sign screen does).
 */
public final class TextInput {
    private TextInput() {
    }

    public static void start(Object owner) {
        Minecraft.getInstance().textInputManager().startTextInput(owner);
    }

    public static void stop(Object owner) {
        Minecraft.getInstance().textInputManager().stopTextInput(owner);
    }

    /** Where the caret is, in window pixels, so input method popups (Chinese, Japanese) show next to it. */
    public static void area(int x, int y, int width, int height) {
        Minecraft.getInstance().textInputManager().setTextInputArea(x, y, width, height);
    }
}
