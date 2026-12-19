import java.lang.reflect.Field;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.*;

/** Finder: B is unknown -> its candidates -> right-click labels the nearest -> B now selects it. */
public class FinderClicks {
    static void press(Screen s, String label) {
        for (var c : s.children()) if (c instanceof Button b && b.getMessage().getString().equals(label)) { click(s, b.getX() + 3, b.getY() + 3, 1); return; }
        throw new AssertionError("no button " + label);
    }
    static void click(Screen s, double x, double y, int button) { s.mouseClicked(new MouseButtonEvent(x, y, new MouseButtonInfo(button, 0)), false); }
    static Object get(Class<?> c, Object o, String n) throws Exception { Field f = c.getDeclaredField(n); f.setAccessible(true); return f.get(o); }

    public static Object run(Minecraft mc) throws Exception {
        mbutils.Module m = mbutils.Modules.get("Map finder");
        m.onPress();
        Screen s = mc.gui.screen();
        press(s, "B");
        long rows = s.children().stream().filter(c -> c instanceof Button b && b.getMessage().getString().contains("Undiscovered")).count();
        click(s, s.width / 2.0, 92 + 5, 3);
        press(s, "B");
        Object target = get(m.getClass(), null, "target");
        boolean closed = mc.gui.screen() == null;
        // North of the player, looking north: straight ahead.
        mc.player.setYRot(180);
        return "candidates shown " + (rows > 0) + ", target " + get(target.getClass(), target, "label") + " icon " + get(target.getClass(), target, "icon") + " at " + get(target.getClass(), target, "x") + "," + get(target.getClass(), target, "z") + ", closed " + closed + ", player " + mc.player.blockPosition().toShortString();
    }
}
