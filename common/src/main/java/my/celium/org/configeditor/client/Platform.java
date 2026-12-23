package my.celium.org.configeditor.client;

import java.lang.reflect.Method;
import java.nio.file.Path;

/**
 * Opens a folder in the system's file manager. The vanilla call moved between Minecraft lines
 * (Util.getPlatform().openPath before 26.3, Blaze3D.openPath from 26.3 on), so it is found by
 * reflection; when neither exists nothing happens.
 */
final class Platform {
    private Platform() {
    }

    static boolean openFolder(Path folder) {
        try {
            Class<?> blaze = Class.forName("com.mojang.blaze3d.Blaze3D");
            Method open = blaze.getMethod("openPath", Path.class);
            open.invoke(null, folder);
            return true;
        } catch (ReflectiveOperationException | LinkageError ignored) {
            // Older line.
        }
        try {
            Class<?> util = Class.forName("net.minecraft.util.Util");
            Object os = util.getMethod("getPlatform").invoke(null);
            os.getClass().getMethod("openPath", Path.class).invoke(os, folder);
            return true;
        } catch (ReflectiveOperationException | LinkageError ignored) {
            return false;
        }
    }
}
