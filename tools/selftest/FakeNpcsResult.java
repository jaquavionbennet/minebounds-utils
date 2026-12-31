import java.lang.reflect.*;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;

/** The NPCs learned, and whether their names ever overlap. */
public class FakeNpcsResult {
    static Object get(Object o, String n) throws Exception { Method m = o.getClass().getDeclaredMethod(n); m.setAccessible(true); return m.invoke(o); }
    /** Pairs of names that touch, or names missing, with the real NPCs seen from all over the town. */
    static String overlaps(Object m) throws Exception {
        Field k = m.getClass().getDeclaredField("KNOWN"); k.setAccessible(true);
        List<?> npcs = (List<?>) k.get(null);
        Method circle = m.getClass().getDeclaredMethod("circle", Vec3.class, List.class); circle.setAccessible(true);
        int bad = 0, rows = 0, aside = 0;
        for (int x = -140; x <= 180; x += 8) for (int z = 125; z <= 440; z += 8) {
            List<?> tags = (List<?>) circle.invoke(null, new Vec3(x, 118, z), npcs);
            if (tags.size() != npcs.size()) bad++;
            for (Object a : tags) {
                if (Math.hypot(x - 21, z - 283) < 60) aside = Math.max(aside, (int) Math.round(Math.toDegrees(Math.abs((double) get(a, "aside")))));
                rows = Math.max(rows, (int) get(a, "row") + 1);
                for (Object b : tags) if (a != b && get(a, "row").equals(get(b, "row"))) {
                    double apart = Math.abs(Math.IEEEremainder((double) get(a, "angle") + (double) get(a, "aside") - (double) get(b, "angle") - (double) get(b, "aside"), 2 * Math.PI));
                    if (apart < ((double) get(a, "width") + (double) get(b, "width")) / 2 - 1e-9) bad++;
                }
            }
        }
        return bad + " of " + npcs.size() + " rows up to " + rows + " aside in town " + aside;
    }
    public static Object run(Minecraft mc) throws Exception {
        var m = mbutils.Modules.get("NPC names");
        Field f = m.getClass().getDeclaredField("npcs");
        f.setAccessible(true);
        TreeSet<String> known = new TreeSet<>();
        for (Object n : (List<?>) f.get(null)) known.add((String) get(n, "title"));
        return "known " + known + " overlaps " + overlaps(m);
    }
}
