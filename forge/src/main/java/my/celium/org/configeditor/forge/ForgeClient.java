package my.celium.org.configeditor.forge;

import my.celium.org.configeditor.client.ConfigEditorClient;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraftforge.client.ConfigScreenHandler;
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;

/** Forge client side: the key, the tick that reads it and the mod list's config button. Only loaded on clients. */
final class ForgeClient {
    private ForgeClient() {
    }

    static void register(FMLJavaModLoadingContext context) {
        context.registerExtensionPoint(ConfigScreenHandler.ConfigScreenFactory.class,
                () -> new ConfigScreenHandler.ConfigScreenFactory(
                        (Minecraft minecraft, Screen parent) -> ConfigEditorClient.configScreen(parent)));
        RegisterKeyMappingsEvent.BUS.addListener(event -> ConfigEditorClient.keys().forEach(event::register));
        TickEvent.ClientTickEvent.Post.BUS.addListener(event -> ConfigEditorClient.tick(Minecraft.getInstance()));
    }
}
