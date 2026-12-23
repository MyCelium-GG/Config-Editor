package my.celium.org.configeditor.fabric;

import my.celium.org.configeditor.ConfigEditorMod;
import my.celium.org.configeditor.MissingMycel;
import my.celium.org.configeditor.ModGate;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.loader.api.FabricLoader;

/** Fabric entrypoint. Everything else is client side. */
public final class ConfigEditorFabric implements ModInitializer {
    @Override
    public void onInitialize() {
        if (!FabricLoader.getInstance().isModLoaded("mycel")) {
            MissingMycel.logOnce();
            return;
        }
        ModGate.open();
        ConfigEditorMod.init();
    }
}
