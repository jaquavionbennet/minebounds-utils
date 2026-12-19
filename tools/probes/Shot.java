import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;

/** Saves screenshots/live.png in the game folder. */
public class Shot {
    public static Object run(Minecraft mc) {
        Screenshot.grab(mc.gameDirectory, "live.png", mc.gameRenderer.mainRenderTarget(), 1, c -> {});
        return new java.io.File(mc.gameDirectory, "screenshots/live.png").getAbsolutePath();
    }
}
