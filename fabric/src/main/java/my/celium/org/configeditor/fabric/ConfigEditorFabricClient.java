package my.celium.org.configeditor.fabric;

import my.celium.org.configeditor.MissingMycel;
import my.celium.org.configeditor.client.ConfigEditorClient;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.loader.api.FabricLoader;

/** Fabric client entrypoint: the key and the tick that reads it. */
public final class ConfigEditorFabricClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        if (!FabricLoader.getInstance().isModLoaded("mycel")) {
            ClientTickEvents.END_CLIENT_TICK.register(MissingMycel::tick);
            return;
        }
        ConfigEditorClient.keys().forEach(KeyMappingHelper::registerKeyMapping);
        ClientTickEvents.END_CLIENT_TICK.register(ConfigEditorClient::tick);
    }
}
