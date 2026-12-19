import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;

/** Opens the settings menu through its key binding. */
public class Menu {
    public static Object run(Minecraft mc) {
        mc.player.closeContainer();
        KeyMapping.click(InputConstants.getKey("key.keyboard.right.shift"));
        return "ok";
    }
}
