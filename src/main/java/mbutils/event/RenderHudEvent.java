package mbutils.event;

import net.minecraft.client.gui.GuiGraphicsExtractor;

public interface RenderHudEvent {
    record Post(GuiGraphicsExtractor getGuiGraphics) implements Event {}
}
