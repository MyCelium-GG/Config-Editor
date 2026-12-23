package my.celium.org.configeditor.neoforge;

import my.celium.org.configeditor.client.ConfigEditorClient;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.gui.IConfigScreenFactory;
import net.neoforged.neoforge.common.NeoForge;

/** NeoForge client side: the key, the tick that reads it and the mod list's config button. Only loaded on clients. */
final class NeoForgeClient {
    private NeoForgeClient() {
    }

    static void register(IEventBus modBus, ModContainer container) {
        container.registerExtensionPoint(IConfigScreenFactory.class,
                (ModContainer ignored, Screen parent) -> ConfigEditorClient.configScreen(parent));
        modBus.addListener((RegisterKeyMappingsEvent event) -> ConfigEditorClient.keys().forEach(event::register));
        NeoForge.EVENT_BUS.addListener((ClientTickEvent.Post event) -> ConfigEditorClient.tick(Minecraft.getInstance()));
    }
}
