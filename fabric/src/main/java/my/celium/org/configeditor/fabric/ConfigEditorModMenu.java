package my.celium.org.configeditor.fabric;

import com.terraformersmc.modmenu.api.ConfigScreenFactory;
import com.terraformersmc.modmenu.api.ModMenuApi;
import net.fabricmc.loader.api.FabricLoader;

/**
 * Mod Menu's settings button for Config Editor opens the editor itself. Only Mod Menu loads this
 * class. Without Mycel there is nothing to open; the editor class must not load then.
 */
public final class ConfigEditorModMenu implements ModMenuApi {
    @Override
    public ConfigScreenFactory<?> getModConfigScreenFactory() {
        if (!FabricLoader.getInstance().isModLoaded("mycel")) {
            return parent -> null;
        }
        return ModMenuScreen::create;
    }
}
