import java.lang.reflect.*;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;

/** The NPCs learned, whether their names ever overlap, and whether the crumbs keep to the ground and pass the wall only at its gap. */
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
        var m = mbutils.Modules.get("NPC trails");
        Field f = m.getClass().getDeclaredField("npcs"), g = m.getClass().getDeclaredField("marks"), c = m.getClass().getDeclaredField("center");
        f.setAccessible(true); g.setAccessible(true); c.setAccessible(true);
        Vec3 at = (Vec3) c.get(null);
        TreeSet<String> known = new TreeSet<>();
        for (Object n : (List<?>) f.get(null)) known.add((String) get(n, "title"));
        Map<Object, Integer> crumbs = new HashMap<>();
        boolean good = true, gap = false, steps = false;
        for (Object k : (List<?>) g.get(m)) {
            Vec3 p = ((Vec3) get(k, "at")).subtract(at);
            crumbs.merge(get(k, "color"), 1, Integer::sum);
            // The floor is half a block below the center.
            if (Math.abs(p.x - 10) < 0.6) good &= Math.abs(p.z - 8) < 1.1;
            gap |= p.x > 10.6;
            steps |= p.y > 0.4;
        }
        return "known " + known + " overlaps " + overlaps(m) + " trails " + crumbs.size() + " ok " + good + " past the wall " + gap + " steps " + steps;
    }
}
