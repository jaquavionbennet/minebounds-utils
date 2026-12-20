import net.minecraft.client.*;
import org.lwjgl.sdl.SDLMouse;

/** Lets the test game think it has the mouse without moving or holding the developer's cursor. The second run says how that's going. */
public class FreeMouse {
    public static Object run(Minecraft mc) throws Exception {
        if (mc.mouseHandler.getClass() != MouseHandler.class)
            return "in use by the game: " + mc.mouseHandler.isMouseGrabbed() + ", cursor held: " + SDLMouse.SDL_GetWindowRelativeMouseMode(mc.getWindow().handle());
        MouseHandler real = mc.mouseHandler;
        real.releaseMouse();
        var f = Minecraft.class.getDeclaredField("mouseHandler");
        f.setAccessible(true);
        f.set(mc, new MouseHandler(mc) {
            boolean grabbed = mc.player != null && mc.gui.screen() == null;
            @Override public boolean isMouseGrabbed() { return grabbed; }
            @Override public void grabMouse() { if (!grabbed) { grabbed = true; mc.gui.setScreen(null); } }
            @Override public void releaseMouse() { grabbed = false; real.releaseMouse(); } // Clicking in the window still goes to the real one.
        });
        return "ok";
    }
}
