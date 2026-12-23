package my.celium.org.configeditor.fabric;

import my.celium.org.configeditor.client.ConfigEditorClient;
import net.minecraft.client.gui.screens.Screen;

/** Kept apart from {@link ConfigEditorModMenu} so the editor only loads when Mycel is there. */
final class ModMenuScreen {
    private ModMenuScreen() {
    }

    static Screen create(Screen parent) {
        return ConfigEditorClient.configScreen(parent);
    }
}
