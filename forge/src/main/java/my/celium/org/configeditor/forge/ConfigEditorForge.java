package my.celium.org.configeditor.forge;

import my.celium.org.configeditor.ConfigEditorMod;
import my.celium.org.configeditor.MissingMycel;
import my.celium.org.configeditor.ModGate;
import net.minecraft.client.Minecraft;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.fml.loading.FMLEnvironment;

/** Forge entrypoint. Everything else is client side, in {@link ForgeClient}. */
@Mod(ConfigEditorMod.ID)
public final class ConfigEditorForge {
    public ConfigEditorForge(FMLJavaModLoadingContext context) {
        if (!ModList.isLoaded("mycel")) {
            MissingMycel.logOnce();
            if (FMLEnvironment.dist == Dist.CLIENT) {
                TickEvent.ClientTickEvent.Post.BUS.addListener(event -> MissingMycel.tick(Minecraft.getInstance()));
            }
            return;
        }
        ModGate.open();
        ConfigEditorMod.init();
        if (FMLEnvironment.dist == Dist.CLIENT) {
            ForgeClient.register(context);
        }
    }
}
