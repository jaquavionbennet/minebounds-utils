import net.minecraft.client.Minecraft;

/** Which toggle modules are switched on right now, one name per line. */
public class Toggles {
    public static Object run(Minecraft mc) throws Exception {
        String r = "";
        for (var m : mbutils.Modules.all()) for (String n : new String[] {"on", "hiding"})
            try { var f = m.getClass().getDeclaredField(n); f.setAccessible(true); if (f.getBoolean(m)) r += m.name + "\n"; } catch (NoSuchFieldException e) {}
        return r.isEmpty() ? "none" : r.strip();
    }
}
