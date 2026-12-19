import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;

/** The open screen's buttons with their places, or "closed". */
public class SlotLook {
    public static Object run(Minecraft mc) {
        if (mc.gui.screen() == null) return "closed";
        String r = mc.gui.screen().getClass().getSimpleName() + " " + mc.gui.screen().width + "x" + mc.gui.screen().height;
        for (var c : mc.gui.screen().children()) if (c instanceof Button b) r += " [" + b.getMessage().getString() + " @" + b.getX() + "," + b.getY() + "]";
        return r;
    }
}
