import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.input.KeyEvent;

/** Presses O through the real keyboard handler. */
public class Key {
    public static Object run(Minecraft mc) {
        var e = new KeyEvent(InputConstants.KEY_O, 0, 0, false);
        mc.keyboardHandler.keyPress(mc.getWindow().handle(), InputConstants.PRESS, e);
        mc.keyboardHandler.keyPress(mc.getWindow().handle(), InputConstants.RELEASE, e);
        return "O -> " + InputConstants.getKey(e).getName() + ", clicks queued " + mbutils.Clicks.pending();
    }
}
