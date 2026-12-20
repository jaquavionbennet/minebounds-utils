import java.util.List;
import mbutils.MbUtils;
import net.minecraft.client.Minecraft;

public class PatchResult {
    static Object get(Class<?> c, String name) throws Exception { var f = c.getDeclaredField(name); f.setAccessible(true); return f.get(null); }
    public static Object run(Minecraft mc) throws Exception {
        Class<?> patch = MbUtils.code().loadClass("mbutils.Patch");
        // The modules of the code that's running are those that tick: this one notes the time each tick.
        var m = mbutils.Modules.get("Discord status");
        var last = m.getClass().getDeclaredField("lastTick");
        last.setAccessible(true);
        boolean ticking = System.currentTimeMillis() - last.getLong(m) < 1000;
        return ((boolean) get(patch, "busy") || !ticking ? "busy " : "") + MbUtils.running() + " | " + MbUtils.installed() + " | " + ((List<?>) get(MbUtils.class, "listeners")).size() + " | " + ticking + " | message: " + get(patch, "status");
    }
}
