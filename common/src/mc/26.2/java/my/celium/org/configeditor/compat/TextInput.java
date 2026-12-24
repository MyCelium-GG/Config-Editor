package my.celium.org.configeditor.compat;

import net.minecraft.client.Minecraft;

/** Typed characters on this line: GLFW sends them anyway, this only tells input methods to listen. */
public final class TextInput {
    private TextInput() {
    }

    public static void start(Object owner) {
        Minecraft.getInstance().textInputManager().startTextInput();
    }

    public static void stop(Object owner) {
        Minecraft.getInstance().textInputManager().stopTextInput();
    }

    /** Where the caret is, in window pixels, so input method popups (Chinese, Japanese) show next to it. */
    public static void area(int x, int y, int width, int height) {
        Minecraft.getInstance().textInputManager().setTextInputArea(x, y, width, height);
    }
}
