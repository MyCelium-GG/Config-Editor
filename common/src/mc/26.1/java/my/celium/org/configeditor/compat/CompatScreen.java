package my.celium.org.configeditor.compat;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** A screen whose drawing hooks have the same shape on every Minecraft line (this copy: 26.1 to 26.3). */
public abstract class CompatScreen extends Screen {
    protected CompatScreen(Component title) {
        super(title);
    }

    @Override
    public final void extractRenderState(GuiGraphicsExtractor gfx, int mouseX, int mouseY, float partialTick) {
        extract(gfx, mouseX, mouseY, partialTick);
    }

    @Override
    public final void extractBackground(GuiGraphicsExtractor gfx, int mouseX, int mouseY, float partialTick) {
        extractBg(gfx, mouseX, mouseY, partialTick);
    }

    /** Draws the screen; by default only the vanilla part ({@link #extractWidgets}). */
    protected void extract(GuiGraphicsExtractor gfx, int mouseX, int mouseY, float partialTick) {
        extractWidgets(gfx, mouseX, mouseY, partialTick);
    }

    /** Draws the background; by default the vanilla one. */
    protected void extractBg(GuiGraphicsExtractor gfx, int mouseX, int mouseY, float partialTick) {
        super.extractBackground(gfx, mouseX, mouseY, partialTick);
    }

    /** Draws background and widgets, like {@code super.extractRenderState}. */
    protected final void extractWidgets(GuiGraphicsExtractor gfx, int mouseX, int mouseY, float partialTick) {
        super.extractRenderState(gfx, mouseX, mouseY, partialTick);
    }
    /** Draws another screen's background (for screens shown on top of it). */
    public static void extractBackgroundOf(Screen screen, GuiGraphicsExtractor gfx, int mouseX, int mouseY, float partialTick) {
        screen.extractBackground(gfx, mouseX, mouseY, partialTick);
    }

    /** Draws another screen (for screens shown on top of it). */
    public static void extractScreen(Screen screen, GuiGraphicsExtractor gfx, int mouseX, int mouseY, float partialTick) {
        screen.extractRenderState(gfx, mouseX, mouseY, partialTick);
    }
}
