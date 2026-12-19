import net.minecraft.client.Minecraft;

/** The seconds that counted as mining, and what the player would see. Closes sharing, which deletes. */
public class StatsResult {
    static Object get(Object o, String n) throws Exception { var f = (o instanceof Class<?> c ? c : o.getClass()).getDeclaredField(n); f.setAccessible(true); return f.get(o instanceof Class<?> ? null : o); }
    public static Object run(Minecraft mc) throws Exception {
        var m = mbutils.Modules.get("Build stats");
        Object shared = get(m.getClass(), "shared");
        String r = "mined " + System.getProperty("mbutils.mined") + " players " + (shared == null ? "?" : get(shared, "players")) + " status '" + get(m.getClass(), "status") + "'";
        var share = m.getClass().getDeclaredMethod("share", boolean.class); share.setAccessible(true); share.invoke(null, false);
        return r;
    }
}
