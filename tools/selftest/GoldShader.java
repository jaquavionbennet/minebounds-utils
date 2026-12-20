import net.minecraft.client.Minecraft;

/** Whether the gold text shader compiled, and for which of the game's shader caches. */
public class GoldShader {
    public static Object run(Minecraft mc) throws Exception {
        Class<?> gold = Class.forName("mbutils.modules.Gold", true, mbutils.Modules.get("Chat tabs").getClass().getClassLoader());
        return get(gold, "works") + " " + System.identityHashCode(get(gold, "compiledFor"));
    }
    static Object get(Class<?> c, String name) throws Exception { var f = c.getDeclaredField(name); f.setAccessible(true); return f.get(null); }
}
