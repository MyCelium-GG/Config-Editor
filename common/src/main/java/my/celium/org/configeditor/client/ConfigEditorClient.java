package my.celium.org.configeditor.client;

import java.util.List;

import com.mojang.blaze3d.platform.InputConstants;

import my.celium.org.client.MycelScreens;
import my.celium.org.configeditor.ModGate;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;

/** The key that opens the editor (F10 by default, under Miscellaneous in Controls). Client only. */
public final class ConfigEditorClient {
    public static final KeyMapping OPEN = new KeyMapping("key.configeditor.open", InputConstants.KEY_F10, KeyMapping.Category.MISC);

    private ConfigEditorClient() {
    }

    public static List<KeyMapping> keys() {
        return List.of(OPEN);
    }

    /** Called every client tick. */
    public static void tick(Minecraft minecraft) {
        while (OPEN.consumeClick()) {
            if (ModGate.on() && MycelScreens.current() == null) {
                MycelScreens.open(EditorScreen.create(null));
            }
        }
    }

    /** The screen the mod list's config button opens. */
    public static Screen configScreen(Screen parent) {
        return EditorScreen.create(parent);
    }
}
