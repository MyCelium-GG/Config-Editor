package my.celium.org.configeditor.neoforge;

import my.celium.org.configeditor.ConfigEditorMod;
import my.celium.org.configeditor.MissingMycel;
import my.celium.org.configeditor.ModGate;
import net.minecraft.client.Minecraft;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;

/** NeoForge entrypoint. Everything else is client side, in {@link NeoForgeClient}. */
@Mod(ConfigEditorMod.ID)
public final class ConfigEditorNeoForge {
    public ConfigEditorNeoForge(IEventBus modBus, ModContainer container) {
        if (!ModList.get().isLoaded("mycel")) {
            MissingMycel.logOnce();
            if (FMLEnvironment.getDist().isClient()) {
                NeoForge.EVENT_BUS.addListener((ClientTickEvent.Post event) -> MissingMycel.tick(Minecraft.getInstance()));
            }
            return;
        }
        ModGate.open();
        ConfigEditorMod.init();
        if (FMLEnvironment.getDist().isClient()) {
            NeoForgeClient.register(modBus, container);
        }
    }
}
